package com.ascend.smp.listeners;

import com.ascend.smp.AscendSMP;
import com.ascend.smp.missions.MissionType;
import com.ascend.smp.player.PlayerData;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;

/** Essence earning, mission progress and Eclipse tracking from world events, with anti-farm protection. */
public final class ProgressListener implements Listener {
    private static final int PLACED_CACHE = 20000;
    private final AscendSMP plugin;
    private final NamespacedKey kNoReward;
    private final Map<UUID, Set<Long>> placed = new HashMap<>();

    public ProgressListener(AscendSMP plugin) {
        this.plugin = plugin;
        this.kNoReward = new NamespacedKey(plugin, "no_reward");
    }

    private static long key(Block b) {
        return ((long) (b.getX() & 0x3FFFFFF) << 38) | ((long) (b.getZ() & 0x3FFFFFF) << 12) | (b.getY() & 0xFFF);
    }

    private Set<Long> placedSet(World w) {
        return placed.computeIfAbsent(w.getUID(), k -> Collections.newSetFromMap(new LinkedHashMap<Long, Boolean>(64, 0.75f, false) {
            @Override protected boolean removeEldestEntry(Map.Entry<Long, Boolean> eldest) { return size() > PLACED_CACHE; }
        }));
    }

    /** Mobs from spawners / eggs never give rewards. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (plugin.cfg.main().getStringList("essence.no-reward-spawn-reasons").contains(e.getSpawnReason().name())) {
            e.getEntity().getPersistentDataContainer().set(kNoReward, PersistentDataType.BYTE, (byte) 1);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent e) {
        LivingEntity dead = e.getEntity();
        if (plugin.eclipse.isTrialMob(dead)) { plugin.eclipse.onTrialMobDeath(dead); return; }
        boolean noReward = dead.getPersistentDataContainer().has(kNoReward, PersistentDataType.BYTE);
        Player killer = dead.getKiller();
        if (!noReward) plugin.eclipse.onEntityDeath(dead, killer);
        if (killer == null || noReward || !(dead instanceof Enemy)) return;
        PlayerData d = plugin.players.get(killer);
        if (d == null) return;
        d.mobKills++; d.dirty = true;
        plugin.essence.add(killer, plugin.cfg.main().getLong("essence.sources.mob-kill.amount", 3), "mob-kill");
        plugin.missions.progress(killer, MissionType.KILL_HOSTILE, 1, null);
        plugin.eclipse.onHostileKill(killer, d);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (e.getPlayer().getGameMode() == GameMode.SURVIVAL) placedSet(e.getBlock().getWorld()).add(key(e.getBlock()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (p.getGameMode() != GameMode.SURVIVAL) return;
        Block b = e.getBlock();
        Set<Long> set = placed.get(b.getWorld().getUID());
        if (set != null && set.remove(key(b))) return;          // player-placed: never counts
        String type = b.getType().name();
        plugin.missions.progress(p, MissionType.MINE, 1, type);
        int v = plugin.cfg.main().getInt("essence.sources.ore.values." + type, 0);
        if (v > 0) plugin.essence.add(p, v, "ore");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        if (e.getState() == PlayerFishEvent.State.CAUGHT_FISH) plugin.missions.progress(e.getPlayer(), MissionType.FISH, 1, null);
    }
}
