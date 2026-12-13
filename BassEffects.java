package com.cyberradio.client.gui;

import com.cyberradio.Config;
import com.cyberradio.client.AudioManager;
import com.cyberradio.client.audio.StreamStatus;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Efectos visuales que reaccionan a los golpes de bajo detectados por el FFT:
 * pulso de viñeta, temblor leve del HUD, brillo de los bordes neón, partículas y (opcional) destello.
 * Todo es configurable y escalable con "effects.intensity"; el destello viene desactivado de fábrica.
 */
public final class BassEffects {
    private static final class Particle {
        float x, y, vx, vy, life, maxLife;
        int rgb;
    }

    private static final List<Particle> PARTICLES = new ArrayList<>();
    private static final Random RNG = new Random();
    private static final int[] PALETTE = {CyberTheme.CYAN, CyberTheme.MAGENTA, CyberTheme.PURPLE};

    private static float pulse;
    private static float flash;
    private static float shakeX;
    private static float shakeY;
    private static int lastW = 320;
    private static int lastH = 180;

    private BassEffects() {}

    private static boolean active() {
        return Config.EFFECTS_ENABLED.get() && AudioManager.status() == StreamStatus.PLAYING;
    }

    private static float intensity() {
        return Config.EFFECT_INTENSITY.get().floatValue();
    }

    /** Avanza la simulación un frame. */
    public static void update(float dt) {
        boolean on = active();
        float k = intensity();
        if (on && AudioManager.beat()) {
            float str = Math.max(0.4f, AudioManager.beatStrength());
            pulse = Math.max(pulse, str);
            flash = Math.max(flash, str);
            if (Config.EFFECT_PARTICLES.get()) spawn(3 + Math.round(str * 7f * k));
        }
        pulse = Math.max(0f, pulse - dt * 3.0f);
        flash = Math.max(0f, flash - dt * 8.0f);

        float amp = (on && Config.EFFECT_SHAKE.get()) ? pulse * pulse * 2.0f * k : 0f;
        shakeX = (RNG.nextFloat() - 0.5f) * 2f * amp;
        shakeY = (RNG.nextFloat() - 0.5f) * 2f * amp;

        for (Iterator<Particle> it = PARTICLES.iterator(); it.hasNext(); ) {
            Particle p = it.next();
            p.life -= dt;
            if (p.life <= 0f) {
                it.remove();
                continue;
            }
            p.x += p.vx * dt;
            p.y += p.vy * dt;
        }
    }

    private static void spawn(int count) {
        for (int i = 0; i < count && PARTICLES.size() < 120; i++) {
            Particle p = new Particle();
            p.x = lastW * (0.25f + 0.5f * RNG.nextFloat());
            p.y = lastH - 30f - RNG.nextFloat() * 20f;
            p.vx = (RNG.nextFloat() - 0.5f) * 22f;
            p.vy = -(25f + RNG.nextFloat() * 55f);
            p.maxLife = 0.7f + RNG.nextFloat() * 0.9f;
            p.life = p.maxLife;
            p.rgb = PALETTE[RNG.nextInt(PALETTE.length)];
            PARTICLES.add(p);
        }
    }

    /** Dibuja viñeta, destello y partículas a pantalla completa. */
    public static void render(GuiGraphics g, int w, int h, int accent) {
        lastW = w;
        lastH = h;
        if (!active()) return;
        float k = intensity();
        if (Config.EFFECT_VIGNETTE.get() && pulse > 0.01f) {
            CyberDraw.tinted(g, CyberTheme.TEX_VIGNETTE, CyberTheme.VIGNETTE_TEX_SIZE, 0, 0, w, h, accent,
                    Math.min(1f, pulse * 0.75f * k));
        }
        if (Config.EFFECT_FLASH.get() && flash > 0.01f) {
            g.fill(0, 0, w, h, CyberDraw.argb(flash * 0.12f * k, accent));
        }
        for (Particle p : PARTICLES) {
            float a = Math.min(1f, p.life / p.maxLife * 1.6f);
            int s = a > 0.6f ? 2 : 1;
            g.fill((int) p.x, (int) p.y, (int) p.x + s, (int) p.y + s, CyberDraw.argb(a * 0.8f, p.rgb));
        }
    }

    /** Brillo extra (0..1) para los bordes neón; 0 si el efecto "glow" está desactivado. */
    public static float glow() {
        return (active() && Config.EFFECT_GLOW.get()) ? Math.min(1f, pulse * intensity()) : 0f;
    }

    public static float shakeX() {
        return shakeX;
    }

    public static float shakeY() {
        return shakeY;
    }
}
