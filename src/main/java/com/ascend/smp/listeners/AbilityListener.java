package com.ascend.smp.listeners;

import com.ascend.smp.AscendSMP;
import com.ascend.smp.gui.MenuType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;

public final class AbilityListener implements Listener {
    private final AscendSMP plugin;

    public AbilityListener(AscendSMP plugin) { this.plugin = plugin; }

    /** Right-click the Core: use ability. Shift + right-click: cycle ability. Also routes Eclipse Altar clicks. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Action a = e.getAction();
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        if (a == Action.RIGHT_CLICK_BLOCK && plugin.eclipse.isAltar(e.getClickedBlock())) {
            e.setCancelled(true);
            plugin.eclipse.interactAltar(p);
            return;
        }
        if (!plugin.cores.isCore(e.getItem())) return;
        e.setCancelled(true);
        if (p.isSneaking()) plugin.abilities.cycle(p); else plugin.abilities.activate(p);
    }

    /** Shift + F opens the Progression Menu (Minecraft cannot intercept the 'E' key from a server plugin). */
    @EventHandler(priority = EventPriority.HIGH)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        if (p.isSneaking() && plugin.players.get(p) != null) {
            e.setCancelled(true);
            plugin.menus.open(p, MenuType.OVERVIEW);
            return;
        }
        if (plugin.cores.isCore(e.getMainHandItem()) || plugin.cores.isCore(e.getOffHandItem())) e.setCancelled(true);
    }

    @EventHandler
    public void onHeld(PlayerItemHeldEvent e) { plugin.hud.onHeldChange(e.getPlayer(), e.getNewSlot()); }
}
