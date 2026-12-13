package com.cyberradio.client.gui;

import com.cyberradio.Config;
import com.cyberradio.client.AudioManager;
import net.minecraft.Util;

/**
 * Actualización por frame compartida por todas las capas (efectos, HUD y menú): calcula UNA vez por frame el
 * espectro y los efectos de bajos, aunque se dibujen varias capas.
 */
public final class Visuals {
    private static long lastMs;
    private static float dt = 0.016f;

    private Visuals() {}

    public static void frame() {
        long now = Util.getMillis();
        if (now == lastMs) return; // ya calculado en este frame
        dt = lastMs == 0 ? 0.016f : Math.min(0.1f, (now - lastMs) / 1000f);
        lastMs = now;
        AudioManager.analyze(dt, Config.SPECTRUM_BARS.get(), Config.BASS_SENSITIVITY.get().floatValue(), now);
        BassEffects.update(dt);
    }

    /** Segundos desde el frame anterior (limitado a 0,1 s). */
    public static float dt() {
        return dt;
    }
}
