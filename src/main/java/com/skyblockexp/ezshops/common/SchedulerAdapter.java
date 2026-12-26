package com.skyblockexp.ezshops.common;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.concurrent.TimeUnit;

/**
 * Unified scheduler abstraction that transparently supports both the standard
 * Bukkit/Paper scheduler and the Folia regional scheduler API.
 *
 * <p>On Folia, sync tasks are dispatched to the {@code GlobalRegionScheduler}
 * and async tasks to the {@code AsyncScheduler}. On all other server
 * implementations the familiar {@code BukkitScheduler} is used.</p>
 *
 * <p>All callers should use this class instead of calling
 * {@code Bukkit.getScheduler()} or {@code plugin.getServer().getScheduler()}
 * directly so that the plugin remains Folia-compatible.</p>
 */
public final class SchedulerAdapter {

    private static final boolean FOLIA = CompatibilityUtil.isFolia();

    /** Ticks → milliseconds conversion (1 tick = 50 ms at 20 TPS). */
    private static final long MILLIS_PER_TICK = 50L;

    private SchedulerAdapter() {}

    // -------------------------------------------------------------------------
    // Sync tasks (main thread / global region on Folia)
    // -------------------------------------------------------------------------

    /**
     * Schedules a one-shot task to run on the server's primary thread (or Folia's
     * global region) as soon as possible.
     *
     * @param plugin the owning plugin
     * @param task   the runnable to execute
     * @return a handle that can be used to cancel the task
     */
    public static TaskHandle runTask(Plugin plugin, Runnable task) {
        if (FOLIA) {
            Object scheduled = Bukkit.getGlobalRegionScheduler().run(plugin, st -> task.run());
            return foliaHandle(scheduled);
        }
        BukkitTask bt = Bukkit.getScheduler().runTask(plugin, task);
        return bukkitHandle(bt);
    }

    /**
     * Schedules a one-shot task on the thread that owns the given entity. On Folia this is the
     * entity's region thread (required for inventory, teleport and most player API calls); on
     * other platforms it is the main thread. If the entity is removed before the task runs, the
     * task is silently dropped on Folia.
     *
     * @param plugin the owning plugin
     * @param entity the entity (usually a player) the task touches
     * @param task   the runnable to execute
     * @return a handle that can be used to cancel the task, or {@code null}-safe no-op handle if
     *         the arguments are invalid
     */
    public static TaskHandle runForEntity(Plugin plugin, Entity entity, Runnable task) {
        if (plugin == null || entity == null || task == null) {
            return noopHandle();
        }
        if (FOLIA) {
            Object scheduled = entity.getScheduler().run(plugin, st -> task.run(), null);
            return scheduled == null ? noopHandle() : foliaHandle(scheduled);
        }
        return runTask(plugin, task);
    }

    /**
     * Returns whether the current thread may read the block at the location. Always true outside
     * Folia; on Folia only the owning region thread may.
     */
    public static boolean ownsLocation(Location location) {
        return !FOLIA || Bukkit.isOwnedByCurrentRegion(location);
    }

    /**
     * Runs the task immediately when the current thread owns the entity, otherwise schedules it on
     * the entity's thread. Outside Folia it always runs immediately.
     *
     * @param retired run instead of {@code task} when the entity is gone before it can be scheduled
     *                or executed
     */
    public static void runOwned(Plugin plugin, Entity entity, Runnable task, Runnable retired) {
        if (!FOLIA || Bukkit.isOwnedByCurrentRegion(entity)) {
            task.run();
            return;
        }
        if (entity.getScheduler().run(plugin, st -> task.run(), retired) == null) {
            retired.run();
        }
    }

    /**
     * Schedules a one-shot task on the thread that owns the region containing the given
     * location. On Folia this is the region thread (required for block access); on other
     * platforms it is the main thread.
     *
     * @param plugin   the owning plugin
     * @param location the location whose region the task touches
     * @param task     the runnable to execute
     * @return a handle that can be used to cancel the task
     */
    public static TaskHandle runAtLocation(Plugin plugin, Location location, Runnable task) {
        if (plugin == null || location == null || location.getWorld() == null || task == null) {
            return noopHandle();
        }
        if (FOLIA) {
            Object scheduled = Bukkit.getRegionScheduler().run(plugin, location, st -> task.run());
            return foliaHandle(scheduled);
        }
        return runTask(plugin, task);
    }

    /**
     * Schedules a repeating task on the server's primary thread (or Folia's global
     * region).
     *
     * @param plugin      the owning plugin
     * @param task        the runnable to execute each period
     * @param delayTicks  initial delay in ticks
     * @param periodTicks repeat interval in ticks
     * @return a handle that can be used to cancel the task
     */
    public static TaskHandle runTaskTimer(Plugin plugin, Runnable task, long delayTicks, long periodTicks) {
        if (FOLIA) {
            Object scheduled = Bukkit.getGlobalRegionScheduler()
                    .runAtFixedRate(plugin, st -> task.run(), Math.max(1, delayTicks), Math.max(1, periodTicks));
            return foliaHandle(scheduled);
        }
        BukkitTask bt = Bukkit.getScheduler().runTaskTimer(plugin, task, delayTicks, periodTicks);
        return bukkitHandle(bt);
    }

    // -------------------------------------------------------------------------
    // Async tasks
    // -------------------------------------------------------------------------

    /**
     * Schedules a one-shot task to run asynchronously off the main thread.
     *
     * @param plugin the owning plugin
     * @param task   the runnable to execute
     * @return a handle that can be used to cancel the task
     */
    public static TaskHandle runTaskAsync(Plugin plugin, Runnable task) {
        if (FOLIA) {
            Object scheduled = Bukkit.getAsyncScheduler().runNow(plugin, st -> task.run());
            return foliaHandle(scheduled);
        }
        BukkitTask bt = Bukkit.getScheduler().runTaskAsynchronously(plugin, task);
        return bukkitHandle(bt);
    }

    /**
     * Schedules a repeating async task.
     *
     * @param plugin      the owning plugin
     * @param task        the runnable to execute each period
     * @param delayTicks  initial delay in ticks (converted to milliseconds for Folia)
     * @param periodTicks repeat interval in ticks (converted to milliseconds for Folia)
     * @return a handle that can be used to cancel the task
     */
    public static TaskHandle runTaskTimerAsync(Plugin plugin, Runnable task, long delayTicks, long periodTicks) {
        if (FOLIA) {
            long delayMs = Math.max(MILLIS_PER_TICK, delayTicks * MILLIS_PER_TICK);
            long periodMs = Math.max(MILLIS_PER_TICK, periodTicks * MILLIS_PER_TICK);
            Object scheduled = Bukkit.getAsyncScheduler()
                    .runAtFixedRate(plugin, st -> task.run(), delayMs, periodMs, TimeUnit.MILLISECONDS);
            return foliaHandle(scheduled);
        }
        BukkitTask bt = Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, task, delayTicks, periodTicks);
        return bukkitHandle(bt);
    }

    // -------------------------------------------------------------------------
    // Internal handle factories
    // -------------------------------------------------------------------------

    private static TaskHandle noopHandle() {
        return new TaskHandle() {
            @Override
            public void cancel() {
                // nothing was scheduled
            }

            @Override
            public boolean isCancelled() {
                return true;
            }
        };
    }

    private static TaskHandle bukkitHandle(BukkitTask bt) {
        return new TaskHandle() {
            @Override
            public void cancel() {
                bt.cancel();
            }

            @Override
            public boolean isCancelled() {
                return bt.isCancelled();
            }
        };
    }

    /**
     * Wraps a Folia {@code ScheduledTask} in a platform-agnostic {@link TaskHandle}.
     * <p>
     * The parameter is typed as {@code Object} — not as
     * {@code io.papermc.paper.threadedregions.scheduler.ScheduledTask} — so that the
     * JVM does not need to resolve the Folia-specific type when {@code SchedulerAdapter}
     * is loaded on non-Folia servers (Spigot, Bukkit, etc.).  At call sites this method
     * is only reached when {@code FOLIA == true}, so the cast is always safe.
     */
    private static TaskHandle foliaHandle(Object st) {
        return new TaskHandle() {
            @Override
            public void cancel() {
                try {
                    st.getClass().getMethod("cancel").invoke(st);
                } catch (ReflectiveOperationException ignored) {
                    // ScheduledTask.cancel() always exists on Folia
                }
            }

            @Override
            public boolean isCancelled() {
                try {
                    return (Boolean) st.getClass().getMethod("isCancelled").invoke(st);
                } catch (ReflectiveOperationException e) {
                    return false;
                }
            }
        };
    }
}
