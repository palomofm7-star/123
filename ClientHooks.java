package com.cyberradio.client;

import com.cyberradio.network.RadioStatePayload;
import net.minecraft.client.Minecraft;

/**
 * Punto de entrada de los paquetes servidor -> cliente.
 * Está aparte de ModNetwork a propósito: esta clase referencia Minecraft (cliente) y solo se carga cuando
 * llega un paquete, es decir, nunca en un servidor dedicado.
 */
public final class ClientHooks {
    private ClientHooks() {}

    public static void onState(RadioStatePayload payload) {
        Minecraft.getInstance().execute(() -> ClientRadio.onServerState(payload));
    }
}
