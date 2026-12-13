package com.cyberradio;

import com.cyberradio.client.ClientEvents;
import com.cyberradio.client.KeyBindings;
import com.cyberradio.client.gui.EffectsLayer;
import com.cyberradio.client.gui.RadioHudLayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Clase principal SOLO CLIENTE (dist = CLIENT): en un servidor dedicado ni siquiera se carga.
 * Aquí se registra todo lo que usa clases de Minecraft cliente: configuración, teclas, capas del HUD y eventos.
 */
@Mod(value = CyberRadio.MODID, dist = Dist.CLIENT)
public class CyberRadioClient {

    public CyberRadioClient(IEventBus modEventBus, ModContainer container) {
        // Configuración del cliente + pantalla de configuración dentro del juego (Mods > CyberRadio > Configurar)
        container.registerConfig(ModConfig.Type.CLIENT, Config.SPEC);
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);

        // Bus del mod
        modEventBus.addListener(KeyBindings::onRegisterKeys);
        modEventBus.addListener(CyberRadioClient::onRegisterGuiLayers);

        // Bus de NeoForge (eventos de juego)
        NeoForge.EVENT_BUS.addListener(ClientEvents::onClientTick);
        NeoForge.EVENT_BUS.addListener(ClientEvents::onLoggingIn);
        NeoForge.EVENT_BUS.addListener(ClientEvents::onLoggingOut);
    }

    private static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
        // Efectos de bajos: DEBAJO de todo el HUD de vanilla (como una viñeta; no tapa hotbar ni vida)
        event.registerBelowAll(CyberRadio.id("bass_effects"), new EffectsLayer());
        // HUD compacto: debajo del chat para que el texto del chat siga siendo legible
        event.registerBelow(VanillaGuiLayers.CHAT, CyberRadio.id("hud"), new RadioHudLayer());
    }
}
