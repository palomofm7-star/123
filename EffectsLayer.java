package com.cyberradio.client.gui;

import com.cyberradio.client.ClientRadio;
import com.cyberradio.station.Station;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;

/**
 * Capa de efectos de bajos (viñeta, partículas, destello). Se registra DEBAJO de todo el HUD de vanilla
 * (registerBelowAll) para que no tape la hotbar, la vida ni el chat. Sigue viéndose con el menú abierto.
 */
public class EffectsLayer implements LayeredDraw.Layer {
    @Override
    public void render(GuiGraphics g, DeltaTracker deltaTracker) {
        if (Minecraft.getInstance().player == null) return;
        Visuals.frame();
        Station s = ClientRadio.confirmedStation();
        BassEffects.render(g, g.guiWidth(), g.guiHeight(), s != null ? s.color() : CyberTheme.CYAN);
    }
}
