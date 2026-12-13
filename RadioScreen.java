package com.cyberradio.client.gui;

import com.cyberradio.Config;
import com.cyberradio.client.AudioManager;
import com.cyberradio.client.ClientRadio;
import com.cyberradio.client.KeyBindings;
import com.cyberradio.client.audio.StreamStatus;
import com.cyberradio.station.Station;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Locale;

import static com.cyberradio.client.gui.CyberDraw.argb;
import static com.cyberradio.client.gui.CyberDraw.brighten;
import static com.cyberradio.client.gui.CyberDraw.clamp01;
import static com.cyberradio.client.gui.CyberDraw.lerp;

/**
 * Menú de CyberRadio (tecla I): un OVERLAY translúcido sobre el juego.
 *
 *   ARRIBA     cuadros con el logo y el nombre de cada estación; la elegida, más grande, con borde neón y glitch.
 *              Flechas izquierda/derecha (o rueda / clic) cambian de estación con una animación suave.
 *   CENTRO     nombre, estado (EN VIVO / SIN SEÑAL...) y título de la canción (metadatos ICY).
 *   ABAJO      espectro de audio (FFT), volumen con barra y botones +/-, y botón ON/OFF.
 *   ABAJO IZQ. letras sincronizadas sobre un degradado transparente.
 *
 * No pausa el juego. Toda la geometría se recalcula en cada frame, así que se adapta al tamaño de la ventana
 * (la altura útil puede ser de solo 240 px con escala de GUI 3 en 720p).
 */
public class RadioScreen extends Screen {
    private static final int BTN = 14;

    private final LyricsView lyricsView = new LyricsView();
    private float animIndex = Float.NaN;
    private boolean draggingVolume;

    // --- geometría (se recalcula cada frame) ---
    private float cs;
    private int cardW, cardH, cardGap, logoSize, cardTop, nameY, statusY, npY, topH;
    private int specH, specY, specPanelH;
    private int blockX, blockW, ctlY, minusX, barX, barW, plusX, pctX, powerX;
    private final int powerW = 52;
    private int reloadX;
    private final int reloadY = 6;

    public RadioScreen() {
        super(CyberDraw.text("gui.cyberradio.title"));
    }

    @Override
    protected void init() {
        animIndex = Float.NaN;
        lyricsView.reset();
        draggingVolume = false;
        ClientRadio.ensureLoaded();
        layout();
    }

    @Override
    public boolean isPauseScreen() {
        return false; // la radio no pausa el juego (importante en multijugador)
    }

    /** Sin fondo propio: es un overlay (el de vanilla en 1.21 desenfoca y oscurece todo el mundo). */
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void removed() {
        ClientRadio.persist(); // guarda estación y volumen al cerrar el menú
    }

    // =====================================================================================
    //  Geometría
    // =====================================================================================

    private void layout() {
        // k = 0 en ventanas muy bajas (200 px) y 1 desde 270 px: las tarjetas y el espectro se encogen en proporción
        float k = clamp01((this.height - 200) / 70f);
        cs = lerp(0.68f, 1f, k);
        cardW = Math.round(66 * cs);
        cardH = Math.round(86 * cs);
        cardGap = Math.round(10 * cs);
        logoSize = Math.round(54 * cs);
        cardTop = 22;
        nameY = cardTop + cardH + 6;
        statusY = nameY + (cs > 0.8f ? 18 : 15);
        npY = statusY + 12;
        topH = npY + 16;

        specH = Math.round(lerp(30f, 52f, k));
        specPanelH = specH + 12;
        ctlY = this.height - 28;
        specY = ctlY - 6 - specPanelH + 4;

        blockW = Math.max(220, Math.min(400, this.width * 40 / 100));
        blockX = (this.width - blockW) / 2;
        barW = Math.max(40, blockW - 138);
        minusX = blockX;
        barX = minusX + BTN + 6;
        plusX = barX + barW + 6;
        pctX = plusX + BTN + 8;
        powerX = blockX + blockW - powerW;
        reloadX = this.width - BTN - 8;
    }

    private float cardX(int i) {
        return this.width / 2f + (i - animIndex) * (cardW + cardGap);
    }

    private float cardScale(int i) {
        return lerp(1.0f, 0.78f, clamp01(Math.abs(i - animIndex)));
    }

    private int cardCy() {
        return cardTop + cardH / 2;
    }

    private int lyricsWidth() {
        return Math.max(110, Math.min(300, (this.width - blockW) / 2 - 8));
    }

    // =====================================================================================
    //  Render
    // =====================================================================================

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Visuals.frame(); // espectro + efectos, una sola vez por frame
        layout();
        long now = Util.getMillis();
        float dt = Visuals.dt();

        List<Station> list = ClientRadio.stations();
        int sel = ClientRadio.uiIndex();
        if (Float.isNaN(animIndex)) animIndex = Math.max(0, sel);
        // Animación del carrusel: acercamiento exponencial al índice elegido (igual de suave a cualquier FPS)
        animIndex += (Math.max(0, sel) - animIndex) * (1f - (float) Math.exp(-dt * 14f));

        Station cur = ClientRadio.uiStation();
        int accent = cur != null ? cur.color() : CyberTheme.CYAN;

        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(BassEffects.shakeX(), BassEffects.shakeY(), 0f); // temblor leve con los bajos

        drawBackdrop(g, accent);
        drawTopBar(g, mouseX, mouseY, accent);
        if (list.isEmpty()) {
            drawNoStations(g);
        } else {
            drawCards(g, list, now);
            drawStationInfo(g, cur, accent, now);
        }
        drawSpectrumBlock(g, accent, now);
        drawVolumeRow(g, mouseX, mouseY, accent);
        if (lyricsView.hasContent()) {
            lyricsView.draw(g, this.font, 0, this.height - 100, lyricsWidth(), 100, accent, dt, false);
        }
        drawHints(g);

        pose.popPose();
    }

    private void drawBackdrop(GuiGraphics g, int accent) {
        int w = this.width;
        int h = this.height;
        g.fillGradient(0, 0, w, topH + 8, argb(0.88f, CyberTheme.NIGHT), argb(0f, CyberTheme.NIGHT));
        int botTop = specY - 22;
        g.fillGradient(0, botTop, w, h, argb(0f, CyberTheme.NIGHT), argb(0.92f, CyberTheme.NIGHT));
        CyberDraw.scanlines(g, 0, 0, w, topH, 0.10f);
        CyberDraw.scanlines(g, 0, botTop, w, h - botTop, 0.10f);
        g.fill(0, 0, w, 1, argb(0.75f, accent));
        g.fill(0, h - 1, w, h, argb(0.75f, accent));
    }

    /** Indicador de sincronización (arriba a la izquierda), botón de recarga y errores de stations.json. */
    private void drawTopBar(GuiGraphics g, int mx, int my, int accent) {
        boolean synced = ClientRadio.isSynced();
        int col = argb(0.9f, synced ? CyberTheme.GREEN : CyberTheme.DIM);
        g.fill(8, 9, 13, 14, col);
        g.drawString(this.font, CyberDraw.text(synced ? "gui.cyberradio.synced" : "gui.cyberradio.local"), 17, 6, col, false);

        boolean hov = hit(mx, my, reloadX, reloadY, BTN, BTN);
        CyberDraw.button(g, this.font, reloadX, reloadY, BTN, BTN, CyberDraw.literal("R"), accent, hov, false);

        String err = ClientRadio.stationsError();
        if (!err.isEmpty()) {
            g.drawString(this.font, CyberDraw.fit(this.font, err, this.width - 60), 8, 17, argb(0.95f, CyberTheme.RED), false);
        }
    }

    private void drawNoStations(GuiGraphics g) {
        int cx = this.width / 2;
        CyberDraw.drawCenteredScaled(g, this.font, CyberDraw.text("gui.cyberradio.no_stations"), cx, cardTop + 20, 1.5f,
                argb(1f, CyberTheme.MAGENTA), 0f);
        Component hint = CyberDraw.fit(this.font, "config/cyberradio/stations.json", this.width - 40);
        g.drawString(this.font, hint, cx - this.font.width(hint) / 2, cardTop + 44, argb(0.9f, CyberTheme.TEXT), false);
    }

    // ---------------------------------------------------------------- tarjetas

    private void drawCards(GuiGraphics g, List<Station> list, long now) {
        // Primero las alejadas y después la activa, para que quede por encima
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < list.size(); i++) {
                float ad = Math.abs(i - animIndex);
                boolean near = ad < 0.5f;
                if ((pass == 0) == near) continue;
                float x = cardX(i);
                if (x < -cardW || x > this.width + cardW) continue;
                drawCard(g, list.get(i), x, cardCy(), cardScale(i), 1f - 0.5f * clamp01(ad / 1.5f), clamp01(1f - ad), now);
            }
        }
    }

    /**
     * @param act 0..1: cuánto de "activa" es la tarjeta (1 = centrada). Controla borde neón, resplandor y glitch.
     */
    private void drawCard(GuiGraphics g, Station s, float cx, int cy, float sc, float alpha, float act, long now) {
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(cx, (float) cy, 0f);
        pose.scale(sc, sc, 1f);

        int x0 = -cardW / 2;
        int y0 = -cardH / 2;
        int rgb = s.color();

        g.fill(x0, y0, x0 + cardW, y0 + cardH, argb(0.62f * alpha, CyberTheme.NIGHT));
        if (act > 0.01f) {
            g.fillGradient(x0, y0, x0 + cardW, y0 + cardH, argb(0.20f * act * alpha, rgb), argb(0.02f * alpha, rgb));
        }

        // Logo (con glitch solo en la tarjeta activa; los bajos aumentan la probabilidad)
        float gl = act > 0.5f ? CyberDraw.glitch(s.id().hashCode(), now, 0.07f + 0.5f * BassEffects.glow()) : 0f;
        LogoManager.Logo logo = LogoManager.get(s);
        CyberDraw.drawLogo(g, logo, -logoSize / 2, y0 + 6, logoSize, alpha, gl, now);

        // Nombre (se reduce si no cabe)
        Component name = CyberDraw.literal(s.name().toUpperCase(Locale.ROOT));
        int tw = this.font.width(name);
        float ts = Math.min(1f, (cardW - 6) / (float) Math.max(1, tw));
        int ny = y0 + 6 + logoSize + 7;
        pose.pushPose();
        pose.translate(0f, (float) ny, 0f);
        pose.scale(ts, ts, 1f);
        g.drawString(this.font, name, -tw / 2, 0, argb(alpha, act > 0.5f ? brighten(rgb, 0.3f) : CyberTheme.TEXT), false);
        pose.popPose();

        // Borde: neón con pulso (y brillo extra con los bajos) en la activa; fino y tenue en las demás
        if (act > 0.01f) {
            float pulse = 0.8f + 0.2f * (float) Math.sin(now / 180.0);
            CyberDraw.neonFrame(g, x0, y0, cardW, cardH, rgb, act * pulse + BassEffects.glow() * 0.35f);
        } else {
            CyberDraw.outline(g, x0, y0, cardW, cardH, 1, argb(0.25f * alpha, rgb));
        }

        // Punto rojo parpadeante: esta estación está sonando
        if (ClientRadio.isOnAir(s) && (now / 500) % 2 == 0) {
            g.fill(x0 + cardW - 9, y0 + 4, x0 + cardW - 4, y0 + 9, argb(alpha, CyberTheme.RED));
        }
        pose.popPose();
    }

    // ---------------------------------------------------------------- información de la estación

    private void drawStationInfo(GuiGraphics g, Station cur, int accent, long now) {
        if (cur == null) return;
        int cx = this.width / 2;

        float gl = CyberDraw.glitch(cur.id().hashCode() * 3L, now, 0.04f + 0.35f * BassEffects.glow());
        Component title = CyberDraw.literal(cur.name().toUpperCase(Locale.ROOT));
        float scale = cs > 0.8f ? 1.5f : 1.25f;
        int tw = Math.max(1, this.font.width(title));
        scale = Math.min(scale, (this.width - 60) / (float) tw);
        CyberDraw.drawCenteredScaled(g, this.font, title, cx, nameY, scale, argb(1f, brighten(accent, 0.3f)), gl);

        drawStatus(g, cur, accent, now);
        drawNowPlaying(g, now);
    }

    private void drawStatus(GuiGraphics g, Station cur, int accent, long now) {
        StreamStatus st = AudioManager.status();
        Component line;
        int color;
        float gl = 0f;
        boolean dot = false;
        if (!ClientRadio.uiEnabled()) {
            line = CyberDraw.text("gui.cyberradio.status.off");
            color = argb(0.75f, CyberTheme.DIM);
        } else if (st == StreamStatus.NO_SIGNAL) {
            line = CyberDraw.text("gui.cyberradio.no_signal");
            color = argb(1f, CyberTheme.RED);
            gl = 0.5f + 0.5f * CyberDraw.glitch(7, now, 0.5f);
        } else if (st == StreamStatus.PLAYING) {
            line = CyberDraw.text(cur.loop() ? "gui.cyberradio.status.loop" : "gui.cyberradio.status.live");
            color = argb(1f, accent);
            dot = true;
        } else if (st == StreamStatus.BUFFERING) {
            line = CyberDraw.text("gui.cyberradio.status.buffering");
            color = argb(0.9f, CyberTheme.TEXT);
        } else { // CONNECTING, o la radio está arrancando
            line = CyberDraw.text("gui.cyberradio.status.connecting", ".".repeat((int) ((now / 350) % 4)));
            color = argb(0.9f, CyberTheme.TEXT);
        }
        int cx = this.width / 2;
        if (dot && (now / 500) % 2 == 0) {
            int dx = cx - this.font.width(line) / 2 - 9;
            g.fill(dx, statusY + 2, dx + 5, statusY + 7, argb(1f, CyberTheme.RED));
        }
        CyberDraw.drawCenteredScaled(g, this.font, line, cx, statusY, 1f, color, gl);
    }

    /** Título de la canción (metadatos ICY); si es largo, se desplaza como un marquesina. */
    private void drawNowPlaying(GuiGraphics g, long now) {
        if (AudioManager.status() != StreamStatus.PLAYING) return;
        String np = AudioManager.nowPlaying();
        if (np == null || np.isBlank()) return;
        Component c = CyberDraw.literal(np);
        int maxW = Math.min(this.width - 40, 340);
        int tw = this.font.width(c);
        int cx = this.width / 2;
        int color = argb(0.9f, CyberTheme.TEXT);
        if (tw <= maxW) {
            g.drawString(this.font, c, cx - tw / 2, npY, color, false);
        } else {
            int x0 = cx - maxW / 2;
            g.enableScissor(x0, npY - 1, x0 + maxW, npY + 10);
            int off = (int) ((now / 28) % (tw + 36));
            g.drawString(this.font, c, x0 - off, npY, color, false);
            g.drawString(this.font, c, x0 - off + tw + 36, npY, color, false);
            g.disableScissor();
        }
    }

    // ---------------------------------------------------------------- zona inferior

    private void drawSpectrumBlock(GuiGraphics g, int accent, long now) {
        int px = blockX - 4;
        int py = specY - 4;
        int pw = blockW + 8;
        CyberDraw.panel(g, px, py, pw, specPanelH, accent, 1f);

        boolean noSignal = ClientRadio.uiEnabled() && AudioManager.status() == StreamStatus.NO_SIGNAL;
        if (noSignal) { // "SIN SEÑAL": estática + texto con glitch
            CyberDraw.noise(g, blockX, specY, blockW, specH, 0.38f, now);
            float gl = 0.5f + 0.5f * CyberDraw.glitch(5, now, 0.6f);
            CyberDraw.drawCenteredScaled(g, this.font, CyberDraw.text("gui.cyberradio.no_signal"), blockX + blockW / 2,
                    specY + specH / 2 - 8, 2f, argb(1f, CyberTheme.RED), gl);
            String d = AudioManager.detail();
            if (!d.isEmpty()) {
                Component dc = CyberDraw.fit(this.font, d, blockW - 8);
                g.drawString(this.font, dc, blockX + (blockW - this.font.width(dc)) / 2, specY + specH - 10,
                        argb(0.9f, CyberTheme.TEXT), false);
            }
        } else {
            SpectrumView.draw(g, blockX, specY, blockW, specH, BassEffects.glow(), true);
        }
        CyberDraw.scanlines(g, px, py, pw, specPanelH, 0.22f);
    }

    /** [-] ▮▮▮▮▯▯ [+]  75%  [ON/OFF] */
    private void drawVolumeRow(GuiGraphics g, int mx, int my, int accent) {
        int y = ctlY;
        CyberDraw.button(g, this.font, minusX, y, BTN, BTN, CyberDraw.literal("-"), accent, hit(mx, my, minusX, y, BTN, BTN), false);
        CyberDraw.button(g, this.font, plusX, y, BTN, BTN, CyberDraw.literal("+"), accent, hit(mx, my, plusX, y, BTN, BTN), false);

        int vol = ClientRadio.uiVolume();
        g.fill(barX - 2, y + 1, barX + barW + 2, y + BTN - 1, argb(0.55f, CyberTheme.NIGHT));
        CyberDraw.outline(g, barX - 2, y + 1, barW + 4, BTN - 2, 1, argb(0.35f, accent));
        int segs = Math.max(8, barW / 4);
        for (int i = 0; i < segs; i++) {
            int sx0 = barX + i * barW / segs;
            int sx1 = barX + (i + 1) * barW / segs - 1;
            boolean filled = (i + 0.5f) / segs <= vol / 100f;
            int c = CyberDraw.lerpRgb(CyberTheme.CYAN, CyberTheme.MAGENTA, i / (float) Math.max(1, segs - 1));
            g.fill(sx0, y + 3, sx1, y + BTN - 3, argb(filled ? 0.95f : 0.14f, c));
        }
        g.drawString(this.font, CyberDraw.literal(vol + "%"), pctX, y + 3, argb(1f, CyberTheme.TEXT), false);

        boolean on = ClientRadio.uiEnabled();
        CyberDraw.button(g, this.font, powerX, y, powerW, BTN, CyberDraw.text(on ? "gui.cyberradio.on" : "gui.cyberradio.off"),
                on ? accent : CyberTheme.DIM, hit(mx, my, powerX, y, powerW, BTN), on);
    }

    private void drawHints(GuiGraphics g) {
        Component hints = CyberDraw.fit(this.font, CyberDraw.text("gui.cyberradio.hints").getString(), this.width - 20);
        g.drawString(this.font, hints, (this.width - this.font.width(hints)) / 2, this.height - 11, argb(0.55f, CyberTheme.DIM), false);
    }

    // =====================================================================================
    //  Entrada
    // =====================================================================================

    private static boolean hit(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static int step() {
        return Config.VOLUME_STEP.get();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE || KeyBindings.OPEN.matches(keyCode, scanCode)) {
            this.onClose();
            return true;
        }
        switch (keyCode) {
            case GLFW.GLFW_KEY_LEFT -> ClientRadio.step(-1);
            case GLFW.GLFW_KEY_RIGHT -> ClientRadio.step(1);
            case GLFW.GLFW_KEY_UP -> ClientRadio.changeVolume(step());
            case GLFW.GLFW_KEY_DOWN -> ClientRadio.changeVolume(-step());
            case GLFW.GLFW_KEY_M -> ClientRadio.toggleEnabled();
            case GLFW.GLFW_KEY_R -> ClientRadio.reloadStations();
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> ClientRadio.retry();
            default -> {
                return super.keyPressed(keyCode, scanCode, modifiers);
            }
        }
        return true;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            if (hit(mx, my, reloadX, reloadY, BTN, BTN)) {
                ClientRadio.reloadStations();
                return true;
            }
            if (hit(mx, my, minusX, ctlY, BTN, BTN)) {
                ClientRadio.changeVolume(-step());
                return true;
            }
            if (hit(mx, my, plusX, ctlY, BTN, BTN)) {
                ClientRadio.changeVolume(step());
                return true;
            }
            if (hit(mx, my, powerX, ctlY, powerW, BTN)) {
                ClientRadio.toggleEnabled();
                return true;
            }
            if (hit(mx, my, barX - 2, ctlY, barW + 4, BTN)) {
                draggingVolume = true;
                setVolumeFromMouse(mx);
                return true;
            }
            List<Station> list = ClientRadio.stations();
            for (int i = 0; i < list.size(); i++) {
                float sc = cardScale(i);
                if (Math.abs(mx - cardX(i)) <= cardW * sc / 2f && Math.abs(my - cardCy()) <= cardH * sc / 2f) {
                    ClientRadio.selectIndex(i);
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (draggingVolume && button == 0) {
            setVolumeFromMouse(mx);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        draggingVolume = false;
        return super.mouseReleased(mx, my, button);
    }

    /** Rueda sobre las tarjetas: cambia de estación; en cualquier otro sitio: volumen. */
    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (scrollY == 0) return false;
        if (my < topH) ClientRadio.step(scrollY > 0 ? -1 : 1);
        else ClientRadio.changeVolume(scrollY > 0 ? step() : -step());
        return true;
    }

    private void setVolumeFromMouse(double mx) {
        float f = (float) ((mx - barX) / barW);
        ClientRadio.setVolume(Math.round(clamp01(f) * 100f));
    }
}
