package app.kotobapath.offline;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;

/** Android DNS for the static musl runtime. Authenticated CONNECT only; TLS stays end to end. */
final class CodexProxy implements AutoCloseable {
    private final ServerSocket listener;
    private final Set<Socket> sockets = ConcurrentHashMap.newKeySet();
    private final ExecutorService pool = new ThreadPoolExecutor(0, 32, 20, TimeUnit.SECONDS, new SynchronousQueue<>(), r -> {
        Thread t = new Thread(r, "kotoba-ai-proxy"); t.setDaemon(true); return t;
    });
    private final String password;
    private final byte[] expected;
    private volatile boolean closed;
    CodexProxy() throws Exception {
        byte[] random = new byte[32]; new SecureRandom().nextBytes(random);
        password = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        expected = ("Basic " + Base64.getEncoder().encodeToString(("kotoba:" + password).getBytes(StandardCharsets.US_ASCII))).getBytes(StandardCharsets.US_ASCII);
        listener = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"));
        Thread accept = new Thread(() -> {
            while (!closed) try {
                Socket socket = listener.accept(); sockets.add(socket);
                try { pool.execute(() -> handle(socket)); } catch (RejectedExecutionException e) { drop(socket); }
            } catch (IOException e) { break; }
        }, "kotoba-ai-proxy-accept"); accept.setDaemon(true); accept.start();
    }
    String url() { return "http://kotoba:" + password + "@127.0.0.1:" + listener.getLocalPort(); }
    static boolean allowedHost(String host) {
        return host.equals("auth.openai.com") || host.equals("chatgpt.com") || host.equals("api.openai.com")
            || host.equals("ab.chatgpt.com") || host.equals("cdn.openai.com");
    }
    static boolean publicAddress(InetAddress address) {
        byte[] b = address.getAddress();
        return !address.isAnyLocalAddress() && !address.isLoopbackAddress() && !address.isLinkLocalAddress()
            && !address.isSiteLocalAddress() && !address.isMulticastAddress()
            && !(b.length == 16 && (b[0] & 0xfe) == 0xfc) && !(b.length == 4 && (b[0] & 255) == 100 && (b[1] & 255) >= 64 && (b[1] & 255) <= 127);
    }
    private static String head(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(); int n, tail = 0;
        while ((n = in.read()) != -1) {
            if (out.size() >= 16384) throw new IOException(); out.write(n); tail = (tail << 8) | n;
            if (tail == 0x0d0a0d0a) return out.toString("ISO-8859-1");
        }
        throw new IOException();
    }
    private void handle(Socket client) {
        Socket upstream = null;
        try {
            client.setSoTimeout(10000); String[] lines = head(client.getInputStream()).split("\r\n");
            String[] request = lines[0].split(" ");
            if (request.length != 3 || !request[0].equals("CONNECT") || !request[2].matches("HTTP/1\\.[01]")) return;
            String auth = null; int count = 0;
            for (int i = 1; i < lines.length; i++) if (lines[i].regionMatches(true, 0, "Proxy-Authorization:", 0, 20)) {
                auth = lines[i].substring(20).trim(); count++;
            }
            if (count != 1 || !MessageDigest.isEqual(expected, (auth == null ? "" : auth).getBytes(StandardCharsets.US_ASCII))) {
                client.getOutputStream().write("HTTP/1.1 407 Proxy Authentication Required\r\nContent-Length: 0\r\n\r\n".getBytes(StandardCharsets.US_ASCII)); return;
            }
            if (!request[1].endsWith(":443")) return;
            String host = request[1].substring(0, request[1].length() - 4).toLowerCase(Locale.ROOT);
            if (!allowedHost(host)) return;
            for (InetAddress address : InetAddress.getAllByName(host)) {
                if (!publicAddress(address)) continue;
                Socket candidate = new Socket(); sockets.add(candidate);
                try { candidate.connect(new InetSocketAddress(address, 443), 15000); upstream = candidate; break; }
                catch (IOException e) { drop(candidate); }
            }
            if (upstream == null) return;
            client.getOutputStream().write("HTTP/1.1 200 Connection established\r\n\r\n".getBytes(StandardCharsets.US_ASCII)); client.getOutputStream().flush();
            client.setSoTimeout(180000); upstream.setSoTimeout(180000); Socket remote = upstream;
            pool.execute(() -> pipe(client, remote)); pipe(remote, client);
        } catch (Exception ignored) { /* Never log request headers or proxy credentials. */ }
        finally { drop(client); if (upstream != null) drop(upstream); }
    }
    private void pipe(Socket source, Socket dest) {
        try { byte[] buffer = new byte[16384]; int n; InputStream in = source.getInputStream(); OutputStream out = dest.getOutputStream();
            while ((n = in.read(buffer)) != -1) { out.write(buffer, 0, n); out.flush(); }
            dest.shutdownOutput();
        } catch (IOException ignored) { drop(source); drop(dest); }
    }
    private void drop(Socket socket) { sockets.remove(socket); try { socket.close(); } catch (IOException ignored) { } }
    @Override public void close() { closed = true; try { listener.close(); } catch (IOException ignored) { } for (Socket s : sockets) drop(s); pool.shutdownNow(); }
}
