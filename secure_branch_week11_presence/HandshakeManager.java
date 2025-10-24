import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.Socket;
import java.security.*;

public class HandshakeManager {
    private final KeyPair keyPair;

    public HandshakeManager() throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        int rsaBits = Integer.parseInt(System.getenv().getOrDefault("RSA_BITS","3072"));
        gen.initialize(rsaBits);
        keyPair = gen.generateKeyPair();
    }

    public byte[] performHandshakeWithPinning(Socket socket, boolean initiator) throws Exception {
        ObjectOutputStream out = new ObjectOutputStream(socket.getOutputStream());
        ObjectInputStream in  = new ObjectInputStream(socket.getInputStream());

        if (initiator) {
            out.writeObject(keyPair.getPublic());
            out.flush();
            PublicKey remoteKey = (PublicKey) in.readObject();
            SecurityUtils.enforcePinnedFingerprint(socket, remoteKey);
            SecretKey aesKey = generateAesKey(256);
            byte[] encryptedAes = encryptAesKey(aesKey.getEncoded(), remoteKey);
            out.writeObject(encryptedAes);
            out.flush();
            return aesKey.getEncoded();
        } else {
            PublicKey remoteKey = (PublicKey) in.readObject();
            out.writeObject(keyPair.getPublic());
            out.flush();
            SecurityUtils.enforcePinnedFingerprint(socket, remoteKey);
            byte[] enc = (byte[]) in.readObject();
            return decryptAesKey(enc, keyPair.getPrivate());
        }
    }

    private SecretKey generateAesKey(int bits) throws Exception {
        KeyGenerator kg = KeyGenerator.getInstance("AES");
        kg.init(bits, SecureRandom.getInstanceStrong());
        return kg.generateKey();
    }

    private byte[] encryptAesKey(byte[] raw, PublicKey to) throws Exception {
        Cipher c = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
        c.init(Cipher.ENCRYPT_MODE, to);
        return c.doFinal(raw);
    }

    private byte[] decryptAesKey(byte[] enc, PrivateKey priv) throws Exception {
        Cipher c = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
        c.init(Cipher.DECRYPT_MODE, priv);
        return c.doFinal(enc);
    }
}
