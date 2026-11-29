package com.ascend.smp.essence;

import com.ascend.smp.AscendSMP;
import com.ascend.smp.player.PlayerData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

/** All Essence changes go through here: validated, capped per source per day, logged. */
public final class EssenceManager {
    private static final long MAX_BALANCE = 1_000_000_000_000L;
    private final AscendSMP plugin;

    public EssenceManager(AscendSMP plugin) { this.plugin = plugin; }

    /** Earning from a configured source: evolution multiplier + daily cap apply. Returns amount actually granted. */
    public long add(Player p, long amount, String source) {
        PlayerData d = plugin.players.get(p);
        if (d == null || amount <= 0) return 0;
        ConfigurationSection src = plugin.cfg.main().getConfigurationSection("essence.sources." + source);
        long amt = amount;
        if (src != null) {
            amt = Math.round(amount * plugin.evolution.stage(d.stage).essenceMult);
            long cap = src.getLong("daily-cap", -1);
            if (cap >= 0) {
                int day = plugin.missions.today();
                if (d.capDay != day) { d.capDay = day; d.caps.clear(); }
                long room = cap - d.caps.getOrDefault(source, 0L);
                if (room <= 0) return 0;
                amt = Math.min(amt, room);
                d.caps.merge(source, amt, Long::sum);
            }
        }
        return credit(p, d, amt, source);
    }

    /** Fixed rewards (missions, evolution rewards, admin): no cap, no multiplier. */
    public long grant(Player p, long amount, String source) {
        PlayerData d = plugin.players.get(p);
        if (d == null || amount <= 0) return 0;
        return credit(p, d, amount, source);
    }

    private long credit(Player p, PlayerData d, long amt, String source) {
        if (amt <= 0) return 0;
        amt = Math.min(amt, MAX_BALANCE - d.essence);
        if (amt <= 0) return 0;
        d.essence += amt;
        d.essenceEarned += amt;
        d.dirty = true;
        plugin.db.logEssence(d.uuid, amt, source);
        plugin.hud.refresh(p);
        return amt;
    }

    /** Validated spend. Returns false (and changes nothing) if the balance is insufficient. */
    public boolean spend(Player p, long amount, String reason) {
        PlayerData d = plugin.players.get(p);
        if (d == null || amount <= 0 || d.essence < amount) return false;
        d.essence -= amount;
        d.essenceSpent += amount;
        d.dirty = true;
        plugin.db.logEssence(d.uuid, -amount, reason);
        plugin.hud.refresh(p);
        return true;
    }

    /** Admin: set exact balance (does not touch earned/spent stats). */
    public void set(Player p, long amount) {
        PlayerData d = plugin.players.get(p);
        if (d == null) return;
        long clamped = Math.max(0, Math.min(MAX_BALANCE, amount));
        plugin.db.logEssence(d.uuid, clamped - d.essence, "admin-set");
        d.essence = clamped;
        d.dirty = true;
        plugin.hud.refresh(p);
    }

    /** Admin: remove up to 'amount'; returns amount removed. */
    public long take(Player p, long amount) {
        PlayerData d = plugin.players.get(p);
        if (d == null || amount <= 0) return 0;
        long t = Math.min(d.essence, amount);
        d.essence -= t;
        d.dirty = true;
        plugin.db.logEssence(d.uuid, -t, "admin-take");
        plugin.hud.refresh(p);
        return t;
    }
}
