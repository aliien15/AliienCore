package com.aliiensmp.core.items;

import static org.junit.jupiter.api.Assertions.*;

import com.aliiensmp.core.support.BukkitTest;
import com.aliiensmp.core.utils.ColorUtils;

import net.kyori.adventure.text.Component;

import org.bukkit.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class ItemBuilderTest extends BukkitTest {
    @Test
    void builderPersistsMetadataLoreGlowAndTags() {
        var item =
                new ItemBuilder(Material.DIAMOND_SWORD, 2)
                        .name(Component.text("Sword"))
                        .lore(List.of(Component.text("first")))
                        .addLoreLines(Arrays.asList(null, Component.text("second")))
                        .customModelData(42)
                        .glow(true)
                        .addStringTag(plugin, "owner", "test")
                        .build();

        assertEquals(2, item.getAmount());

        var meta = item.getItemMeta();

        assertEquals(Component.text("Sword"), meta.displayName());
        assertEquals(List.of(Component.text("first"), Component.text("second")), meta.lore());
        assertEquals(42, meta.getCustomModelData());
        assertTrue(meta.hasEnchant(Enchantment.UNBREAKING));
        assertTrue(meta.hasItemFlag(ItemFlag.HIDE_ENCHANTS));
        assertEquals(
                "test",
                meta.getPersistentDataContainer()
                        .get(new NamespacedKey(plugin, "owner"), PersistentDataType.STRING));
    }

    @Test
    void nullLoreAndInvalidModelDoNotEraseExistingMetadata() {
        var item =
                new ItemBuilder(Material.STONE)
                        .customModelData(5)
                        .customModelData(0)
                        .addLoreLine((Component) null)
                        .addLoreLines(null)
                        .stringLore(null)
                        .build();

        assertEquals(5, item.getItemMeta().getCustomModelData());
        assertNull(item.getItemMeta().lore());
        assertDoesNotThrow(() -> new ItemBuilder(Material.AIR).glow(true).name("air").build());
    }

    @Test
    void bufferedLoreSnapshotsInputAndSupportsRepeatedBuildsReplacementAndClearing() {
        var input = new ArrayList<Component>(List.of(Component.text("first")));
        var builder = new ItemBuilder(Material.STONE).lore(input);
        input.clear();

        for (int i = 0; i < 100; i++) builder.addLoreLine(Component.text("line " + i));
        var lines = builder.build().getItemMeta().lore();

        assertEquals(101, lines.size());
        assertEquals(Component.text("first"), lines.getFirst());
        assertEquals(Component.text("line 99"), lines.getLast());
        assertEquals(lines, builder.build().getItemMeta().lore());

        builder.addLoreLine(Component.text("tail"));
        assertEquals(102, builder.build().getItemMeta().lore().size());

        builder.stringLore(List.of("&aReplaced"))
                .addLoreLine("next")
                .addStringLoreLines(List.of("last"));

        assertEquals(
                ColorUtils.color(List.of("&aReplaced", "next", "last")),
                builder.build().getItemMeta().lore());

        assertFalse(builder.lore(null).build().getItemMeta().hasLore());
        assertEquals(
                List.of(Component.text("again")),
                builder.addLoreLine(Component.text("again")).build().getItemMeta().lore());
    }
}
