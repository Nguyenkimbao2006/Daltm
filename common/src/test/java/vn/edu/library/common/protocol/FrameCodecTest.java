package vn.edu.library.common.protocol;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class FrameCodecTest {

    @Test
    void roundTripUtf8Vietnamese() throws IOException {
        FrameCodec codec = new FrameCodec();
        JsonObject payload = new JsonObject();
        payload.addProperty("title", "Lập trình Mạng với Java TCP/IP — Thư viện");
        Message req = Message.request(MessageType.BOOK_SEARCH, "tok-123", payload);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        codec.writeMessage(out, req);

        Message decoded = codec.readMessage(new ByteArrayInputStream(out.toByteArray()));
        assertNotNull(decoded);
        assertEquals(req.getRequestId(), decoded.getRequestId());
        assertEquals(MessageType.BOOK_SEARCH, decoded.getType());
        assertEquals("tok-123", decoded.getToken());
        assertEquals("Lập trình Mạng với Java TCP/IP — Thư viện", decoded.getString("title"));
    }

    @Test
    void handlesPacketStickingAndPacketSplitting() throws IOException {
        FrameCodec codec = new FrameCodec();
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        for (int i = 0; i < 5; i++) {
            JsonObject p = new JsonObject();
            p.addProperty("seq", i);
            codec.writeMessage(out, Message.request(MessageType.PING, null, p));
        }

        // Simulate extreme TCP packet splitting: read() only returns 2 bytes per call
        InputStream fragmentedStream = new FilterInputStream(new ByteArrayInputStream(out.toByteArray())) {
            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                return super.read(b, off, Math.min(len, 2));
            }
        };

        for (int i = 0; i < 5; i++) {
            Message m = codec.readMessage(fragmentedStream);
            assertNotNull(m);
            assertEquals(MessageType.PING, m.getType());
            assertEquals(i, m.getInt("seq", -1));
        }
        assertNull(codec.readMessage(fragmentedStream));
    }

    @Test
    void rejectsOversizedFrame() throws IOException {
        FrameCodec codec = new FrameCodec(1024);
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(raw);
        dos.writeInt(500_000); // > 1024 max
        dos.write("{}".getBytes(StandardCharsets.UTF_8));
        dos.flush();

        assertThrows(FrameCodec.FrameException.class,
                () -> codec.readMessage(new ByteArrayInputStream(raw.toByteArray())));
    }

    @Test
    void throwsEofWhenTruncatedMidFrame() throws IOException {
        FrameCodec codec = new FrameCodec();
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(raw);
        dos.writeInt(100);
        dos.write("partial".getBytes(StandardCharsets.UTF_8));
        dos.flush();

        assertThrows(EOFException.class,
                () -> codec.readMessage(new ByteArrayInputStream(raw.toByteArray())));
    }
}
