package com.cyberradio.client.gui;

import com.cyberradio.Config;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;

/**
 * Herramientas de dibujo del estilo cyberpunk (neón, glitch, scanlines) sobre GuiGraphics de 1.21.1.
 * Todo son funciones estáticas y sin estado: el "azar" del glitch sale de funciones hash de la hora,
 * así que no hace falta guardar nada entre frames.
 */
public final class CyberDraw {
    private CyberDraw() {}

    // =====================================================================================
    //  Matemáticas y color
    // =====================================================================================

    public static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    public static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** Color ARGB a partir de un alfa 0..1 y un RGB. */
    public static int argb(float alpha, int rgb) {
        return (Math.round(clamp01(alpha) * 255f) << 24) | (rgb & 0xFFFFFF);
    }

    public static int lerpRgb(int c1, int c2, float t) {
        t = clamp01(t);
        int r = Math.round(lerp((c1 >> 16) & 0xFF, (c2 >> 16) & 0xFF, t));
        int g = Math.round(lerp((c1 >> 8) & 0xFF, (c2 >> 8) & 0xFF, t));
        int b = Math.round(lerp(c1 & 0xFF, c2 & 0xFF, t));
        return (r << 16) | (g << 8) | b;
    }

    public static int brighten(int rgb, float amount) {
        return lerpRgb(rgb, 0xFFFFFF, amount);
    }

    /** Número pseudoaleatorio determinista en [0, 1) a partir de una semilla. */
    public static float hash01(long x) {
        x ^= x >>> 33;
        x *= 0xff51afd7ed558ccdL;
        x ^= x >>> 33;
        x *= 0xc4ceb9fe1a85ec53L;
        x ^= x >>> 33;
        return (x >>> 40) / (float) (1 << 24);
    }

    /** Intensidad de glitch 0..1: ráfagas de ~90 ms que aparecen al azar con la probabilidad "chance" por franja. */
    public static float glitch(long seed, long nowMs, float chance) {
        long slot = nowMs / 90;
        if (hash01(slot * 31L + seed) > chance) return 0f;
        return 0.35f + 0.65f * hash01(slot * 17L + seed * 7L + 3L);
    }

    // =====================================================================================
    //  Texto
    // =====================================================================================

    /** Texto traducible con la tipografía futurista (si está activada en la configuración). */
    public static Component text(String key, Object... args) {
        return styled(Component.translatable(key, args));
    }

    public static Component literal(String s) {
        return styled(Component.literal(s));
    }

    private static Component styled(Component c) {
        if (!Config.CYBER_FONT.get()) return c;
        return c.copy().withStyle(Style.EMPTY.withFont(CyberTheme.FONT));
    }

    /** Recorta el texto con "..." para que quepa en maxW píxeles. */
    public static Component fit(Font font, String s, int maxW) {
        Component c = literal(s);
        if (font.width(c) <= maxW) return c;
        String t = s;
        while (t.length() > 1) {
            t = t.substring(0, t.length() - 1);
            Component cc = literal(t.stripTrailing() + "...");
            if (font.width(cc) <= maxW) return cc;
        }
        return literal("...");
    }

    /** Texto centrado en cx, escalado, con aberración cromática (magenta/cian) si glitch > 0. */
    public static void drawCenteredScaled(GuiGraphics g, Font font, Component c, int cx, int y, float scale,
                                          int color, float glitch) {
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate((float) cx, (float) y, 0f);
        pose.scale(scale, scale, 1f);
        int x = -font.width(c) / 2;
        if (glitch > 0.05f) {
            int off = 1 + Math.round(glitch * 2f);
            g.drawString(font, c, x - off, 0, argb(0.7f, CyberTheme.MAGENTA), false);
            g.drawString(font, c, x + off, 0, argb(0.7f, CyberTheme.CYAN), false);
        }
        g.drawString(font, c, x, 0, color, false);
        pose.popPose();
    }

    // =====================================================================================
    //  Formas
    // =====================================================================================

    public static void outline(GuiGraphics g, int x, int y, int w, int h, int th, int color) {
        g.fill(x, y, x + w, y + th, color);
        g.fill(x, y + h - th, x + w, y + h, color);
        g.fill(x, y + th, x + th, y + h - th, color);
        g.fill(x + w - th, y + th, x + w, y + h - th, color);
    }

    /** Borde neón: resplandor de 3 capas translúcidas hacia fuera, línea brillante y esquinas reforzadas. */
    public static void neonFrame(GuiGraphics g, int x, int y, int w, int h, int rgb, float intensity) {
        float k = clamp01(intensity);
        for (int i = 3; i >= 1; i--) {
            outline(g, x - i, y - i, w + 2 * i, h + 2 * i, 1, argb(0.30f * k / i, rgb));
        }
        outline(g, x, y, w, h, 1, argb(0.55f + 0.45f * k, brighten(rgb, 0.25f)));
        int c = Math.min(6, Math.min(w, h) / 3);
        int hot = argb(k, brighten(rgb, 0.6f));
        g.fill(x - 1, y - 1, x + c, y, hot);
        g.fill(x - 1, y - 1, x, y + c, hot);
        g.fill(x + w - c, y - 1, x + w + 1, y, hot);
        g.fill(x + w, y - 1, x + w + 1, y + c, hot);
        g.fill(x - 1, y + h, x + c, y + h + 1, hot);
        g.fill(x - 1, y + h - c, x, y + h + 1, hot);
        g.fill(x + w - c, y + h, x + w + 1, y + h + 1, hot);
        g.fill(x + w, y + h - c, x + w + 1, y + h + 1, hot);
    }

    /** Panel oscuro translúcido con borde fino de color. */
    public static void panel(GuiGraphics g, int x, int y, int w, int h, int rgb, float alpha) {
        g.fill(x, y, x + w, y + h, argb(0.62f * alpha, CyberTheme.NIGHT));
        outline(g, x, y, w, h, 1, argb(0.55f * alpha, rgb));
    }

    /** Botón rectangular con etiqueta centrada. */
    public static void button(GuiGraphics g, Font font, int x, int y, int w, int h, Component label,
                              int rgb, boolean hovered, boolean active) {
        g.fill(x, y, x + w, y + h, argb(hovered ? 0.60f : 0.42f, CyberTheme.NIGHT));
        if (active || hovered) neonFrame(g, x, y, w, h, rgb, hovered ? 0.9f : 0.55f);
        else outline(g, x, y, w, h, 1, argb(0.5f, rgb));
        int tw = font.width(label);
        int color = argb(1f, (active || hovered) ? brighten(rgb, 0.4f) : CyberTheme.TEXT);
        g.drawString(font, label, x + (w - tw) / 2, y + (h - font.lineHeight) / 2 + 1, color, false);
    }

    // =====================================================================================
    //  Texturas (blit con tinte y alfa)
    // =====================================================================================

    /** Dibuja una textura cuadrada completa, estirada a w x h, con tinte RGB y alfa. */
    public static void tinted(GuiGraphics g, ResourceLocation tex, int texSize, int x, int y, int w, int h,
                              int rgb, float alpha) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.setColor(((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f, clamp01(alpha));
        g.blit(tex, x, y, w, h, 0f, 0f, texSize, texSize, texSize, texSize);
        g.setColor(1f, 1f, 1f, 1f);
    }

    /** Líneas de barrido (CRT) sobre una zona: una textura de 4x4 repetida (la textura se repite por defecto). */
    public static void scanlines(GuiGraphics g, int x, int y, int w, int h, float alpha) {
        if (w <= 0 || h <= 0 || alpha <= 0.001f) return;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.setColor(1f, 1f, 1f, clamp01(alpha));
        int t = CyberTheme.SCANLINE_TEX_SIZE;
        g.blit(CyberTheme.TEX_SCANLINES, x, y, w, h, 0f, 0f, w, h, t, t);
        g.setColor(1f, 1f, 1f, 1f);
    }

    /** Ruido de estática (para "SIN SEÑAL"): textura de ruido repetida con un desplazamiento al azar cada ~45 ms. */
    public static void noise(GuiGraphics g, int x, int y, int w, int h, float alpha, long nowMs) {
        long slot = nowMs / 45;
        float u = (int) (hash01(slot * 13L) * CyberTheme.NOISE_TEX_SIZE);
        float v = (int) (hash01(slot * 29L + 5L) * CyberTheme.NOISE_TEX_SIZE);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.setColor(1f, 1f, 1f, clamp01(alpha));
        int t = CyberTheme.NOISE_TEX_SIZE;
        g.blit(CyberTheme.TEX_NOISE, x, y, w, h, u, v, w, h, t, t);
        g.setColor(1f, 1f, 1f, 1f);
    }

    /** Logo de una estación. Con glitch > 0: copias magenta/cian desplazadas y franjas horizontales movidas. */
    public static void drawLogo(GuiGraphics g, LogoManager.Logo logo, int x, int y, int size, float alpha,
                                float glitch, long nowMs) {
        int ts = logo.size();
        if (glitch > 0.05f) {
            int off = 1 + Math.round(glitch * 3f);
            tinted(g, logo.texture(), ts, x - off, y, size, size, CyberTheme.MAGENTA, alpha * 0.55f);
            tinted(g, logo.texture(), ts, x + off, y, size, size, CyberTheme.CYAN, alpha * 0.55f);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            g.setColor(1f, 1f, 1f, clamp01(alpha));
            int slices = 6;
            for (int i = 0; i < slices; i++) {
                int y0 = i * size / slices;
                int y1 = (i + 1) * size / slices;
                int v0 = i * ts / slices;
                int v1 = (i + 1) * ts / slices;
                float r = hash01((nowMs / 70) * 31L + i * 7919L);
                int dx = r > 0.62f ? Math.round((r - 0.62f) / 0.38f * glitch * 10f) * (i % 2 == 0 ? 1 : -1) : 0;
                g.blit(logo.texture(), x + dx, y + y0, size, y1 - y0, 0f, (float) v0, ts, v1 - v0, ts, ts);
            }
            g.setColor(1f, 1f, 1f, 1f);
        } else {
            tinted(g, logo.texture(), ts, x, y, size, size, 0xFFFFFF, alpha);
        }
    }
}
