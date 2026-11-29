package com.ascend.smp.listeners;

import com.ascend.smp.AscendSMP;
import com.ascend.smp.gui.MenuType;
import com.ascend.smp.missions.MissionType;
import com.ascend.smp.origins.Origin;
import com.ascend.smp.player.PlayerData;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.*;

import java.util.HashMap;
import java.util.Map;

public final class PlayerListener implements Listener {
    private final AscendSMP plugin;
    private final Map<String, Long> pvpRewardCooldown = new HashMap<>();

    public PlayerListener(AscendSMP plugin) { this.plugin = plugin; }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent e) {
        if (e.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) return;
        try {
            plugin.players.preload(e.getUniqueId(), e.getName());
        } catch (Exception ex) {
            plugin.getLogger().severe("Could not load player data for " + e.getName() + ": " + ex);
            e.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER,
                    Component.text("ASCEND SMP: your data could not be loaded. Please try again in a moment."));
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) { setup(e.getPlayer()); }

    /** Also used on plugin enable so a /reload does not leave online players without data. */
    public void setup(Player p) {
        PlayerData d = plugin.players.activate(p);
        if (d == null) { p.kick(Component.text("ASCEND SMP: could not load your data. Please rejoin.")); return; }
        plugin.missions.ensureDay(d);
        if (d.origin == null) {
            if (plugin.origins.chooseMode()) {
                Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) plugin.menus.open(p, MenuType.ORIGIN_SELECT); }, 20L);
            } else {
                Origin o = plugin.origins.random();
                if (o != null) plugin.origins.assign(p, d, o, true);
            }
        } else {
            if (plugin.origins.get(d.origin) == null) {
                plugin.getLogger().warning(p.getName() + " has origin '" + d.origin + "' which is not loaded (removed from config?).");
            }
            plugin.abilities.syncUnlocks(d);
            plugin.cores.enforce(p);
        }
        plugin.missions.claimServer(p);
        plugin.hud.refresh(p);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        plugin.combat.onQuit(p);          // may kill a tagged logger (config) - must run before unload
        plugin.eclipse.onQuit(p);
        plugin.hud.remove(p);
        plugin.menus.forget(p.getUniqueId());
        plugin.missions.forget(p.getUniqueId());
        plugin.abilities.forget(p.getUniqueId());
        plugin.players.unload(p.getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent e) {
        Player v = e.getEntity();
        e.getDrops().removeIf(plugin.cores::isCore);   // the Core never drops
        PlayerData d = plugin.players.get(v);
        if (d != null) {
            d.deaths++; d.dirty = true;
            plugin.eclipse.onPlayerDeath(v, d);
        }
        plugin.combat.clear(v.getUniqueId());

        Player k = v.getKiller();
        if (k == null || k.equals(v)) return;
        PlayerData kd = plugin.players.get(k);
        if (kd == null) return;
        kd.kills++; kd.dirty = true;
        plugin.missions.progress(k, MissionType.KILL_PLAYER, 1, null);
        // anti-farm: the same killer/victim pair only earns Essence once per cooldown window
        long now = System.currentTimeMillis();
        long cd = plugin.cfg.main().getLong("essence.sources.pvp-kill.victim-cooldown-seconds", 900) * 1000L;
        String key = k.getUniqueId() + ":" + v.getUniqueId();
        Long last = pvpRewardCooldown.get(key);
        if (last == null || now - last >= cd) {
            pvpRewardCooldown.put(key, now);
            plugin.essence.add(k, plugin.cfg.main().getLong("essence.sources.pvp-kill.amount", 40), "pvp-kill");
        }
        if (pvpRewardCooldown.size() > 500) pvpRewardCooldown.values().removeIf(t -> now - t >= cd);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline()) { plugin.cores.enforce(p); plugin.hud.refresh(p); } });
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline()) plugin.cores.enforce(p); });
    }
}
