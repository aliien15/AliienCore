package com.aliiensmp.compatibility;

import com.aliiensmp.core.AliienCore;
import com.aliiensmp.core.config.ConfigManager;
import com.aliiensmp.core.config.Key;
import com.aliiensmp.core.items.ItemBuilder;
import com.aliiensmp.core.menu.AliienGUI;
import com.aliiensmp.core.menu.ClickableItem;
import com.aliiensmp.core.menu.MenuHolder;
import com.aliiensmp.core.utils.ColorUtils;
import com.aliiensmp.core.utils.DurationUtils;
import com.aliiensmp.core.utils.MessageUtils;
import com.aliiensmp.core.utils.sounds.SoundUtils;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.event.HandlerList;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.List;
import java.util.logging.Level;

/** Runs inside real Paper/Folia servers using one Java 21 artifact built against Paper 1.21.1. */
public final class CompatibilityPlugin extends JavaPlugin {
    private static final class Settings {
        @Key("message")
        private String message;

        @Key("limit")
        private int limit;
    }

    @Override
    public void onEnable() {
        try {
            AliienCore.init(this);
            int listeners = HandlerList.getRegisteredListeners(this).size();
            require(listeners > 0, "Framework listeners were not registered");

            AliienCore.init(this);
            require(
                    HandlerList.getRegisteredListeners(this).size() == listeners,
                    "Repeated initialization registered duplicate listeners");

            // Completion requires a real global-scheduler tick, including on Folia.
            getServer().getGlobalRegionScheduler().run(this, task -> runChecks());
        } catch (Throwable failure) {
            finish(failure);
        }
    }

    private void runChecks() {
        try {
            var item =
                    new ItemBuilder(Material.DIAMOND_SWORD, 1)
                            .name("&aCompatibility")
                            .stringLore(List.of("&7First", "Second"))
                            .addLoreLine("Third")
                            .customModelData(42)
                            .glow(true)
                            .addStringTag(this, "probe", "passed")
                            .build();

            var meta = item.getItemMeta();
            require(meta != null, "Missing item metadata");
            require(meta.displayName().equals(ColorUtils.color("&aCompatibility")), "Item name");
            require(meta.lore().size() == 3, "Lore append");
            require(meta.getCustomModelData() == 42, "Custom model data");
            require(meta.hasEnchant(Enchantment.UNBREAKING), "Glow enchantment");
            require(meta.hasItemFlag(ItemFlag.HIDE_ENCHANTS), "Glow flags");
            require(
                    "passed"
                            .equals(
                                    meta.getPersistentDataContainer()
                                            .get(
                                                    new NamespacedKey(this, "probe"),
                                                    PersistentDataType.STRING)),
                    "Item tag");

            var gui = new AliienGUI("Compatibility", 1);
            gui.setItem(0, ClickableItem.empty(item));
            gui.fillAllEmptySlots(new ItemBuilder(Material.GLASS).build());
            require(gui.getItems().size() == 9, "GUI fill");
            require(gui.getTotalPages(9, 10) == 2 && gui.sanitizePage(99, 2) == 2, "Pagination");

            var holder = new MenuHolder(gui, 1);
            var inventory = Bukkit.createInventory(holder, 9, ColorUtils.color("&aCompatibility"));
            holder.setInventory(inventory);
            inventory.setItem(0, item);
            require(
                    inventory.getHolder() == holder && holder.getInventory() == inventory,
                    "Inventory holder");
            require(inventory.getItem(0).isSimilar(item), "Inventory item round trip");

            var yaml = ConfigManager.loadConfig(this, "compatibility.yml");
            var settings = new Settings();
            ConfigManager.bindConfig(yaml, settings);
            require(
                    "compatible".equals(settings.message) && settings.limit == 42,
                    "Config binding");
            require(
                    DurationUtils.parse("1h 2m 3s").equals(Duration.ofSeconds(3723)),
                    "Duration parse");
            require(DurationUtils.toTicks("1m") == 1200, "Duration ticks");
            require(
                    SoundUtils.parse("BLOCK_NOTE_BLOCK_PLING:0.5:2").vanillaSound() != null,
                    "Vanilla sound lookup");
            MessageUtils.send(
                    Bukkit.getConsoleSender(),
                    "[Compatibility] ",
                    "&a%status%",
                    "%status%",
                    "passed");

            AliienCore.shutdown();
            AliienCore.init(this, false, false, false);
            AliienCore.shutdown();

            finish(null);
        } catch (Throwable failure) {
            finish(failure);
        }
    }

    private static void require(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }

    private void finish(Throwable failure) {
        if (failure != null) getLogger().log(Level.SEVERE, "Compatibility probe failed", failure);
        try {
            Files.createDirectories(getDataFolder().toPath());
            var temporary = getDataFolder().toPath().resolve("result.json.tmp");
            Files.writeString(
                    temporary,
                    "{\"success\":"
                            + (failure == null)
                            + ",\"minecraft\":\""
                            + Bukkit.getMinecraftVersion()
                            + "\",\"folia\":"
                            + AliienCore.IS_FOLIA
                            + "}");
            Files.move(
                    temporary,
                    getDataFolder().toPath().resolve("result.json"),
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception outputFailure) {
            getLogger().log(Level.SEVERE, "Cannot write probe result", outputFailure);
        }
    }

    @Override
    public void onDisable() {
        AliienCore.shutdown();
    }
}
