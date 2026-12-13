package com.cyberradio.client;

import com.cyberradio.Config;
import com.cyberradio.CyberRadio;
import com.cyberradio.client.audio.FftAnalyzer;
import com.cyberradio.client.audio.JavaSoundSink;
import com.cyberradio.client.audio.StreamPlayer;
import com.cyberradio.client.audio.StreamStatus;
import com.cyberradio.client.lyrics.LyricsTrack;
import com.cyberradio.client.net.NetIO;
import com.cyberradio.station.Station;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Fachada de audio del cliente: arranca y para el {@link StreamPlayer}, aplica el volumen, calcula el
 * espectro (FFT) y mantiene la letra actual. Todo lo de render se llama desde el hilo principal.
 *
 * El audio sale por javax.sound (línea del sistema), independiente de OpenAL de Minecraft: no reemplaza ni
 * interrumpe los sonidos del juego, se mezcla con ellos.
 */
public final class AudioManager {
    private static final FftAnalyzer FFT = new FftAnalyzer();
    private static final float[] WINDOW = new float[FftAnalyzer.SIZE];
    private static final AtomicInteger LYRICS_GEN = new AtomicInteger();

    private static StreamPlayer player;
    private static String playerKey = "";
    private static volatile Station station;
    private static volatile StreamStatus status = StreamStatus.IDLE;
    private static volatile String detail = "";
    private static volatile String nowPlaying = "";
    private static volatile LyricsTrack lyrics = LyricsTrack.EMPTY;
    private static int volume = 60;
    private static float masterGain = 1f;

    private AudioManager() {}

    // =====================================================================================
    //  Control
    // =====================================================================================

    /**
     * Pone el audio en el estado deseado. Es idempotente: si ya suena esa estación no hace nada salvo ajustar el volumen.
     *
     * @param elapsedMs tiempo de sesión según el servidor (para saltar al punto común en estaciones "loop")
     */
    public static void apply(Station s, boolean enabled, int vol, long elapsedMs, boolean unknownStation) {
        station = s;
        volume = vol;
        if (!enabled || s == null) {
            stopPlayer();
            status = unknownStation ? StreamStatus.NO_SIGNAL : StreamStatus.IDLE;
            detail = unknownStation ? "estación desconocida" : "";
            nowPlaying = "";
            lyrics = LyricsTrack.EMPTY;
            return;
        }
        String key = s.id() + "|" + s.streamUrl() + "|" + s.loop();
        if (player != null && key.equals(playerKey) && player.isAlive()) {
            pushGain();
            return;
        }
        stopPlayer();
        startPlayer(s, key, elapsedMs);
    }

    /** Fuerza que la próxima llamada a apply() reconecte aunque sea la misma estación. */
    public static void invalidate() {
        playerKey = "";
    }

    public static void setVolume(int vol) {
        volume = vol;
        pushGain();
    }

    /** Para todo y deja el estado en reposo (al salir del mundo). */
    public static void shutdown() {
        stopPlayer();
        station = null;
        status = StreamStatus.IDLE;
        detail = "";
        nowPlaying = "";
        lyrics = LyricsTrack.EMPTY;
    }

    /** Tick del cliente: sigue el volumen general (Master) de Minecraft. */
    public static void tick() {
        float master = 1f;
        if (Config.FOLLOW_MASTER_VOLUME.get()) {
            master = Minecraft.getInstance().options.getSoundSourceVolume(SoundSource.MASTER);
        }
        if (master != masterGain) {
            masterGain = master;
            pushGain();
        }
    }

    private static float gain() {
        float v = volume / 100f;
        return v * v * masterGain; // curva cuadrática: el oído percibe el volumen de forma logarítmica
    }

    private static void pushGain() {
        StreamPlayer p = player;
        if (p != null) p.setGain(gain());
    }

    private static void startPlayer(Station s, String key, long elapsedMs) {
        status = StreamStatus.CONNECTING;
        detail = "";
        nowPlaying = "";
        lyrics = LyricsTrack.EMPTY;
        Events events = new Events();
        StreamPlayer p = new StreamPlayer(s.streamUrl(), s.loop(), s.durationSeconds() * 1000L, elapsedMs,
                gain(), events, new JavaSoundSink());
        events.owner = p;
        player = p;
        playerKey = key;
        p.start();
        if (s.hasLyrics() && !s.lyricsNeedTitle()) loadLyrics(s, "", "");
    }

    private static void stopPlayer() {
        StreamPlayer p = player;
        player = null;
        playerKey = "";
        if (p != null) p.stop();
        LYRICS_GEN.incrementAndGet(); // descarta cualquier descarga de letras en curso
    }

    // =====================================================================================
    //  Avisos del hilo del stream (se ignoran los de reproductores que ya no son el actual)
    // =====================================================================================

    private static final class Events implements StreamPlayer.Listener {
        volatile StreamPlayer owner;

        private boolean current() {
            return owner != null && owner == player;
        }

        @Override
        public void onStatus(StreamStatus s, String d) {
            if (!current()) return;
            status = s;
            detail = d;
        }

        @Override
        public void onTitle(String title) {
            if (!current()) return;
            nowPlaying = title;
            Station st = station;
            if (st != null && st.lyricsNeedTitle()) {
                lyrics = LyricsTrack.EMPTY; // la letra de la canción anterior ya no vale
                int cut = title.indexOf(" - ");
                String artist = cut > 0 ? title.substring(0, cut).trim() : "";
                String song = cut > 0 ? title.substring(cut + 3).trim() : title.trim();
                if (!song.isEmpty()) loadLyrics(st, artist, song);
            }
        }

        @Override
        public void onLog(String message) {
            CyberRadio.LOGGER.info("[stream] {}", message);
        }
    }

    private static void loadLyrics(Station s, String artist, String title) {
        final int gen = LYRICS_GEN.incrementAndGet();
        lyrics = LyricsTrack.EMPTY;
        NetIO.EXEC.execute(() -> {
            try {
                LyricsTrack t = LyricsLoader.load(s.lyricsUrl(), artist, title);
                if (gen == LYRICS_GEN.get()) lyrics = t;
                if (t.isEmpty()) CyberRadio.LOGGER.info("Letras de {} vacías o sin marcas de tiempo", s.id());
            } catch (IOException | RuntimeException e) {
                CyberRadio.LOGGER.warn("No se pudieron cargar las letras de {}: {}", s.id(), e.getMessage());
            }
        });
    }

    // =====================================================================================
    //  Análisis y lectura de estado (hilo de render)
    // =====================================================================================

    /** Calcula un frame de espectro de lo que suena AHORA MISMO. Si no suena nada, las barras caen. */
    public static void analyze(float dt, int bars, float sensitivity, long nowMs) {
        StreamPlayer p = player;
        if (p != null && p.status() == StreamStatus.PLAYING && p.copyWindow(WINDOW)) {
            FFT.analyze(WINDOW, p.sampleRate(), bars, dt, sensitivity, nowMs);
        } else {
            FFT.ensure(44100, bars);
            FFT.decay(dt);
        }
    }

    public static float[] bars() { return FFT.bars(); }

    public static float[] peaks() { return FFT.peaks(); }

    public static float bass() { return FFT.bass(); }

    public static boolean beat() { return FFT.beat(); }

    public static float beatStrength() { return FFT.beatStrength(); }

    public static StreamStatus status() { return status; }

    public static String detail() { return detail; }

    public static String nowPlaying() { return nowPlaying; }

    public static LyricsTrack lyrics() { return lyrics; }

    /** Posición actual en la canción (ms) para sincronizar la letra, con el ajuste fino de la estación. */
    public static long songTimeMs() {
        StreamPlayer p = player;
        Station s = station;
        if (p == null || s == null) return 0;
        return Math.max(0, p.songTimeMs() + s.lyricsOffsetMs());
    }
}
