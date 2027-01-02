package com.aliiensmp.core.menu;

import static org.junit.jupiter.api.Assertions.*;

import com.aliiensmp.core.support.BukkitTest;

import org.bukkit.Material;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.AbstractList;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

class AliienGUITest extends BukkitTest {
    @Test
    void openingClonesAndMarksItemsAndRetainsPage() {
        var player = server.addPlayer();
        var original = new ItemStack(Material.DIAMOND);
        var gui = new AliienGUI("Page %page%", 2);

        gui.setItem(0, ClickableItem.empty(original));
        gui.open(player, 3);

        var inventory = player.getOpenInventory().getTopInventory();

        assertEquals(18, inventory.getSize());

        var holder = assertInstanceOf(MenuHolder.class, inventory.getHolder());

        assertEquals(3, holder.getPage());
        assertSame(gui, holder.getGui());
        assertSame(inventory, holder.getInventory());
        assertTrue(
                inventory
                        .getItem(0)
                        .getItemMeta()
                        .getPersistentDataContainer()
                        .has(AliienGUI.GUI_MARKER, PersistentDataType.BYTE));
        assertFalse(
                original.getItemMeta()
                        .getPersistentDataContainer()
                        .has(AliienGUI.GUI_MARKER, PersistentDataType.BYTE));
    }

    @Test
    void clicksRouteOnlyTopInventoryActionsAndDragsCannotTakeMenuItems() {
        var player = server.addPlayer();
        var gui = new AliienGUI("Menu", 1);
        AtomicInteger clicks = new AtomicInteger();

        gui.setItem(
                0, ClickableItem.of(new ItemStack(Material.STONE), e -> clicks.incrementAndGet()));
        gui.open(player);

        var listener = new MenuListener(plugin);
        for (int slot : new int[] {0, 9, -999}) {
            var event =
                    new InventoryClickEvent(
                            player.getOpenInventory(),
                            InventoryType.SlotType.CONTAINER,
                            slot,
                            ClickType.LEFT,
                            InventoryAction.PICKUP_ALL);

            listener.onInventoryClick(event);

            assertTrue(event.isCancelled());
        }
        assertEquals(1, clicks.get());

        var drag =
                new InventoryDragEvent(
                        player.getOpenInventory(),
                        new ItemStack(Material.STONE),
                        new ItemStack(Material.STONE),
                        false,
                        Map.of(0, new ItemStack(Material.STONE)));

        listener.onInventoryDrag(drag);

        assertTrue(drag.isCancelled());

        var bottom =
                new InventoryDragEvent(
                        player.getOpenInventory(),
                        new ItemStack(Material.STONE),
                        new ItemStack(Material.STONE),
                        false,
                        Map.of(10, new ItemStack(Material.STONE)));

        listener.onInventoryDrag(bottom);

        assertFalse(bottom.isCancelled());
    }

    @Test
    void paginationClampsAndFillPreservesExistingItems() {
        var gui = new AliienGUI("Menu", 1);

        gui.setItems(
                List.of(0, 1),
                List.of(Material.STONE, Material.DIRT, Material.DIAMOND),
                99,
                m -> ClickableItem.empty(new ItemStack(m)));

        assertEquals(Material.DIAMOND, gui.getItems().get(0).itemStack().getType());

        gui.setItem(-1, ClickableItem.empty(new ItemStack(Material.STONE)));
        gui.setItem(9, ClickableItem.empty(new ItemStack(Material.STONE)));
        gui.fillAllEmptySlots(new ItemStack(Material.GLASS));

        assertEquals(9, gui.getItems().size());
        assertEquals(Material.DIAMOND, gui.getItems().get(0).itemStack().getType());
    }

    @Test
    void repeatedBackgroundIsMarkedOncePerOpeningWithIndependentSlots() {
        var player = server.addPlayer();
        var gui = new AliienGUI("Menu", 1);
        var original = Mockito.spy(new ItemStack(Material.GLASS));

        gui.fillAllEmptySlots(original);
        gui.open(player);

        Mockito.verify(original).clone();

        var inventory = player.getOpenInventory().getTopInventory();
        assertNotSame(inventory.getItem(0), inventory.getItem(1));

        inventory.getItem(0).setAmount(4);
        assertEquals(1, inventory.getItem(1).getAmount());
        assertEquals(1, original.getAmount());

        original.setAmount(3);
        gui.open(player);

        Mockito.verify(original, Mockito.times(2)).clone();
        assertEquals(3, player.getOpenInventory().getTopInventory().getItem(0).getAmount());
    }

    @Test
    void deepPageReadsOnlyVisibleEntriesWithoutOverflow() {
        var gui = new AliienGUI("Deep", 1);
        var reads = new AtomicInteger();

        List<Integer> entries =
                new AbstractList<>() {
                    public Integer get(int index) {
                        assertEquals(Integer.MAX_VALUE - 1, index);
                        reads.incrementAndGet();
                        return index;
                    }

                    public int size() {
                        return Integer.MAX_VALUE;
                    }
                };

        gui.setItems(
                List.of(3, 5),
                entries,
                Integer.MAX_VALUE,
                i -> ClickableItem.empty(new ItemStack(Material.DIRT)));

        assertEquals(1, reads.get());
        assertEquals(Set.of(3), gui.getItems().keySet());
    }

    @Test
    void linkedPagesSeekOnceAndKeepSlotOrder() {
        var gui = new AliienGUI("Page", 1);

        var entries =
                new LinkedList<>(
                        List.of(Material.DIRT, Material.GLASS, Material.STONE, Material.DIAMOND)) {
                    @Override
                    public Material get(int index) {
                        throw new AssertionError("Indexed linked list access");
                    }
                };

        gui.setItems(List.of(5, 2), entries, 2, m -> ClickableItem.empty(new ItemStack(m)));

        assertEquals(Material.STONE, gui.getItems().get(5).itemStack().getType());
        assertEquals(Material.DIAMOND, gui.getItems().get(2).itemStack().getType());
    }
}
