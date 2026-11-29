package com.ascend.smp.listeners;

import com.ascend.smp.AscendSMP;
import com.ascend.smp.origins.Origin;
import com.ascend.smp.player.PlayerData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;

public final class CombatListener implements Listener {
    private final AscendSMP plugin;

    public CombatListener(AscendSMP plugin) { this.plugin = plugin; }

    /** Combat tag: only real PvP damage (including projectiles and ability damage) tags both players. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPvp(EntityDamageByEntityEvent e) {
        Entity damager = e.getDamager();
        if (damager instanceof Projectile pr && pr.getShooter() instanceof Entity shooter) damager = shooter;
        if (e.getEntity() instanceof Player victim && damager instanceof Player attacker && !victim.equals(attacker)) {
            plugin.combat.tag(attacker, victim);
        }
    }

    /** Origin passives: immunities and vulnerabilities by damage cause. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        PlayerData d = plugin.players.get(p);
        if (d == null) return;
        Origin o = plugin.origins.get(d.origin);
        if (o == null) return;
        EntityDamageEvent.DamageCause c = e.getCause();
        if (o.immune.contains(c)) {
            e.setCancelled(true);
            if (c == EntityDamageEvent.DamageCause.FIRE || c == EntityDamageEvent.DamageCause.FIRE_TICK) p.setFireTicks(0);
            return;
        }
        Double mult = o.vulnerable.get(c);
        if (mult != null) e.setDamage(e.getDamage() * mult);
    }
}
