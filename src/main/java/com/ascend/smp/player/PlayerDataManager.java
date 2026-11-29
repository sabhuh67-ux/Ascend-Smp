package com.ascend.smp.player;

import com.ascend.smp.AscendSMP;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

public final class PlayerDataManager {
    private final AscendSMP plugin;
    private final Map<UUID, PlayerData> cache = new ConcurrentHashMap<>();
    private final Map<UUID, PlayerData> pending = new ConcurrentHashMap<>();

    public PlayerDataManager(AscendSMP plugin) { this.plugin = plugin; }

    /** Called from AsyncPlayerPreLoginEvent (off the main thread). Throws if the DB cannot be read. */
    public void preload(UUID uuid, String name) throws Exception {
        PlayerData d = plugin.db.loadPlayer(uuid, name, plugin.missions.today()).get(15, TimeUnit.SECONDS);
        d.name = name;
        pending.put(uuid, d);
    }

    /** Called on join: promotes pending data (or loads blocking as a fallback, e.g. after /reload). */
    public PlayerData activate(Player p) {
        PlayerData d = pending.remove(p.getUniqueId());
        if (d == null) {
            try {
                d = plugin.db.loadPlayer(p.getUniqueId(), p.getName(), plugin.missions.today()).get(15, TimeUnit.SECONDS);
            } catch (Exception e) {
                plugin.getLogger().severe("Could not load data for " + p.getName() + ": " + e);
                return null;
            }
        }
        d.name = p.getName();
        cache.put(p.getUniqueId(), d);
        return d;
    }

    public PlayerData get(Player p) { return cache.get(p.getUniqueId()); }
    public PlayerData get(UUID id) { return cache.get(id); }

    public void unload(UUID id) {
        PlayerData d = cache.remove(id);
        if (d != null) plugin.db.savePlayer(d.copy());
    }

    public void saveDirty() {
        for (PlayerData d : cache.values()) {
            if (d.dirty) { d.dirty = false; plugin.db.savePlayer(d.copy()); }
        }
    }

    public void saveAll() {
        for (PlayerData d : cache.values()) { d.dirty = false; plugin.db.savePlayer(d.copy()); }
    }

    public void purgePending() {
        long cutoff = System.currentTimeMillis() - 120_000L;
        pending.values().removeIf(d -> d.loadedAt < cutoff);
    }

    public int online() { return cache.size(); }
}
