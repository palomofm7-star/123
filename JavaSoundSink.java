package com.cyberradio.client.audio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;

/**
 * Salida real de audio con javax.sound.sampled.
 *
 * Es una línea de audio del sistema operativo, INDEPENDIENTE del OpenAL de Minecraft:
 * no sustituye ningún sonido del juego, se mezcla con ellos a nivel de sistema.
 */
public final class JavaSoundSink implements AudioSink {
    private volatile SourceDataLine line;

    @Override
    public void open(int sampleRate) throws LineUnavailableException {
        close();
        AudioFormat fmt = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, sampleRate, 16, 2, 4, sampleRate, false);
        DataLine.Info info = new DataLine.Info(SourceDataLine.class, fmt);
        SourceDataLine l = (SourceDataLine) AudioSystem.getLine(info);
        l.open(fmt, (sampleRate / 2) * 4); // búfer de 0,5 s (múltiplo de 4 bytes = 1 frame)
        this.line = l;
    }

    @Override
    public void start() {
        SourceDataLine l = line;
        if (l != null) l.start();
    }

    @Override
    public void write(byte[] data, int off, int len) {
        SourceDataLine l = line;
        if (l == null) return;
        int done = 0;
        while (done < len) {
            int n = l.write(data, off + done, len - done);
            if (n <= 0) break; // línea parada o cerrada: no insistir
            done += n;
        }
    }

    @Override
    public long bufferedFrames() {
        SourceDataLine l = line;
        if (l == null) return 0;
        return Math.max(0, (l.getBufferSize() - l.available()) / 4);
    }

    @Override
    public void silence() {
        SourceDataLine l = line;
        if (l != null) {
            l.stop();
            l.flush();
        }
    }

    @Override
    public void close() {
        SourceDataLine l = line;
        line = null;
        if (l != null) {
            try {
                l.stop();
                l.flush();
                l.close();
            } catch (RuntimeException ignored) {
                // ya estaba cerrada
            }
        }
    }
}
