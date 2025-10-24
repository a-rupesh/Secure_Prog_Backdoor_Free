import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public class OverlayRoutingManager {
    private final Map<String,Long> seenMessages = Collections.synchronizedMap(
            new LinkedHashMap<>(4096, 0.75f, true) {
                protected boolean removeEldestEntry(Map.Entry<String,Long> e) {
                    return size() > 4096;
                }
            });
    private final long MAX_SKEW_MS = 5 * 60_000L;

    public boolean shouldForward(Message m) {
        long now = System.currentTimeMillis();
        if (Math.abs(m.timestamp - now) > MAX_SKEW_MS) return false;
        if (m.ttl <= 0) return false;
        if (seenMessages.containsKey(m.id())) return false;
        seenMessages.put(m.id(), now);
        m.ttl -= 1;
        return true;
    }
}
