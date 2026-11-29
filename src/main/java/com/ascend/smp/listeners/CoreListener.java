package com.ascend.smp.listeners;

import com.ascend.smp.AscendSMP;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.ItemStack;

/** Origin Core protection: it can never leave the player's own storage slots. */
public final class CoreListener implements Listener {
    private final AscendSMP plugin;

    public CoreListener(AscendSMP plugin) { this.plugin = plugin; }

    private boolean core(ItemStack i) { return plugin.cores.isCore(i); }
    private static boolean bundle(ItemStack i) { return i != null && i.getType() != Material.AIR && i.getType().name().endsWith("BUNDLE"); }
    private void normalise(Player p) { Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline()) plugin.cores.enforce(p); }); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrop(PlayerDropItemEvent e) {
        if (core(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onItemSpawn(ItemSpawnEvent e) {
        if (core(e.getEntity().getItemStack())) e.setCancelled(true); // a Core can never exist as a world item
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPickup(EntityPickupItemEvent e) {
        if (core(e.getItem().getItemStack())) { e.setCancelled(true); e.getItem().remove(); }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlace(BlockPlaceEvent e) {
        if (core(e.getItemInHand())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        ItemStack cur = e.getCurrentItem(), cursor = e.getCursor();
        boolean touches = core(cur) || core(cursor);
        if (!touches && e.getClick() == ClickType.NUMBER_KEY && e.getHotbarButton() >= 0) touches = core(p.getInventory().getItem(e.getHotbarButton()));
        if (!touches && e.getClick() == ClickType.SWAP_OFFHAND) touches = core(p.getInventory().getItemInOffHand());
        if (!touches) return;

        boolean cancel = false;
        if (e.getView().getTopInventory().getType() != InventoryType.CRAFTING) {
            cancel = true;                                   // chests, shulkers, anvils, GUIs, villagers...
        } else {
            InventoryType.SlotType st = e.getSlotType();
            if (st == InventoryType.SlotType.ARMOR || st == InventoryType.SlotType.CRAFTING
                    || st == InventoryType.SlotType.RESULT || st == InventoryType.SlotType.OUTSIDE || e.getRawSlot() == 45) cancel = true;
            if (bundle(cur) || bundle(cursor)) cancel = true;
            ClickType c = e.getClick();
            if (c == ClickType.SWAP_OFFHAND || c == ClickType.DROP || c == ClickType.CONTROL_DROP) cancel = true;
        }
        if (cancel) e.setCancelled(true);
        normalise(p);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getWhoClicked() instanceof Player p) || !core(e.getOldCursor())) return;
        boolean cancel = e.getView().getTopInventory().getType() != InventoryType.CRAFTING;
        if (!cancel) for (int raw : e.getRawSlots()) if (raw <= 8 || raw == 45) { cancel = true; break; }
        if (cancel) e.setCancelled(true);
        normalise(p);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onCreative(InventoryCreativeEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (core(e.getCurrentItem()) || core(e.getCursor())) e.setCancelled(true);
        normalise(p);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getPlayer() instanceof Player p) normalise(p);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onEntity(PlayerInteractEntityEvent e) {
        if (core(e.getPlayer().getInventory().getItemInMainHand()) || core(e.getPlayer().getInventory().getItemInOffHand())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onEntityAt(PlayerInteractAtEntityEvent e) {
        if (core(e.getPlayer().getInventory().getItemInMainHand()) || core(e.getPlayer().getInventory().getItemInOffHand())) e.setCancelled(true);
    }
}
