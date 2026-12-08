package fr.radiofm.player;

import java.io.DataInputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.util.regex.*;

final class StreamTitle {
    private static final Pattern TITLE = Pattern.compile("StreamTitle='(.*?)';",Pattern.DOTALL);
    static String read(String url) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(3500);
        conn.setReadTimeout(3500);
        conn.setUseCaches(false);
        conn.setRequestProperty("Icy-MetaData","1");
        try (DataInputStream input = new DataInputStream(conn.getInputStream())) {
            int interval = conn.getHeaderFieldInt("icy-metaint",0);
            if (interval <= 0 || interval > 65536) return "";
            input.readFully(new byte[interval]);
            byte[] metadata = new byte[16 * input.readUnsignedByte()];
            input.readFully(metadata);
            String frame;
            try { frame = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(metadata)).toString(); }
            catch (CharacterCodingException e) { frame = new String(metadata,Charset.forName("windows-1252")); }
            Matcher title = TITLE.matcher(frame);
            return title.find() ? title.group(1).trim() : "";
        } finally { conn.disconnect(); }
    }
}
