package com.aliiensmp.core.utils;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.LoadingCache;
import com.github.benmanes.caffeine.cache.Ticker;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;

import org.jetbrains.annotations.NotNull;
import org.jspecify.annotations.Nullable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Utility class for handling text colorization and formatting. Utilizes Adventure's MiniMessage API
 * while maintaining fallback support for legacy ampersand (&) color codes and hex codes (&#ffffff).
 */
public final class ColorUtils {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final char SECTION_CHAR = '\u00A7';
    private static final String DEFAULT_STYLE_PREFIX = "<!italic>";

    private static final int MAX_CACHED_LENGTH = 256;
    private static final LoadingCache<String, Component> CACHE = createCache(Ticker.systemTicker());

    private ColorUtils() {}

    static LoadingCache<String, Component> createCache(Ticker ticker) {
        return Caffeine.newBuilder()
                .maximumSize(4096)
                .expireAfterAccess(Duration.ofMinutes(10))
                .ticker(ticker)
                .build(ColorUtils::parse);
    }

    /**
     * Converts a raw string containing MiniMessage tags, legacy color codes, or hex codes into the
     * mm format.
     *
     * <p>Supported formats: - MiniMessage: {@code <red><bold>Text} or {@code <#ffffff>Text} -
     * Legacy Hex: {@code &#ffffffText} - Legacy Ampersand: {@code &c&lText}
     *
     * @param text The raw string to colorize.
     * @return A fully serialized Component, or an empty Component if the input is null.
     */
    public static @NotNull Component color(@Nullable String text) {
        if (text == null || text.isEmpty()) {
            return Component.empty();
        }

        if (text.length() > MAX_CACHED_LENGTH) return parse(text);

        return CACHE.get(text);
    }

    private static Component parse(String text) {
        return MM.deserialize(DEFAULT_STYLE_PREFIX + translateLegacyFormatting(text));
    }

    /**
     * Converts a list of raw strings into a list of formatted Adventure Components. Perfect for
     * formatting configuration lore lists.
     *
     * @param lore The list of raw strings to colorize.
     * @return A list of formatted Components.
     */
    public static @NotNull List<Component> color(@Nullable List<String> lore) {
        if (lore == null || lore.isEmpty()) {
            return List.of();
        }

        List<Component> coloredLore = new ArrayList<>(lore.size());
        for (String line : lore) {
            coloredLore.add(color(line));
        }
        return List.copyOf(coloredLore);
    }

    /**
     * Converts old color formatting (such as &f or &#ffffff) to the « MiniMessages format
     * (<white></white> or <#ffffff></#ffffff>)
     *
     * @param text The text to be converted
     * @return The text converted, or the original text is there is nothing to convert
     */
    public static @NotNull String translateLegacyFormatting(@NotNull String text) {
        if (text.indexOf('&') < 0 && text.indexOf(SECTION_CHAR) < 0) {
            return text;
        }

        StringBuilder builder = new StringBuilder(text.length() + 16);
        for (int i = 0; i < text.length(); i++) {
            char current = text.charAt(i);

            if ((current == '&' || current == SECTION_CHAR) && i + 1 < text.length()) {
                if (text.charAt(i + 1) == '#' && i + 7 < text.length() && isHexColor(text, i + 2)) {
                    builder.append("<#").append(text, i + 2, i + 8).append('>');
                    i += 7;
                    continue;
                }

                String replacement = legacyReplacement(text.charAt(i + 1));
                if (replacement != null) {
                    builder.append(replacement);
                    i++;
                    continue;
                }
            }

            builder.append(current);
        }

        return builder.toString();
    }

    private static boolean isHexColor(@NotNull String text, int startIndex) {
        for (int i = startIndex; i < startIndex + 6; i++) {
            if (!isHexDigit(text.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isHexDigit(char character) {
        return (character >= '0' && character <= '9')
                || (character >= 'a' && character <= 'f')
                || (character >= 'A' && character <= 'F');
    }

    private static @Nullable String legacyReplacement(char code) {
        return switch (Character.toLowerCase(code)) {
            case '0' -> "<black>";
            case '1' -> "<dark_blue>";
            case '2' -> "<dark_green>";
            case '3' -> "<dark_aqua>";
            case '4' -> "<dark_red>";
            case '5' -> "<dark_purple>";
            case '6' -> "<gold>";
            case '7' -> "<gray>";
            case '8' -> "<dark_gray>";
            case '9' -> "<blue>";
            case 'a' -> "<green>";
            case 'b' -> "<aqua>";
            case 'c' -> "<red>";
            case 'd' -> "<light_purple>";
            case 'e' -> "<yellow>";
            case 'f' -> "<white>";
            case 'k' -> "<obfuscated>";
            case 'l' -> "<bold>";
            case 'm' -> "<strikethrough>";
            case 'n' -> "<underlined>";
            case 'o' -> "<italic>";
            case 'r' -> "<reset><!italic>";
            default -> null;
        };
    }
}
