package com.ascend.smp.missions;

import com.ascend.smp.AscendSMP;
import com.ascend.smp.player.PlayerData;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.TimeUnit;

public final class MissionManager {
    private final AscendSMP plugin;
    private final List<MissionDef> personalPool = new ArrayList<>();
    private final List<MissionDef> serverPool = new ArrayList<>();
    private final Map<UUID, Integer> playMinutes = new HashMap<>();
    private final Map<UUID, Integer> playSeconds = new HashMap<>();
    private final Map<UUID, Integer> essenceMinutes = new HashMap<>();
    private int currentDay;
    private int serverProgress;
    private boolean serverDirty;

    public MissionManager(AscendSMP plugin) {
        this.plugin = plugin;
        reload();
        currentDay = today();
        loadServerProgress();
    }

    // ---------------------------------------------------------------- time / config
    public int today() {
        ZoneId z;
        try { z = ZoneId.of(plugin.cfg.main().getString("mission-reset.timezone", "UTC")); }
        catch (Exception e) { z = ZoneId.of("UTC"); }
        return (int) LocalDate.now(z).toEpochDay();
    }

    public long secondsUntilReset() {
        ZoneId z;
        try { z = ZoneId.of(plugin.cfg.main().getString("mission-reset.timezone", "UTC")); }
        catch (Exception e) { z = ZoneId.of("UTC"); }
        long now = java.time.ZonedDateTime.now(z).toEpochSecond();
        long next = LocalDate.now(z).plusDays(1).atStartOfDay(z).toEpochSecond();
        return Math.max(0, next - now);
    }

    public void reload() {
        personalPool.clear(); serverPool.clear();
        parse("personal", personalPool, false);
        parse("server", serverPool, true);
    }

    private void parse(String key, List<MissionDef> into, boolean server) {
        List<Map<?, ?>> list = plugin.cfg.get("missions.yml").getMapList(key);
        for (Map<?, ?> m : list) {
            try {
                String id = String.valueOf(m.get("id"));
                MissionType t = MissionType.valueOf(String.valueOf(m.get("type")).toUpperCase(Locale.ROOT));
                int amount = num(m.get("amount"), 1);
                long reward = num(m.get("reward"), 0);
                List<String> mats = new ArrayList<>();
                Object mo = m.get("materials");
                if (mo instanceof List<?> l) for (Object o : l) mats.add(String.valueOf(o).toUpperCase(Locale.ROOT));
                String desc = m.get("description") == null ? id : String.valueOf(m.get("description"));
                into.add(new MissionDef(id, t, amount, reward, desc, mats, num(m.get("min-contribution"), 1), server));
            } catch (Exception e) {
                plugin.getLogger().warning("missions.yml: bad " + key + " entry " + m + " (" + e.getMessage() + ")");
            }
        }
    }

    private static int num(Object o, int def) {
        if (o instanceof Number n) return n.intValue();
        try { return o == null ? def : Integer.parseInt(String.valueOf(o)); } catch (NumberFormatException e) { return def; }
    }

    // ---------------------------------------------------------------- daily selection
    public List<MissionDef> personalFor(UUID id) {
        List<MissionDef> pool = new ArrayList<>(personalPool);
        pool.sort(Comparator.comparing(m -> m.id));
        Collections.shuffle(pool, new Random(today() * 31L + id.getMostSignificantBits() * 17L + id.getLeastSignificantBits()));
        int n = Math.min(plugin.cfg.get("missions.yml").getInt("settings.personal-count", 3), pool.size());
        return new ArrayList<>(pool.subList(0, n));
    }

    public MissionDef serverMission() {
        if (serverPool.isEmpty()) return null;
        List<MissionDef> pool = new ArrayList<>(serverPool);
        pool.sort(Comparator.comparing(m -> m.id));
        return pool.get(Math.floorMod(today() * 977L, pool.size()));
    }

    public MissionDef find(String id) {
        for (MissionDef m : personalPool) if (m.id.equals(id)) return m;
        for (MissionDef m : serverPool) if (m.id.equals(id)) return m;
        return null;
    }

    public int serverProgress() { return serverProgress; }

    /** Makes sure the player's mission map matches today; called on join and after rollover. */
    public void ensureDay(PlayerData d) {
        int day = today();
        if (d.missionDay != day) { d.missions.clear(); d.missionDay = day; d.dirty = true; }
        List<String> ids = new ArrayList<>();
        for (MissionDef m : personalFor(d.uuid)) { ids.add(m.id); d.missions.putIfAbsent(m.id, new int[]{0, 0}); }
        MissionDef s = serverMission();
        if (s != null) d.missions.putIfAbsent(s.key(), new int[]{0, 0});
        d.todayIds = ids;
    }

    public int[] progressOf(PlayerData d, MissionDef m) {
        return d.missions.getOrDefault(m.key(), new int[]{0, 0});
    }

    public int completedToday(PlayerData d) {
        int c = 0;
        for (String id : d.todayIds) {
            MissionDef m = find(id);
            if (m != null && progressOf(d, m)[0] >= m.amount) c++;
        }
        return c;
    }

    // ---------------------------------------------------------------- progress
    public void progress(Player p, MissionType type, int amount, String detail) {
        PlayerData d = plugin.players.get(p);
        if (d == null || amount <= 0) return;
        if (d.missionDay != today()) ensureDay(d);
        boolean changed = false;
        for (String id : d.todayIds) {
            MissionDef m = find(id);
            if (m == null || m.type != type || !m.matches(detail)) continue;
            int[] pr = d.missions.computeIfAbsent(m.key(), k -> new int[]{0, 0});
            if (pr[0] >= m.amount) continue;
            pr[0] = Math.min(m.amount, pr[0] + amount);
            changed = true;
            if (pr[0] >= m.amount && pr[1] == 0) completePersonal(p, d, m, pr);
        }
        MissionDef s = serverMission();
        if (s != null && s.type == type && s.matches(detail)) {
            int[] pr = d.missions.computeIfAbsent(s.key(), k -> new int[]{0, 0});
            if (serverProgress < s.amount) {
                serverProgress = Math.min(s.amount, serverProgress + amount);
                pr[0] += amount;
                serverDirty = true;
                changed = true;
                if (serverProgress >= s.amount) onServerComplete(s);
            }
        }
        if (changed) { d.dirty = true; plugin.hud.refresh(p); }
    }

    private void completePersonal(Player p, PlayerData d, MissionDef m, int[] pr) {
        pr[1] = 1; // claimed flag is set BEFORE paying -> a reward can never be paid twice
        d.missionsCompleted++;
        d.dirty = true;
        long got = plugin.essence.grant(p, m.reward, "mission");
        p.sendMessage(plugin.cfg.msg("mission-complete", "mission", m.description, "reward", String.valueOf(got)));
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.2f);
    }

    private void onServerComplete(MissionDef s) {
        Bukkit.broadcast(plugin.cfg.msg("server-mission-complete", "mission", s.description));
        for (Player p : Bukkit.getOnlinePlayers()) claimServer(p);
        saveServer();
    }

    /** Pays the server mission to a contributor exactly once (also called on join for offline contributors). */
    public void claimServer(Player p) {
        PlayerData d = plugin.players.get(p);
        MissionDef s = serverMission();
        if (d == null || s == null || serverProgress < s.amount) return;
        int[] pr = d.missions.get(s.key());
        if (pr == null || pr[1] == 1 || pr[0] < s.minContribution) return;
        pr[1] = 1;
        d.missionsCompleted++;
        d.dirty = true;
        long got = plugin.essence.grant(p, s.reward, "server-mission");
        p.sendMessage(plugin.cfg.msg("mission-complete", "mission", s.description, "reward", String.valueOf(got)));
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.2f);
    }

    // ---------------------------------------------------------------- play time
    public void tickPlay(Player p, PlayerData d) {
        UUID id = p.getUniqueId();
        int sec = playSeconds.merge(id, 1, Integer::sum);
        if (sec < 60) return;
        playSeconds.put(id, 0);
        progress(p, MissionType.PLAY_MINUTES, 1, null);
        int interval = Math.max(1, plugin.cfg.main().getInt("essence.sources.playtime.interval-minutes", 10));
        if (essenceMinutes.merge(id, 1, Integer::sum) >= interval) {
            essenceMinutes.put(id, 0);
            plugin.essence.add(p, plugin.cfg.main().getLong("essence.sources.playtime.amount", 10), "playtime");
        }
    }

    public void forget(UUID id) { playSeconds.remove(id); essenceMinutes.remove(id); playMinutes.remove(id); }

    // ---------------------------------------------------------------- rollover / persistence
    public void checkRollover() {
        int day = today();
        if (day == currentDay) return;
        currentDay = day;
        serverProgress = 0;
        serverDirty = false;
        for (Player p : Bukkit.getOnlinePlayers()) {
            PlayerData d = plugin.players.get(p);
            if (d == null) continue;
            ensureDay(d);
            plugin.hud.refresh(p);
            p.sendMessage(plugin.cfg.msg("missions-reset"));
        }
    }

    private void loadServerProgress() {
        try {
            Map<String, Integer> m = plugin.db.loadServerProgress(currentDay).get(15, TimeUnit.SECONDS);
            MissionDef s = serverMission();
            serverProgress = s == null ? 0 : m.getOrDefault(s.id, 0);
        } catch (Exception e) {
            plugin.getLogger().warning("Could not load server mission progress: " + e);
        }
    }

    public void saveServer() {
        MissionDef s = serverMission();
        if (s != null && serverDirty) { serverDirty = false; plugin.db.saveServerProgress(currentDay, s.id, serverProgress); }
    }
}
