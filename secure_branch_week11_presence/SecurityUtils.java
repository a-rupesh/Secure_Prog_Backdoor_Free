import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.PublicKey;
import java.util.Base64;

public final class SecurityUtils {
    private static final SecureRandom RNG;
    static {
        SecureRandom r;
        try { r = SecureRandom.getInstanceStrong(); }
        catch (Exception e) { r = new SecureRandom(); }
        RNG = r;
    }

    public static byte[] encryptEnvelope(SecretKey key, String dst, String src, Message.MessageType type, byte[] plaintext) throws Exception {
        byte[] aad = buildAAD(dst, src, type);
        return encryptWithAad(key, plaintext, aad);
    }

    public static byte[] decryptEnvelope(SecretKey key, Message m, String expectedDst, String expectedSrc, Message.MessageType expectedType) throws Exception {
        if (!m.receiverId.equals(expectedDst) || !m.senderId.equals(expectedSrc) || m.type != expectedType) {
            throw new SecurityException("Envelope metadata mismatch");
        }
        byte[] aad = buildAAD(m.receiverId, m.senderId, m.type);
        return decryptWithAad(key, m.ciphertext, aad);
    }

    public static boolean verifyEnvelope(SecretKey key, Message m) {
        try {
            byte[] aad = buildAAD(m.receiverId, m.senderId, m.type);
            decryptWithAad(key, m.ciphertext, aad);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static byte[] buildAAD(String dst, String src, Message.MessageType type) {
        byte[] sd = src.getBytes(StandardCharsets.UTF_8);
        byte[] rd = dst.getBytes(StandardCharsets.UTF_8);
        ByteBuffer bb = ByteBuffer.allocate(4 + sd.length + 4 + rd.length + 4);
        bb.putInt(type.ordinal());
        bb.put(sd);
        bb.putInt(0);
        bb.put(rd);
        bb.putInt(0);
        return bb.array();
    }

    private static byte[] encryptWithAad(SecretKey key, byte[] pt, byte[] aad) throws Exception {
        byte[] iv = new byte[12];
        RNG.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
        c.updateAAD(aad);
        byte[] ct = c.doFinal(pt);
        ByteBuffer bb = ByteBuffer.allocate(4 + iv.length + ct.length);
        bb.putInt(iv.length).put(iv).put(ct);
        return bb.array();
    }

    private static byte[] decryptWithAad(SecretKey key, byte[] enc, byte[] aad) throws Exception {
        ByteBuffer bb = ByteBuffer.wrap(enc);
        int ivLen = bb.getInt();
        if (ivLen <= 0 || ivLen > 32) throw new IOException("Bad IV");
        byte[] iv = new byte[ivLen];
        bb.get(iv);
        byte[] ct = new byte[bb.remaining()];
        bb.get(ct);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
        c.updateAAD(aad);
        return c.doFinal(ct);
    }

    public static void enforcePinnedFingerprint(Socket s, PublicKey remote) throws Exception {
        InetSocketAddress addr = (InetSocketAddress) s.getRemoteSocketAddress();
        String peer = addr.getHostString() + "-" + addr.getPort();
        String dir = System.getenv().getOrDefault("TRUST_DIR", "trust");
        Files.createDirectories(Paths.get(dir));
        Path f = Paths.get(dir, peer + ".fp");
        String fp = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(remote.getEncoded()));
        if (Files.exists(f)) {
            String pinned = Files.readString(f).trim();
            if (!constantTimeEquals(pinned.getBytes(StandardCharsets.UTF_8), fp.getBytes(StandardCharsets.UTF_8))) {
                throw new SecurityException("Pinned fingerprint mismatch for " + peer);
            }
        } else {
            Files.writeString(f, fp, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
        }
    }

    public static boolean constantTimeEquals(byte[] a, byte[] b) {
        if (a == null || b == null || a.length != b.length) return false;
        int r = 0;
        for (int i = 0; i < a.length; i++) r |= (a[i] ^ b[i]);
        return r == 0;
    }

    // --- HELLO: fixed AAD (no src/dst binding) ---
    private static final byte[] HELLO_AAD = "HELLOv1".getBytes(StandardCharsets.UTF_8);

    public static byte[] encryptHello(javax.crypto.SecretKey key, byte[] plaintext) throws Exception {
        return encryptWithAad(key, plaintext, HELLO_AAD);
    }

    public static boolean verifyHello(javax.crypto.SecretKey key, Message m) {
        try {
            decryptWithAad(key, m.ciphertext, HELLO_AAD);
            return true;
        } catch (Exception e) { return false; }
    }

    public static byte[] decryptHello(javax.crypto.SecretKey key, Message m) throws Exception {
        return decryptWithAad(key, m.ciphertext, HELLO_AAD);
    }

}
