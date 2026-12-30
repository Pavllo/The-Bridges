package com.mineplexbridges.platform;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;

/** Main-thread timers plus a small bounded pool for map generation and file work. */
public final class SchedulerAdapter {

    private final Plugin plugin;
    private final ExecutorService workers;

    public SchedulerAdapter(Plugin plugin, int threads) {
        this.plugin = plugin;
        this.workers = new ThreadPoolExecutor(threads, threads, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(256), runnable -> {
            Thread thread = new Thread(runnable, "bridges-worker");
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY + 1);
            return thread;
        });
    }

    public BukkitTask later(long ticks, Runnable task) {
        return Bukkit.getScheduler().runTaskLater(plugin, task, ticks);
    }

    public BukkitTask timer(long period, Runnable task) {
        return Bukkit.getScheduler().runTaskTimer(plugin, task, period, period);
    }

    /** Runs now when already on the main thread. */
    public void main(Runnable task) {
        if (Bukkit.isPrimaryThread()) {
            task.run();
        } else if (plugin.isEnabled()) {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }

    public <T> CompletableFuture<T> async(Supplier<T> work) {
        return CompletableFuture.supplyAsync(work, workers);
    }

    /** Delivers the result on the main thread. Failures are logged and passed to the error handler, if there is one. */
    public <T> void sync(CompletableFuture<T> future, Consumer<T> success, Consumer<Throwable> failure) {
        BiConsumer<T, Throwable> handler = (value, error) -> main(() -> {
            if (error == null) {
                success.accept(value);
            } else {
                plugin.getLogger().log(Level.WARNING, "Background work failed", error);
                if (failure != null) {
                    failure.accept(error);
                }
            }
        });
        future.whenComplete(handler);
    }

    public <T> void sync(CompletableFuture<T> future, Consumer<T> success) {
        sync(future, success, null);
    }

    public int pendingTasks() {
        return (int) Bukkit.getScheduler().getPendingTasks().stream().filter(task -> task.getOwner().equals(plugin)).count();
    }

    public void shutdown() {
        Bukkit.getScheduler().cancelTasks(plugin);
        workers.shutdownNow();
    }
}
