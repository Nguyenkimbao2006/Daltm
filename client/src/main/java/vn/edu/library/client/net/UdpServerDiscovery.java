package vn.edu.library.client.net;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;

/**
 * Discovers Library TCP Server on the local LAN using UDP broadcast.
 */
public final class UdpServerDiscovery {
    public record DiscoveredServer(String host, int tcpPort, boolean tlsEnabled) {}

    private UdpServerDiscovery() {
    }

    public static DiscoveredServer discover(int udpPort, int timeoutMs) throws IOException {
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setBroadcast(true);
            socket.setSoTimeout(timeoutMs);

            byte[] reqBytes = "DISCOVER_LIBRARY_SERVER".getBytes(StandardCharsets.UTF_8);
            DatagramPacket packet = new DatagramPacket(
                    reqBytes, reqBytes.length, InetAddress.getByName("255.255.255.255"), udpPort);
            socket.send(packet);

            // Also probe localhost directly in case broadcast is blocked on loopback-only machine
            DatagramPacket localPacket = new DatagramPacket(
                    reqBytes, reqBytes.length, InetAddress.getByName("127.0.0.1"), udpPort);
            socket.send(localPacket);

            byte[] buf = new byte[512];
            DatagramPacket resp = new DatagramPacket(buf, buf.length);
            socket.receive(resp);
            String body = new String(resp.getData(), 0, resp.getLength(), StandardCharsets.UTF_8).trim();
            if (body.startsWith("LIBRARY_SERVER_HERE:")) {
                String[] parts = body.substring("LIBRARY_SERVER_HERE:".length()).split(":");
                int tcpPort = Integer.parseInt(parts[0]);
                boolean tls = parts.length > 1 && Boolean.parseBoolean(parts[1]);
                return new DiscoveredServer(resp.getAddress().getHostAddress(), tcpPort, tls);
            }
            throw new IOException("Phản hồi UDP không hợp lệ: " + body);
        }
    }
}
