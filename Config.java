package com.cyberradio;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Configuración del CLIENTE (config/cyberradio-client.toml). También aparece en Mods > CyberRadio > Configurar.
 * Las ESTACIONES no están aquí: viven en config/cyberradio/stations.json.
 *
 * Los valores se leen con .get() en el momento de usarlos (nunca en campos estáticos), porque no están
 * disponibles hasta que NeoForge carga el archivo.
 */
public final class Config {
    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();

    // ---------------------------------------------------------------- Interfaz
    public static final ModConfigSpec.EnumValue<HudMode> HUD_MODE = B
            .comment("Cuándo se muestra el HUD compacto (estación, espectro y letras) fuera del menú.",
                    "OFF = nunca | MENU_ONLY = solo con el menú abierto | ALWAYS = siempre mientras suene la radio")
            .translation("cyberradio.configuration.hudMode")
            .defineEnum("hudMode", HudMode.MENU_ONLY);

    public static final ModConfigSpec.IntValue VOLUME_STEP = B
            .comment("Cuánto cambia el volumen (0-100) con cada pulsación de +/- o de las flechas.")
            .translation("cyberradio.configuration.volumeStep")
            .defineInRange("volumeStep", 5, 1, 25);

    public static final ModConfigSpec.BooleanValue FOLLOW_MASTER_VOLUME = B
            .comment("Multiplica el volumen de la radio por el volumen general (Master) de Minecraft.")
            .translation("cyberradio.configuration.followMasterVolume")
            .define("followMasterVolume", true);

    public static final ModConfigSpec.BooleanValue CYBER_FONT = B
            .comment("Usa la tipografía futurista (Orbitron). Desactívalo si prefieres la fuente de Minecraft.")
            .translation("cyberradio.configuration.cyberFont")
            .define("cyberFont", true);

    public static final ModConfigSpec.IntValue SPECTRUM_BARS = B
            .comment("Número de barras del espectro de audio.")
            .translation("cyberradio.configuration.spectrumBars")
            .defineInRange("spectrumBars", 48, 16, 96);

    public static final ModConfigSpec.BooleanValue LYRICS_ENABLED = B
            .comment("Muestra el panel de letras (abajo a la izquierda) cuando la estación tiene letras.")
            .translation("cyberradio.configuration.lyricsEnabled")
            .define("lyricsEnabled", true);

    // ---------------------------------------------------------------- Efectos con los bajos
    public static final ModConfigSpec.BooleanValue EFFECTS_ENABLED;
    public static final ModConfigSpec.DoubleValue EFFECT_INTENSITY;
    public static final ModConfigSpec.DoubleValue BASS_SENSITIVITY;
    public static final ModConfigSpec.BooleanValue EFFECT_VIGNETTE;
    public static final ModConfigSpec.BooleanValue EFFECT_SHAKE;
    public static final ModConfigSpec.BooleanValue EFFECT_GLOW;
    public static final ModConfigSpec.BooleanValue EFFECT_PARTICLES;
    public static final ModConfigSpec.BooleanValue EFFECT_FLASH;

    static {
        B.push("effects");
        EFFECTS_ENABLED = B.comment("Activa los efectos visuales cuando suenan bajos fuertes.")
                .translation("cyberradio.configuration.effects.enabled")
                .define("enabled", true);
        EFFECT_INTENSITY = B.comment("Intensidad general de los efectos (0 = ninguna, 1 = normal, 2 = máxima).")
                .translation("cyberradio.configuration.effects.intensity")
                .defineInRange("intensity", 1.0, 0.0, 2.0);
        BASS_SENSITIVITY = B.comment("Sensibilidad de la detección de bajos (más alto = reacciona con golpes más suaves).")
                .translation("cyberradio.configuration.effects.bassSensitivity")
                .defineInRange("bassSensitivity", 1.0, 0.3, 2.5);
        EFFECT_VIGNETTE = B.comment("Pulso de viñeta de color en los bordes de la pantalla.")
                .translation("cyberradio.configuration.effects.vignette")
                .define("vignette", true);
        EFFECT_SHAKE = B.comment("Temblor leve del HUD y del menú de CyberRadio (no mueve la cámara).")
                .translation("cyberradio.configuration.effects.shake")
                .define("shake", true);
        EFFECT_GLOW = B.comment("Los bordes neón brillan más con cada golpe de bajo.")
                .translation("cyberradio.configuration.effects.glow")
                .define("glow", true);
        EFFECT_PARTICLES = B.comment("Partículas neón sutiles que suben desde el espectro.")
                .translation("cyberradio.configuration.effects.particles")
                .define("particles", true);
        EFFECT_FLASH = B.comment("Destello de pantalla en cada golpe. DESACTIVADO por defecto: los destellos pueden",
                        "afectar a personas sensibles a la luz (fotosensibilidad). Actívalo bajo tu responsabilidad.")
                .translation("cyberradio.configuration.effects.flash")
                .define("flash", false);
        B.pop();
    }

    // ---------------------------------------------------------------- Último estado (se guarda solo)
    public static final ModConfigSpec.ConfigValue<String> LAST_STATION;
    public static final ModConfigSpec.IntValue LAST_VOLUME;
    public static final ModConfigSpec.BooleanValue LAST_ENABLED;

    static {
        B.push("state");
        LAST_STATION = B.comment("Última estación elegida (se actualiza sola).")
                .define("lastStation", "");
        LAST_VOLUME = B.comment("Último volumen (0-100).")
                .defineInRange("lastVolume", 60, 0, 100);
        LAST_ENABLED = B.comment("Si la radio estaba encendida al salir; al entrar a un mundo se reanuda.")
                .define("lastEnabled", false);
        B.pop();
    }

    public static final ModConfigSpec SPEC = B.build();

    private Config() {}
}
