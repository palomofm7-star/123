package com.cyberradio.network;

import com.cyberradio.client.ClientHooks;
import com.cyberradio.server.RadioServer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Registro de los paquetes (CustomPayload de NeoForge 1.21.1).
 *
 * - ".optional()": el mod funciona aunque el otro extremo no lo tenga. Con un servidor SIN el mod el cliente
 *   entra igualmente y usa el "modo local" (sin sincronización); un cliente sin el mod puede entrar a un
 *   servidor que sí lo tiene.
 * - Por defecto NeoForge ejecuta los manejadores en el hilo principal, así que no hace falta enqueueWork.
 * - El manejador del cliente vive en com.cyberradio.client.ClientHooks. Esa clase solo se carga cuando se
 *   ejecuta el manejador (en el cliente), por eso el servidor dedicado no intenta cargar clases del cliente.
 */
public final class ModNetwork {
    public static final String PROTOCOL_VERSION = "1";

    private ModNetwork() {}

    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL_VERSION).optional();

        // Cliente -> servidor
        registrar.playToServer(SelectStationPayload.TYPE, SelectStationPayload.CODEC,
                (payload, context) -> RadioServer.onSelect(context.player(), payload.stationId()));
        registrar.playToServer(SetVolumePayload.TYPE, SetVolumePayload.CODEC,
                (payload, context) -> RadioServer.onVolume(context.player(), payload.volume()));
        registrar.playToServer(SetEnabledPayload.TYPE, SetEnabledPayload.CODEC,
                (payload, context) -> RadioServer.onEnabled(context.player(), payload.enabled()));

        // Servidor -> cliente
        registrar.playToClient(RadioStatePayload.TYPE, RadioStatePayload.CODEC,
                (payload, context) -> ClientHooks.onState(payload));
    }
}
