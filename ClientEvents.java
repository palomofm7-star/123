package com.cyberradio.client;

import com.cyberradio.Config;
import com.cyberradio.client.gui.RadioScreen;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Eventos del juego (bus de NeoForge) que usa el cliente. */
public final class ClientEvents {
    private ClientEvents() {}

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        ClientRadio.tick();
        AudioManager.tick();

        while (KeyBindings.OPEN.consumeClick()) {
            if (mc.screen == null) mc.setScreen(new RadioScreen());
        }
        while (KeyBindings.TOGGLE.consumeClick()) ClientRadio.toggleEnabled();
        while (KeyBindings.NEXT.consumeClick()) ClientRadio.step(1);
        while (KeyBindings.PREVIOUS.consumeClick()) ClientRadio.step(-1);
        while (KeyBindings.VOLUME_UP.consumeClick()) ClientRadio.changeVolume(Config.VOLUME_STEP.get());
        while (KeyBindings.VOLUME_DOWN.consumeClick()) ClientRadio.changeVolume(-Config.VOLUME_STEP.get());
    }

    public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        ClientRadio.onJoin();
    }

    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientRadio.onLeave();
    }
}
