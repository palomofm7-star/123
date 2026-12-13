package com.cyberradio.client.audio;

/**
 * Analizador de espectro (FFT radix-2 propia, sin librerías) y detector de bajos.
 *
 * Entrada: {@link #SIZE} muestras mono normalizadas a [-1, 1].
 * Salida: barras 0..1 con escala logarítmica de frecuencia y de amplitud (dB), con suavizado
 * de subida rápida y caída lenta, marcadores de pico, nivel de graves y detección de "golpes" de bajo.
 *
 * Solo se usa desde el hilo de render (un único hilo), por eso no hay sincronización.
 */
public final class FftAnalyzer {
    public static final int SIZE = 2048;
    private static final int HALF = SIZE / 2;

    private final float[] window = new float[SIZE];
    private final float[] re = new float[SIZE];
    private final float[] im = new float[SIZE];
    private final float[] cosT = new float[HALF];
    private final float[] sinT = new float[HALF];
    private final int[] rev = new int[SIZE];
    private final float[] mag = new float[HALF + 1];

    private float[] bars = new float[0];
    private float[] peaks = new float[0];
    private float[] edgeHz = new float[1];
    private float[] tiltDb = new float[0];
    private int builtBars = -1;
    private int builtRate = -1;

    private float bass;
    private float bassAvg;
    private float beatStrength;
    private boolean beat;
    private boolean armed = true; // histéresis: un solo golpe por pico de energía
    private long lastBeatMs;

    public FftAnalyzer() {
        for (int i = 0; i < SIZE; i++) {
            window[i] = (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * i / (SIZE - 1))); // ventana de Hann
        }
        for (int i = 0; i < HALF; i++) {
            cosT[i] = (float) Math.cos(2 * Math.PI * i / SIZE);
            sinT[i] = (float) Math.sin(2 * Math.PI * i / SIZE);
        }
        int bits = Integer.numberOfTrailingZeros(SIZE);
        for (int i = 0; i < SIZE; i++) rev[i] = Integer.reverse(i) >>> (32 - bits);
    }

    /**
     * Calcula un nuevo frame de análisis.
     *
     * @param pcm         SIZE muestras mono
     * @param sampleRate  frecuencia de muestreo del stream
     * @param barCount    número de barras a producir
     * @param dt          segundos desde el frame anterior (para el suavizado)
     * @param sensitivity sensibilidad de la detección de bajos (1.0 = normal)
     * @param nowMs       reloj en milisegundos
     */
    public void analyze(float[] pcm, int sampleRate, int barCount, float dt, float sensitivity, long nowMs) {
        rebuild(sampleRate, barCount);
        for (int i = 0; i < SIZE; i++) {
            re[i] = pcm[i] * window[i];
            im[i] = 0f;
        }
        fft();
        float norm = 4f / SIZE; // con ventana de Hann, una senoide de amplitud A da un pico ≈ A
        for (int k = 0; k <= HALF; k++) {
            mag[k] = (float) Math.sqrt(re[k] * re[k] + im[k] * im[k]) * norm;
        }

        float binHz = (float) sampleRate / SIZE;
        for (int i = 0; i < builtBars; i++) {
            float f0 = edgeHz[i];
            float f1 = edgeHz[i + 1];
            int lo = (int) Math.ceil(f0 / binHz);
            int hi = (int) Math.floor(f1 / binHz);
            float v;
            if (hi < lo) { // banda más estrecha que un bin de la FFT: interpolar entre bins vecinos
                float pos = (f0 + f1) * 0.5f / binHz;
                int i0 = Math.min(HALF - 1, (int) pos);
                float fr = pos - i0;
                v = mag[i0] * (1f - fr) + mag[i0 + 1] * fr;
            } else {
                float m = 0f;
                for (int k = Math.max(1, lo); k <= Math.min(HALF - 1, hi); k++) {
                    if (mag[k] > m) m = mag[k];
                }
                v = m;
            }
            float db = 20f * (float) Math.log10(Math.max(v, 1e-7f)) + tiltDb[i];
            float target = clamp01((db + 74f) / 68f);
            float cur = bars[i];
            if (target > cur) cur += (target - cur) * Math.min(1f, dt * 28f); // ataque rápido
            else cur = Math.max(target, cur - dt * 1.6f);                      // caída lenta
            bars[i] = cur;
            peaks[i] = Math.max(cur, peaks[i] - dt * 0.45f);
        }

        // --- Graves (30–150 Hz) y detección de golpes ---
        int b0 = Math.max(1, (int) Math.ceil(30f / binHz));
        int b1 = Math.min(HALF - 1, (int) Math.floor(150f / binHz));
        double e = 0;
        int cnt = 0;
        for (int k = b0; k <= b1; k++) {
            e += (double) mag[k] * mag[k];
            cnt++;
        }
        float amp = cnt > 0 ? (float) Math.sqrt(e / cnt) : 0f;
        float bassNow = clamp01((20f * (float) Math.log10(Math.max(amp, 1e-7f)) + 58f) / 52f);

        bassAvg += (bassNow - bassAvg) * Math.min(1f, dt * 2.2f); // media móvil ≈ 0,45 s
        float thr = 0.10f / Math.max(0.25f, sensitivity);
        beat = false;
        boolean above = bassNow > 0.35f && bassNow > bassAvg + thr;
        if (above && armed && nowMs - lastBeatMs > 160) {
            beat = true;
            armed = false; // no volver a disparar mientras la energía del mismo golpe siga decayendo
            lastBeatMs = nowMs;
        } else if (!above && bassNow < bassAvg + thr * 0.3f) {
            armed = true;  // la energía bajó cerca de la media: listo para el siguiente golpe
        }
        beatStrength = clamp01((bassNow - bassAvg) / 0.35f);
        bass += (bassNow - bass) * Math.min(1f, dt * 20f);
    }

    /** Prepara el número de barras (para dibujar una línea plana antes de que suene nada). */
    public void ensure(int sampleRate, int barCount) {
        rebuild(sampleRate, barCount);
    }

    /** Sin señal: las barras caen hasta cero. */
    public void decay(float dt) {
        for (int i = 0; i < bars.length; i++) {
            bars[i] = Math.max(0f, bars[i] - dt * 1.5f);
            peaks[i] = Math.max(bars[i], peaks[i] - dt * 0.6f);
        }
        bass = Math.max(0f, bass - dt * 2f);
        bassAvg = Math.max(0f, bassAvg - dt);
        beat = false;
        beatStrength = 0f;
    }

    public float[] bars() { return bars; }
    public float[] peaks() { return peaks; }
    /** Nivel suavizado de graves, 0..1. */
    public float bass() { return bass; }
    /** true solo en el frame en que se detecta un golpe de bajo. */
    public boolean beat() { return beat; }
    /** Fuerza del último golpe, 0..1. */
    public float beatStrength() { return beatStrength; }

    public float centerHz(int bar) {
        return (float) Math.sqrt(edgeHz[bar] * edgeHz[bar + 1]);
    }

    private void rebuild(int rate, int n) {
        if (n == builtBars && rate == builtRate) return;
        builtBars = n;
        builtRate = rate;
        bars = new float[n];
        peaks = new float[n];
        edgeHz = new float[n + 1];
        tiltDb = new float[n];
        float fMin = 45f;
        float fMax = Math.min(16000f, rate * 0.46f);
        for (int i = 0; i <= n; i++) edgeHz[i] = (float) (fMin * Math.pow(fMax / fMin, i / (double) n));
        for (int i = 0; i < n; i++) {
            // La música cae ~3 dB por octava; se compensa para que los agudos también se vean
            float fc = (float) Math.sqrt(edgeHz[i] * edgeHz[i + 1]);
            tiltDb[i] = Math.max(0f, 3f * (float) (Math.log(fc / 180f) / Math.log(2)));
        }
    }

    /** FFT iterativa Cooley–Tukey, en el sitio sobre re/im. */
    private void fft() {
        for (int i = 0; i < SIZE; i++) {
            int j = rev[i];
            if (j > i) {
                float t = re[i]; re[i] = re[j]; re[j] = t;
                t = im[i]; im[i] = im[j]; im[j] = t;
            }
        }
        for (int len = 2; len <= SIZE; len <<= 1) {
            int half = len >> 1;
            int step = SIZE / len;
            for (int i = 0; i < SIZE; i += len) {
                for (int j = 0, k = 0; j < half; j++, k += step) {
                    float wr = cosT[k];
                    float wi = -sinT[k];
                    int a = i + j;
                    int b = a + half;
                    float xr = re[b] * wr - im[b] * wi;
                    float xi = re[b] * wi + im[b] * wr;
                    re[b] = re[a] - xr;
                    im[b] = im[a] - xi;
                    re[a] += xr;
                    im[a] += xi;
                }
            }
        }
    }

    private static float clamp01(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }
}
