import java.util.Base64;

public class Message {
    public enum MessageType { HELLO, CHAT, FILE }

    public final String senderId;
    public final String receiverId;
    public final MessageType type;
    public final long timestamp;
    public final long lamport;
    public int ttl;
    public final byte[] ciphertext;

    public Message(String senderId, String receiverId, MessageType type,
                   long timestamp, long lamport, int ttl, byte[] ciphertext) {
        this.senderId = senderId;
        this.receiverId = receiverId;
        this.type = type;
        this.timestamp = timestamp;
        this.lamport = lamport;
        this.ttl = ttl;
        this.ciphertext = ciphertext;
    }

    public static Message basic(String sender, String recv, MessageType t, byte[] ct) {
        long now = System.currentTimeMillis();
        return new Message(sender, recv, t, now, now, 16, ct);
    }

    public String id() {
        return senderId + "|" + receiverId + "|" + timestamp + "|" + lamport;
    }

    // Minimal JSON (no external libs)
    public String toJson() {
        StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"senderId\":\"").append(escape(senderId)).append("\",");
        sb.append("\"receiverId\":\"").append(escape(receiverId)).append("\",");
        sb.append("\"type\":\"").append(type.name()).append("\",");
        sb.append("\"timestamp\":").append(timestamp).append(",");
        sb.append("\"lamport\":").append(lamport).append(",");
        sb.append("\"ttl\":").append(ttl).append(",");
        sb.append("\"ciphertext\":\"").append(Base64.getEncoder().encodeToString(ciphertext)).append("\"");
        sb.append("}");
        return sb.toString();
    }

    public static Message fromJson(String json) {
        TinyJson tj = TinyJson.parse(json);
        String sender = tj.getString("senderId");
        String recv = tj.getString("receiverId");
        MessageType tp = MessageType.valueOf(tj.getString("type"));
        long ts = tj.getLong("timestamp");
        long lm = tj.getLong("lamport");
        int ttl = (int) tj.getLong("ttl");
        byte[] ct = Base64.getDecoder().decode(tj.getString("ciphertext"));
        return new Message(sender, recv, tp, ts, lm, ttl, ct);
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
