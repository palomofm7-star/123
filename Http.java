package com.cyberradio.client.net;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Cliente HTTP mínimo (solo java.base) pensado para streams de radio.
 *
 * - Usa HttpURLConnection porque permite un timeout de LECTURA: si una emisora se queda muda, la
 *   lectura falla sola y el reproductor muestra "SIN SEÑAL" y reconecta.
 * - Sigue redirecciones (incluido http -> https, que HttpURLConnection no hace por sí solo).
 * - Respaldo por socket directo: los servidores Shoutcast antiguos responden "ICY 200 OK" en lugar de
 *   "HTTP/1.x 200 OK" y HttpURLConnection los rechaza (devuelve código -1). En ese caso se repite la
 *   petición a mano y se entiende también esa cabecera.
 */
public final class Http {
    public static final String USER_AGENT = "CyberRadio/1.0 (Minecraft; NeoForge)";

    private Http() {}

    /** Respuesta abierta (cabeceras ya leídas, cuerpo sin consumir). */
    public interface Response {
        int code();

        /** Cabecera (sin distinguir mayúsculas) o null. */
        String header(String name);

        long contentLength();

        InputStream body() throws IOException;

        /** Cierra la conexión. Seguro desde cualquier hilo; desbloquea lecturas pendientes. */
        void disconnect();
    }

    /**
     * Abre una conexión siguiendo redirecciones.
     *
     * @param rangeStart si > 0 pide "Range: bytes=N-" (saltar a un punto del archivo)
     * @param wantIcy    si true pide metadatos ICY (título de la canción) al servidor
     */
    public static Response open(String url, long rangeStart, boolean wantIcy, String method, int readTimeoutMs) throws IOException {
        URI uri;
        try {
            uri = URI.create(url.trim());
        } catch (IllegalArgumentException e) {
            throw new IOException("URL inválida: " + url);
        }
        for (int hop = 0; hop < 6; hop++) {
            String scheme = uri.getScheme();
            if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
                throw new IOException("Solo se admiten URLs http(s): " + uri);
            }
            Response r = openOnce(uri, rangeStart, wantIcy, method, readTimeoutMs);
            int code = r.code();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = r.header("location");
                r.disconnect();
                if (loc == null) throw new IOException("Redirección sin Location");
                uri = uri.resolve(loc.trim());
                continue;
            }
            if (code != 200 && code != 206) {
                r.disconnect();
                throw new IOException("HTTP " + code);
            }
            return r;
        }
        throw new IOException("Demasiadas redirecciones");
    }

    private static Response openOnce(URI uri, long rangeStart, boolean wantIcy, String method, int readTimeoutMs) throws IOException {
        HttpURLConnection c = (HttpURLConnection) uri.toURL().openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(10_000);
        c.setReadTimeout(readTimeoutMs);
        c.setRequestMethod(method);
        c.setRequestProperty("User-Agent", USER_AGENT);
        c.setRequestProperty("Accept", "*/*");
        if (wantIcy) c.setRequestProperty("Icy-MetaData", "1");
        if (rangeStart > 0) c.setRequestProperty("Range", "bytes=" + rangeStart + "-");
        int code = c.getResponseCode();
        if (code == -1) { // línea de estado que no es HTTP (p. ej. "ICY 200 OK" de Shoutcast v1)
            c.disconnect();
            return rawOpen(uri, rangeStart, wantIcy, method, readTimeoutMs);
        }
        return new UrlResponse(c, code);
    }

    // =====================================================================================
    //  Implementación sobre HttpURLConnection
    // =====================================================================================

    private static final class UrlResponse implements Response {
        private final HttpURLConnection c;
        private final int code;

        UrlResponse(HttpURLConnection c, int code) {
            this.c = c;
            this.code = code;
        }

        @Override public int code() { return code; }
        @Override public String header(String name) { return c.getHeaderField(name); }
        @Override public long contentLength() { return c.getContentLengthLong(); }
        @Override public InputStream body() throws IOException { return c.getInputStream(); }
        @Override public void disconnect() { c.disconnect(); }
    }

    // =====================================================================================
    //  Respaldo por socket directo (entiende "ICY 200 OK")
    // =====================================================================================

    private static final class RawResponse implements Response {
        private final int code;
        private final Map<String, String> headers;
        private final InputStream in;
        private final Socket socket;

        RawResponse(int code, Map<String, String> headers, InputStream in, Socket socket) {
            this.code = code;
            this.headers = headers;
            this.in = in;
            this.socket = socket;
        }

        @Override public int code() { return code; }
        @Override public String header(String name) { return headers.get(name.toLowerCase(Locale.ROOT)); }

        @Override
        public long contentLength() {
            String v = header("content-length");
            try {
                return v == null ? -1 : Long.parseLong(v.trim());
            } catch (NumberFormatException e) {
                return -1;
            }
        }

        @Override public InputStream body() { return in; }

        @Override
        public void disconnect() {
            try {
                socket.close();
            } catch (IOException ignored) {
                // ya cerrado
            }
        }
    }

    private static Response rawOpen(URI uri, long rangeStart, boolean wantIcy, String method, int readTimeoutMs) throws IOException {
        boolean tls = "https".equalsIgnoreCase(uri.getScheme());
        String host = uri.getHost();
        if (host == null) throw new IOException("URL sin host: " + uri);
        int port = uri.getPort() > 0 ? uri.getPort() : (tls ? 443 : 80);

        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(host, port), 10_000);
            socket.setSoTimeout(readTimeoutMs);
            if (tls) {
                SSLSocket ssl = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(socket, host, port, true);
                ssl.setSoTimeout(readTimeoutMs);
                ssl.startHandshake();
                socket = ssl;
            }
            String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
            if (uri.getRawQuery() != null) path += "?" + uri.getRawQuery();
            StringBuilder req = new StringBuilder();
            req.append(method).append(' ').append(path).append(" HTTP/1.0\r\n"); // 1.0: evita "chunked"
            req.append("Host: ").append(host).append(uri.getPort() > 0 ? ":" + uri.getPort() : "").append("\r\n");
            req.append("User-Agent: ").append(USER_AGENT).append("\r\n");
            req.append("Accept: */*\r\n");
            if (wantIcy) req.append("Icy-MetaData: 1\r\n");
            if (rangeStart > 0) req.append("Range: bytes=").append(rangeStart).append("-\r\n");
            req.append("Connection: close\r\n\r\n");
            socket.getOutputStream().write(req.toString().getBytes(StandardCharsets.ISO_8859_1));
            socket.getOutputStream().flush();

            InputStream in = new BufferedInputStream(socket.getInputStream(), 8192);
            String status = readLine(in); // "ICY 200 OK" o "HTTP/1.0 200 OK"
            String[] parts = status.trim().split("\\s+");
            if (parts.length < 2) throw new IOException("Respuesta no válida: " + status);
            int code;
            try {
                code = Integer.parseInt(parts[1]);
            } catch (NumberFormatException e) {
                throw new IOException("Respuesta no válida: " + status);
            }
            Map<String, String> headers = new HashMap<>();
            String line;
            while (!(line = readLine(in)).isEmpty()) {
                int i = line.indexOf(':');
                if (i > 0) headers.putIfAbsent(line.substring(0, i).trim().toLowerCase(Locale.ROOT), line.substring(i + 1).trim());
            }
            return new RawResponse(code, headers, in, socket);
        } catch (IOException | RuntimeException e) {
            try {
                socket.close();
            } catch (IOException ignored) {
                // nada que cerrar
            }
            throw e;
        }
    }

    private static String readLine(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        int b;
        while ((b = in.read()) >= 0) {
            if (b == '\n') return sb.toString();
            if (b != '\r') sb.append((char) b);
            if (sb.length() > 8192) throw new IOException("Cabecera demasiado larga");
        }
        throw new EOFException("Conexión cerrada antes de terminar la respuesta");
    }

    // =====================================================================================
    //  Utilidades
    // =====================================================================================

    /** Descarga una respuesta pequeña (logo, letras) con un límite de tamaño. */
    public static byte[] getBytes(String url, int maxBytes) throws IOException {
        Response r = open(url, 0, false, "GET", 15_000);
        try (InputStream in = r.body()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) >= 0) {
                out.write(buf, 0, n);
                if (out.size() > maxBytes) throw new IOException("Respuesta demasiado grande");
            }
            return out.toByteArray();
        } finally {
            r.disconnect();
        }
    }

    public static String getString(String url, int maxBytes) throws IOException {
        return new String(getBytes(url, maxBytes), StandardCharsets.UTF_8);
    }

    /** Tamaño total del archivo (Content-Length) o -1 si el servidor no lo dice. */
    public static long contentLength(String url) throws IOException {
        try {
            Response r = open(url, 0, false, "HEAD", 10_000);
            try {
                return r.contentLength();
            } finally {
                r.disconnect();
            }
        } catch (IOException headFailed) { // algunos servidores no aceptan HEAD
            Response r = open(url, 0, false, "GET", 10_000);
            try {
                return r.contentLength();
            } finally {
                r.disconnect();
            }
        }
    }

    /** Bytes que ocupa la etiqueta ID3v2 al principio de un MP3 (0 si no hay). Sirve para calcular bien el salto. */
    public static long id3v2Size(String url) {
        try {
            Response r = open(url, 0, false, "GET", 10_000);
            try (InputStream in = r.body()) {
                byte[] h = in.readNBytes(10);
                if (h.length == 10 && h[0] == 'I' && h[1] == 'D' && h[2] == '3') {
                    return (((h[6] & 0x7F) << 21) | ((h[7] & 0x7F) << 14) | ((h[8] & 0x7F) << 7) | (h[9] & 0x7F)) + 10L;
                }
                return 0;
            } finally {
                r.disconnect();
            }
        } catch (IOException e) {
            return 0;
        }
    }
}
