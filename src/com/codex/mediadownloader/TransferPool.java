package com.codex.mediadownloader;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;

/** Three active transfers in total. A parked network wait must not prevent
 * reading a local content grant, which may expire before the device reconnects. */
final class TransferPool {
    private static final int LIMIT = 3;
    private static final ThreadLocal<Semaphore> HELD = new ThreadLocal<>();
    private final Semaphore slots = new Semaphore(LIMIT, true);
    // Both executors create threads only on submission and stop with the service.
    private final ExecutorService network = Executors.newFixedThreadPool(LIMIT);
    private final ExecutorService local = Executors.newFixedThreadPool(LIMIT);

    void execute(boolean localOnly, Runnable transfer) {
        (localOnly ? local : network).execute(() -> {
            try {
                slots.acquire();
                HELD.set(slots);
                transfer.run();
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            } finally {
                if (HELD.get() != null) {
                    HELD.remove();
                    slots.release();
                }
            }
        });
    }

    interface Wait { void run() throws InterruptedException; }

    static void waitForNetwork(Wait wait) throws InterruptedException {
        Semaphore held = HELD.get();
        if (held == null) {
            wait.run();
            return;
        }
        HELD.remove();
        held.release();
        try {
            wait.run();
        } finally {
            // A returning worker joins the same fair queue as a new transfer.
            held.acquire();
            HELD.set(held);
        }
    }

    void shutdownNow() {
        network.shutdownNow();
        local.shutdownNow();
    }
}
