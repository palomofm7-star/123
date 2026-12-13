package com.cyberradio.client.net;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pequeño pool de hilos (daemon) para TODO lo que sea red y no deba bloquear el render:
 * descarga de logos, de letras, cierre de conexiones, etc.
 */
public final class NetIO {
    public static final ExecutorService EXEC = Executors.newFixedThreadPool(3, r -> {
        Thread t = new Thread(r, "CyberRadio-IO");
        t.setDaemon(true);
        return t;
    });

    private NetIO() {}
}
