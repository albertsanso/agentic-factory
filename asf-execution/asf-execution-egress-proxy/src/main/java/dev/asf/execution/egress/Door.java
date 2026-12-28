package dev.asf.execution.egress;

import dev.asf.execution.egress.Frames.Frame;
import dev.asf.execution.egress.Frames.Header;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.regex.Pattern;

/**
 * The only way to an application in a sandbox: takes requests as {@link Frames} and makes them as HTTP/1.1 requests to
 * one address. It speaks HTTP by itself, one connection for each request, so that a request is never sent twice, no
 * redirect is followed and the {@code Host} is the one that it is given. Whatever the application answers only ever
 * ends a request, never the door; a frame that cannot be read ends the door.
 */
public final class Door {

    /** The bodies of requests that are held at once, which fits the memory of the door. */
    static final int MAX_BUFFERED_BYTES = 24 * 1024 * 1024;

    private static final int MAX_HEAD_BYTES = 32 * 1024;
    private static final int CONNECT_TIMEOUT_MILLIS = 5_000;
    private static final Pattern TOKEN = Pattern.compile("[!#$%&'*+.^_`|~0-9A-Za-z-]+");
    /** Headers of one connection, and those that the door writes itself. */
    private static final Set<String> OWN = Set.of(
            "connection", "content-length", "keep-alive", "proxy-connection", "te", "trailer", "transfer-encoding",
            "upgrade", "expect");

    private final String host;
    private final int port;
    private final Duration idle;
    private final ConcurrentHashMap<Integer, Exchange> exchanges = new ConcurrentHashMap<>();
    private final Semaphore buffer = new Semaphore(MAX_BUFFERED_BYTES);
    private OutputStream out;

    public Door(String host, int port) {
        this(host, port, Duration.ofSeconds(60));
    }

    Door(String host, int port, Duration idle) {
        this.host = host;
        this.port = port;
        this.idle = idle;
    }

    /** Serves until the input ends. */
    public void serve(InputStream in, OutputStream output) throws IOException {
        this.out = output;
        var input = new BufferedInputStream(in);
        try {
            for (var frame = Frames.read(input); frame != null; frame = Frames.read(input)) {
                take(frame);
            }
        } finally {
            exchanges.values().forEach(Exchange::cancel);
        }
    }

    private void take(Frame frame) throws IOException {
        var id = frame.request();
        var exchange = exchanges.get(id);
        switch (frame.type()) {
            case REQUEST -> {
                if (exchange != null) {
                    throw new IOException("Two requests with the number " + id);
                }
                var head = Frames.requestHead(frame);
                var opened = new Exchange(id, head);
                exchanges.put(id, opened);
                if (head.bodyLength() < 0 || !buffer.tryAcquire(head.bodyLength())) {
                    opened.refuse("Too much is being sent to the application at once");
                } else {
                    opened.reserved = head.bodyLength();
                }
            }
            case DATA -> {
                if (exchange != null && !exchange.refused) {
                    if (exchange.body.size() + frame.payload().length > exchange.head.bodyLength()) {
                        throw new IOException("More of a body than announced");
                    }
                    exchange.body.write(frame.payload());
                }
            }
            case END -> {
                if (exchange == null) {
                    return;
                }
                if (exchange.refused) {
                    exchanges.remove(id);
                } else if (exchange.body.size() != exchange.head.bodyLength()) {
                    throw new IOException("Less of a body than announced");
                } else {
                    Thread.ofVirtual().start(exchange::run);
                }
            }
            case CANCEL -> {
                if (exchange != null) {
                    exchanges.remove(id);
                    exchange.cancel();
                }
            }
            case CREDIT -> {
                if (exchange != null) {
                    exchange.credit.release(Math.max(0, Frames.credit(frame)));
                }
            }
            case HEAD, ERROR -> throw new IOException("Not a frame for a door: " + frame.type());
        }
    }

    private synchronized void send(Frame frame) {
        try {
            Frames.write(out, frame);
        } catch (IOException _) {
            // The other side is gone, and the door ends with its input.
        }
    }

    private final class Exchange {

        private final int id;
        private final Frames.RequestHead head;
        private final ByteArrayOutputStream body = new ByteArrayOutputStream();
        private final Semaphore credit = new Semaphore(Frames.WINDOW_BYTES);
        private final Socket socket = new Socket();
        private volatile boolean cancelled;
        private boolean refused;
        private int reserved;
        private Thread thread;

        private Exchange(int id, Frames.RequestHead head) {
            this.id = id;
            this.head = head;
        }

        private void refuse(String reason) {
            refused = true;
            send(Frames.error(id, reason));
        }

        private void cancel() {
            cancelled = true;
            close();
            release();
            synchronized (this) {
                if (thread != null) {
                    thread.interrupt();
                }
            }
        }

        private synchronized void release() {
            buffer.release(reserved);
            reserved = 0;
        }

        private void close() {
            try {
                socket.close();
            } catch (IOException _) {
                // Closing is best effort.
            }
        }

        private void run() {
            synchronized (this) {
                thread = Thread.currentThread();
            }
            try (socket) {
                if (!cancelled) {
                    exchange();
                }
            } catch (SocketTimeoutException e) {
                fail("The application said nothing for " + idle.toSeconds() + " seconds");
            } catch (IOException e) {
                fail("The request to the application failed: " + e.getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                release();
                exchanges.remove(id, this);
            }
        }

        private void fail(String reason) {
            if (!cancelled) {
                send(Frames.error(id, reason));
            }
        }

        private void exchange() throws IOException, InterruptedException {
            var request = requestBytes();
            socket.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MILLIS);
            socket.setSoTimeout(Math.toIntExact(idle.toMillis()));
            var sending = socket.getOutputStream();
            try {
                sending.write(request);
                body.writeTo(sending);
                sending.flush();
            } catch (IOException _) {
                // An application may answer, for example to refuse, before it has read the request.
            }
            body.reset();
            release();
            answer(new BufferedInputStream(socket.getInputStream()));
        }

        private byte[] requestBytes() throws IOException {
            var method = head.method();
            var path = head.path();
            if (!TOKEN.matcher(method).matches() || !path.startsWith("/") || !printable(path, false)) {
                throw new IOException("The request cannot be passed on");
            }
            var text = new StringBuilder(method).append(' ').append(path).append(" HTTP/1.1\r\n");
            var hasHost = false;
            for (var header : head.headers()) {
                if (!TOKEN.matcher(header.name()).matches() || !printable(header.value(), true)) {
                    throw new IOException("A header cannot be passed on: " + header.name());
                }
                var name = header.name().toLowerCase(Locale.ROOT);
                if (!OWN.contains(name)) {
                    hasHost |= name.equals("host");
                    text.append(header.name()).append(": ").append(header.value()).append("\r\n");
                }
            }
            if (!hasHost) {
                text.append("Host: ").append(host).append(':').append(port).append("\r\n");
            }
            if (head.bodyLength() > 0 || Set.of("POST", "PUT", "PATCH").contains(method)) {
                text.append("Content-Length: ").append(head.bodyLength()).append("\r\n");
            }
            return text.append("Connection: close\r\n\r\n").toString().getBytes(StandardCharsets.ISO_8859_1);
        }

        private void answer(InputStream in) throws IOException, InterruptedException {
            int status;
            List<Header> headers;
            do {
                var budget = new int[] {MAX_HEAD_BYTES};
                var parts = line(in, budget).split(" ", 3);
                if (parts.length < 2 || !parts[0].startsWith("HTTP/1.") || !parts[1].matches("[1-9][0-9][0-9]")) {
                    throw new IOException("The application does not answer with HTTP");
                }
                status = Integer.parseInt(parts[1]);
                headers = headers(in, budget);
            } while (status >= 100 && status < 200 && status != 101);
            var chunked = false;
            var length = -1L;
            var kept = new ArrayList<Header>();
            for (var header : headers) {
                var name = header.name().toLowerCase(Locale.ROOT);
                if (name.equals("transfer-encoding")) {
                    chunked = header.value().toLowerCase(Locale.ROOT).endsWith("chunked");
                } else if (name.equals("content-length")) {
                    try {
                        length = Long.parseLong(header.value());
                    } catch (NumberFormatException e) {
                        throw new IOException("The application states no usable length");
                    }
                    if (length < 0) {
                        throw new IOException("The application states no usable length");
                    }
                }
                if (!OWN.contains(name) || name.equals("content-length")) {
                    kept.add(header);
                }
            }
            if (chunked) {
                kept.removeIf(header -> header.name().equalsIgnoreCase("content-length"));
            }
            send(Frames.head(id, new Frames.ResponseHead(status, kept)));
            if (!head.method().equals("HEAD") && status != 204 && status != 304) {
                if (chunked) {
                    chunks(in);
                } else {
                    body(in, length);
                }
            }
            if (!cancelled) {
                send(Frames.Frame.of(Frames.Type.END, id));
            }
        }

        /** {@code length} bytes, or all until the application closes if it is negative. */
        private void body(InputStream in, long length) throws IOException, InterruptedException {
            var part = new byte[Frames.PART_BYTES];
            var left = length < 0 ? Long.MAX_VALUE : length;
            while (left > 0) {
                var read = in.read(part, 0, (int) Math.min(part.length, left));
                if (read < 0) {
                    if (length >= 0) {
                        throw new EOFException("The application closed before its answer was complete");
                    }
                    return;
                }
                left -= read;
                data(part, read);
            }
        }

        private void chunks(InputStream in) throws IOException, InterruptedException {
            while (true) {
                var size = line(in, new int[] {MAX_HEAD_BYTES});
                var end = size.indexOf(';');
                long length;
                try {
                    length = Long.parseLong((end < 0 ? size : size.substring(0, end)).strip(), 16);
                } catch (NumberFormatException e) {
                    throw new IOException("The application sent a broken answer");
                }
                if (length < 0) {
                    throw new IOException("The application sent a broken answer");
                }
                if (length == 0) {
                    headers(in, new int[] {MAX_HEAD_BYTES});
                    return;
                }
                body(in, length);
                if (!line(in, new int[] {2}).isEmpty()) {
                    throw new IOException("The application sent a broken answer");
                }
            }
        }

        private void data(byte[] part, int length) throws InterruptedException, IOException {
            credit.acquire(length);
            if (cancelled) {
                throw new IOException("Cancelled");
            }
            var copy = new byte[length];
            System.arraycopy(part, 0, copy, 0, length);
            send(new Frame(Frames.Type.DATA, id, copy));
        }
    }

    private static List<Header> headers(InputStream in, int[] budget) throws IOException {
        var headers = new ArrayList<Header>();
        for (var line = line(in, budget); !line.isEmpty(); line = line(in, budget)) {
            var colon = line.indexOf(':');
            if (colon <= 0 || headers.size() >= 200) {
                throw new IOException("The application sent headers that cannot be passed on");
            }
            headers.add(new Header(line.substring(0, colon).strip(), line.substring(colon + 1).strip()));
        }
        return headers;
    }

    private static String line(InputStream in, int[] budget) throws IOException {
        var line = new StringBuilder();
        for (var next = in.read(); next != '\n'; next = in.read()) {
            if (next < 0) {
                throw new EOFException("The application closed before its answer was complete");
            }
            if (--budget[0] < 0) {
                throw new IOException("The application sent a line that is too long");
            }
            line.append((char) next);
        }
        var length = line.length();
        return length > 0 && line.charAt(length - 1) == '\r' ? line.substring(0, length - 1) : line.toString();
    }

    private static boolean printable(String text, boolean spaces) {
        return text.chars().allMatch(c -> (c > 0x20 && c != 0x7f && c <= 0xff) || (spaces && (c == ' ' || c == '\t')));
    }
}
