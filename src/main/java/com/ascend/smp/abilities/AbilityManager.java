package com.ascend.smp.abilities;

import com.ascend.smp.AscendSMP;
import com.ascend.smp.missions.MissionType;
import com.ascend.smp.player.PlayerData;
import com.ascend.smp.utilities.Text;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

public final class AbilityManager {
    private final AscendSMP plugin;
    private final Map<UUID, Long> lastUse = new HashMap<>();

    public AbilityManager(AscendSMP plugin) { this.plugin = plugin; }

    public boolean isAvailable(PlayerData d, Ability a) {
        if (!a.enabled) return false;
        if (a.isEclipse()) return d.eclUnlocked || d.unlocked.contains("eclipse");
        if (!a.origin.equals(d.origin)) return false;
        return d.stage >= a.stage || d.unlocked.contains(a.id);
    }

    public List<Ability> available(PlayerData d) {
        List<Ability> out = new ArrayList<>();
        for (Ability a : plugin.registry.forOrigin(d.origin)) if (isAvailable(d, a)) out.add(a);
        Ability ecl = plugin.registry.get("eclipse");
        if (ecl != null && isAvailable(d, ecl)) out.add(ecl);
        return out;
    }

    public void syncUnlocks(PlayerData d) {
        if (d.origin == null) return;
        for (Ability a : plugin.registry.forOrigin(d.origin)) if (d.stage >= a.stage && d.unlocked.add(a.id)) d.dirty = true;
    }

    public Ability selected(PlayerData d) {
        List<Ability> av = available(d);
        if (av.isEmpty()) return null;
        if (d.selectedAbility != null) for (Ability a : av) if (a.id.equals(d.selectedAbility)) return a;
        return av.get(0);
    }

    public void select(Player p, Ability a) {
        PlayerData d = plugin.players.get(p);
        if (d == null || !isAvailable(d, a)) return;
        d.selectedAbility = a.id;
        d.dirty = true;
        p.sendActionBar(Text.c(a.name + " &8| &7" + stateText(d, a)));
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.6f);
        plugin.hud.forceRefreshBar(p);
    }

    public void cycle(Player p) {
        PlayerData d = plugin.players.get(p);
        if (d == null) return;
        List<Ability> av = available(d);
        if (av.isEmpty()) { plugin.cfg.send(p, "ability-none"); return; }
        Ability cur = selected(d);
        int idx = cur == null ? -1 : av.indexOf(cur);
        select(p, av.get((idx + 1) % av.size()));
    }

    public long remainingMs(PlayerData d, Ability a) {
        Long e = d.cooldowns.get(a.id);
        return e == null ? 0 : Math.max(0, e - System.currentTimeMillis());
    }

    public String stateText(PlayerData d, Ability a) {
        long rem = remainingMs(d, a);
        return rem > 0 ? "&c" + Text.time((long) Math.ceil(rem / 1000.0)) : "&aReady";
    }

    public double effectiveCooldown(PlayerData d, Ability a) {
        return Math.max(1.0, a.cooldown * (1.0 - plugin.evolution.stage(d.stage).cooldownReduction));
    }

    public void activate(Player p) {
        PlayerData d = plugin.players.get(p);
        if (d == null) return;
        if (!plugin.cfg.main().getBoolean("abilities.enabled", true)) return;
        if (!p.hasPermission("ascend.ability.use")) { plugin.cfg.send(p, "no-permission"); return; }
        if (plugin.cfg.main().getStringList("abilities.disabled-worlds").contains(p.getWorld().getName())) {
            p.sendActionBar(plugin.cfg.plain("ability-world-disabled")); return;
        }
        long now = System.currentTimeMillis();
        long delay = plugin.cfg.main().getLong("abilities.global-delay-ms", 300);
        Long last = lastUse.get(p.getUniqueId());
        if (last != null && now - last < delay) return;
        lastUse.put(p.getUniqueId(), now);

        Ability a = selected(d);
        if (a == null) { plugin.cfg.send(p, "ability-none"); return; }
        long rem = remainingMs(d, a);
        if (rem > 0) {
            p.sendActionBar(plugin.cfg.plain("ability-cooldown", "ability", a.name, "time", Text.time((long) Math.ceil(rem / 1000.0))));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.6f);
            return;
        }
        boolean ok;
        try {
            ok = a.exec.run(new AbilityContext(plugin, p, d, a));
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "Ability " + a.id + " failed for " + p.getName(), t);
            plugin.cfg.send(p, "ability-error");
            return;
        }
        if (!ok) return;
        d.cooldowns.put(a.id, System.currentTimeMillis() + (long) (effectiveCooldown(d, a) * 1000));
        d.dirty = true;
        plugin.missions.progress(p, MissionType.USE_ABILITY, 1, null);
        plugin.hud.forceRefreshBar(p);
    }

    public void forget(UUID id) { lastUse.remove(id); }
}
