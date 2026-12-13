package com.cyberradio.client.audio;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Quita los metadatos ICY (Icecast/Shoutcast) del flujo de audio.
 *
 * Si le pides al servidor "Icy-MetaData: 1", este responde con la cabecera "icy-metaint: N":
 * cada N bytes de audio inserta 1 byte de longitud (x16) y un bloque de texto con
 * "StreamTitle='Artista - Título';". Aquí se separan: el decodificador MP3 solo ve audio y el
 * título se entrega por el listener.
 */
public final class IcyInputStream extends FilterInputStream {

    public interface Listener {
        void onTitle(String streamTitle);
    }

    private static final Pattern TITLE = Pattern.compile("StreamTitle='(.*?)';", Pattern.DOTALL);

    private final int metaInt;
    private final Listener listener;
    private int untilMeta;
    private String lastTitle;

    public IcyInputStream(InputStream in, int metaInt, Listener listener) {
        super(in);
        this.metaInt = metaInt;
        this.listener = listener;
        this.untilMeta = metaInt;
    }

    @Override
    public int read() throws IOException {
        byte[] one = new byte[1];
        int n;
        do {
            n = read(one, 0, 1);
        } while (n == 0);
        return n < 0 ? -1 : (one[0] & 0xFF);
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException {
        if (len == 0) return 0;
        if (untilMeta == 0) {
            if (!readMetadataBlock()) return -1;
            untilMeta = metaInt;
        }
        int n = in.read(b, off, Math.min(len, untilMeta));
        if (n > 0) untilMeta -= n;
        return n;
    }

    @Override
    public long skip(long n) throws IOException {
        long done = 0;
        byte[] tmp = new byte[4096];
        while (done < n) {
            int r = read(tmp, 0, (int) Math.min(tmp.length, n - done));
            if (r < 0) break;
            done += r;
        }
        return done;
    }

    @Override
    public int available() throws IOException {
        return Math.min(in.available(), untilMeta);
    }

    @Override
    public boolean markSupported() {
        return false;
    }

    /** @return false si el stream terminó en mitad del bloque */
    private boolean readMetadataBlock() throws IOException {
        int lenByte = in.read();
        if (lenByte < 0) return false;
        int size = lenByte * 16;
        if (size == 0) return true; // sin cambios de metadatos
        byte[] buf = in.readNBytes(size);
        if (buf.length < size) return false;
        Matcher m = TITLE.matcher(decode(buf));
        if (m.find()) {
            String t = m.group(1).trim();
            if (!t.equals(lastTitle)) {
                lastTitle = t;
                listener.onTitle(t);
            }
        }
        return true;
    }

    /** Los metadatos ICY suelen venir en UTF-8 o en ISO-8859-1 según la emisora. */
    private static String decode(byte[] b) {
        int end = b.length;
        while (end > 0 && b[end - 1] == 0) end--;
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(b, 0, end)).toString();
        } catch (CharacterCodingException e) {
            return new String(b, 0, end, StandardCharsets.ISO_8859_1);
        }
    }
}
