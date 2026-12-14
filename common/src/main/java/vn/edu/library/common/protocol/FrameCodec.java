package vn.edu.library.common.protocol;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Length-prefixed TCP Frame Codec.
 *
 * Wire format:
 *   [4-byte big-endian int: payload length N][N bytes UTF-8 JSON payload]
 *
 * Solves TCP byte-stream sticking (dính gói) and splitting (tách gói) via exact
 * framing and {@link DataInputStream#readFully(byte[])}, while rejecting oversized frames.
 */
public final class FrameCodec {
    public static final int DEFAULT_MAX_FRAME_BYTES = 2 * 1024 * 1024; // 2 MB

    private final int maxFrameBytes;

    public FrameCodec() {
        this(DEFAULT_MAX_FRAME_BYTES);
    }

    public FrameCodec(int maxFrameBytes) {
        if (maxFrameBytes <= 0) {
            throw new IllegalArgumentException("maxFrameBytes must be > 0");
        }
        this.maxFrameBytes = maxFrameBytes;
    }

    public int getMaxFrameBytes() {
        return maxFrameBytes;
    }

    /**
     * Writes one complete frame to the output stream and flushes.
     */
    public void writeMessage(OutputStream out, Message message) throws IOException {
        if (message == null) {
            throw new IllegalArgumentException("message must not be null");
        }
        String json = JsonUtil.toJson(message);
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        if (bytes.length == 0 || bytes.length > maxFrameBytes) {
            throw new FrameException("Outgoing frame size out of bounds: " + bytes.length + " bytes (max " + maxFrameBytes + ")");
        }
        DataOutputStream dos = (out instanceof DataOutputStream d) ? d : new DataOutputStream(out);
        dos.writeInt(bytes.length);
        dos.write(bytes);
        dos.flush();
    }

    /**
     * Reads one complete frame from the input stream.
     *
     * @return decoded Message, or null on clean EOF before the 4-byte header
     * @throws EOFException if EOF occurs mid-frame
     * @throws FrameException if frame length is invalid or JSON is malformed
     */
    public Message readMessage(InputStream in) throws IOException {
        DataInputStream dis = (in instanceof DataInputStream d) ? d : new DataInputStream(in);
        int b1 = dis.read();
        if (b1 < 0) {
            return null; // Clean end-of-stream between frames
        }
        int b2 = dis.read();
        int b3 = dis.read();
        int b4 = dis.read();
        if ((b2 | b3 | b4) < 0) {
            throw new EOFException("Unexpected EOF while reading 4-byte frame length header");
        }
        int length = (b1 << 24) | (b2 << 16) | (b3 << 8) | b4;

        if (length <= 0 || length > maxFrameBytes) {
            throw new FrameException("Invalid frame length: " + length + " (max " + maxFrameBytes + ")");
        }

        byte[] buffer = new byte[length];
        dis.readFully(buffer);

        String json = new String(buffer, StandardCharsets.UTF_8);
        try {
            Message msg = JsonUtil.fromJson(json, Message.class);
            if (msg == null || msg.getType() == null) {
                throw new FrameException("Malformed protocol message: missing type");
            }
            return msg;
        } catch (RuntimeException ex) {
            throw new FrameException("Invalid JSON payload in frame: " + ex.getMessage(), ex);
        }
    }

    public static class FrameException extends IOException {
        public FrameException(String message) {
            super(message);
        }

        public FrameException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
