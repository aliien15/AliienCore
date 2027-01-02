package com.aliiensmp.core.files;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.aliiensmp.core.AliienCore;

import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.*;
import java.time.Duration;
import java.util.concurrent.*;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

class FileLoggerTest {
    @TempDir Path directory;

    @AfterEach
    void stopWriter() {
        FileLogger.shutdown();
    }

    @Test
    void shutdownDrainsMultipleBatchesInOrderAndAllowsRestart() throws Exception {
        FileLogger logger = logger();
        for (int i = 0; i < 253; i++) {
            logger.logAsync("event-" + i);
        }

        AliienCore.shutdown();
        Path file = directory.resolve("logs.log");
        var lines = Files.readAllLines(file);
        assertEquals(253, lines.size());
        for (int i = 0; i < lines.size(); i++) {
            assertTrue(lines.get(i).endsWith("] event-" + i));
        }

        logger.logAsync("after restart");
        FileLogger.shutdown();
        assertEquals(254, Files.readAllLines(file).size());
        assertTrue(Files.readAllLines(file).getLast().endsWith("] after restart"));
    }

    @Test
    void queuedMessagesKeepTheirDestinationWhenLoggerIsReconfigured() throws Exception {
        FileLogger logger = logger();
        logger.logAsync("first");
        logger.setPath(directory.resolve("nested")).setFileName("other.log").logAsync("second");
        logger.setEnabled(false);
        FileLogger.shutdown();

        assertTrue(
                Files.readAllLines(directory.resolve("logs.log")).getFirst().endsWith("] first"));
        assertTrue(
                Files.readAllLines(directory.resolve("nested/other.log"))
                        .getFirst()
                        .endsWith("] second"));
    }

    @Test
    void failedDestinationDoesNotBlockOtherFiles() throws Exception {
        Files.createDirectory(directory.resolve("blocked.log"));
        var logger = logger();
        logger.setFileName("blocked.log").logAsync("unwritable");
        logger.setFileName("working.log").logAsync("still written");
        FileLogger.shutdown();

        assertTrue(
                Files.readAllLines(directory.resolve("working.log"))
                        .getFirst()
                        .endsWith("] still written"));
    }

    private FileLogger logger() {
        Plugin plugin = mock(Plugin.class);
        when(plugin.getDataFolder()).thenReturn(directory.toFile());

        return new FileLogger(plugin);
    }

    @Test
    void concurrentLoggersAppendCompleteUtf8LinesWithoutLosingMessages() throws Exception {
        var first = logger().setFileName("events.log");
        var second = logger().setFileName("events.log");
        CompletableFuture<?>[] calls = new CompletableFuture<?>[40];
        for (int i = 0; i < calls.length; i++) {
            final int n = i;
            calls[i] =
                    CompletableFuture.runAsync(
                            () -> (n % 2 == 0 ? first : second).logAsync("message-" + n + " ☃"));
        }
        CompletableFuture.allOf(calls).get(5, TimeUnit.SECONDS);

        Path file = directory.resolve("events.log");

        await().atMost(Duration.ofSeconds(5))
                .untilAsserted(
                        () -> {
                            assertTrue(Files.exists(file));
                            var lines = Files.readAllLines(file);
                            assertEquals(40, lines.size());
                            for (int n = 0; n < 40; n++) {
                                final int number = n;
                                assertEquals(
                                        1,
                                        lines.stream()
                                                .filter(l -> l.endsWith("message-" + number + " ☃"))
                                                .count());
                            }
                        });
    }

    @Test
    void disabledLoggingDoesNotCreateFilesAndCanBeReenabled() {
        var logger = logger().setEnabled(false);

        logger.logAsync("ignored");

        assertFalse(Files.exists(directory.resolve("logs.log")));
        assertTrue(logger.toggleEnabled());

        logger.logAsync("written");
        await().atMost(Duration.ofSeconds(5))
                .until(() -> Files.exists(directory.resolve("logs.log")));
        await().atMost(Duration.ofSeconds(5))
                .untilAsserted(
                        () ->
                                assertTrue(
                                        Files.readString(directory.resolve("logs.log"))
                                                .endsWith("written" + System.lineSeparator())));

        assertThrows(IllegalArgumentException.class, () -> logger.setFileName("  "));
    }

    @Test
    void fullQueueDropsNewestMessagesAndReportsTheCount() throws Exception {
        // Pause the worker on an I/O error so queue capacity is deterministic even on fast disks.
        var paused = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        var errors = Logger.getLogger(FileLogger.class.getName());
        var handler = mock(Handler.class);

        doAnswer(
                        call -> {
                            LogRecord record = call.getArgument(0);

                            if (record.getLevel() == Level.SEVERE) {
                                paused.countDown();
                                resume.await(10, TimeUnit.SECONDS);
                            }

                            return null;
                        })
                .when(handler)
                .publish(any());

        errors.addHandler(handler);

        try {
            Files.createDirectory(directory.resolve("blocked.log"));
            var logger = logger();
            logger.setFileName("blocked.log").logAsync("pause");
            assertTrue(paused.await(5, TimeUnit.SECONDS));

            logger.setFileName("burst.log");
            for (int i = 0; i < 8195; i++) logger.logAsync("event-" + i);

            resume.countDown();
            FileLogger.shutdown();

            var lines = Files.readAllLines(directory.resolve("burst.log"));
            assertEquals(8192, lines.size());
            assertTrue(lines.getLast().endsWith("] event-8191"));

            verify(handler)
                    .publish(
                            argThat(
                                    record ->
                                            record.getLevel() == Level.WARNING
                                                    && record.getMessage()
                                                            .contains("dropped 3 messages")));
        } finally {
            resume.countDown();
            errors.removeHandler(handler);
        }
    }
}
