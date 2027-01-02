package com.aliiensmp.core.utils;

import static org.junit.jupiter.api.Assertions.*;

import be.seeseemelk.mockbukkit.MockBukkit;

import com.aliiensmp.core.support.BukkitTest;

import me.clip.placeholderapi.PlaceholderAPI;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.UUID;

class MessageUtilsTest extends BukkitTest {
    @Test
    void messagesReplacePairsKeepUnmatchedTokensAndApplyPrefix() {
        var player = server.addPlayer();

        MessageUtils.send(
                player, "[Core] ", "Hello %name% %unmatched%", "%name%", "Alex", "%unmatched%");

        assertEquals("[Core] Hello Alex %unmatched%", player.nextMessage());

        MessageUtils.send(player, null, null);
        MessageUtils.send(player, null, "");

        assertNull(player.nextMessage());
    }

    @Test
    void broadcastsRespectFilterAndStillReachConsole() {
        var selected = server.addPlayer();
        var excluded = server.addPlayer();

        MessageUtils.broadcast(null, "Update %v%", p -> p.equals(selected), "%v%", "2");

        assertEquals("Update 2", selected.nextMessage());
        assertNull(excluded.nextMessage());
        assertEquals("Update 2", server.getConsoleSender().nextMessage());
    }

    @Test
    void onlineDispatchIgnoresMissingPlayers() {
        var player = server.addPlayer();

        MessageUtils.sendIfOnline(player.getUniqueId(), null, "one");
        MessageUtils.sendIfOnline(player.getName(), null, "two");

        assertEquals("one", player.nextMessage());
        assertEquals("two", player.nextMessage());
        assertDoesNotThrow(() -> MessageUtils.sendIfOnline(UUID.randomUUID(), null, "missing"));
        assertDoesNotThrow(() -> MessageUtils.sendIfOnline("absent", null, "missing"));
    }

    @Test
    void actionBarsAndTitlesResolvePlaceholdersAndDefaultTimes() {
        var player = Mockito.mock(org.bukkit.entity.Player.class);

        MessageUtils.sendActionBar(player, "Hello %name%", "%name%", "Alex");
        Mockito.verify(player).sendActionBar(ColorUtils.color("Hello Alex"));
        MessageUtils.sendTitle(player, "Hi %name%", null, "%name%", "Alex");

        var title = org.mockito.ArgumentCaptor.forClass(net.kyori.adventure.title.Title.class);

        Mockito.verify(player).showTitle(title.capture());

        assertEquals(ColorUtils.color("Hi Alex"), title.getValue().title());
        assertEquals(net.kyori.adventure.text.Component.empty(), title.getValue().subtitle());
        assertEquals(java.time.Duration.ofMillis(3500), title.getValue().times().stay());

        MessageUtils.sendActionBar(player, null);
        MessageUtils.sendActionBar(player, "");
        Mockito.verifyNoMoreInteractions(player);
    }

    @Test
    void offlineActionBarsAndTitlesAreSafeThroughBothLookupMethods() {
        UUID missing = UUID.randomUUID();

        assertDoesNotThrow(
                () -> {
                    MessageUtils.sendActionBarIfOnline(missing, "ignored");
                    MessageUtils.sendActionBarIfOnline("absent", "ignored");
                    MessageUtils.sendTitleIfOnline(missing, "ignored", "ignored");
                    MessageUtils.sendTitleIfOnline("absent", "ignored", "ignored");
                });
    }

    @Test
    void staticBroadcastFormatsOnceEvenWithPapiEnabled() {
        MockBukkit.createMockPlugin("PlaceholderAPI");
        var first = server.addPlayer();
        var second = server.addPlayer();

        try (var colors = Mockito.mockStatic(ColorUtils.class, Mockito.CALLS_REAL_METHODS);
                var papi = Mockito.mockStatic(PlaceholderAPI.class)) {
            MessageUtils.broadcast("[Core] ", "Hello %who%", "%who%", "everyone");

            colors.verify(() -> ColorUtils.color("[Core] Hello everyone"), Mockito.times(1));
            papi.verifyNoInteractions();
        }

        assertEquals("[Core] Hello everyone", first.nextMessage());
        assertEquals("[Core] Hello everyone", second.nextMessage());
        assertEquals("[Core] Hello everyone", server.getConsoleSender().nextMessage());
    }

    @Test
    void broadcastResolvesPlayerTokensInPrefixAndReplacementWithoutSharingResults() {
        MockBukkit.createMockPlugin("PlaceholderAPI");
        var first = server.addPlayer();
        var second = server.addPlayer();
        String full = "%name% has %coins%";

        try (var papi = Mockito.mockStatic(PlaceholderAPI.class)) {
            papi.when(() -> PlaceholderAPI.setPlaceholders(first, full)).thenReturn("Alex has 3");
            papi.when(() -> PlaceholderAPI.setPlaceholders(second, full)).thenReturn("Sam has 5");

            MessageUtils.broadcast("%name% ", "has %amount%", "%amount%", "%coins%");
        }

        assertEquals("Alex has 3", first.nextMessage());
        assertEquals("Sam has 5", second.nextMessage());
        assertEquals(full, server.getConsoleSender().nextMessage());
    }
}
