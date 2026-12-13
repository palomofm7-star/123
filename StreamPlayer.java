package com.cyberradio.client.audio;

import com.cyberradio.client.net.Http;
import com.cyberradio.client.net.NetIO;
import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.JavaLayerException;
import javazoom.jl.decoder.SampleBuffer;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Reproduce UNA estación en un hilo propio (nunca bloquea el render ni el tick del juego).
 *
 * Cadena de audio:
 *   HTTP(S)  ->  [IcyInputStream: quita metadatos]  ->  BufferedInputStream  ->  JLayer (MP3 -> PCM)
 *            ->  PcmRing (mono, SIN volumen, alimenta el FFT)
 *            ->  ganancia  ->  AudioSink (tarjeta de sonido)
 *
 * Modos:
 *  - LIVE (por defecto): radio en directo. Todos los oyentes reciben el mismo flujo en vivo.
 *  - LOOP: un archivo MP3 finito que se repite. El servidor de Minecraft da un reloj común
 *    ("hace X ms que empezó la sesión") y el cliente salta a ese punto del archivo (HTTP Range),
 *    de modo que todos oyen la misma parte de la canción, y las letras LRC quedan alineadas.
 *
 * Si el stream cae: estado NO_SIGNAL y reintento automático con espera creciente (2, 4, 8, 16, 30 s).
 */
public final class StreamPlayer implements Runnable {

    /** Avisos hacia quien controla el reproductor. Se llaman desde el hilo del stream. */
    public interface Listener {
        void onStatus(StreamStatus status, String detail);

        void onTitle(String title);

        void onLog(String message);
    }

    private static final int PREBUFFER_MS = 300;
    private static final int READ_TIMEOUT_MS = 15_000;
    private static final int MAX_CONSECUTIVE_DECODE_ERRORS = 50;

    private final String url;
    private final boolean loop;
    private final long durationMs;
    private final Listener listener;
    private final AudioSink sink;
    private final PcmRing ring = new PcmRing(1 << 17); // ≈ 3 s a 44,1 kHz

    private volatile boolean stopped;
    private volatile StreamStatus status = StreamStatus.IDLE;
    private volatile String detail = "";
    private volatile Http.Response conn;
    private Thread thread;

    // --- ganancia (el volumen del jugador se aplica aquí, sobre el PCM) ---
    private volatile float targetGain;
    private float curGain;

    // --- reloj de reproducción ---
    private volatile int sampleRate = 44100;
    private volatile long framesWritten;      // acumulado, nunca se reinicia
    private volatile long songStartFrame;     // frame (de framesWritten) en que "empieza" la canción
    private volatile long songStartOffsetMs;  // posición de la canción en ese frame
    private volatile String nowPlaying = "";

    // --- estado interno del hilo ---
    private long pendingElapsedMs;
    private int sinkRate;
    private boolean sinkStarted;
    private long framesSinceOpen;
    private boolean runPlayed;

    /**
     * @param loop       modo archivo en bucle (si false: radio en directo)
     * @param durationMs duración del archivo en modo loop (0 = desconocida: sin salto, se empieza por el principio)
     * @param elapsedMs  tiempo transcurrido de la sesión según el servidor (solo modo loop)
     */
    public StreamPlayer(String url, boolean loop, long durationMs, long elapsedMs, float initialGain,
                        Listener listener, AudioSink sink) {
        this.url = url;
        this.loop = loop;
        this.durationMs = durationMs;
        this.pendingElapsedMs = Math.max(0, elapsedMs);
        this.targetGain = initialGain;
        this.listener = listener;
        this.sink = sink;
    }

    // =====================================================================================
    //  Control (se llama desde el hilo principal)
    // =====================================================================================

    public void start() {
        thread = new Thread(this, "CyberRadio-Stream");
        thread.setDaemon(true);
        thread.start();
    }

    /** Para el stream. No bloquea: el sonido se corta al instante y las conexiones se cierran en segundo plano. */
    public void stop() {
        stopped = true;
        sink.silence();
        Http.Response c = conn;
        if (c != null) NetIO.EXEC.execute(c::disconnect); // disconnect() puede tardar (TLS): fuera del hilo principal
        Thread t = thread;
        if (t != null) t.interrupt();
    }

    public void setGain(float gain) {
        this.targetGain = gain;
    }

    // =====================================================================================
    //  Lectura de estado (para la interfaz)
    // =====================================================================================

    public StreamStatus status() { return status; }

    public String detail() { return detail; }

    public String nowPlaying() { return nowPlaying; }

    public int sampleRate() { return sampleRate; }

    public boolean isAlive() { return thread != null && thread.isAlive(); }

    /** Frames que YA han sonado (descontando lo que aún está en el búfer de la tarjeta de sonido). */
    public long playedFrames() {
        return Math.max(0, framesWritten - sink.bufferedFrames());
    }

    /** Ventana de FFT terminada justo en lo que está sonando ahora. */
    public boolean copyWindow(float[] dst) {
        return ring.readWindow(playedFrames(), dst);
    }

    /** Posición actual dentro de la canción (ms), base del reloj de letras. */
    public long songTimeMs() {
        long rate = Math.max(1, sampleRate);
        long sinceStart = Math.max(0, playedFrames() - songStartFrame);
        return songStartOffsetMs + sinceStart * 1000L / rate;
    }

    // =====================================================================================
    //  Hilo del stream
    // =====================================================================================

    @Override
    public void run() {
        int attempt = 0;
        try {
            while (!stopped) {
                try {
                    setStatus(StreamStatus.CONNECTING, "");
                    runPlayed = false;
                    boolean played = runOnce();
                    if (stopped) break;
                    if (played) attempt = 0;
                    if (loop && played) continue; // fin del archivo: volver a empezar sin avisar de error
                    throw new IOException(played ? "el stream se cortó" : "el stream no contiene audio");
                } catch (LinkageError fatal) { // p. ej. falta javax.sound en este Java: reintentar no sirve
                    Throwable root = fatal.getCause() != null ? fatal.getCause() : fatal;
                    listener.onLog("Audio no disponible en este entorno: " + fatal + " <- " + root);
                    setStatus(StreamStatus.NO_SIGNAL, "audio no disponible");
                    return;
                } catch (UnsupportedOperationException unsupported) { // formato no soportado: reintentar no sirve
                    String msg = unsupported.getMessage();
                    listener.onLog(msg);
                    setStatus(StreamStatus.NO_SIGNAL, msg);
                    return;
                } catch (Exception e) {
                    if (stopped) break;
                    if (runPlayed) attempt = 0; // venía sonando: el corte es nuevo, empezar la espera desde cero
                    String msg = describe(e);
                    long wait = Math.min(30_000L, 2_000L << Math.min(attempt, 4));
                    setStatus(StreamStatus.NO_SIGNAL, msg);
                    listener.onLog("Sin señal (" + msg + "). Reintento en " + (wait / 1000) + " s");
                    closeSink();
                    sleepInterruptibly(wait);
                    attempt++;
                }
            }
        } finally {
            closeSink();
            if (stopped) setStatus(StreamStatus.IDLE, "");
        }
    }

    /** Una conexión completa. @return true si llegó a sonar al menos un frame. */
    private boolean runOnce() throws Exception {
        // 1) Modo loop: calcular a qué byte del archivo saltar para coincidir con el resto de jugadores
        long seekMs = 0;
        long rangeStart = 0;
        if (loop && durationMs > 0 && pendingElapsedMs > 1500) {
            long total = Http.contentLength(url);
            if (total > 0) {
                long audioStart = Http.id3v2Size(url); // la etiqueta ID3 (con carátula) no es audio
                long audioLen = Math.max(1, total - audioStart);
                seekMs = pendingElapsedMs % durationMs;
                rangeStart = audioStart + (long) ((double) seekMs / durationMs * audioLen);
                listener.onLog("Modo loop: salto a " + seekMs + " ms (byte " + rangeStart + " de " + total + ")");
            }
        }
        pendingElapsedMs = 0; // las repeticiones siguientes empiezan por el principio

        // 2) Conectar (resolviendo listas .pls/.m3u y rechazando formatos que no sean MP3)
        Http.Response c = openStream(rangeStart);
        if (stopped) {
            c.disconnect();
            return false;
        }
        if (rangeStart > 0 && c.code() != 206) {
            listener.onLog("El servidor no admite Range: se reproduce desde el principio");
            seekMs = 0;
        }
        int metaInt = parseInt(c.header("icy-metaint"));
        InputStream raw = c.body();
        InputStream in = metaInt > 0 ? new IcyInputStream(raw, metaInt, this::onIcyTitle) : raw;
        in = new BufferedInputStream(in, 64 * 1024);

        // 3) Decodificar y reproducir
        Bitstream bs = new Bitstream(in);
        Decoder dec = new Decoder();
        byte[] out = new byte[1152 * 4];
        long decoded = 0;
        int errors = 0;
        boolean clockSet = false;
        try {
            while (!stopped) {
                short[] pcm;
                int len;
                int ch;
                int freq;
                try {
                    Header h = bs.readFrame();
                    if (h == null) break; // fin del stream
                    SampleBuffer sb = (SampleBuffer) dec.decodeFrame(h, bs);
                    pcm = sb.getBuffer();
                    len = sb.getBufferLength();
                    ch = Math.max(1, sb.getChannelCount());
                    freq = sb.getSampleFrequency();
                    bs.closeFrame();
                    errors = 0;
                } catch (JavaLayerException e) {
                    Throwable cause = e.getException() != null ? e.getException() : e.getCause();
                    if (cause instanceof IOException io) throw io; // red caída o timeout: no es un frame corrupto
                    if (++errors > MAX_CONSECUTIVE_DECODE_ERRORS) {
                        throw new IOException("no se pudo decodificar el audio (¿es MP3? AAC, Ogg y HLS no están soportados)", e);
                    }
                    try {
                        bs.closeFrame();
                    } catch (RuntimeException ignored) {
                        // sin frame abierto
                    }
                    continue; // frame corrupto: saltarlo
                }
                if (len <= 0) continue;
                int frames = len / ch;

                // Abrir la salida al conocer la frecuencia real del stream
                if (sinkRate != freq) {
                    sink.open(freq);
                    sinkRate = freq;
                    sinkStarted = false;
                    framesSinceOpen = 0;
                    sampleRate = freq;
                }
                if (!clockSet) {
                    songStartFrame = framesWritten;
                    songStartOffsetMs = seekMs;
                    clockSet = true;
                }

                // Mono sin volumen -> anillo del FFT
                ring.writeInterleaved(pcm, len, ch);

                // Estéreo 16-bit little-endian con ganancia suavizada (evita "clics" al mover el volumen)
                curGain += (targetGain - curGain) * 0.3f;
                if (Math.abs(targetGain - curGain) < 0.0005f) curGain = targetGain;
                float g = curGain;
                if (out.length < frames * 4) out = new byte[frames * 4];
                for (int i = 0, o = 0; i < frames; i++) {
                    int l = pcm[i * ch];
                    int r = ch > 1 ? pcm[i * ch + 1] : l;
                    int sl = clip(l * g);
                    int sr = clip(r * g);
                    out[o++] = (byte) sl;
                    out[o++] = (byte) (sl >> 8);
                    out[o++] = (byte) sr;
                    out[o++] = (byte) (sr >> 8);
                }
                sink.write(out, 0, frames * 4);
                framesWritten += frames;
                framesSinceOpen += frames;
                decoded++;
                runPlayed = true;

                // Pre-búfer: no empezar a sonar hasta tener ~300 ms (evita cortes al inicio)
                if (!sinkStarted) {
                    if (framesSinceOpen >= (long) freq * PREBUFFER_MS / 1000) {
                        sink.start();
                        sinkStarted = true;
                        setStatus(StreamStatus.PLAYING, "");
                    } else {
                        setStatus(StreamStatus.BUFFERING, "");
                    }
                } else if (status != StreamStatus.PLAYING) {
                    setStatus(StreamStatus.PLAYING, "");
                }
            }
        } finally {
            try {
                bs.close();
            } catch (Exception ignored) {
                // ya cerrado
            }
            c.disconnect();
            conn = null;
        }
        return decoded > 0;
    }

    /**
     * Abre la URL de la estación. Si resulta ser una lista de reproducción (.pls / .m3u, muy habitual en las webs
     * de las radios) la lee y abre la primera URL que contenga. Si el servidor anuncia un formato que no sabemos
     * decodificar (AAC, Ogg, HLS, una página web...) falla de inmediato con un mensaje claro.
     */
    private Http.Response openStream(long rangeStart) throws IOException {
        String target = url;
        for (int depth = 0; depth < 3; depth++) {
            Http.Response r = Http.open(target, rangeStart, true, "GET", READ_TIMEOUT_MS);
            conn = r;
            if (stopped) {
                r.disconnect();
                throw new IOException("detenido");
            }
            String ct = r.header("content-type");
            ct = ct == null ? "" : ct.toLowerCase(Locale.ROOT);
            if (isPlaylist(ct, target)) {
                String body;
                try (InputStream in = r.body()) {
                    body = new String(in.readNBytes(32 * 1024), StandardCharsets.UTF_8);
                } finally {
                    r.disconnect();
                }
                if (body.contains("#EXT-X-")) {
                    throw new UnsupportedOperationException("HLS (.m3u8) no está soportado: usa un stream MP3 directo");
                }
                String next = firstEntry(body);
                if (next == null) throw new IOException("la lista de reproducción no contiene ninguna URL");
                try {
                    target = URI.create(target).resolve(next).toString();
                } catch (IllegalArgumentException e) {
                    throw new IOException("URL inválida en la lista de reproducción: " + next);
                }
                listener.onLog("Lista de reproducción -> " + target);
                continue;
            }
            if (isUnsupported(ct)) {
                r.disconnect();
                throw new UnsupportedOperationException("formato no soportado (" + ct + "): solo MP3");
            }
            return r;
        }
        throw new IOException("demasiadas listas de reproducción anidadas");
    }

    private static boolean isPlaylist(String contentType, String url) {
        if (contentType.contains("scpls") || contentType.contains("mpegurl") || contentType.contains("pls+xml")) return true;
        String path = url.toLowerCase(Locale.ROOT);
        int q = path.indexOf('?');
        if (q >= 0) path = path.substring(0, q);
        return path.endsWith(".pls") || path.endsWith(".m3u") || path.endsWith(".m3u8");
    }

    private static boolean isUnsupported(String ct) {
        return ct.contains("aac") || ct.contains("ogg") || ct.contains("opus") || ct.contains("flac") || ct.contains("wav")
                || ct.contains("mp4") || ct.startsWith("video/") || ct.contains("text/html");
    }

    /** Primera URL de un .pls ("File1=...") o de un .m3u (una URL por línea). */
    private static String firstEntry(String body) {
        for (String raw : body.split("\\R")) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("[")) continue;
            String lower = line.toLowerCase(Locale.ROOT);
            int eq = line.indexOf('=');
            if (lower.startsWith("file") && eq > 0) return line.substring(eq + 1).strip();
            if (lower.contains("://") || eq < 0) return line;
        }
        return null;
    }

    private void onIcyTitle(String title) {
        nowPlaying = title;
        if (!loop) { // en modo loop las letras siguen la posición del archivo, no los metadatos
            songStartFrame = framesWritten;
            songStartOffsetMs = 0;
        }
        listener.onTitle(title);
    }

    // =====================================================================================
    //  Utilidades
    // =====================================================================================

    private void setStatus(StreamStatus s, String d) {
        if (status == s && detail.equals(d)) return;
        status = s;
        detail = d;
        listener.onStatus(s, d);
    }

    private void closeSink() {
        sink.close();
        sinkRate = 0;
        sinkStarted = false;
    }

    private void sleepInterruptibly(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            // stop() despierta al hilo; el bucle principal comprueba "stopped"
        }
    }

    private static int clip(float v) {
        int i = Math.round(v);
        return i > 32767 ? 32767 : (i < -32768 ? -32768 : i);
    }

    private static int parseInt(String s) {
        if (s == null) return 0;
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String describe(Exception e) {
        if (e instanceof SocketTimeoutException) return "tiempo de espera agotado";
        if (e instanceof UnknownHostException) return "servidor desconocido: " + e.getMessage();
        String m = e.getMessage();
        return (m == null || m.isBlank()) ? e.getClass().getSimpleName() : m;
    }
}
