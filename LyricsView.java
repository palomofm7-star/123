package com.cyberradio.client.gui;

import com.cyberradio.Config;
import com.cyberradio.client.AudioManager;
import com.cyberradio.client.audio.StreamStatus;
import com.cyberradio.client.lyrics.LyricsTrack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * Panel de letras sincronizadas (esquina inferior izquierda): degradado de transparente a negro que se
 * desvanece hacia la derecha, línea actual resaltada con resplandor neón y desplazamiento suave entre líneas.
 * Cada vista (menú / HUD) lleva su propio estado de desplazamiento.
 */
public final class LyricsView {
    private float scroll = Float.NaN;
    private LyricsTrack lastTrack;

    /** Hay letra que mostrar ahora mismo (activada, sonando y con líneas). */
    public boolean hasContent() {
        return Config.LYRICS_ENABLED.get()
                && AudioManager.status() == StreamStatus.PLAYING
                && !AudioManager.lyrics().isEmpty();
    }

    public void reset() {
        scroll = Float.NaN;
    }

    public void draw(GuiGraphics g, Font font, int x, int y, int w, int h, int accent, float dt, boolean compact) {
        LyricsTrack lt = AudioManager.lyrics();
        if (lt.isEmpty()) return;
        if (lt != lastTrack) { // canción nueva: empezar el desplazamiento desde cero
            lastTrack = lt;
            scroll = Float.NaN;
        }
        long t = AudioManager.songTimeMs();
        int idx = lt.indexAt(t);
        float target = Math.max(0, idx);
        if (Float.isNaN(scroll)) scroll = target;
        scroll += (target - scroll) * (1f - (float) Math.exp(-dt * 9f));

        // --- Fondo: degradado vertical transparente -> negro, desvaneciéndose hacia la derecha (franjas) ---
        int strips = 22;
        for (int i = 0; i < strips; i++) {
            int x0 = x + i * w / strips;
            int x1 = x + (i + 1) * w / strips;
            float fall = 1f - i / (float) strips;
            float a = 0.86f * (float) Math.pow(fall, 0.7);
            g.fillGradient(x0, y, x1, y + h, CyberDraw.argb(0f, 0x000010), CyberDraw.argb(a, 0x000010));
            g.fill(x0, y + h - 1, x1, y + h, CyberDraw.argb(0.8f * fall, accent)); // línea neón inferior
        }
        g.fillGradient(x, y, x + 2, y + h, CyberDraw.argb(0f, accent), CyberDraw.argb(0.95f, accent)); // barra de acento

        // --- Líneas ---
        int lineH = compact ? 11 : 13;
        int curY = y + (int) (h * 0.62f);
        g.enableScissor(x, y + 2, x + w, y + h - 2);
        int first = (int) Math.floor(scroll) - 4;
        int last = (int) Math.ceil(scroll) + 4;
        for (int i = first; i <= last; i++) {
            if (i < 0 || i >= lt.size()) continue;
            String raw = lt.get(i).text();
            if (raw.isEmpty()) continue;
            float d = i - scroll;
            float alpha = CyberDraw.clamp01(1f - Math.abs(d) * 0.26f);
            if (alpha < 0.08f) continue; // alfa < 4/255 se dibujaría opaco: el texto de MC lo trata así
            int ly = curY + Math.round(d * lineH);
            if (ly < y - lineH || ly > y + h) continue;
            Component c = CyberDraw.fit(font, raw, w - 14);
            int tx = x + 8;
            if (i == idx) {
                g.drawString(font, c, tx, ly + 1, CyberDraw.argb(0.45f, accent), false);                 // resplandor
                g.drawString(font, c, tx, ly, CyberDraw.argb(1f, CyberDraw.brighten(accent, 0.55f)), false); // línea actual
            } else {
                g.drawString(font, c, tx, ly, CyberDraw.argb(alpha * 0.85f, CyberTheme.TEXT), false);
            }
        }
        g.disableScissor();
    }
}
