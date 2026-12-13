package com.cyberradio.client.lyrics;

import java.util.List;

/** Letra sincronizada: líneas ordenadas por tiempo. Inmutable. */
public final class LyricsTrack {
    public record Line(long timeMs, String text) {}

    public static final LyricsTrack EMPTY = new LyricsTrack(List.of());

    private final List<Line> lines;

    public LyricsTrack(List<Line> lines) {
        this.lines = List.copyOf(lines);
    }

    public boolean isEmpty() { return lines.isEmpty(); }

    public int size() { return lines.size(); }

    public Line get(int i) { return lines.get(i); }

    /** Índice de la línea activa en ese instante (-1 si todavía no empieza la primera). Búsqueda binaria. */
    public int indexAt(long timeMs) {
        int lo = 0, hi = lines.size() - 1, ans = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (lines.get(mid).timeMs() <= timeMs) {
                ans = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        return ans;
    }
}
