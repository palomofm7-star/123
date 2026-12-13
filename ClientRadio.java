package com.cyberradio.client;

import com.cyberradio.Config;
import com.cyberradio.CyberRadio;
import com.cyberradio.client.gui.LogoManager;
import com.cyberradio.network.RadioStatePayload;
import com.cyberradio.network.SelectStationPayload;
import com.cyberradio.network.SetEnabledPayload;
import com.cyberradio.network.SetVolumePayload;
import com.cyberradio.station.Station;
import com.cyberradio.station.StationRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * Controlador de la radio en el cliente: une la interfaz, la red y el audio.
 *
 * Hay DOS estados:
 *  - CONFIRMADO: lo que dice el servidor (o, en modo local, lo último aplicado). De él depende el audio.
 *  - DE INTERFAZ ("ui..."): lo que muestra el menú. Cambia al instante al pulsar (así las flechas responden
 *    sin esperar a la red) y se vuelve a alinear con el confirmado cuando llega la respuesta del servidor.
 *    Si el servidor no responde en 3 s, o rechaza el cambio, la interfaz vuelve al estado real.
 *
 * Las peticiones se agrupan ("debounce"): si el jugador recorre 10 estaciones seguidas, solo se envía la última
 * (así no se abren 10 conexiones de audio).
 *
 * Servidor sin el mod => "modo local": se aplica todo directamente, sin sincronización entre jugadores.
 */
public final class ClientRadio {
    private static final long STATION_DEBOUNCE_MS = 180;
    private static final long VOLUME_DEBOUNCE_MS = 120;
    private static final long PENDING_TIMEOUT_MS = 3000;

    private static List<Station> stations = List.of();
    private static boolean loaded;
    private static boolean synced;

    // ---- estado confirmado ----
    private static String stationId = "";
    private static boolean enabled;
    private static long sessionStartMs;   // reloj del servidor
    private static long clockOffsetMs;    // reloj del servidor - reloj local

    // ---- estado de la interfaz ----
    private static String uiStationId = "";
    private static int uiVolume = 60;
    private static boolean uiEnabled;

    // ---- envíos pendientes ----
    private static long stationSendAt = -1;
    private static long volumeSendAt = -1;
    private static long enabledSendAt = -1;
    private static long stationPendingSince = -1;
    private static long volumePendingSince = -1;
    private static long enabledPendingSince = -1;
    private static int confirmedVolume = 60;

    private ClientRadio() {}

    // =====================================================================================
    //  Estaciones
    // =====================================================================================

    public static void ensureLoaded() {
        if (!loaded) reloadStations();
    }

    /** Vuelve a leer config/cyberradio/stations.json (tecla R en el menú). */
    public static void reloadStations() {
        StationRegistry.load();
        stations = StationRegistry.all();
        loaded = true;
        LogoManager.clear();
        if (!stations.isEmpty() && StationRegistry.byId(uiStationId) == null) uiStationId = stations.get(0).id();
        applyAudio();
    }

    public static List<Station> stations() { return stations; }

    public static String stationsError() { return StationRegistry.lastError(); }

    /** true si el servidor tiene el mod (estado sincronizado); false = modo local. */
    public static boolean isSynced() { return synced; }

    public static int uiIndex() { return StationRegistry.indexOf(uiStationId); }

    public static Station uiStation() { return StationRegistry.byId(uiStationId); }

    public static Station confirmedStation() { return StationRegistry.byId(stationId); }

    public static int uiVolume() { return uiVolume; }

    public static boolean uiEnabled() { return uiEnabled; }

    /** La estación está sonando ahora (para el indicador "EN EL AIRE" de la tarjeta). */
    public static boolean isOnAir(Station s) { return enabled && s.id().equals(stationId); }

    // =====================================================================================
    //  Acciones del jugador
    // =====================================================================================

    public static void selectIndex(int index) {
        if (stations.isEmpty()) return;
        int n = stations.size();
        String id = stations.get(((index % n) + n) % n).id();
        long now = System.currentTimeMillis();
        if (!id.equals(uiStationId)) {
            uiStationId = id;
            stationSendAt = now + STATION_DEBOUNCE_MS;
            stationPendingSince = -1;
        }
        if (!uiEnabled) { // sintonizar una estación enciende la radio, como en una radio de verdad
            uiEnabled = true;
            enabledSendAt = now + STATION_DEBOUNCE_MS;
            enabledPendingSince = -1;
        }
    }

    /** Siguiente (+1) o anterior (-1), dando la vuelta al llegar al final. */
    public static void step(int delta) {
        int i = uiIndex();
        selectIndex(i < 0 ? 0 : i + delta);
    }

    public static void changeVolume(int delta) {
        setVolume(uiVolume + delta);
    }

    public static void setVolume(int v) {
        v = Math.max(0, Math.min(100, v));
        if (v == uiVolume) return;
        uiVolume = v;
        volumeSendAt = System.currentTimeMillis() + VOLUME_DEBOUNCE_MS;
        volumePendingSince = -1;
        AudioManager.setVolume(v); // el volumen es personal: se oye al instante
    }

    public static void toggleEnabled() {
        setEnabled(!uiEnabled);
    }

    public static void setEnabled(boolean on) {
        if (on == uiEnabled) return;
        uiEnabled = on;
        enabledSendAt = System.currentTimeMillis();
        enabledPendingSince = -1;
    }

    /** Fuerza una reconexión inmediata (Enter en el menú), por ejemplo tras "SIN SEÑAL". */
    public static void retry() {
        AudioManager.invalidate();
        applyAudio();
    }

    // =====================================================================================
    //  Ciclo de vida
    // =====================================================================================

    /** Al entrar a un mundo o servidor. */
    public static void onJoin() {
        reloadStations();
        ClientPacketListener conn = Minecraft.getInstance().getConnection();
        synced = conn != null && conn.hasChannel(SelectStationPayload.TYPE.id());

        String last = Config.LAST_STATION.get();
        boolean lastExists = StationRegistry.byId(last) != null;
        uiStationId = lastExists ? last : (stations.isEmpty() ? "" : stations.get(0).id());
        uiVolume = Config.LAST_VOLUME.get();
        uiEnabled = Config.LAST_ENABLED.get() && lastExists;

        stationId = "";
        enabled = false;
        sessionStartMs = 0;
        clockOffsetMs = 0;
        confirmedVolume = uiVolume;
        stationSendAt = volumeSendAt = enabledSendAt = -1;
        stationPendingSince = volumePendingSince = enabledPendingSince = -1;

        // Se envían las preferencias de inmediato; el servidor contesta con el estado real.
        if (!uiStationId.isEmpty()) flushStation();
        flushVolume();
        flushEnabled();
    }

    /** Al salir del mundo: guarda las preferencias y corta el audio. */
    public static void onLeave() {
        persist();
        AudioManager.shutdown();
        synced = false;
        stationId = "";
        enabled = false;
        sessionStartMs = 0;
        stationSendAt = volumeSendAt = enabledSendAt = -1;
        stationPendingSince = volumePendingSince = enabledPendingSince = -1;
    }

    /** Guarda estación, volumen y encendido en el .toml del cliente para la próxima vez. */
    public static void persist() {
        if (!loaded) return;
        try {
            Config.LAST_STATION.set(uiStationId);
            Config.LAST_VOLUME.set(uiVolume);
            Config.LAST_ENABLED.set(uiEnabled);
            Config.SPEC.save();
        } catch (RuntimeException e) {
            CyberRadio.LOGGER.warn("No se pudo guardar la configuración de CyberRadio: {}", e.getMessage());
        }
    }

    /** 20 veces por segundo (tick del cliente): envía los cambios agrupados y vigila las confirmaciones. */
    public static void tick() {
        if (!loaded) return;
        long now = System.currentTimeMillis();
        if (stationSendAt >= 0 && now >= stationSendAt) flushStation();
        if (enabledSendAt >= 0 && now >= enabledSendAt) flushEnabled();
        if (volumeSendAt >= 0 && now >= volumeSendAt) flushVolume();

        // El servidor no confirmó a tiempo: la interfaz vuelve al estado real
        if (stationPendingSince >= 0 && now - stationPendingSince > PENDING_TIMEOUT_MS) {
            stationPendingSince = -1;
            if (!stationId.isEmpty()) uiStationId = stationId;
        }
        if (volumePendingSince >= 0 && now - volumePendingSince > PENDING_TIMEOUT_MS) {
            volumePendingSince = -1;
            uiVolume = confirmedVolume;
            AudioManager.setVolume(uiVolume);
        }
        if (enabledPendingSince >= 0 && now - enabledPendingSince > PENDING_TIMEOUT_MS) {
            enabledPendingSince = -1;
            uiEnabled = enabled;
        }
    }

    // =====================================================================================
    //  Red
    // =====================================================================================

    private static void flushStation() {
        stationSendAt = -1;
        if (synced) {
            stationPendingSince = System.currentTimeMillis();
            PacketDistributor.sendToServer(new SelectStationPayload(uiStationId));
        } else { // modo local
            stationPendingSince = -1;
            stationId = uiStationId;
            sessionStartMs = System.currentTimeMillis();
            clockOffsetMs = 0;
            applyAudio();
        }
    }

    private static void flushEnabled() {
        enabledSendAt = -1;
        if (synced) {
            enabledPendingSince = System.currentTimeMillis();
            PacketDistributor.sendToServer(new SetEnabledPayload(uiEnabled));
        } else {
            enabledPendingSince = -1;
            enabled = uiEnabled;
            if (enabled) {
                sessionStartMs = System.currentTimeMillis();
                clockOffsetMs = 0;
            }
            applyAudio();
        }
    }

    private static void flushVolume() {
        volumeSendAt = -1;
        if (synced) {
            volumePendingSince = System.currentTimeMillis();
            PacketDistributor.sendToServer(new SetVolumePayload(uiVolume));
        } else {
            volumePendingSince = -1;
            confirmedVolume = uiVolume;
        }
    }

    /** Llega el estado real desde el servidor: la interfaz lo refleja salvo que el jugador esté a medio cambio. */
    public static void onServerState(RadioStatePayload p) {
        clockOffsetMs = p.serverNowMs() - System.currentTimeMillis();
        stationId = p.stationId();
        enabled = p.enabled();
        sessionStartMs = p.sessionStartMs();
        confirmedVolume = p.volume();

        boolean stationBusy = stationSendAt >= 0 || (stationPendingSince >= 0 && !stationId.equals(uiStationId));
        if (!stationBusy) {
            stationPendingSince = -1;
            if (!stationId.isEmpty()) uiStationId = stationId;
        }
        boolean volumeBusy = volumeSendAt >= 0 || (volumePendingSince >= 0 && confirmedVolume != uiVolume);
        if (!volumeBusy) {
            volumePendingSince = -1;
            uiVolume = confirmedVolume;
        }
        boolean enabledBusy = enabledSendAt >= 0 || (enabledPendingSince >= 0 && enabled != uiEnabled);
        if (!enabledBusy) {
            enabledPendingSince = -1;
            uiEnabled = enabled;
        }
        applyAudio();
    }

    /** Traduce el estado confirmado a una orden para el gestor de audio. */
    private static void applyAudio() {
        Station s = StationRegistry.byId(stationId);
        long elapsed = sessionStartMs > 0 ? Math.max(0, System.currentTimeMillis() + clockOffsetMs - sessionStartMs) : 0;
        boolean unknown = enabled && !stationId.isEmpty() && s == null;
        AudioManager.apply(s, enabled, uiVolume, elapsed, unknown);
    }
}
