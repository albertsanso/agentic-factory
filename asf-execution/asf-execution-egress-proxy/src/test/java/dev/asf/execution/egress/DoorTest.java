package dev.asf.execution.egress;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.execution.egress.Frames.Frame;
import dev.asf.execution.egress.Frames.Header;
import dev.asf.execution.egress.Frames.Type;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(30)
class DoorTest {

    private final List<String> requestLines = new CopyOnWriteArrayList<>();
    private final CountDownLatch bothArrived = new CountDownLatch(2);
    private final CountDownLatch goOn = new CountDownLatch(1);
    private ServerSocket application;
    private ServerSocket listener;
    private Socket near;
    private Socket far;
    private Thread door;

    @BeforeEach
    void start() throws IOException {
        application = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        Thread.ofVirtual().start(this::accept);
        listener = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
        near = new Socket(listener.getInetAddress(), listener.getLocalPort());
        near.setSoTimeout(10_000);
        far = listener.accept();
        var served = new Door("127.0.0.1", application.getLocalPort(), Duration.ofSeconds(2));
        door = Thread.ofVirtual().start(() -> {
            try (var end = far) {
                served.serve(end.getInputStream(), end.getOutputStream());
            } catch (IOException _) {
                // A broken frame ends the door, which closes its end.
            }
        });
    }

    @AfterEach
    void stop() throws IOException {
        goOn.countDown();
        near.close();
        application.close();
        listener.close();
    }

    @Test
    void passesSeveralRequestsAtOnce() throws Exception {
        send(1, "GET", "/together", List.of(), "");
        send(2, "GET", "/together", List.of(), "");
        var answers = answers(2);
        assertEquals("together", answers.get(1).text());
        assertEquals("together", answers.get(2).text());
    }

    @Test
    void sendsTheBodyAndTheHostThatItIsGivenInHttp11() throws Exception {
        send(1, "POST", "/echo?a=b", List.of(new Header("Host", "p-1.preview.test"), new Header("Connection", "x")),
                "body");
        var answer = answers(1).get(1);
        assertEquals(200, answer.status);
        assertEquals("p-1.preview.test|close|4|body", answer.text());
        assertEquals(List.of("POST /echo?a=b HTTP/1.1"), requestLines);
    }

    @Test
    void streamsAnAnswerBeforeItIsComplete() throws Exception {
        send(1, "GET", "/stream", List.of(), "");
        assertEquals(Type.HEAD, next().type());
        assertEquals("first", new String(next().payload(), StandardCharsets.UTF_8));
        goOn.countDown();
        assertEquals("second", new String(next().payload(), StandardCharsets.UTF_8));
        assertEquals(Type.END, next().type());
    }

    @Test
    void passesARedirectOnAndDoesNotFollowIt() throws Exception {
        send(1, "GET", "/redirect", List.of(), "");
        var answer = answers(1).get(1);
        assertEquals(302, answer.status);
        assertTrue(answer.headers.contains(new Header("Location", "/elsewhere")));
        assertEquals(List.of("GET /redirect HTTP/1.1"), requestLines);
    }

    @Test
    void failsARequestThatTheApplicationClosesAndNeverSendsItAgain() throws Exception {
        for (var path : List.of("/nothing", "/half", "/halfchunk")) {
            requestLines.clear();
            send(1, "GET", path, List.of(), "");
            var answer = answers(1).get(1);
            assertTrue(answer.error.contains("closed"), path + ": " + answer.error);
            assertEquals(List.of("GET " + path + " HTTP/1.1"), requestLines);
        }
    }

    @Test
    void endsAnAnswerThatSaysNothing() throws Exception {
        send(1, "GET", "/silent", List.of(), "");
        assertTrue(answers(1).get(1).error.contains("said nothing"));
    }

    @Test
    void sendsNoMoreThanTheWindowWithoutCredit() throws Exception {
        send(1, "GET", "/large", List.of(), "");
        var received = 0;
        assertEquals(Type.HEAD, next().type());
        while (received + Frames.PART_BYTES <= Frames.WINDOW_BYTES) {
            received += next().payload().length;
        }
        // A second request is answered while the first one waits for credit.
        send(2, "GET", "/echo", List.of(), "");
        var other = new ArrayList<Frame>();
        do {
            other.add(next());
        } while (other.getLast().request() != 2 || other.getLast().type() != Type.END);
        received += other.stream().filter(f -> f.request() == 1).mapToInt(f -> f.payload().length).sum();
        assertTrue(received <= Frames.WINDOW_BYTES);
        Frames.write(near.getOutputStream(), Frames.credit(1, 10_000_000));
        for (var frame = next(); frame.type() != Type.END; frame = next()) {
            received += frame.payload().length;
        }
        assertEquals(4_000_000, received);
    }

    @Test
    void refusesMoreThanItCanHold() throws Exception {
        Frames.write(near.getOutputStream(), Frames.request(
                1, new Frames.RequestHead("POST", "/echo", List.of(), Door.MAX_BUFFERED_BYTES + 1)));
        assertEquals(Type.ERROR, next().type());
    }

    @Test
    void passesNoHeaderThatWouldMakeAnotherRequest() throws Exception {
        send(1, "GET", "/echo", List.of(new Header("X-A", "1\r\nX-B: 2")), "");
        assertTrue(answers(1).get(1).error.contains("cannot be passed on"));
        assertEquals(List.of(), requestLines);
    }

    @Test
    void endsAtAFrameThatIsTooLarge() throws Exception {
        near.getOutputStream().write(new byte[] {0x7f, 0, 0, 0, 0, 0, 0, 0, 0});
        assertNull(Frames.read(near.getInputStream()));
    }

    @Test
    void endsAtABrokenFrame() throws Exception {
        near.getOutputStream().write(new byte[] {0, 0, 0, 5, 99, 0, 0, 0, 1});
        assertNull(Frames.read(near.getInputStream()));
    }

    private static final class Answer {
        private int status;
        private List<Header> headers = List.of();
        private final ByteArrayOutputStream body = new ByteArrayOutputStream();
        private String error = "";

        String text() {
            return body.toString(StandardCharsets.UTF_8);
        }
    }

    private void send(int id, String method, String path, List<Header> headers, String body) throws IOException {
        var bytes = body.getBytes(StandardCharsets.UTF_8);
        var out = near.getOutputStream();
        Frames.write(out, Frames.request(id, new Frames.RequestHead(method, path, headers, bytes.length)));
        if (bytes.length > 0) {
            Frames.write(out, new Frame(Type.DATA, id, bytes));
        }
        Frames.write(out, Frame.of(Type.END, id));
    }

    private Frame next() throws IOException {
        return Frames.read(near.getInputStream());
    }

    private Map<Integer, Answer> answers(int count) throws IOException {
        var answers = new HashMap<Integer, Answer>();
        var ended = 0;
        while (ended < count) {
            var frame = next();
            var answer = answers.computeIfAbsent(frame.request(), _ -> new Answer());
            switch (frame.type()) {
                case HEAD -> {
                    var head = Frames.responseHead(frame);
                    answer.status = head.status();
                    answer.headers = head.headers();
                }
                case DATA -> answer.body.write(frame.payload());
                case END -> ended++;
                case ERROR -> {
                    answer.error = Frames.errorMessage(frame);
                    ended++;
                }
                default -> throw new AssertionError(frame.type().toString());
            }
        }
        return answers;
    }

    private void accept() {
        while (!application.isClosed()) {
            try {
                var client = application.accept();
                Thread.ofVirtual().start(() -> answer(client));
            } catch (IOException _) {
                return;
            }
        }
    }

    private void answer(Socket client) {
        try (client) {
            var in = client.getInputStream();
            var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.ISO_8859_1));
            var line = reader.readLine();
            requestLines.add(line);
            var headers = new HashMap<String, String>();
            for (var header = reader.readLine(); !header.isEmpty(); header = reader.readLine()) {
                var colon = header.indexOf(':');
                headers.put(header.substring(0, colon), header.substring(colon + 1).strip());
            }
            var body = new char[Integer.parseInt(headers.getOrDefault("Content-Length", "0"))];
            for (var at = 0; at < body.length; ) {
                at += reader.read(body, at, body.length - at);
            }
            var path = line.split(" ")[1];
            var out = client.getOutputStream();
            switch (path.split("\\?")[0]) {
                case "/together" -> {
                    bothArrived.countDown();
                    if (bothArrived.await(10, TimeUnit.SECONDS)) {
                        write(out, "HTTP/1.1 200 OK\r\nContent-Length: 8\r\n\r\ntogether");
                    }
                }
                case "/echo" -> {
                    var text = headers.get("Host") + "|" + headers.get("Connection") + "|"
                            + headers.getOrDefault("Content-Length", "0") + "|" + new String(body);
                    write(out, "HTTP/1.1 200 OK\r\nContent-Length: " + text.length() + "\r\n\r\n" + text);
                }
                case "/stream" -> {
                    write(out, "HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n5\r\nfirst\r\n");
                    goOn.await();
                    write(out, "6\r\nsecond\r\n0\r\n\r\n");
                }
                case "/redirect" -> write(out, "HTTP/1.1 302 Found\r\nLocation: /elsewhere\r\nContent-Length: 0\r\n\r\n");
                case "/half" -> write(out, "HTTP/1.1 200 OK\r\nContent-Length: 100\r\n\r\nhalf");
                case "/halfchunk" -> write(out, "HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n4\r\nhalf\r\n");
                case "/silent" -> goOn.await();
                case "/large" -> {
                    write(out, "HTTP/1.0 200 OK\r\n\r\n");
                    new ByteArrayInputStream(new byte[4_000_000]).transferTo(out);
                }
                default -> {}
            }
        } catch (IOException | InterruptedException _) {
            // The test says what it expected.
        }
    }

    private static void write(OutputStream out, String text) throws IOException {
        out.write(text.getBytes(StandardCharsets.ISO_8859_1));
        out.flush();
    }
}
