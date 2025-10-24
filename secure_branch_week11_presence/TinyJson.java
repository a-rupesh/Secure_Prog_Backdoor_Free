import java.util.HashMap;
import java.util.Map;

public final class TinyJson {
    private final Map<String,String> map = new HashMap<>();

    private TinyJson(){}

    public static TinyJson parse(String json) {
        TinyJson tj = new TinyJson();
        String s = json.trim();
        if (!s.startsWith("{") || !s.endsWith("}")) throw new IllegalArgumentException("Invalid JSON");
        s = s.substring(1, s.length()-1).trim();
        if (s.isEmpty()) return tj;
        int i = 0; boolean inQ = false; StringBuilder cur = new StringBuilder();
        java.util.List<String> parts = new java.util.ArrayList<>();
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '"' && (i==0 || s.charAt(i-1)!='\\')) inQ = !inQ;
            if (c == ',' && !inQ) { parts.add(cur.toString()); cur.setLength(0); }
            else cur.append(c);
            i++;
        }
        parts.add(cur.toString());
        for (String kv : parts) {
            String[] sp = kv.split(":", 2);
            if (sp.length != 2) throw new IllegalArgumentException("Invalid JSON kv: " + kv);
            String k = unquote(sp[0].trim());
            String v = sp[1].trim();
            if (v.startsWith("\"")) v = unquote(v);
            tj.map.put(k, v);
        }
        return tj;
    }

    public String getString(String k) {
        if (!map.containsKey(k)) throw new IllegalArgumentException("Missing key " + k);
        return map.get(k);
    }
    public long getLong(String k) {
        return Long.parseLong(getString(k));
    }

    private static String unquote(String s) {
        s = s.trim();
        if (s.startsWith("\"") && s.endsWith("\"")) {
            s = s.substring(1, s.length()-1);
        }
        return s.replace("\\\"", "\"").replace("\\\\", "\\");
    }
}
