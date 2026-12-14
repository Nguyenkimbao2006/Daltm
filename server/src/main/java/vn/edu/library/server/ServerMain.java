package vn.edu.library.server;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import vn.edu.library.common.config.AppConfig;
import vn.edu.library.server.net.LibraryServer;

import java.util.concurrent.CountDownLatch;

/**
 * Entry point for the Library TCP Server.
 */
public class ServerMain {
    private static final Logger log = LoggerFactory.getLogger(ServerMain.class);

    public static void main(String[] args) throws Exception {
        AppConfig config = AppConfig.load();
        LibraryServer server = new LibraryServer(config);
        CountDownLatch shutdownLatch = new CountDownLatch(1);

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            log.info("Shutdown signal received, stopping LibraryServer...");
            server.close();
            shutdownLatch.countDown();
        }, "shutdown-hook"));

        server.start();
        shutdownLatch.await();
    }
}
