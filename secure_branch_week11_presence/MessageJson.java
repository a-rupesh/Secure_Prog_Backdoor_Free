import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

public final class MessageJson {
    public static void writeFramed(OutputStream out, Message m) throws IOException {
        String json = m.toJson();
        byte[] data = json.getBytes(StandardCharsets.UTF_8);
        out.write(ByteBuffer.allocate(4).putInt(data.length).array());
        out.write(data);
        out.flush();
    }

    public static Message readFramed(InputStream in) throws IOException {
        byte[] lenBuf = in.readNBytes(4);
        if (lenBuf.length < 4) throw new EOFException();
        int len = ByteBuffer.wrap(lenBuf).getInt();
        if (len <= 0 || len > 1_000_000) throw new IOException("Invalid frame size");
        byte[] data = in.readNBytes(len);
        if (data.length < len) throw new EOFException();
        String json = new String(data, StandardCharsets.UTF_8);
        return Message.fromJson(json);
    }
}
