package com.ascend.smp.listeners;

import com.ascend.smp.AscendSMP;
import com.ascend.smp.gui.MenuHolder;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;

import java.util.function.Consumer;

public final class GuiListener implements Listener {
    private final AscendSMP plugin;

    public GuiListener(AscendSMP plugin) { this.plugin = plugin; }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder() instanceof MenuHolder h)) return;
        e.setCancelled(true);                                   // nothing can ever be taken from / put into a menu
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != top) return;
        Consumer<InventoryClickEvent> action = h.actions.get(e.getRawSlot());
        if (action == null) return;
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.4f);
        action.accept(e);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof MenuHolder) e.setCancelled(true);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getInventory().getHolder() instanceof MenuHolder h && e.getPlayer() instanceof Player p) plugin.menus.onClose(p, h);
    }
}
