package com.cyberradio.client.gui;

import com.cyberradio.CyberRadio;
import net.minecraft.resources.ResourceLocation;

/** Paleta y recursos gráficos del tema cyberpunk. */
public final class CyberTheme {
    // Colores RGB (el alfa se añade al dibujar con CyberDraw.argb)
    public static final int CYAN = 0x00F0FF;
    public static final int MAGENTA = 0xFF2D95;
    public static final int PURPLE = 0xB26BFF;
    public static final int NIGHT = 0x05060F;
    public static final int WHITE = 0xFFFFFF;
    public static final int RED = 0xFF3355;
    public static final int GREEN = 0x39FF88;
    public static final int TEXT = 0xC8D4E6;
    public static final int DIM = 0x7F8AA3;

    /** Fuente futurista: assets/cyberradio/font/cyber.json (Orbitron + respaldo a la fuente de Minecraft). */
    public static final ResourceLocation FONT = CyberRadio.id("cyber");

    public static final ResourceLocation TEX_SCANLINES = CyberRadio.id("textures/gui/hud/scanlines.png");
    public static final ResourceLocation TEX_VIGNETTE = CyberRadio.id("textures/gui/hud/vignette.png");
    public static final ResourceLocation TEX_NOISE = CyberRadio.id("textures/gui/hud/noise.png");
    public static final ResourceLocation TEX_DEFAULT_LOGO = CyberRadio.id("textures/gui/stations/default.png");

    // Tamaños (en píxeles) de esas texturas
    public static final int LOGO_TEX_SIZE = 128;
    public static final int VIGNETTE_TEX_SIZE = 128;
    public static final int NOISE_TEX_SIZE = 64;
    public static final int SCANLINE_TEX_SIZE = 4;

    private CyberTheme() {}
}
