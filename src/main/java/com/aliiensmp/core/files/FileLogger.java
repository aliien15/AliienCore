package com.aliiensmp.core.files;

import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

public class FileLogger {
    private static final DateTimeFormatter TIMESTAMP_FORMATTER =
            DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss");
    private static final Logger LOGGER = Logger.getLogger(FileLogger.class.getName());
    private static final int CAPACITY = 8192;
    private static final int BATCH_SIZE = 100;
    private static final long FLUSH_NANOS = TimeUnit.MILLISECONDS.toNanos(250);

    // All queue and worker state is guarded by QUEUE. File I/O happens outside this lock.
    private static final ArrayDeque<Entry> QUEUE = new ArrayDeque<>();
    private static Thread worker;
    private static boolean draining;
    private static long dropped;

    private record Entry(Path file, LocalDateTime timestamp, String message, long queuedAt) {}

    private volatile Path folderPath;
    private volatile String fileName = "logs.log";
    private final AtomicBoolean enabled = new AtomicBoolean(true);

    public FileLogger(@NotNull Plugin plugin) {
        this.folderPath = plugin.getDataFolder().toPath();
    }

    /**
     * Sets the path to where the FileLogger will attempt to write to. By default, this is set to
     * the path of the plugin used to initialize this instance, so you do not need to use this
     * unless you want to use some other specific path.
     *
     * @param folderPath the path where the FileLogger will write to.
     * @return this instance for chaining.
     */
    public FileLogger setPath(@NotNull Path folderPath) {
        this.folderPath = folderPath;
        return this;
    }

    /**
     * Sets the path to where the FileLogger will attempt to write to. By default, this is set to
     * the path of the plugin used to initialize this instance, so you do not need to use this
     * unless you want to use some other specific path.
     *
     * @param folderPath the path where the FileLogger will write to.
     * @return this instance for chaining.
     * @throws InvalidPathException if {@code folderPath} cannot be converted to a {@link Path}/is
     *     in an invalid format.
     */
    public FileLogger setPath(@NotNull String folderPath) throws InvalidPathException {
        return this.setPath(Path.of(folderPath));
    }

    /**
     * Set the name of the file to write to. This is set to "logs.log" by default.
     *
     * @param fileName the name of the file.
     * @return this instance for chaining.
     * @requires fileName must have the file extension at the end (e.g. "logs.log" or "logs.txt")
     * @throws IllegalArgumentException if {@code fileName.isBlank() == true}
     */
    public FileLogger setFileName(@NotNull String fileName) throws IllegalArgumentException {
        if (fileName.isBlank()) {
            throw new IllegalArgumentException("File name cannot be blank!");
        }

        this.fileName = fileName;
        return this;
    }

    /**
     * Sets the enabled status, useful if you wanna have this option toggled but don't want to have
     * to manually write if statements everywhere.
     *
     * @param enabled the new enabled status.
     * @return this instance for chaining.
     */
    public FileLogger setEnabled(boolean enabled) {
        this.enabled.set(enabled);
        return this;
    }

    /**
     * Toggles the enabled status, useful if you wanna have this option toggled but don't want to
     * have to manually write if statements everywhere.
     *
     * @return the new toggle status after it being toggled
     */
    public boolean toggleEnabled() {
        this.enabled.set(!this.enabled.get());
        return this.enabled.get();
    }

    /**
     * Queues a UTF-8 log line using the current destination and timestamp. The shared writer
     * batches up to 100 lines, waiting up to 250 ms from the first queued line. When the queue
     * reaches 8192 pending lines, new messages are dropped and the writer reports the count.
     *
     * @param message the message to append
     */
    public void logAsync(@NotNull String message) {
        if (!enabled.get()) return;

        Path file = folderPath.resolve(fileName).toAbsolutePath();
        LocalDateTime timestamp = LocalDateTime.now();

        synchronized (QUEUE) {
            if (QUEUE.size() >= CAPACITY) {
                dropped++;
                return;
            }

            QUEUE.addLast(new Entry(file, timestamp, message, System.nanoTime()));

            if (worker == null) {
                worker =
                        Thread.ofPlatform()
                                .daemon()
                                .name("AliienCore-FileLogger")
                                .start(FileLogger::runWriter);
            } else if (QUEUE.size() == 1 || QUEUE.size() == BATCH_SIZE) {
                QUEUE.notifyAll();
            }
        }
    }

    /** Drains pending writes and stops the shared worker. A later log call starts a new worker. */
    public static void shutdown() {
        boolean interrupted = false;

        synchronized (QUEUE) {
            if (worker == null || worker == Thread.currentThread()) return;

            draining = true;
            QUEUE.notifyAll();

            while (draining) {
                try {
                    QUEUE.wait();
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
        }

        if (interrupted) Thread.currentThread().interrupt();
    }

    private static void runWriter() {
        while (true) {
            List<Entry> batch = new ArrayList<>(BATCH_SIZE);
            long lost;

            synchronized (QUEUE) {
                try {
                    if (QUEUE.isEmpty() && !draining) {
                        QUEUE.wait(30_000);
                    }

                    while (!draining && !QUEUE.isEmpty() && QUEUE.size() < BATCH_SIZE) {
                        long remaining =
                                FLUSH_NANOS - (System.nanoTime() - QUEUE.getFirst().queuedAt());

                        if (remaining <= 0) break;
                        TimeUnit.NANOSECONDS.timedWait(QUEUE, remaining);
                    }
                } catch (InterruptedException e) {
                    draining = true;
                }

                if (QUEUE.isEmpty()) {
                    worker = null;
                    draining = false;
                    QUEUE.notifyAll();
                    return;
                }

                while (!QUEUE.isEmpty() && batch.size() < BATCH_SIZE) {
                    batch.add(QUEUE.removeFirst());
                }

                lost = dropped;
                dropped = 0;
            }

            if (lost > 0) LOGGER.warning("FileLogger queue full, dropped " + lost + " messages");

            writeBatch(batch);
        }
    }

    private static void writeBatch(List<Entry> batch) {
        Map<Path, List<Entry>> byFile = new LinkedHashMap<>();

        for (Entry entry : batch) {
            byFile.computeIfAbsent(entry.file(), ignored -> new ArrayList<>()).add(entry);
        }

        // Reuse a writer for each destination in this batch, then release it for log rotation.
        byFile.forEach(
                (file, entries) -> {
                    try {
                        Files.createDirectories(file.getParent());

                        try (BufferedWriter writer =
                                Files.newBufferedWriter(
                                        file,
                                        StandardCharsets.UTF_8,
                                        StandardOpenOption.CREATE,
                                        StandardOpenOption.APPEND)) {
                            for (Entry entry : entries) {
                                writer.write('[');
                                writer.write(entry.timestamp().format(TIMESTAMP_FORMATTER));
                                writer.write("] ");
                                writer.write(entry.message());
                                writer.newLine();
                            }
                        }
                    } catch (IOException | RuntimeException e) {
                        LOGGER.log(Level.SEVERE, "Failed to append log entries to " + file, e);
                    }
                });
    }
}
