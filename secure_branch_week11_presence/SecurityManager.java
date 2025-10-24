import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

public class SecurityManager {
    private SecretKey aesKey;

    public void setSharedKey(byte[] raw) {
        if (raw == null || !(raw.length==16 || raw.length==24 || raw.length==32))
            throw new IllegalArgumentException("Invalid AES key length");
        this.aesKey = new SecretKeySpec(raw, "AES");
    }

    public SecretKey getAesKey() {
        return aesKey;
    }
}
