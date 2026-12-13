package com.cyberradio.client;

import com.cyberradio.client.lyrics.LrcParser;
import com.cyberradio.client.lyrics.LyricsTrack;
import com.cyberradio.client.net.Http;
import com.cyberradio.station.StationRegistry;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Descarga y convierte letras. Admite:
 *  - un archivo .lrc / .txt con marcas [mm:ss.xx], por URL http(s) o local con "file:ruta" (dentro de config/cyberradio/)
 *  - una respuesta JSON con el campo "syncedLyrics" (o "lrc" / "lyrics") que contenga ese formato
 *  - plantillas con {artist} y {title}, que se rellenan con el título que emite la radio (metadatos ICY)
 */
public final class LyricsLoader {
    private LyricsLoader() {}

    public static LyricsTrack load(String urlTemplate, String artist, String title) throws IOException {
        if (urlTemplate.startsWith("file:")) { // archivo local, dentro de config/cyberradio/
            Path base = StationRegistry.configDir().toAbsolutePath().normalize();
            Path file = base.resolve(urlTemplate.substring(5).trim()).normalize();
            if (!file.startsWith(base)) throw new IOException("la ruta debe estar dentro de config/cyberradio");
            return LrcParser.parse(Files.readString(file, StandardCharsets.UTF_8));
        }
        String url = urlTemplate
                .replace("{artist}", URLEncoder.encode(artist, StandardCharsets.UTF_8))
                .replace("{title}", URLEncoder.encode(title, StandardCharsets.UTF_8));
        String body = Http.getString(url, 512 * 1024).strip();
        if (body.startsWith("{") || body.startsWith("[")) body = fromJson(body);
        return LrcParser.parse(body);
    }

    private static String fromJson(String json) {
        try {
            JsonElement root = JsonParser.parseString(json);
            JsonObject obj = null;
            if (root.isJsonObject()) obj = root.getAsJsonObject();
            else if (root.isJsonArray() && !root.getAsJsonArray().isEmpty() && root.getAsJsonArray().get(0).isJsonObject()) {
                obj = root.getAsJsonArray().get(0).getAsJsonObject();
            }
            if (obj == null) return "";
            for (String key : new String[]{"syncedLyrics", "lrc", "lyrics"}) {
                JsonElement v = obj.get(key);
                if (v != null && v.isJsonPrimitive()) return v.getAsString();
            }
        } catch (RuntimeException ignored) {
            // JSON mal formado: sin letras
        }
        return "";
    }
}
