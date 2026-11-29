package com.ascend.smp.evolution;

import com.ascend.smp.AscendSMP;
import com.ascend.smp.player.PlayerData;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.*;

public final class EvolutionManager {
    public static final class Stage {
        public int index; public String name = "Stage";
        public long cost, rewardEssence;
        public int missions, mobKills, playerKills;
        public double cooldownReduction, damageMult = 1, durationMult = 1, essenceMult = 1;
        public List<String> perks = new ArrayList<>(), rewardCommands = new ArrayList<>();
    }

    public static final class Req {
        public final String label; public final long have, need;
        public Req(String label, long have, long need) { this.label = label; this.have = have; this.need = need; }
        public boolean met() { return have >= need; }
    }

    private final AscendSMP plugin;
    private final TreeMap<Integer, Stage> stages = new TreeMap<>();

    public EvolutionManager(AscendSMP plugin) { this.plugin = plugin; reload(); }

    public void reload() {
        TreeMap<Integer, Stage> fresh = new TreeMap<>();
        ConfigurationSection root = plugin.cfg.get("evolution.yml").getConfigurationSection("stages");
        if (root != null) {
            for (String k : root.getKeys(false)) {
                int idx;
                try { idx = Integer.parseInt(k); } catch (NumberFormatException e) { continue; }
                ConfigurationSection s = root.getConfigurationSection(k);
                if (s == null) continue;
                Stage st = new Stage();
                st.index = idx;
                st.name = s.getString("name", "Stage " + idx);
                st.cost = s.getLong("cost", 0); st.missions = s.getInt("missions", 0);
                st.mobKills = s.getInt("mob-kills", 0); st.playerKills = s.getInt("player-kills", 0);
                st.cooldownReduction = Math.max(0, Math.min(0.9, s.getDouble("cooldown-reduction", 0)));
                st.damageMult = s.getDouble("damage-multiplier", 1); st.durationMult = s.getDouble("duration-multiplier", 1);
                st.essenceMult = s.getDouble("essence-multiplier", 1);
                st.rewardEssence = s.getLong("reward-essence", 0);
                st.perks = s.getStringList("perks"); st.rewardCommands = s.getStringList("reward-commands");
                fresh.put(idx, st);
            }
        }
        if (fresh.isEmpty()) { Stage s = new Stage(); s.index = 1; s.name = "Dormant"; fresh.put(1, s); }
        stages.clear();
        stages.putAll(fresh);
    }

    public int maxStage() { return stages.lastKey(); }

    public Stage stage(int i) {
        Stage s = stages.get(i);
        return s != null ? s : stages.floorEntry(Math.max(1, i)) != null ? stages.floorEntry(Math.max(1, i)).getValue() : stages.firstEntry().getValue();
    }

    public List<Req> requirements(PlayerData d, Stage next) {
        List<Req> r = new ArrayList<>();
        if (next.cost > 0) r.add(new Req("Essence", d.essence, next.cost));
        if (next.missions > 0) r.add(new Req("Missions completed", d.missionsCompleted, next.missions));
        if (next.mobKills > 0) r.add(new Req("Hostile mobs defeated", d.mobKills, next.mobKills));
        if (next.playerKills > 0) r.add(new Req("Players defeated", d.kills, next.playerKills));
        return r;
    }

    public boolean canEvolve(PlayerData d) {
        if (d.stage >= maxStage()) return false;
        Stage next = stage(d.stage + 1);
        for (Req r : requirements(d, next)) if (!r.met()) return false;
        return true;
    }

    /** Validated evolution: checks combat + requirements, spends Essence, applies rewards. */
    public boolean evolve(Player p) {
        PlayerData d = plugin.players.get(p);
        if (d == null) return false;
        if (plugin.cfg.main().getBoolean("combat.block-progression", true) && plugin.combat.isTagged(p)) {
            p.sendActionBar(plugin.cfg.plain("combat-action-blocked", "seconds", String.valueOf(plugin.combat.remaining(p))));
            return false;
        }
        if (d.stage >= maxStage()) { plugin.cfg.send(p, "evolve-max"); return false; }
        Stage next = stage(d.stage + 1);
        if (!canEvolve(d)) { plugin.cfg.send(p, "evolve-unmet"); return false; }
        if (next.cost > 0 && !plugin.essence.spend(p, next.cost, "evolution")) { plugin.cfg.send(p, "evolve-unmet"); return false; }
        applyStage(p, d, next.index, true);
        if (next.rewardEssence > 0) plugin.essence.grant(p, next.rewardEssence, "evolution-reward");
        for (String cmd : next.rewardCommands) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("%player%", p.getName()));
        }
        return true;
    }

    /** Sets the stage (used by evolve and by admin). */
    public void applyStage(Player p, PlayerData d, int stageIdx, boolean celebrate) {
        d.stage = Math.max(1, Math.min(maxStage(), stageIdx));
        d.dirty = true;
        plugin.abilities.syncUnlocks(d);
        plugin.cores.refresh(p);
        plugin.hud.refresh(p);
        if (!celebrate) return;
        Stage st = stage(d.stage);
        p.showTitle(Title.title(plugin.cfg.plain("evolve-title", "stage", st.name),
                plugin.cfg.plain("evolve-subtitle", "n", String.valueOf(d.stage), "max", String.valueOf(maxStage())),
                Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(700))));
        p.sendMessage(plugin.cfg.msg("evolve-success", "stage", st.name));
        for (String perk : st.perks) p.sendMessage(Component.text("  ").append(plugin.cfg.plain("perk-line", "perk", perk)));
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 0.7f);
        p.playSound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.8f, 1.2f);
        for (int i = 0; i < 40; i++) {
            double a = Math.PI * 2 * i / 40;
            p.getWorld().spawnParticle(Particle.END_ROD, p.getLocation().add(Math.cos(a) * 1.2, 0.1 + i * 0.045, Math.sin(a) * 1.2), 1, 0, 0, 0, 0);
        }
        if (d.stage >= plugin.cfg.get("evolution.yml").getInt("broadcast-from-stage", 4)) {
            Bukkit.broadcast(plugin.cfg.msg("evolve-broadcast", "player", p.getName(), "stage", st.name));
        }
    }
}
