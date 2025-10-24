import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.io.*;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.*;

public class PeerNode {
    public final String peerId;
    private final int listenPort;
    private final ServerSocket server;
    private final ExecutorService pool = Executors.newCachedThreadPool();
    private final ScheduledExecutorService cleaner = Executors.newSingleThreadScheduledExecutor();

    final Map<String, PeerSession> sessions = new ConcurrentHashMap<>();
    private final OverlayRoutingManager routing = new OverlayRoutingManager();
    private final HandshakeManager handshake = new HandshakeManager();

    public PeerNode(String id, int port) throws Exception {
        this.peerId = id;
        this.listenPort = port;
        this.server = new ServerSocket();
        String bindAddr = System.getenv().getOrDefault("BIND_ADDR", "127.0.0.1");
        this.server.bind(new InetSocketAddress(bindAddr, port));
    }

    public void start() {
        // accept loop
        pool.submit(() -> {
            while (!server.isClosed()) {
                try {
                    Socket s = server.accept();
                    pool.submit(() -> handleIncoming(s));
                } catch (IOException e) {
                    break;
                }
            }
        });

        // periodic offline cleanup
        cleaner.scheduleAtFixedRate(() -> {
            long now = System.currentTimeMillis();
            long offlineMs = Long.parseLong(System.getenv().getOrDefault("PEER_OFFLINE_MS", "90000")); // 90s
            List<String> toRemove = new ArrayList<>();
            for (Map.Entry<String,PeerSession> e : sessions.entrySet()) {
                if (now - e.getValue().lastSeen > offlineMs) {
                    toRemove.add(e.getKey());
                }
            }
            for (String k : toRemove) {
                PeerSession ps = sessions.remove(k);
                if (ps != null) {
                    try { ps.socket.close(); } catch (Exception ignore) {}
                    System.out.println("[info] peer " + k + " expired (offline)");
                }
            }
        }, 30, 30, TimeUnit.SECONDS);
    }

    private void handleIncoming(Socket s) {
        try {
            byte[] keyBytes = handshake.performHandshakeWithPinning(s, false);
            SecretKey aesKey = new SecretKeySpec(keyBytes, "AES");
            BufferedOutputStream rawOut = new BufferedOutputStream(s.getOutputStream());
            BufferedInputStream  rawIn  = new BufferedInputStream(s.getInputStream());

            String tempId = ((InetSocketAddress)s.getRemoteSocketAddress()).getHostString() + ":" +
                    ((InetSocketAddress)s.getRemoteSocketAddress()).getPort();
            PeerSession session = new PeerSession(tempId, s, rawIn, rawOut, aesKey);
            sessions.put(tempId, session);
            sendHello(session);

            while (true) {
                Message msg = MessageJson.readFramed(rawIn);
                boolean ok = (msg.type == Message.MessageType.HELLO)
                        ? SecurityUtils.verifyHello(aesKey, msg)
                        : SecurityUtils.verifyEnvelope(aesKey, msg);
                if (!ok) {
                    System.out.println("[warn] dropped unauthenticated message");
                    continue;
                }
                session.touch();
                processMessage(msg, session);

            }
        } catch (Exception e) {
            // connection closed or handshake failed
        }
    }

    public void connect(String targetId, String host, int port) throws Exception {
        Socket s = new Socket(host, port);
        byte[] keyBytes = handshake.performHandshakeWithPinning(s, true);
        SecretKey aesKey = new SecretKeySpec(keyBytes, "AES");
        BufferedOutputStream rawOut = new BufferedOutputStream(s.getOutputStream());
        BufferedInputStream rawIn = new BufferedInputStream(s.getInputStream());
        PeerSession ps = new PeerSession(targetId, s, rawIn, rawOut, aesKey);
        sessions.put(targetId, ps);
        sendHello(ps);

        pool.submit(() -> {
            try {
                while (true) {
                    Message m = MessageJson.readFramed(rawIn);
                    if (!SecurityUtils.verifyEnvelope(aesKey, m)) continue;
                    ps.touch();
                    processMessage(m, ps);
                }
            } catch (Exception ex) {
                // peer closed
            }
        });
    }

    private void sendHello(PeerSession ps) throws Exception {
        byte[] ct = SecurityUtils.encryptHello(ps.aesKey,
                ("hello-from:" + peerId).getBytes("UTF-8"));
        // Use neutral IDs so both sides accept the frame before learning real IDs
        Message m = Message.basic("HELLO", "HELLO", Message.MessageType.HELLO, ct);
        MessageJson.writeFramed(ps.rawOut, m);
    }

    private void rekeySessionId(PeerSession ps, String declaredId) {
        synchronized (sessions) {
            if (!declaredId.equals(ps.id)) {
                PeerSession existing = sessions.get(declaredId);
                if (existing == null) {
                    sessions.remove(ps.id);
                    ps.id = declaredId;
                    sessions.put(declaredId, ps);
                } else {
                    try { ps.socket.close(); } catch (Exception ignore) {}
                }
            }
        }
    }

    public void sendChat(String recv, String text) throws Exception {
        PeerSession ps = sessions.get(recv);
        if (ps == null) {
            System.out.println("[Error] " + recv + " is not online.");
            return;
        }
        byte[] ct = SecurityUtils.encryptEnvelope(ps.aesKey, recv, peerId, Message.MessageType.CHAT,
                text.getBytes("UTF-8"));
        Message m = Message.basic(peerId, recv, Message.MessageType.CHAT, ct);
        MessageJson.writeFramed(ps.rawOut, m);
    }

    public void broadcastChat(String text) {
        for (PeerSession ps : sessions.values()) {
            try {
                sendChat(ps.id, text);
            } catch (Exception ignored) {}
        }
    }

    public void sendFile(String recv, String path) throws Exception {
        PeerSession ps = sessions.get(recv);
        if (ps == null) {
            System.out.println("[Error] " + recv + " is not online.");
            return;
        }
        Path p = Paths.get(path);
        long max = Long.parseLong(System.getenv().getOrDefault("MAX_FILE_BYTES","26214400")); // 25MB
        long size = Files.size(p);
        if (size > max) {
            System.out.println("[Error] File exceeds max size (" + max + " bytes).");
            return;
        }
        String name = p.getFileName().toString().toLowerCase();
        String[] allowed = {"txt","pdf","png","jpg","jpeg","gif"};
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.')+1) : "";
        if (java.util.Arrays.stream(allowed).noneMatch(ext::equals)) {
            System.out.println("[Error] File type not allowed.");
            return;
        }
        byte[] file = Files.readAllBytes(p);
        byte[] enc = SecurityUtils.encryptEnvelope(ps.aesKey, recv, peerId, Message.MessageType.FILE, file);
        Message m = Message.basic(peerId, recv, Message.MessageType.FILE, enc);
        MessageJson.writeFramed(ps.rawOut, m);
    }

    private void processMessage(Message m, PeerSession ps) throws Exception {
        if (!routing.shouldForward(m)) return;
        switch (m.type) {
            case HELLO: {
                byte[] pt = SecurityUtils.decryptHello(ps.aesKey, m);
                String body = new String(pt, "UTF-8");
                if (body.startsWith("hello-from:")) {
                    String declaredId = body.substring("hello-from:".length()).trim();
                    rekeySessionId(ps, declaredId);
                    ps.touch();
                    System.out.println("Registered peer id: " + ps.id + " from " +
                            ((InetSocketAddress)ps.socket.getRemoteSocketAddress()).toString());
                }
                break;
            }
            case CHAT: {
                byte[] pt = SecurityUtils.decryptEnvelope(ps.aesKey, m, peerId, ps.id, Message.MessageType.CHAT);
                ps.touch();
                System.out.println(ps.id + ": " + new String(pt, "UTF-8"));
                break;
            }
            case FILE: {
                byte[] pt = SecurityUtils.decryptEnvelope(ps.aesKey, m, peerId, ps.id, Message.MessageType.FILE);
                ps.touch();
                Path outDir = Paths.get("recv");
                Files.createDirectories(outDir);
                String fname = "recv_" + ps.id + "_" + System.currentTimeMillis();
                Files.write(outDir.resolve(fname), pt);
                System.out.println("Saved file from " + ps.id + " -> recv/" + fname);
                break;
            }
            default:
                // ignore
        }
    }

    public void printPeers() {
        if (sessions.isEmpty()) {
            System.out.println("(no peers)");
            return;
        }
        System.out.println("Known peers:");
        for (PeerSession s : sessions.values()) {
            String addr = s.socket != null && s.socket.getRemoteSocketAddress() != null
                    ? s.socket.getRemoteSocketAddress().toString().replace("/", "") : "unknown";
            System.out.printf(" - %-8s %20s  lastSeen: %8s%n", s.id, addr, s.lastSeenAgo());
        }
    }

    public void shutdown() throws Exception {
        for (PeerSession ps : sessions.values()) {
            try { ps.socket.close(); } catch (IOException ignored) {}
        }
        server.close();
        pool.shutdownNow();
        cleaner.shutdownNow();
    }
}
