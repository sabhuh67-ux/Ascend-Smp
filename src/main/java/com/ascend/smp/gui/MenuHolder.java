package com.ascend.smp.gui;

import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

public final class MenuHolder implements InventoryHolder {
    public final MenuType type;
    public final UUID viewer;
    public final Map<Integer, Consumer<InventoryClickEvent>> actions = new HashMap<>();
    public Inventory inv;

    public MenuHolder(MenuType type, UUID viewer) { this.type = type; this.viewer = viewer; }

    public void set(int slot, ItemStack item, Consumer<InventoryClickEvent> action) {
        inv.setItem(slot, item);
        if (action != null) actions.put(slot, action);
    }

    @Override public Inventory getInventory() { return inv; }
}
