package com.skyblockexp.ezshops.common;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class SchedulerAdapterTest {

    private static MockedStatic<Bukkit> mockBukkit(BukkitScheduler scheduler) {
        MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
        Server server = mock(Server.class);
        when(server.getVersion()).thenReturn("git-Paper-test");
        when(server.getBukkitVersion()).thenReturn("1.21.4-R0.1-SNAPSHOT");
        bukkit.when(Bukkit::getServer).thenReturn(server);
        bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
        return bukkit;
    }

    @Test
    void runForEntity_uses_bukkit_scheduler_on_non_folia_servers() {
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        Plugin plugin = mock(Plugin.class);
        Player player = mock(Player.class);
        Runnable task = () -> { };
        try (MockedStatic<Bukkit> bukkit = mockBukkit(scheduler)) {
            SchedulerAdapter.runForEntity(plugin, player, task);
        }
        verify(scheduler).runTask(eq(plugin), eq(task));
    }

    @Test
    void runAtLocation_uses_bukkit_scheduler_on_non_folia_servers() {
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        Plugin plugin = mock(Plugin.class);
        Location location = new Location(mock(World.class), 1, 2, 3);
        Runnable task = () -> { };
        try (MockedStatic<Bukkit> bukkit = mockBukkit(scheduler)) {
            SchedulerAdapter.runAtLocation(plugin, location, task);
        }
        verify(scheduler).runTask(eq(plugin), eq(task));
    }

    @Test
    void invalid_arguments_schedule_nothing_and_return_cancelled_handle() {
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        Plugin plugin = mock(Plugin.class);
        try (MockedStatic<Bukkit> bukkit = mockBukkit(scheduler)) {
            assertTrue(SchedulerAdapter.runForEntity(plugin, null, () -> { }).isCancelled());
            assertTrue(SchedulerAdapter.runAtLocation(plugin, new Location(null, 0, 0, 0), () -> { })
                    .isCancelled());
            assertTrue(SchedulerAdapter.runForEntity(plugin, mock(Player.class), null).isCancelled());
        }
        verifyNoInteractions(scheduler);
    }
}
