package com.ascend.smp.eclipse;

import com.ascend.smp.AscendSMP;
import com.ascend.smp.missions.MissionType;
import com.ascend.smp.player.PlayerData;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.*;
import org.bukkit.persistence.PersistentDataType;

import java.io.IOException;
import java.time.Duration;
import java.util.*;

/** The hidden Eclipse progression: 8 configurable steps, tracked silently until the player reaches the reveal stage. */
public final class EclipseManager {
    public static final class Step {
        public final String name, detail; public final boolean done;
        public Step(String name, String detail, boolean done) { this.name = name; this.detail = detail; this.done = done; }
    }

    private final AscendSMP plugin;
    private final NamespacedKey kTrialMob;
    private final Random rng = new Random();

    // final trial (only one at a time, server-wide)
    private UUID trialPlayer;
    private final Set<UUID> trialMobs = new HashSet<>();
    private int wave;
    private long trialStart;
    private boolean waveSpawning;

    public EclipseManager(AscendSMP plugin) {
        this.plugin = plugin;
        this.kTrialMob = new NamespacedKey(plugin, "trial_mob");
    }

    public void reload() { /* everything is read lazily from eclipse.yml */ }

    private ConfigurationSection cfg() { return plugin.cfg.get("eclipse.yml"); }
    public boolean enabled() { return cfg().getBoolean("enabled", true); }

    public boolean isRevealed(PlayerData d) {
        return enabled() && (d.eclUnlocked || d.stage >= cfg().getInt("reveal-stage", 5));
    }

    // ---------------------------------------------------------------- configured content
    public List<String> configuredLocationIds() {
        List<String> out = new ArrayList<>();
        ConfigurationSection s = cfg().getConfigurationSection("locations");
        if (s != null) for (String id : s.getKeys(false)) if (s.getBoolean(id + ".configured", false)) out.add(id);
        return out;
    }

    public List<String> allLocationIds() {
        ConfigurationSection s = cfg().getConfigurationSection("locations");
        return s == null ? List.of() : new ArrayList<>(s.getKeys(false));
    }

    public String locationName(String id) { return cfg().getString("locations." + id + ".display", id); }
    public Set<String> fragmentIds() {
        ConfigurationSection s = cfg().getConfigurationSection("fragments");
        return s == null ? Set.of() : new LinkedHashSet<>(s.getKeys(false));
    }
    public String fragmentName(String id) { return cfg().getString("fragments." + id + ".display", id); }
    public boolean altarConfigured() { return cfg().getBoolean("altar.configured", false); }

    // ---------------------------------------------------------------- checklist
    public List<Step> steps(PlayerData d) {
        ConfigurationSection r = cfg().getConfigurationSection("requirements");
        int stageReq = r.getInt("mythic-stage", 5), missionsReq = r.getInt("missions", 30);
        int locReq = r.getInt("locations-required", 5), fragReq = r.getInt("fragments-required", 4);
        int streakReq = r.getInt("challenge.kill-streak", 150);
        List<Step> s = new ArrayList<>();
        s.add(new Step("Mythic Origin", "Stage " + d.stage + "/" + stageReq, d.stage >= stageReq));
        s.add(new Step("Missions", d.missionsCompleted + "/" + missionsReq, d.missionsCompleted >= missionsReq));
        s.add(new Step("Special Locations", d.eclLocations.size() + "/" + locReq, d.eclLocations.size() >= locReq));
        s.add(new Step("Defeat the Boss", d.eclBoss ? "Defeated" : "Undefeated", d.eclBoss));
        s.add(new Step("Special Challenge", d.eclChallengeDone ? "Complete" : d.eclStreak + "/" + streakReq + " streak", d.eclChallengeDone));
        s.add(new Step("Fragments", d.eclFragments.size() + "/" + fragReq, d.eclFragments.size() >= fragReq));
        s.add(new Step("Eclipse Altar", d.eclAltar ? "Activated" : "Dormant", d.eclAltar));
        s.add(new Step("Final Trial", d.eclTrialDone ? "Passed" : "Not attempted", d.eclTrialDone));
        return s;
    }

    private boolean prerequisitesMet(PlayerData d) {
        List<Step> s = steps(d);
        for (int i = 0; i < 6; i++) if (!s.get(i).done) return false;
        return true;
    }

    // ---------------------------------------------------------------- discovery (called once per second)
    public void tick(Player p, PlayerData d) {
        if (!enabled() || d.eclUnlocked) return;
        if (d.eclLocations.size() < cfg().getInt("requirements.locations-required", 5) + 5) {
            ConfigurationSection locs = cfg().getConfigurationSection("locations");
            if (locs != null) {
                Location pl = p.getLocation();
                for (String id : locs.getKeys(false)) {
                    if (d.eclLocations.contains(id) || !locs.getBoolean(id + ".configured", false)) continue;
                    World w = Bukkit.getWorld(locs.getString(id + ".world", ""));
                    if (w == null || !w.equals(pl.getWorld())) continue;
                    double r = locs.getDouble(id + ".radius", 12);
                    Location c = new Location(w, locs.getDouble(id + ".x"), locs.getDouble(id + ".y"), locs.getDouble(id + ".z"));
                    if (c.distanceSquared(pl) <= r * r) discover(p, d, id);
                }
            }
        }
        if (trialPlayer != null && trialPlayer.equals(p.getUniqueId())) checkTrialBounds(p);
    }

    private void discover(Player p, PlayerData d, String id) {
        d.eclLocations.add(id);
        d.dirty = true;
        int need = cfg().getInt("requirements.locations-required", 5);
        if (isRevealed(d)) {
            p.sendMessage(plugin.cfg.msg("eclipse-location", "location", locationName(id),
                    "n", String.valueOf(d.eclLocations.size()), "need", String.valueOf(need)));
            p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 0.7f);
        } else {
            p.sendActionBar(plugin.cfg.plain("eclipse-resonance"));
        }
        plugin.missions.progress(p, MissionType.DISCOVER, 1, id);
    }

    // ---------------------------------------------------------------- boss / fragments / challenge
    public void onEntityDeath(LivingEntity dead, Player killer) {
        if (!enabled()) return;
        Set<Player> credited = new HashSet<>();
        if (killer != null) credited.add(killer);
        double radius = cfg().getDouble("requirements.boss.credit-radius", 48);
        EntityType bossType = parseType(cfg().getString("requirements.boss.entity", "WITHER"));
        ConfigurationSection frags = cfg().getConfigurationSection("fragments");
        boolean relevant = dead.getType() == bossType;
        if (!relevant && frags != null) {
            for (String id : frags.getKeys(false)) if (parseType(frags.getString(id + ".entity")) == dead.getType()) relevant = true;
        }
        if (!relevant) return;
        for (Player near : dead.getWorld().getNearbyPlayers(dead.getLocation(), radius)) credited.add(near);

        for (Player p : credited) {
            PlayerData d = plugin.players.get(p);
            if (d == null) continue;
            if (dead.getType() == bossType && !d.eclBoss) {
                d.eclBoss = true; d.dirty = true;
                if (isRevealed(d)) p.sendMessage(plugin.cfg.msg("eclipse-boss", "boss", cfg().getString("requirements.boss.display", "the boss")));
            }
            if (frags != null) {
                for (String id : frags.getKeys(false)) {
                    if (parseType(frags.getString(id + ".entity")) != dead.getType() || d.eclFragments.contains(id)) continue;
                    if (rng.nextDouble() <= frags.getDouble(id + ".chance", 1.0)) {
                        d.eclFragments.add(id); d.dirty = true;
                        if (isRevealed(d)) {
                            p.sendMessage(plugin.cfg.msg("eclipse-fragment", "fragment", fragmentName(id),
                                    "n", String.valueOf(d.eclFragments.size()), "need", String.valueOf(cfg().getInt("requirements.fragments-required", 4))));
                            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 0.5f);
                        } else p.sendActionBar(plugin.cfg.plain("eclipse-resonance"));
                    }
                }
            }
        }
    }

    public void onHostileKill(Player p, PlayerData d) {
        if (!enabled() || d.eclChallengeDone) return;
        d.eclStreak++;
        d.dirty = true;
        if (d.eclStreak >= cfg().getInt("requirements.challenge.kill-streak", 150)) {
            d.eclChallengeDone = true;
            if (isRevealed(d)) p.sendMessage(plugin.cfg.msg("eclipse-challenge", "challenge", cfg().getString("requirements.challenge.display", "Challenge")));
            else p.sendActionBar(plugin.cfg.plain("eclipse-resonance"));
        }
    }

    public void onPlayerDeath(Player p, PlayerData d) {
        if (!d.eclChallengeDone && d.eclStreak != 0) { d.eclStreak = 0; d.dirty = true; }
        if (trialPlayer != null && trialPlayer.equals(p.getUniqueId())) failTrial("death");
    }

    private EntityType parseType(String s) {
        if (s == null) return null;
        try { return EntityType.valueOf(s.toUpperCase(Locale.ROOT)); } catch (IllegalArgumentException e) { return null; }
    }

    // ---------------------------------------------------------------- altar
    public boolean isAltar(Block b) {
        if (b == null || !enabled() || !altarConfigured()) return false;
        ConfigurationSection a = cfg().getConfigurationSection("altar");
        return b.getWorld().getName().equals(a.getString("world")) && b.getX() == a.getInt("x")
                && b.getY() == a.getInt("y") && b.getZ() == a.getInt("z");
    }

    public void interactAltar(Player p) {
        PlayerData d = plugin.players.get(p);
        if (d == null) return;
        if (d.eclUnlocked) { p.sendActionBar(plugin.cfg.plain("eclipse-already")); return; }
        if (!prerequisitesMet(d)) { p.sendActionBar(plugin.cfg.plain("eclipse-altar-silent")); return; }
        if (!d.eclAltar) {
            long cost = cfg().getLong("requirements.altar-cost", 5000);
            if (!plugin.essence.spend(p, cost, "eclipse-altar")) {
                p.sendMessage(plugin.cfg.msg("eclipse-altar-cost", "cost", String.valueOf(cost)));
                return;
            }
            d.eclAltar = true; d.dirty = true;
            p.getWorld().strikeLightningEffect(p.getLocation());
            p.sendMessage(plugin.cfg.msg("eclipse-altar-on"));
            return;
        }
        if (d.eclTrialDone) return;
        if (plugin.cfg.main().getBoolean("combat.block-progression", true) && plugin.combat.isTagged(p)) {
            p.sendActionBar(plugin.cfg.plain("combat-action-blocked", "seconds", String.valueOf(plugin.combat.remaining(p))));
            return;
        }
        if (trialPlayer != null) { p.sendMessage(plugin.cfg.msg("eclipse-trial-busy")); return; }
        startTrial(p);
    }

    // ---------------------------------------------------------------- final trial
    private Location altarLoc() {
        ConfigurationSection a = cfg().getConfigurationSection("altar");
        World w = Bukkit.getWorld(a.getString("world", ""));
        return w == null ? null : new Location(w, a.getInt("x") + 0.5, a.getInt("y"), a.getInt("z") + 0.5);
    }

    private void startTrial(Player p) {
        trialPlayer = p.getUniqueId();
        trialStart = System.currentTimeMillis();
        wave = 0;
        trialMobs.clear();
        p.sendMessage(plugin.cfg.msg("eclipse-trial-start"));
        p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.6f, 1.2f);
        spawnWave(p);
    }

    private void spawnWave(Player p) {
        List<String> waves = cfg().getStringList("trial.waves");
        Location altar = altarLoc();
        if (altar == null || wave >= waves.size()) return;
        int spawned = 0;
        for (String part : waves.get(wave).split(",")) {
            String[] kv = part.trim().split(":");
            EntityType type = parseType(kv[0].trim());
            if (type == null || !type.isSpawnable() || !type.isAlive()) { plugin.getLogger().warning("eclipse.yml trial: bad entity '" + kv[0] + "'"); continue; }
            int count = 1;
            try { if (kv.length > 1) count = Math.max(1, Math.min(30, Integer.parseInt(kv[1].trim()))); } catch (NumberFormatException ignored) { }
            for (int i = 0; i < count; i++) {
                double ang = rng.nextDouble() * Math.PI * 2, rad = 7 + rng.nextDouble() * 6;
                int x = (int) Math.floor(altar.getX() + Math.cos(ang) * rad), z = (int) Math.floor(altar.getZ() + Math.sin(ang) * rad);
                int hy = altar.getWorld().getHighestBlockYAt(x, z) + 1;
                double y = Math.abs(hy - altar.getY()) <= 6 ? hy : altar.getY() + 1;
                Entity e = altar.getWorld().spawnEntity(new Location(altar.getWorld(), x + 0.5, y, z + 0.5), type);
                e.getPersistentDataContainer().set(kTrialMob, PersistentDataType.BYTE, (byte) 1);
                if (e instanceof LivingEntity le) le.setRemoveWhenFarAway(false);
                if (e instanceof Mob m) m.setTarget(p);
                trialMobs.add(e.getUniqueId());
                spawned++;
            }
        }
        p.sendMessage(plugin.cfg.msg("eclipse-trial-wave", "wave", String.valueOf(wave + 1), "total", String.valueOf(waves.size())));
        if (spawned == 0) { wave++; if (wave >= waves.size()) successTrial(p); else spawnWave(p); }
    }

    public boolean isTrialMob(Entity e) { return e.getPersistentDataContainer().has(kTrialMob, PersistentDataType.BYTE); }

    public void onTrialMobDeath(Entity e) {
        if (!trialMobs.remove(e.getUniqueId()) || trialPlayer == null || !trialMobs.isEmpty() || waveSpawning) return;
        Player p = Bukkit.getPlayer(trialPlayer);
        if (p == null) { failTrial("offline"); return; }
        wave++;
        int total = cfg().getStringList("trial.waves").size();
        if (wave >= total) { successTrial(p); return; }
        waveSpawning = true;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            waveSpawning = false;
            Player pl = trialPlayer == null ? null : Bukkit.getPlayer(trialPlayer);
            if (pl != null && pl.isOnline()) spawnWave(pl);
        }, 60L);
    }

    private void checkTrialBounds(Player p) {
        double limit = cfg().getDouble("trial.time-limit-seconds", 420);
        Location altar = altarLoc();
        if (altar == null || !altar.getWorld().equals(p.getWorld())) { failTrial("left"); return; }
        double r = cfg().getDouble("trial.radius", 20) * 1.5;
        if (altar.distanceSquared(p.getLocation()) > r * r) { failTrial("left"); return; }
        if ((System.currentTimeMillis() - trialStart) / 1000.0 > limit) failTrial("time");
    }

    public void onQuit(Player p) {
        if (trialPlayer != null && trialPlayer.equals(p.getUniqueId())) failTrial("offline");
    }

    public void failTrial(String reason) {
        UUID who = trialPlayer;
        for (UUID id : trialMobs) { Entity e = Bukkit.getEntity(id); if (e != null) e.remove(); }
        trialMobs.clear();
        trialPlayer = null;
        waveSpawning = false;
        Player p = who == null ? null : Bukkit.getPlayer(who);
        if (p != null) p.sendMessage(plugin.cfg.msg("eclipse-trial-fail", "reason", reason));
    }

    private void successTrial(Player p) {
        PlayerData d = plugin.players.get(p);
        for (UUID id : trialMobs) { Entity e = Bukkit.getEntity(id); if (e != null) e.remove(); }
        trialMobs.clear();
        trialPlayer = null;
        if (d == null) return;
        d.eclTrialDone = true; d.eclUnlocked = true; d.unlocked.add("eclipse"); d.dirty = true;
        p.showTitle(Title.title(plugin.cfg.plain("eclipse-title"), plugin.cfg.plain("eclipse-subtitle"),
                Title.Times.times(Duration.ofMillis(500), Duration.ofSeconds(4), Duration.ofSeconds(1))));
        Bukkit.broadcast(plugin.cfg.msg("eclipse-broadcast", "player", p.getName()));
        p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1f, 0.6f);
        p.getWorld().strikeLightningEffect(p.getLocation());
        plugin.hud.refresh(p);
    }

    public void shutdown() { if (trialPlayer != null) failTrial("shutdown"); }

    // ---------------------------------------------------------------- admin setup
    public boolean setLocation(String id, Location l) {
        if (!id.matches("[a-z0-9_]{2,24}")) return false;
        ConfigurationSection root = cfg();
        String base = "locations." + id;
        if (!root.isConfigurationSection(base)) root.set(base + ".display", id);
        root.set(base + ".configured", true);
        root.set(base + ".world", l.getWorld().getName());
        root.set(base + ".x", l.getBlockX()); root.set(base + ".y", l.getBlockY()); root.set(base + ".z", l.getBlockZ());
        if (root.getDouble(base + ".radius", 0) <= 0) root.set(base + ".radius", 12);
        return save();
    }

    public boolean setAltar(Block b) {
        ConfigurationSection root = cfg();
        root.set("altar.configured", true);
        root.set("altar.world", b.getWorld().getName());
        root.set("altar.x", b.getX()); root.set("altar.y", b.getY()); root.set("altar.z", b.getZ());
        return save();
    }

    private boolean save() {
        try { plugin.cfg.save("eclipse.yml"); return true; }
        catch (IOException e) { plugin.getLogger().warning("Could not save eclipse.yml: " + e.getMessage()); return false; }
    }
}
