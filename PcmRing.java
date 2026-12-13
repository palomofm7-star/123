package com.cyberradio.client.audio;

import java.util.Arrays;

/**
 * Búfer circular con las últimas muestras PCM en MONO.
 *
 * El hilo de audio escribe lo que decodifica; el hilo de render lee una ventana terminada en la
 * posición que REALMENTE está sonando ahora (no en la que se acaba de decodificar). Así el espectro
 * va a la par del oído aunque la tarjeta de sonido tenga 0,5 s de búfer.
 * Un solo escritor y un solo lector: basta con un campo volatile.
 */
public final class PcmRing {
    private final float[] buf;
    private final int mask;
    private volatile long writePos;

    public PcmRing(int sizePowerOfTwo) {
        if (Integer.bitCount(sizePowerOfTwo) != 1) throw new IllegalArgumentException("El tamaño debe ser potencia de 2");
        this.buf = new float[sizePowerOfTwo];
        this.mask = sizePowerOfTwo - 1;
    }

    /** Añade audio intercalado (L,R,L,R...) convertido a mono y normalizado a [-1, 1]. */
    public void writeInterleaved(short[] pcm, int len, int channels) {
        long pos = writePos;
        if (channels <= 1) {
            for (int i = 0; i < len; i++) buf[(int) (pos++ & mask)] = pcm[i] / 32768f;
        } else {
            for (int i = 0; i + channels <= len; i += channels) {
                float s = 0;
                for (int c = 0; c < channels; c++) s += pcm[i + c];
                buf[(int) (pos++ & mask)] = s / (channels * 32768f);
            }
        }
        writePos = pos;
    }

    public long writePos() {
        return writePos;
    }

    /** Copia out.length muestras que terminan en endPos (exclusivo). false si aún no hay audio. */
    public boolean readWindow(long endPos, float[] out) {
        long wp = writePos;
        if (endPos > wp) endPos = wp;
        if (endPos <= 0) {
            Arrays.fill(out, 0f);
            return false;
        }
        long start = endPos - out.length;
        long oldest = wp - buf.length;
        for (int i = 0; i < out.length; i++) {
            long p = start + i;
            out[i] = (p < 0 || p < oldest) ? 0f : buf[(int) (p & mask)];
        }
        return true;
    }
}
