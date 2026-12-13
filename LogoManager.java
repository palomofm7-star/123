package com.cyberradio.client.gui;

import com.cyberradio.CyberRadio;
import com.cyberradio.client.net.Http;
import com.cyberradio.client.net.NetIO;
import com.cyberradio.station.Station;
import com.cyberradio.station.StationRegistry;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Logos de las estaciones. Tres orígenes (campo "logoUrl" de stations.json):
 *   "builtin:nombre"  -> assets/cyberradio/textures/gui/stations/nombre.png (incluidos en el mod)
 *   "file:ruta.png"   -> archivo dentro de config/cyberradio/ (no se permite salir de esa carpeta)
 *   "https://..."     -> se descarga en segundo plano
 * Los logos externos se reescalan a 128x128 (manteniendo la proporción, con fondo transparente) y se registran
 * como textura dinámica en el hilo principal. Mientras cargan, o si fallan, se usa un logo genérico.
 */
public final class LogoManager {
    public record Logo(ResourceLocation texture, int size) {}

    private static final int SIZE = CyberTheme.LOGO_TEX_SIZE;
    private static final Logo DEFAULT = new Logo(CyberTheme.TEX_DEFAULT_LOGO, SIZE);
    private static final Map<String, Logo> CACHE = new ConcurrentHashMap<>();
    private static final Set<String> LOADING = ConcurrentHashMap.newKeySet();
    private static final Set<ResourceLocation> DYNAMIC = ConcurrentHashMap.newKeySet();
    private static int counter;

    private LogoManager() {}

    public static Logo get(Station s) {
        String url = s.logoUrl();
        if (url == null || url.isBlank()) return DEFAULT;
        String key = s.id() + "|" + url;
        Logo cached = CACHE.get(key);
        if (cached != null) return cached;

        if (url.startsWith("builtin:")) {
            ResourceLocation rl = CyberRadio.id("textures/gui/stations/" + url.substring(8).trim().toLowerCase(Locale.ROOT) + ".png");
            Logo l = Minecraft.getInstance().getResourceManager().getResource(rl).isPresent() ? new Logo(rl, SIZE) : DEFAULT;
            CACHE.put(key, l);
            return l;
        }
        if (LOADING.add(key)) NetIO.EXEC.execute(() -> load(key, s));
        return DEFAULT;
    }

    /** Libera las texturas dinámicas (al recargar stations.json o salir). */
    public static void clear() {
        Minecraft mc = Minecraft.getInstance();
        for (ResourceLocation id : DYNAMIC) mc.getTextureManager().release(id);
        DYNAMIC.clear();
        CACHE.clear();
        LOADING.clear();
    }

    // =====================================================================================

    private static void load(String key, Station s) {
        try {
            String url = s.logoUrl();
            byte[] bytes;
            if (url.startsWith("file:")) {
                Path base = StationRegistry.configDir().toAbsolutePath().normalize();
                Path file = base.resolve(url.substring(5).trim()).normalize();
                if (!file.startsWith(base)) throw new IOException("la ruta debe estar dentro de config/cyberradio");
                bytes = Files.readAllBytes(file);
            } else {
                bytes = Http.getBytes(url, 4 * 1024 * 1024);
            }
            byte[] png = toSquarePng(bytes);
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> { // las texturas se crean en el hilo principal (el de OpenGL)
                try {
                    NativeImage img = NativeImage.read(new ByteArrayInputStream(png));
                    ResourceLocation id = CyberRadio.id("logo/" + (counter++) + "_" + s.id());
                    mc.getTextureManager().register(id, new DynamicTexture(img));
                    DYNAMIC.add(id);
                    CACHE.put(key, new Logo(id, SIZE));
                } catch (Exception e) {
                    fail(key, s, e);
                } finally {
                    LOADING.remove(key);
                }
            });
        } catch (IOException | RuntimeException e) {
            fail(key, s, e);
            LOADING.remove(key);
        }
    }

    private static void fail(String key, Station s, Exception e) {
        CyberRadio.LOGGER.warn("No se pudo cargar el logo de {}: {}", s.id(), e.getMessage());
        CACHE.put(key, DEFAULT); // no reintentar en cada frame
    }

    /** Decodifica cualquier imagen (PNG, JPG, GIF, BMP) y la devuelve como PNG de 128x128 con interpolación bilineal. */
    private static byte[] toSquarePng(byte[] data) throws IOException {
        BufferedImage src = ImageIO.read(new ByteArrayInputStream(data));
        if (src == null) throw new IOException("formato de imagen no soportado (usa PNG o JPG)");
        int sw = src.getWidth();
        int sh = src.getHeight();
        double scale = Math.min((double) SIZE / sw, (double) SIZE / sh);
        int w = Math.max(1, (int) Math.round(sw * scale));
        int h = Math.max(1, (int) Math.round(sh * scale));
        int ox = (SIZE - w) / 2;
        int oy = (SIZE - h) / 2;
        int[] px = new int[SIZE * SIZE];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                px[(oy + y) * SIZE + ox + x] = bilinear(src, (x + 0.5) / scale - 0.5, (y + 0.5) / scale - 0.5);
            }
        }
        BufferedImage dst = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        dst.setRGB(0, 0, SIZE, SIZE, px, 0, SIZE);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(dst, "png", out);
        return out.toByteArray();
    }

    private static int bilinear(BufferedImage img, double fx, double fy) {
        int x0 = (int) Math.floor(fx);
        int y0 = (int) Math.floor(fy);
        double tx = fx - x0;
        double ty = fy - y0;
        double a = 0;
        double r = 0;
        double g = 0;
        double b = 0;
        for (int j = 0; j < 2; j++) {
            for (int i = 0; i < 2; i++) {
                int xx = Math.max(0, Math.min(img.getWidth() - 1, x0 + i));
                int yy = Math.max(0, Math.min(img.getHeight() - 1, y0 + j));
                double wgt = (i == 0 ? 1 - tx : tx) * (j == 0 ? 1 - ty : ty);
                int c = img.getRGB(xx, yy);
                a += ((c >>> 24) & 0xFF) * wgt;
                r += ((c >> 16) & 0xFF) * wgt;
                g += ((c >> 8) & 0xFF) * wgt;
                b += (c & 0xFF) * wgt;
            }
        }
        return ((int) Math.round(a) << 24) | ((int) Math.round(r) << 16) | ((int) Math.round(g) << 8) | (int) Math.round(b);
    }
}
