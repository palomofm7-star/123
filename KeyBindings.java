package com.cyberradio.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

/**
 * Teclas del mod (se cambian en Opciones > Controles > CyberRadio).
 * Solo "Abrir menú" tiene tecla por defecto (I); las demás vienen sin asignar para no chocar con otros mods.
 */
public final class KeyBindings {
    public static final String CATEGORY = "key.categories.cyberradio";

    public static final KeyMapping OPEN = key("key.cyberradio.open", GLFW.GLFW_KEY_I);
    public static final KeyMapping TOGGLE = key("key.cyberradio.toggle", GLFW.GLFW_KEY_UNKNOWN);
    public static final KeyMapping NEXT = key("key.cyberradio.next", GLFW.GLFW_KEY_UNKNOWN);
    public static final KeyMapping PREVIOUS = key("key.cyberradio.previous", GLFW.GLFW_KEY_UNKNOWN);
    public static final KeyMapping VOLUME_UP = key("key.cyberradio.volume_up", GLFW.GLFW_KEY_UNKNOWN);
    public static final KeyMapping VOLUME_DOWN = key("key.cyberradio.volume_down", GLFW.GLFW_KEY_UNKNOWN);

    private KeyBindings() {}

    /** IN_GAME: solo actúan con el juego en primer plano (no mientras escribes en el chat o en un inventario). */
    private static KeyMapping key(String name, int code) {
        return new KeyMapping(name, KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, code, CATEGORY);
    }

    public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        event.register(OPEN);
        event.register(TOGGLE);
        event.register(NEXT);
        event.register(PREVIOUS);
        event.register(VOLUME_UP);
        event.register(VOLUME_DOWN);
    }
}
