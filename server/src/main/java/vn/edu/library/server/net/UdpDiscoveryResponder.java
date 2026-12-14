package vn.edu.library.server.net;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;

/**
 * Bonus feature: UDP broadcast responder so LAN clients can automatically discover
 * the Library TCP Server without hardcoding IP addresses.
 */
public class UdpDiscoveryResponder implements Runnable, AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(UdpDiscoveryResponder.class);
    public static final String DISCOVERY_QUERY = "DISCOVER_LIBRARY_SERVER";
    public static final String DISCOVERY_RESPONSE_PREFIX = "LIBRARY_SERVER_HERE:";

    private final int udpPort;
    private final int tcpPort;
    private final boolean tlsEnabled;
    private volatile boolean running = true;
    private DatagramSocket socket;

    public UdpDiscoveryResponder(int udpPort, int tcpPort, boolean tlsEnabled) {
        this.udpPort = udpPort;
        this.tcpPort = tcpPort;
        this.tlsEnabled = tlsEnabled;
    }

    @Override
    public void run() {
        try (DatagramSocket ds = new DatagramSocket(udpPort)) {
            this.socket = ds;
            ds.setBroadcast(true);
            log.info("UDP Discovery Responder listening on port {} (advertising TCP port {}, tls={})",
                    udpPort, tcpPort, tlsEnabled);
            byte[] buf = new byte[512];
            while (running && !ds.isClosed()) {
                DatagramPacket packet = new DatagramPacket(buf, buf.length);
                ds.receive(packet);
                String msg = new String(packet.getData(), 0, packet.getLength(), StandardCharsets.UTF_8).trim();
                if (DISCOVERY_QUERY.equals(msg)) {
                    String reply = DISCOVERY_RESPONSE_PREFIX + tcpPort + ":" + tlsEnabled;
                    byte[] respBytes = reply.getBytes(StandardCharsets.UTF_8);
                    DatagramPacket resp = new DatagramPacket(
                            respBytes, respBytes.length, packet.getAddress(), packet.getPort());
                    ds.send(resp);
                    log.debug("Responded to UDP discovery from {}:{}", packet.getAddress().getHostAddress(), packet.getPort());
                }
            }
        } catch (SocketException se) {
            if (running) {
                log.warn("UDP Discovery socket stopped: {}", se.getMessage());
            }
        } catch (IOException e) {
            if (running) {
                log.warn("UDP Discovery error: {}", e.getMessage());
            }
        }
    }

    @Override
    public void close() {
        running = false;
        if (socket != null && !socket.isClosed()) {
            socket.close();
        }
    }
}
