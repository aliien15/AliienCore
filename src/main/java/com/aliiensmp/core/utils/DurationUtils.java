package com.aliiensmp.core.utils;

import org.jetbrains.annotations.NotNull;

import java.time.Duration;

public class DurationUtils {

    /**
     * Parses days, hours, minutes and seconds, ignoring ASCII whitespace and unmatched text.
     *
     * @throws NumberFormatException if a matched number exceeds the range of a long
     * @throws ArithmeticException if the combined seconds overflow
     */
    public static @NotNull Duration parse(String input) {
        if (input == null || input.isEmpty()) return Duration.ZERO;

        long seconds = 0;
        long amount = 0;
        boolean overflow = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (c == ' ' || (c >= '\t' && c <= '\r')) continue;

            if (c >= '0' && c <= '9') {
                int digit = c - '0';

                // Only report overflow if this run of digits actually ends in a unit.
                if (amount > (Long.MAX_VALUE - digit) / 10) overflow = true;
                else amount = amount * 10 + digit;

                continue;
            }

            int multiplier =
                    switch (c) {
                        case 'd', 'D' -> 86400;
                        case 'h', 'H' -> 3600;
                        case 'm', 'M' -> 60;
                        case 's', 'S' -> 1;
                        default -> 0;
                    };

            if (multiplier != 0) {
                if (overflow)
                    throw new NumberFormatException("Duration amount exceeds Long.MAX_VALUE");

                seconds = Math.addExact(seconds, Math.multiplyExact(amount, multiplier));
            }

            amount = 0;
            overflow = false;
        }

        return Duration.ofSeconds(seconds);
    }

    /**
     * Enum to choose what type of style you want when formatting a duration into a String using the
     * {@code format(Duration duration)} method.
     *
     * <p>Examples with 2 hours and 30 minutes: SHORT - 2h 30m LONG - 2 Hours 30 Minutes CLOCK -
     * 02:30:00
     */
    public enum Style {
        SHORT,
        LONG,
        CLOCK
    }

    /**
     * Turns a duration object into a String input (such as, for example, "3d 12h 7m 4s") This
     * method uses the {@code Style.SHORT} style. You can set whatever style you want by using the
     * method {@code format(Duration duration, Style style)}
     *
     * @param duration the duration to be converted
     * @return a duration object, or "Permanent" if the duration is null, zero, or negative.
     */
    public static @NotNull String format(Duration duration) {
        return format(duration, Style.SHORT);
    }

    /**
     * Turns a duration object into a String input (such as, for example, "3d 12h 7m 4s")
     *
     * @param duration the duration to be converted
     * @param style the format of the output
     * @return a duration object, or "Permanent" if the duration is null, zero, or negative.
     */
    public static @NotNull String format(Duration duration, Style style) {
        if (duration == null || duration.isZero() || duration.isNegative()) {
            return "Permanent";
        }

        long days = duration.toDays();
        int hours = duration.toHoursPart();
        int minutes = duration.toMinutesPart();
        int seconds = duration.toSecondsPart();

        StringBuilder builder = new StringBuilder();

        switch (style) {
            case SHORT -> {
                if (days > 0) builder.append(days).append("d ");
                if (hours > 0) builder.append(hours).append("h ");
                if (minutes > 0) builder.append(minutes).append("m ");
                if (seconds > 0) builder.append(seconds).append("s ");
            }
            case LONG -> {
                if (days > 0) builder.append(days).append(days == 1 ? " Day " : " Days ");
                if (hours > 0) builder.append(hours).append(hours == 1 ? " Hour " : " Hours ");
                if (minutes > 0)
                    builder.append(minutes).append(minutes == 1 ? " Minute " : " Minutes ");
                if (seconds > 0)
                    builder.append(seconds).append(seconds == 1 ? " Second " : " Seconds ");
            }
            case CLOCK -> {
                appendClock(builder, days, hours, minutes, seconds);
            }
        }

        return builder.toString().trim();
    }

    /** Appends every meaningful clock unit, keeping zero placeholders after the largest unit. */
    private static void appendClock(
            StringBuilder builder, long days, int hours, int minutes, int seconds) {
        if (days > 0) {
            appendClockUnit(builder, days);
            appendClockUnit(builder, hours);
            appendClockUnit(builder, minutes);
            appendClockUnit(builder, seconds);
            return;
        }

        if (hours > 0) {
            appendClockUnit(builder, hours);
            appendClockUnit(builder, minutes);
            appendClockUnit(builder, seconds);
            return;
        }

        if (minutes > 0) {
            appendClockUnit(builder, minutes);
            appendClockUnit(builder, seconds);
            return;
        }

        appendClockUnit(builder, seconds);
    }

    /**
     * Appends a time unit into a string that can be used under the {@code CLOCK} format. If the
     * number of the time unit is greater than 9 it will just append it normally, otherwise it will
     * append a 0 to the left of the number.
     *
     * @param builder The current clock string.
     * @param time Time to be appended.
     * @requires {@code time >= 0}
     */
    private static void appendClockUnit(StringBuilder builder, long time) {
        if (!builder.isEmpty()) builder.append(":");
        if (time < 10) builder.append("0");
        builder.append(time);
    }

    /**
     * Converts a Duration object into Minecraft server ticks. (20 ticks = 1 second)
     *
     * @param duration the duration to be converted
     * @return the total amount of ticks, or 0 if the duration is null/negative.
     */
    public static long toTicks(Duration duration) {
        if (duration == null || duration.isZero() || duration.isNegative()) {
            return 0L;
        }

        return duration.getSeconds() * 20;
    }

    /**
     * Parses a String input (e.g., "1h 30m") directly into Minecraft server ticks.
     *
     * @param input the string format to parse
     * @return the total amount of ticks.
     */
    public static long toTicks(String input) {
        return toTicks(parse(input));
    }
}
