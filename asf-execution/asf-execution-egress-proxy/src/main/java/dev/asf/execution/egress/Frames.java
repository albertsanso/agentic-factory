package dev.asf.execution.egress;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * What the execution service and the {@link Door} say to each other over one stream in each direction. A frame is its
 * length (four bytes, of what follows), a type, the number of the request and a payload. A frame is never larger than
 * {@link #MAX_FRAME_BYTES}, so a body goes in parts.
 *
 * <p>To the door: {@code REQUEST}, then the parts of the body as {@code DATA} and one {@code END}; {@code CREDIT} for
 * the bytes of an answer that were taken; {@code CANCEL}. From the door: {@code HEAD}, {@code DATA}, {@code END}, or
 * {@code ERROR} at any point.
 */
public final class Frames {

    public enum Type {
        REQUEST,
        DATA,
        END,
        CANCEL,
        CREDIT,
        HEAD,
        ERROR
    }

    public record Frame(Type type, int request, byte[] payload) {

        public static Frame of(Type type, int request) {
            return new Frame(type, request, new byte[0]);
        }
    }

    public record Header(String name, String value) {}

    /** {@code bodyLength} bytes of body follow in {@code DATA} frames. */
    public record RequestHead(String method, String path, List<Header> headers, int bodyLength) {}

    public record ResponseHead(int status, List<Header> headers) {}

    public static final int PART_BYTES = 64 * 1024;
    public static final int MAX_FRAME_BYTES = 2 * PART_BYTES;
    /** The bytes of one answer that the door sends before it needs a {@code CREDIT}. */
    public static final int WINDOW_BYTES = 16 * PART_BYTES;

    private static final int PREFIX = 5;

    private Frames() {}

    public static void write(OutputStream out, Frame frame) throws IOException {
        if (frame.payload().length > MAX_FRAME_BYTES - PREFIX) {
            throw new IOException("A frame is too large to send");
        }
        var data = ByteBuffer.allocate(4 + PREFIX + frame.payload().length);
        data.putInt(PREFIX + frame.payload().length);
        data.put((byte) frame.type().ordinal());
        data.putInt(frame.request());
        data.put(frame.payload());
        out.write(data.array());
        out.flush();
    }

    /** The next frame, or null at the end of the stream. A broken or oversized one is an {@link IOException}. */
    public static Frame read(InputStream in) throws IOException {
        var first = in.read();
        if (first < 0) {
            return null;
        }
        var data = new DataInputStream(in);
        var rest = data.readNBytes(3);
        if (rest.length < 3) {
            throw new EOFException("The stream ended within a frame");
        }
        var length = first << 24 | (rest[0] & 0xff) << 16 | (rest[1] & 0xff) << 8 | (rest[2] & 0xff);
        if (length < PREFIX || length > MAX_FRAME_BYTES) {
            throw new IOException("Not a frame: a length of " + length);
        }
        var type = data.readUnsignedByte();
        if (type >= Type.values().length) {
            throw new IOException("Not a frame: a type of " + type);
        }
        var request = data.readInt();
        var payload = data.readNBytes(length - PREFIX);
        if (payload.length < length - PREFIX) {
            throw new EOFException("The stream ended within a frame");
        }
        return new Frame(Type.values()[type], request, payload);
    }

    public static Frame request(int id, RequestHead head) {
        return new Frame(Type.REQUEST, id, encode(out -> {
            text(out, head.method());
            text(out, head.path());
            headers(out, head.headers());
            out.writeInt(head.bodyLength());
        }));
    }

    public static RequestHead requestHead(Frame frame) throws IOException {
        var in = decode(frame);
        return new RequestHead(text(in), text(in), headers(in), in.readInt());
    }

    public static Frame head(int id, ResponseHead head) {
        return new Frame(Type.HEAD, id, encode(out -> {
            out.writeInt(head.status());
            headers(out, head.headers());
        }));
    }

    public static ResponseHead responseHead(Frame frame) throws IOException {
        var in = decode(frame);
        return new ResponseHead(in.readInt(), headers(in));
    }

    public static Frame credit(int id, int bytes) {
        return new Frame(Type.CREDIT, id, ByteBuffer.allocate(4).putInt(bytes).array());
    }

    public static int credit(Frame frame) throws IOException {
        return decode(frame).readInt();
    }

    public static Frame error(int id, String message) {
        var text = message.length() > 1000 ? message.substring(0, 1000) : message;
        return new Frame(Type.ERROR, id, text.getBytes(StandardCharsets.UTF_8));
    }

    public static String errorMessage(Frame frame) {
        return new String(frame.payload(), StandardCharsets.UTF_8);
    }

    private interface Encoder {
        void encode(DataOutputStream out) throws IOException;
    }

    private static byte[] encode(Encoder encoder) {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            encoder.encode(out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    private static DataInputStream decode(Frame frame) {
        return new DataInputStream(new ByteArrayInputStream(frame.payload()));
    }

    private static void text(DataOutputStream out, String text) throws IOException {
        var bytes = text.getBytes(StandardCharsets.UTF_8);
        out.writeInt(bytes.length);
        out.write(bytes);
    }

    private static String text(DataInputStream in) throws IOException {
        var length = in.readInt();
        if (length < 0 || length > MAX_FRAME_BYTES) {
            throw new IOException("Not a frame: a text of " + length + " bytes");
        }
        var bytes = in.readNBytes(length);
        if (bytes.length < length) {
            throw new EOFException("Not a frame: a text ends early");
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static void headers(DataOutputStream out, List<Header> headers) throws IOException {
        out.writeInt(headers.size());
        for (var header : headers) {
            text(out, header.name());
            text(out, header.value());
        }
    }

    private static List<Header> headers(DataInputStream in) throws IOException {
        var count = in.readInt();
        if (count < 0 || count > 1000) {
            throw new IOException("Not a frame: " + count + " headers");
        }
        var headers = new ArrayList<Header>(count);
        for (var i = 0; i < count; i++) {
            headers.add(new Header(text(in), text(in)));
        }
        return headers;
    }
}
