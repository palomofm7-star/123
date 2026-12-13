package com.cyberradio.server;

import com.cyberradio.network.RadioStatePayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Estado de la radio en el SERVIDOR (también en el servidor integrado de un mundo de un jugador).
 *
 * Diseño: cada jugador elige su propia estación (estado por jugador), y el servidor lleva una SESIÓN por
 * estación: el instante en que se sintonizó el primer oyente. Todos los que escuchan la misma estación
 * reciben ese mismo instante (reloj del servidor), así que:
 *   - en estaciones "loop" (archivo en bucle) saltan al mismo punto de la canción y las letras coinciden;
 *   - en radios en directo ya oyen lo mismo por naturaleza, y la sesión sirve para alinear las letras.
 * El servidor NO retransmite audio: cada cliente lo descarga directamente de la URL de la estación.
 *
 * Seguridad: el servidor no confía en el cliente; valida el id con una expresión regular, limita el volumen
 * a 0-100 y descarta peticiones repetidas a más de ~12 por segundo y tipo.
 * El estado vive en memoria (se pierde al reiniciar el servidor; el cliente reenvía el suyo al entrar).
 */
public final class RadioServer {
    private static final Pattern ID = Pattern.compile("^[a-z0-9_-]{1,32}$");
    private static final long MIN_INTERVAL_MS = 80;

    private static final Map<UUID, PlayerRadio> PLAYERS = new HashMap<>();
    private static final Map<String, Session> SESSIONS = new HashMap<>();

    private static final class PlayerRadio {
        String station = "";
        int volume = 60;
        boolean enabled;
        long lastSelectMs;
        long lastVolumeMs;
        long lastEnabledMs;
    }

    private static final class Session {
        final long startMs;
        final Set<UUID> listeners = new HashSet<>();

        Session(long startMs) {
            this.startMs = startMs;
        }
    }

    private RadioServer() {}

    // ------------------------------------------------------------------ ciclo de vida

    public static synchronized void onLogin(ServerPlayer player) {
        PlayerRadio r = new PlayerRadio();
        PLAYERS.put(player.getUUID(), r);
        sendState(player, r);
    }

    public static synchronized void onLogout(ServerPlayer player) {
        PlayerRadio r = PLAYERS.remove(player.getUUID());
        if (r != null) leave(player.getUUID(), r.station);
    }

    public static synchronized void onStopped() {
        PLAYERS.clear();
        SESSIONS.clear();
    }

    // ------------------------------------------------------------------ peticiones de los clientes

    public static synchronized void onSelect(Player player, String stationId) {
        if (!(player instanceof ServerPlayer sp)) return;
        PlayerRadio r = state(sp);
        long now = System.currentTimeMillis();
        String id = stationId == null ? "" : stationId.trim();
        boolean tooFast = now - r.lastSelectMs < MIN_INTERVAL_MS;
        r.lastSelectMs = now;
        if (tooFast || (!id.isEmpty() && !ID.matcher(id).matches())) {
            sendState(sp, r); // petición descartada: se reenvía el estado real para que la UI no se desincronice
            return;
        }
        setStation(sp.getUUID(), r, id, r.enabled);
        sendState(sp, r);
    }

    public static synchronized void onVolume(Player player, int volume) {
        if (!(player instanceof ServerPlayer sp)) return;
        PlayerRadio r = state(sp);
        long now = System.currentTimeMillis();
        boolean tooFast = now - r.lastVolumeMs < MIN_INTERVAL_MS;
        r.lastVolumeMs = now;
        if (!tooFast) r.volume = Math.max(0, Math.min(100, volume));
        sendState(sp, r);
    }

    public static synchronized void onEnabled(Player player, boolean enabled) {
        if (!(player instanceof ServerPlayer sp)) return;
        PlayerRadio r = state(sp);
        long now = System.currentTimeMillis();
        boolean tooFast = now - r.lastEnabledMs < MIN_INTERVAL_MS;
        r.lastEnabledMs = now;
        if (!tooFast) setStation(sp.getUUID(), r, r.station, enabled);
        sendState(sp, r);
    }

    // ------------------------------------------------------------------ internos

    private static PlayerRadio state(ServerPlayer sp) {
        return PLAYERS.computeIfAbsent(sp.getUUID(), k -> new PlayerRadio());
    }

    /** Cambia estación/encendido y actualiza a qué sesiones pertenece el jugador. Solo cuenta como oyente quien está encendido. */
    private static void setStation(UUID id, PlayerRadio r, String station, boolean enabled) {
        if (r.enabled) leave(id, r.station);
        r.station = station;
        r.enabled = enabled;
        if (r.enabled && !r.station.isEmpty()) {
            SESSIONS.computeIfAbsent(r.station, s -> new Session(System.currentTimeMillis())).listeners.add(id);
        }
    }

    private static void leave(UUID id, String station) {
        if (station == null || station.isEmpty()) return;
        Session s = SESSIONS.get(station);
        if (s == null) return;
        s.listeners.remove(id);
        if (s.listeners.isEmpty()) SESSIONS.remove(station); // sin oyentes: la próxima sesión empezará de cero
    }

    private static void sendState(ServerPlayer sp, PlayerRadio r) {
        if (!sp.connection.hasChannel(RadioStatePayload.TYPE.id())) return; // cliente sin el mod: no se le envía nada
        Session s = (r.enabled && !r.station.isEmpty()) ? SESSIONS.get(r.station) : null;
        long start = s != null ? s.startMs : 0L;
        PacketDistributor.sendToPlayer(sp, new RadioStatePayload(r.station, r.volume, r.enabled, start, System.currentTimeMillis()));
    }
}
