package vn.edu.library.server;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import vn.edu.library.common.config.AppConfig;
import vn.edu.library.common.protocol.FrameCodec;
import vn.edu.library.common.protocol.Message;
import vn.edu.library.common.protocol.MessageType;
import vn.edu.library.common.protocol.StatusCode;
import vn.edu.library.server.net.LibraryServer;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Load benchmark simulating 60 concurrent TCP clients performing authenticated searches & pings.
 */
class LoadBenchmarkTest {

    @TempDir
    Path tempDir;

    @Test
    void loadBenchmark60ConcurrentClients() throws Exception {
        AppConfig config = AppConfig.load(null);
        config.setOverride("server.port", "0");
        config.setOverride("server.udp.discovery.enabled", "false");
        config.setOverride("tls.enabled", "false");
        config.setOverride("db.type", "h2");
        String dbFile = tempDir.resolve("bench_db").toAbsolutePath().toString().replace("\\", "/");
        config.setOverride("db.url", "jdbc:h2:file:" + dbFile + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;AUTO_SERVER=FALSE");
        config.setOverride("db.username", "sa");
        config.setOverride("db.password", "");
        config.setOverride("library.reminder.interval.seconds", "300");

        try (LibraryServer server = new LibraryServer(config)) {
            server.start();
            int port = server.getActualPort();
            int clientCount = 60;
            int requestsPerClient = 15; // 900 total requests

            FrameCodec codec = new FrameCodec();
            try (Socket regSock = new Socket("127.0.0.1", port)) {
                JsonObject reg = new JsonObject();
                reg.addProperty("username", "docgia1");
                reg.addProperty("password", "DocGia@123");
                reg.addProperty("fullName", "Benchmark Reader");
                reg.addProperty("role", "READER");
                codec.writeMessage(regSock.getOutputStream(), Message.request(MessageType.REGISTER, null, reg));
                assertEquals(StatusCode.OK, codec.readMessage(regSock.getInputStream()).getStatus());
            }
            ExecutorService pool = Executors.newFixedThreadPool(clientCount);
            CountDownLatch ready = new CountDownLatch(clientCount);
            CountDownLatch go = new CountDownLatch(1);
            AtomicInteger successCount = new AtomicInteger();
            List<Long> latenciesMs = Collections.synchronizedList(new ArrayList<>(clientCount * requestsPerClient));

            List<Future<Void>> futures = new ArrayList<>();
            for (int c = 0; c < clientCount; c++) {
                futures.add(pool.submit(() -> {
                    try (Socket s = new Socket("127.0.0.1", port)) {
                        OutputStream out = new BufferedOutputStream(s.getOutputStream());
                        InputStream in = new BufferedInputStream(s.getInputStream());

                        JsonObject lp = new JsonObject();
                        lp.addProperty("username", "docgia1");
                        lp.addProperty("password", "DocGia@123");
                        codec.writeMessage(out, Message.request(MessageType.LOGIN, null, lp));
                        Message lResp = codec.readMessage(in);
                        String token = lResp.getString("token");

                        ready.countDown();
                        go.await();

                        for (int r = 0; r < requestsPerClient; r++) {
                            JsonObject sp = new JsonObject();
                            sp.addProperty("keyword", (r % 2 == 0) ? "Java" : "Mạng");
                            sp.addProperty("page", 1);
                            sp.addProperty("size", 20);

                            long t0 = System.nanoTime();
                            codec.writeMessage(out, Message.request(MessageType.BOOK_SEARCH, token, sp));
                            Message resp = codec.readMessage(in);
                            long dt = (System.nanoTime() - t0) / 1_000_000;
                            latenciesMs.add(dt);
                            if (resp != null && resp.getStatus() == StatusCode.OK) {
                                successCount.incrementAndGet();
                            }
                        }
                    }
                    return null;
                }));
            }

            ready.await();
            long wallStart = System.nanoTime();
            go.countDown();
            for (Future<Void> f : futures) f.get();
            long wallMs = Math.max(1, (System.nanoTime() - wallStart) / 1_000_000);
            pool.shutdownNow();

            int totalExpected = clientCount * requestsPerClient;
            assertEquals(totalExpected, successCount.get());

            List<Long> sorted = new ArrayList<>(latenciesMs);
            Collections.sort(sorted);
            double avg = sorted.stream().mapToLong(Long::longValue).average().orElse(0);
            long p50 = sorted.get(sorted.size() / 2);
            long p95 = sorted.get((int) (sorted.size() * 0.95));
            double rps = (totalExpected * 1000.0) / wallMs;

            System.out.printf("LOAD_BENCHMARK_RESULT: clients=%d, requests=%d, wallMs=%d, rps=%.1f, avgMs=%.2f, p50Ms=%d, p95Ms=%d%n",
                    clientCount, totalExpected, wallMs, rps, avg, p50, p95);
            assertTrue(p95 < 2000, "p95 latency too high: " + p95 + " ms");
        }
    }
}
