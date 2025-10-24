import javax.crypto.SecretKey;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.net.Socket;

public class PeerSession {
    public String id;                    // peerId (can update from temp host:port to declared ID)
    public final Socket socket;
    public final BufferedInputStream rawIn;
    public final BufferedOutputStream rawOut;
    public final SecretKey aesKey;
    public volatile long lastSeen;       // epoch millis

    public PeerSession(String id, Socket s, BufferedInputStream in, BufferedOutputStream out, SecretKey aesKey) {
        this.id = id;
        this.socket = s;
        this.rawIn = in;
        this.rawOut = out;
        this.aesKey = aesKey;
        this.lastSeen = System.currentTimeMillis();
    }

    public void touch() { this.lastSeen = System.currentTimeMillis(); }

    public String lastSeenAgo() {
        long diff = System.currentTimeMillis() - lastSeen;
        if (diff < 1000) return (diff) + "ms";
        long s = diff / 1000;
        if (s < 60) return s + "s";
        long m = s / 60; s = s % 60;
        if (m < 60) return m + "m " + s + "s";
        long h = m / 60; m = m % 60;
        return h + "h " + m + "m";
    }
}
