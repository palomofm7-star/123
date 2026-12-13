package com.cyberradio;

import com.cyberradio.network.ModNetwork;
import com.cyberradio.server.RadioServer;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.slf4j.Logger;

/**
 * Clase principal COMÚN (se carga en cliente y en servidor dedicado).
 *
 * Aquí solo va lo que existe en ambos lados: registro de paquetes y estado del servidor.
 * Todo lo que toca Minecraft cliente (pantallas, audio, teclas) está en {@link CyberRadioClient}
 * y en el paquete com.cyberradio.client, que NUNCA se referencia desde clases comunes
 * (salvo dentro de lambdas que solo se ejecutan en el cliente, ver ModNetwork).
 */
@Mod(CyberRadio.MODID)
public class CyberRadio {
    public static final String MODID = "cyberradio";
    public static final Logger LOGGER = LogUtils.getLogger();

    public CyberRadio(IEventBus modEventBus) {
        // Paquetes de red (bus del mod)
        modEventBus.addListener(ModNetwork::onRegisterPayloads);
        // Eventos de juego (bus de NeoForge), válidos también en el servidor integrado de un mundo local
        NeoForge.EVENT_BUS.addListener(CyberRadio::onPlayerLogin);
        NeoForge.EVENT_BUS.addListener(CyberRadio::onPlayerLogout);
        NeoForge.EVENT_BUS.addListener(CyberRadio::onServerStopped);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }

    private static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) RadioServer.onLogin(player);
    }

    private static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) RadioServer.onLogout(player);
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        RadioServer.onStopped();
    }
}
