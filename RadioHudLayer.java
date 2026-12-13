package com.cyberradio.client.gui;

import com.cyberradio.Config;
import com.cyberradio.HudMode;
import com.cyberradio.client.AudioManager;
import com.cyberradio.client.ClientRadio;
import com.cyberradio.client.audio.StreamStatus;
import com.cyberradio.station.Station;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * HUD compacto SIEMPRE visible (opción hudMode = ALWAYS), mientras la radio esté encendida:
 *  - abajo a la derecha: estación, mini-espectro y volumen (no choca con la hotbar ni con el chat)
 *  - abajo a la izquierda: letras sincronizadas, si la estación las tiene
 * Se registra justo DEBAJO del chat. Con el menú abierto no se dibuja (el menú trae su propia versión grande).
 */
public class RadioHudLayer implements LayeredDraw.Layer {
    private final LyricsView lyricsView = new LyricsView();

    @Override
    public void render(GuiGraphics g, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen instanceof RadioScreen) return;
        if (Config.HUD_MODE.get() != HudMode.ALWAYS) return;
        StreamStatus st = AudioManager.status();
        if (!ClientRadio.uiEnabled() || st == StreamStatus.IDLE) return;

        Visuals.frame();
        Font font = mc.font;
        long now = Util.getMillis();
        int w = g.guiWidth();
        int h = g.guiHeight();
        Station cur = ClientRadio.confirmedStation();
        int accent = cur != null ? cur.color() : CyberTheme.CYAN;

        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(BassEffects.shakeX() * 0.5f, BassEffects.shakeY() * 0.5f, 0f);

        // --- Bloque inferior derecho ---
        int bw = 150;
        int bh = 46;
        int bx = w - bw - 8;
        int by = h - bh - 8;
        CyberDraw.panel(g, bx, by, bw, bh, accent, 1f);
        if (st == StreamStatus.NO_SIGNAL) {
            CyberDraw.noise(g, bx + 4, by + 14, bw - 8, 22, 0.35f, now);
            float gl = CyberDraw.glitch(11, now, 0.5f);
            CyberDraw.drawCenteredScaled(g, font, CyberDraw.text("gui.cyberradio.no_signal"), bx + bw / 2, by + 20, 1f,
                    CyberDraw.argb(1f, CyberTheme.RED), gl);
        } else {
            SpectrumView.draw(g, bx + 4, by + 14, bw - 8, 22, BassEffects.glow(), false);
        }
        String name = cur != null ? cur.name().toUpperCase(Locale.ROOT) : "";
        Component title = CyberDraw.fit(font, name, bw - 22);
        g.drawString(font, title, bx + 6, by + 4, CyberDraw.argb(1f, CyberDraw.brighten(accent, 0.3f)), false);
        if (st == StreamStatus.PLAYING && (now / 500) % 2 == 0) { // punto "en el aire" parpadeante
            g.fill(bx + bw - 10, by + 6, bx + bw - 5, by + 11, CyberDraw.argb(1f, CyberTheme.RED));
        }
        // Volumen: barra fina en el borde inferior del panel
        int vw = Math.round((bw - 12) * ClientRadio.uiVolume() / 100f);
        g.fill(bx + 6, by + bh - 5, bx + bw - 6, by + bh - 3, CyberDraw.argb(0.18f, CyberTheme.CYAN));
        g.fill(bx + 6, by + bh - 5, bx + 6 + vw, by + bh - 3, CyberDraw.argb(0.95f, CyberTheme.CYAN));
        CyberDraw.scanlines(g, bx, by, bw, bh, 0.22f);

        // --- Letras, abajo a la izquierda ---
        if (lyricsView.hasContent()) {
            lyricsView.draw(g, font, 0, h - 76, 176, 76, accent, Visuals.dt(), true);
        }
        pose.popPose();
    }
}
