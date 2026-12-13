package com.cyberradio;

/** Cuándo se dibuja el HUD compacto fuera del menú. */
public enum HudMode {
    /** Nunca: solo existe el menú (tecla I). */
    OFF,
    /** Espectro, volumen y letras solo con el menú abierto. */
    MENU_ONLY,
    /** HUD compacto siempre visible mientras la radio esté encendida. */
    ALWAYS
}
