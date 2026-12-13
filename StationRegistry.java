package com.cyberradio.station;

import com.cyberradio.CyberRadio;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Carga y valida config/cyberradio/stations.json.
 *
 * Si el archivo no existe se crea con 3 estaciones de ejemplo (ficticias). Si tiene errores, las estaciones
 * válidas se cargan igualmente y los problemas se registran en el log y en {@link #lastError()}.
 */
public final class StationRegistry {
    private static volatile List<Station> stations = List.of();
    private static volatile String lastError = "";

    private StationRegistry() {}

    public static Path configDir() {
        return FMLPaths.CONFIGDIR.get().resolve("cyberradio");
    }

    public static Path stationsFile() {
        return configDir().resolve("stations.json");
    }

    public static List<Station> all() {
        return stations;
    }

    /** Último problema al leer stations.json ("" si todo fue bien). */
    public static String lastError() {
        return lastError;
    }

    public static Station byId(String id) {
        for (Station s : stations) if (s.id().equals(id)) return s;
        return null;
    }

    public static int indexOf(String id) {
        List<Station> list = stations;
        for (int i = 0; i < list.size(); i++) if (list.get(i).id().equals(id)) return i;
        return -1;
    }

    /** (Re)lee stations.json. Seguro de llamar varias veces. */
    public static synchronized void load() {
        Path file = stationsFile();
        try {
            Files.createDirectories(file.getParent());
            if (Files.notExists(file)) {
                Files.writeString(file, defaultJson(), StandardCharsets.UTF_8);
                CyberRadio.LOGGER.info("Creado {} con estaciones de ejemplo", file);
            }
            List<String> problems = new ArrayList<>();
            stations = parse(Files.readString(file, StandardCharsets.UTF_8), problems);
            lastError = problems.isEmpty() ? "" : String.join(" | ", problems);
            for (String p : problems) CyberRadio.LOGGER.warn("stations.json: {}", p);
            CyberRadio.LOGGER.info("CyberRadio: {} estación(es) cargada(s)", stations.size());
        } catch (IOException | RuntimeException e) {
            stations = List.of();
            lastError = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            CyberRadio.LOGGER.error("No se pudo leer {}: {}", file, lastError);
        }
    }

    // =====================================================================================

    static List<Station> parse(String json, List<String> problems) {
        JsonElement root = JsonParser.parseString(json);
        JsonArray arr = root.isJsonArray() ? root.getAsJsonArray()
                : (root.isJsonObject() ? root.getAsJsonObject().getAsJsonArray("stations") : null);
        if (arr == null) throw new JsonParseException("falta la lista \"stations\"");

        List<Station> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int n = 0;
        for (JsonElement el : arr) {
            n++;
            if (!el.isJsonObject()) {
                problems.add("entrada #" + n + " no es un objeto");
                continue;
            }
            JsonObject o = el.getAsJsonObject();
            String url = str(o, "streamUrl", str(o, "url", "")).trim();
            String lower = url.toLowerCase(Locale.ROOT);
            if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
                problems.add("entrada #" + n + ": \"streamUrl\" debe empezar por http:// o https://");
                continue;
            }
            String name = str(o, "name", "").trim();
            String id = normalizeId(str(o, "id", name));
            if (id.isEmpty()) {
                problems.add("entrada #" + n + ": falta \"id\" o \"name\"");
                continue;
            }
            if (!seen.add(id)) {
                problems.add("entrada #" + n + ": id repetido \"" + id + "\"");
                continue;
            }
            if (name.isEmpty()) name = id;
            boolean loop = "loop".equalsIgnoreCase(str(o, "mode", "live"));
            int duration = Math.max(0, num(o, "durationSeconds", 0));
            if (loop && duration == 0) {
                problems.add("estación \"" + id + "\": modo loop sin \"durationSeconds\"; se reproducirá desde el principio, sin sincronizar");
            }
            out.add(new Station(
                    id, name, url,
                    str(o, "logoUrl", "").trim(),
                    parseColor(str(o, "color", ""), 0x00F0FF),
                    str(o, "lyricsUrl", "").trim(),
                    num(o, "lyricsOffsetMs", 0),
                    loop, duration));
        }
        return List.copyOf(out);
    }

    /** minúsculas, solo [a-z0-9_-], máx. 32 (el servidor valida el mismo patrón). */
    static String normalizeId(String raw) {
        String s = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+", "_");
        s = s.replaceAll("^_+|_+$", "");
        return s.length() > 32 ? s.substring(0, 32) : s;
    }

    static int parseColor(String s, int def) {
        if (s == null || s.isBlank()) return def;
        String t = s.trim();
        if (t.startsWith("#")) t = t.substring(1);
        else if (t.startsWith("0x") || t.startsWith("0X")) t = t.substring(2);
        try {
            return (int) (Long.parseLong(t, 16) & 0xFFFFFF);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static String str(JsonObject o, String key, String def) {
        JsonElement e = o.get(key);
        return (e != null && e.isJsonPrimitive()) ? e.getAsString() : def;
    }

    private static int num(JsonObject o, String key, int def) {
        JsonElement e = o.get(key);
        if (e == null || !e.isJsonPrimitive()) return def;
        try {
            return e.getAsInt();
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    private static String defaultJson() {
        try (InputStream in = StationRegistry.class.getResourceAsStream("/cyberradio/stations_default.json")) {
            if (in != null) return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // se usa el respaldo mínimo
        }
        return "{\n  \"stations\": []\n}\n";
    }
}
