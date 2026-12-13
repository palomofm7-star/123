package com.cyberradio.client.gui;

import com.cyberradio.client.AudioManager;
import net.minecraft.client.gui.GuiGraphics;

/** Dibuja el espectro de audio (barras estilo ecualizador) con las barras que calcula el FFT. */
public final class SpectrumView {
    private SpectrumView() {}

    /**
     * @param glow 0..1, brillo extra de la línea base (pulsa con los bajos)
     */
    public static void draw(GuiGraphics g, int x, int y, int w, int h, float glow, boolean reflection) {
        float[] bars = AudioManager.bars();
        float[] peaks = AudioManager.peaks();
        int n = bars.length;
        g.fill(x, y + h, x + w, y + h + 1, CyberDraw.argb(0.5f + 0.5f * CyberDraw.clamp01(glow), CyberTheme.CYAN));
        if (n == 0) return;

        float slot = w / (float) n;
        int bw = Math.max(1, (int) slot - 1); // 1 px de hueco entre barras
        for (int i = 0; i < n; i++) {
            int bx = x + Math.round(i * slot);
            int bh = Math.max(1, Math.round(bars[i] * h));
            float t = n > 1 ? i / (float) (n - 1) : 0f;
            int base = CyberDraw.lerpRgb(CyberTheme.CYAN, CyberTheme.MAGENTA, t); // cian (graves) -> magenta (agudos)

            // Barra: punta brillante arriba, cuerpo translúcido abajo
            g.fillGradient(bx, y + h - bh, bx + bw, y + h,
                    CyberDraw.argb(1f, CyberDraw.brighten(base, 0.35f)), CyberDraw.argb(0.55f, base));
            // Reflejo bajo la línea base
            if (reflection) {
                int rh = Math.max(1, Math.min(9, bh / 4));
                g.fillGradient(bx, y + h + 2, bx + bw, y + h + 2 + rh, CyberDraw.argb(0.28f, base), CyberDraw.argb(0f, base));
            }
            // Marcador de pico que cae lentamente
            int py = y + h - Math.round(peaks[i] * h) - 2;
            if (py < y + h - bh - 1) g.fill(bx, py, bx + bw, py + 1, CyberDraw.argb(0.9f, CyberTheme.WHITE));
        }
    }
}
