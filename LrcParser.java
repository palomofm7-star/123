package com.cyberradio.client.lyrics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lector de letras con marcas de tiempo (formato LRC, también válido para .txt con el mismo formato).
 *
 * Admite: [mm:ss.xx], [mm:ss.xxx], [mm:ss:xx], [m:ss]; varias marcas en una misma línea;
 * la etiqueta [offset:+/-ms]; y marcas por palabra &lt;mm:ss.xx&gt; del LRC "enhanced" (se ignoran).
 * Las etiquetas de metadatos ([ar:], [ti:], ...) y las líneas sin tiempo se descartan.
 */
public final class LrcParser {
    private static final Pattern TIME = Pattern.compile("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]");
    private static final Pattern OFFSET = Pattern.compile("^\\[offset:\\s*([+-]?\\d+)\\s*]", Pattern.CASE_INSENSITIVE);
    private static final Pattern WORD_TAG = Pattern.compile("<\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?>");

    private LrcParser() {}

    public static LyricsTrack parse(String text) {
        if (text == null || text.isBlank()) return LyricsTrack.EMPTY;
        List<LyricsTrack.Line> lines = new ArrayList<>();
        long offset = 0;
        for (String raw : text.split("\\R")) {
            String s = raw.strip();
            if (!s.isEmpty() && s.charAt(0) == '\uFEFF') s = s.substring(1).strip(); // BOM
            Matcher om = OFFSET.matcher(s);
            if (om.find()) {
                try {
                    offset = Long.parseLong(om.group(1));
                } catch (NumberFormatException ignored) {
                    // offset absurdo: se ignora
                }
                continue;
            }
            Matcher m = TIME.matcher(s);
            List<Long> times = new ArrayList<>();
            int end = 0;
            while (m.find() && m.start() == end) { // solo marcas consecutivas al principio de la línea
                times.add(toMs(m));
                end = m.end();
            }
            if (times.isEmpty()) continue;
            String lyric = WORD_TAG.matcher(s.substring(end)).replaceAll("").strip();
            for (long t : times) lines.add(new LyricsTrack.Line(Math.max(0, t - offset), lyric));
        }
        if (lines.isEmpty()) return LyricsTrack.EMPTY;
        lines.sort(Comparator.comparingLong(LyricsTrack.Line::timeMs)); // estable: respeta el orden de líneas iguales
        return new LyricsTrack(lines);
    }

    private static long toMs(Matcher m) {
        long min = Long.parseLong(m.group(1));
        long sec = Long.parseLong(m.group(2));
        long frac = 0;
        String f = m.group(3);
        if (f != null) {
            frac = Long.parseLong(f);
            if (f.length() == 1) frac *= 100;
            else if (f.length() == 2) frac *= 10;
        }
        return (min * 60 + sec) * 1000 + frac;
    }
}
