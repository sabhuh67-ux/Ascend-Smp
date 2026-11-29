package com.ascend.smp.combat;

import com.ascend.smp.AscendSMP;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Combat tags are kept by UUID with an absolute expiry, so they survive reconnects (a player cannot
 * clear a tag by relogging) and are purged once expired (no leak).
 */
public final class CombatManager {
    private final AscendSMP plugin;
    private final Map<UUID, Long> tags = new HashMap<>();

    public CombatManager(AscendSMP plugin) { this.plugin = plugin; }

    private long durationMs() { return Math.max(1, plugin.cfg.main().getInt("combat.duration-seconds", 10)) * 1000L; }

    public void tag(Player a, Player b) {
        long until = System.currentTimeMillis() + durationMs();
        tags.put(a.getUniqueId(), until);
        tags.put(b.getUniqueId(), until);
    }

    public boolean isTagged(Player p) {
        Long t = tags.get(p.getUniqueId());
        if (t == null) return false;
        if (t <= System.currentTimeMillis()) { tags.remove(p.getUniqueId()); return false; }
        return true;
    }

    public long remaining(Player p) {
        Long t = tags.get(p.getUniqueId());
        if (t == null) return 0;
        return Math.max(0, (long) Math.ceil((t - System.currentTimeMillis()) / 1000.0));
    }

    public void clear(UUID id) { tags.remove(id); }

    public void purge() {
        long now = System.currentTimeMillis();
        tags.values().removeIf(t -> t <= now);
    }

    public void onQuit(Player p) {
        if (isTagged(p) && plugin.cfg.main().getBoolean("combat.punish-logout", false)) {
            tags.remove(p.getUniqueId());
            p.setHealth(0.0);
        }
    }
}
