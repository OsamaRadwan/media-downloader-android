package com.codex.mediadownloader;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public final class TransferPoolTest {
    public static void main(String[] args) throws Exception {
        TransferPool pool = new TransferPool();
        CountDownLatch parked = new CountDownLatch(3), available = new CountDownLatch(1);
        CountDownLatch local = new CountDownLatch(3), release = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(6), resuming = new CountDownLatch(3);
        AtomicInteger running = new AtomicInteger(), maximum = new AtomicInteger();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        try {
            for (int i = 0; i < 3; i++) {
                pool.execute(false, () -> {
                    try {
                        TransferPool.waitForNetwork(() -> {
                            parked.countDown();
                            available.await();
                            resuming.countDown();
                        });
                        maximum.accumulateAndGet(running.incrementAndGet(), Math::max);
                        running.decrementAndGet();
                    } catch (Throwable t) { failure.compareAndSet(null, t); }
                    finally { done.countDown(); }
                });
            }
            await(parked, "Three offline jobs");
            for (int i = 0; i < 3; i++) {
                pool.execute(true, () -> {
                    try {
                        maximum.accumulateAndGet(running.incrementAndGet(), Math::max);
                        local.countDown();
                        release.await();
                        running.decrementAndGet();
                    } catch (Throwable t) { failure.compareAndSet(null, t); }
                    finally { done.countDown(); }
                });
            }
            await(local, "Local grants blocked by offline workers");
            available.countDown();
            await(resuming, "Reconnect");
            if (running.get() != 3 || done.getCount() != 6)
                throw new AssertionError("Resumed before a transfer slot opened");
            release.countDown();
            await(done, "Transfers did not finish after reconnect");
            if (failure.get() != null) throw new AssertionError(failure.get());
            if (maximum.get() != 3 || running.get() != 0) throw new AssertionError("Concurrency limit");
            CountDownLatch stopped = new CountDownLatch(1), idle = new CountDownLatch(1);
            pool.execute(false, () -> {
                try {
                    TransferPool.waitForNetwork(() -> {
                        idle.countDown();
                        new CountDownLatch(1).await();
                    });
                } catch (InterruptedException expected) { stopped.countDown(); }
            });
            await(idle, "Worker never parked");
            pool.shutdownNow();
            await(stopped, "Shutdown did not release the waiter");
        } finally {
            available.countDown();
            release.countDown();
            pool.shutdownNow();
        }
        System.out.println("TransferPoolTest passed");
    }

    private static void await(CountDownLatch event, String reason) throws InterruptedException {
        if (!event.await(6, TimeUnit.SECONDS)) throw new AssertionError(reason);
    }
}
