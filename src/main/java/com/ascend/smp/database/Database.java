package com.ascend.smp.database;

import com.ascend.smp.AscendSMP;
import com.ascend.smp.player.PlayerData;

import java.io.File;
import java.sql.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.Level;

/**
 * SQLite storage. Every JDBC call runs on ONE dedicated thread, so the main thread is never blocked
 * (except at shutdown, where the queue is drained so nothing is lost).
 */
public final class Database {
    private static final Set<String> LB_COLUMNS = Set.of("kills", "essence_earned", "missions_completed", "stage", "mob_kills");

    private final AscendSMP plugin;
    private ExecutorService exec;
    private Connection conn;
    private File file;

    public Database(AscendSMP plugin) { this.plugin = plugin; }

    public void init() throws Exception {
        plugin.getDataFolder().mkdirs();
        file = new File(plugin.getDataFolder(), plugin.cfg.main().getString("storage.file", "data.db"));
        Class.forName("org.sqlite.JDBC");
        exec = Executors.newSingleThreadExecutor(r -> new Thread(r, "AscendSMP-DB"));
        submit(() -> {
            conn = DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
            try (Statement s = conn.createStatement()) {
                s.execute("PRAGMA journal_mode=WAL");
                s.execute("PRAGMA synchronous=NORMAL");
                s.execute("PRAGMA busy_timeout=5000");
                s.execute("CREATE TABLE IF NOT EXISTS players (" +
                        "uuid TEXT PRIMARY KEY, name TEXT, origin TEXT, core_serial TEXT, core_given INTEGER DEFAULT 0," +
                        "essence INTEGER DEFAULT 0, essence_earned INTEGER DEFAULT 0, essence_spent INTEGER DEFAULT 0," +
                        "stage INTEGER DEFAULT 1, selected_ability TEXT, kills INTEGER DEFAULT 0, deaths INTEGER DEFAULT 0," +
                        "missions_completed INTEGER DEFAULT 0, mob_kills INTEGER DEFAULT 0, hud INTEGER DEFAULT 1," +
                        "unlocked TEXT DEFAULT '', daily_caps TEXT DEFAULT '', ecl_locations TEXT DEFAULT ''," +
                        "ecl_fragments TEXT DEFAULT '', ecl_boss INTEGER DEFAULT 0, ecl_streak INTEGER DEFAULT 0," +
                        "ecl_challenge INTEGER DEFAULT 0, ecl_altar INTEGER DEFAULT 0, ecl_trial INTEGER DEFAULT 0," +
                        "ecl_unlocked INTEGER DEFAULT 0, last_seen INTEGER DEFAULT 0)");
                s.execute("CREATE TABLE IF NOT EXISTS cooldowns (uuid TEXT, ability TEXT, expires INTEGER, PRIMARY KEY(uuid, ability))");
                s.execute("CREATE TABLE IF NOT EXISTS missions (uuid TEXT, day INTEGER, mission_id TEXT, progress INTEGER, claimed INTEGER, PRIMARY KEY(uuid, day, mission_id))");
                s.execute("CREATE TABLE IF NOT EXISTS server_missions (day INTEGER, mission_id TEXT, progress INTEGER, PRIMARY KEY(day, mission_id))");
                s.execute("CREATE TABLE IF NOT EXISTS essence_log (id INTEGER PRIMARY KEY AUTOINCREMENT, uuid TEXT, delta INTEGER, reason TEXT, ts INTEGER)");
                s.execute("DELETE FROM essence_log WHERE ts < " + (System.currentTimeMillis() - 30L * 86400_000L));
            }
            return null;
        }).get(20, TimeUnit.SECONDS);
    }

    public <T> CompletableFuture<T> submit(Callable<T> c) {
        CompletableFuture<T> f = new CompletableFuture<>();
        try {
            exec.execute(() -> {
                try { f.complete(c.call()); } catch (Throwable t) { f.completeExceptionally(t); }
            });
        } catch (RejectedExecutionException ex) { f.completeExceptionally(ex); }
        return f;
    }

    private void logFail(String what, CompletableFuture<?> f) {
        f.whenComplete((v, t) -> { if (t != null) plugin.getLogger().log(Level.SEVERE, "Database error (" + what + ")", t); });
    }

    // ---------------------------------------------------------------- players
    public CompletableFuture<PlayerData> loadPlayer(UUID uuid, String name, int day) {
        return submit(() -> {
            PlayerData d = new PlayerData(uuid, name);
            try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM players WHERE uuid=?")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        d.origin = rs.getString("origin");
                        d.coreSerial = rs.getString("core_serial");
                        d.coreGiven = rs.getInt("core_given") == 1;
                        d.essence = rs.getLong("essence");
                        d.essenceEarned = rs.getLong("essence_earned");
                        d.essenceSpent = rs.getLong("essence_spent");
                        d.stage = Math.max(1, rs.getInt("stage"));
                        d.selectedAbility = rs.getString("selected_ability");
                        d.kills = rs.getInt("kills");
                        d.deaths = rs.getInt("deaths");
                        d.missionsCompleted = rs.getInt("missions_completed");
                        d.mobKills = rs.getInt("mob_kills");
                        d.hud = rs.getInt("hud") == 1;
                        d.unlocked.addAll(csv(rs.getString("unlocked")));
                        parseCaps(d, rs.getString("daily_caps"));
                        d.eclLocations.addAll(csv(rs.getString("ecl_locations")));
                        d.eclFragments.addAll(csv(rs.getString("ecl_fragments")));
                        d.eclBoss = rs.getInt("ecl_boss") == 1;
                        d.eclStreak = rs.getInt("ecl_streak");
                        d.eclChallengeDone = rs.getInt("ecl_challenge") == 1;
                        d.eclAltar = rs.getInt("ecl_altar") == 1;
                        d.eclTrialDone = rs.getInt("ecl_trial") == 1;
                        d.eclUnlocked = rs.getInt("ecl_unlocked") == 1;
                    } else {
                        d.dirty = true; // brand-new player, save soon
                    }
                }
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT ability, expires FROM cooldowns WHERE uuid=?")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    long now = System.currentTimeMillis();
                    while (rs.next()) { long e = rs.getLong(2); if (e > now) d.cooldowns.put(rs.getString(1), e); }
                }
            }
            d.missionDay = day;
            try (PreparedStatement ps = conn.prepareStatement("SELECT mission_id, progress, claimed FROM missions WHERE uuid=? AND day=?")) {
                ps.setString(1, uuid.toString());
                ps.setInt(2, day);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) d.missions.put(rs.getString(1), new int[]{rs.getInt(2), rs.getInt(3)});
                }
            }
            return d;
        });
    }

    public CompletableFuture<Void> savePlayer(PlayerData d) {
        CompletableFuture<Void> f = submit(() -> {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT OR REPLACE INTO players (uuid,name,origin,core_serial,core_given,essence,essence_earned,essence_spent," +
                                "stage,selected_ability,kills,deaths,missions_completed,mob_kills,hud,unlocked,daily_caps,ecl_locations," +
                                "ecl_fragments,ecl_boss,ecl_streak,ecl_challenge,ecl_altar,ecl_trial,ecl_unlocked,last_seen) " +
                                "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)")) {
                    int i = 1;
                    ps.setString(i++, d.uuid.toString());
                    ps.setString(i++, d.name);
                    ps.setString(i++, d.origin);
                    ps.setString(i++, d.coreSerial);
                    ps.setInt(i++, d.coreGiven ? 1 : 0);
                    ps.setLong(i++, d.essence);
                    ps.setLong(i++, d.essenceEarned);
                    ps.setLong(i++, d.essenceSpent);
                    ps.setInt(i++, d.stage);
                    ps.setString(i++, d.selectedAbility);
                    ps.setInt(i++, d.kills);
                    ps.setInt(i++, d.deaths);
                    ps.setInt(i++, d.missionsCompleted);
                    ps.setInt(i++, d.mobKills);
                    ps.setInt(i++, d.hud ? 1 : 0);
                    ps.setString(i++, String.join(",", d.unlocked));
                    ps.setString(i++, capsString(d));
                    ps.setString(i++, String.join(",", d.eclLocations));
                    ps.setString(i++, String.join(",", d.eclFragments));
                    ps.setInt(i++, d.eclBoss ? 1 : 0);
                    ps.setInt(i++, d.eclStreak);
                    ps.setInt(i++, d.eclChallengeDone ? 1 : 0);
                    ps.setInt(i++, d.eclAltar ? 1 : 0);
                    ps.setInt(i++, d.eclTrialDone ? 1 : 0);
                    ps.setInt(i++, d.eclUnlocked ? 1 : 0);
                    ps.setLong(i, System.currentTimeMillis());
                    ps.executeUpdate();
                }
                try (PreparedStatement del = conn.prepareStatement("DELETE FROM cooldowns WHERE uuid=?")) {
                    del.setString(1, d.uuid.toString());
                    del.executeUpdate();
                }
                try (PreparedStatement ins = conn.prepareStatement("INSERT OR REPLACE INTO cooldowns (uuid, ability, expires) VALUES (?,?,?)")) {
                    for (Map.Entry<String, Long> e : d.cooldowns.entrySet()) {
                        ins.setString(1, d.uuid.toString()); ins.setString(2, e.getKey()); ins.setLong(3, e.getValue());
                        ins.addBatch();
                    }
                    ins.executeBatch();
                }
                try (PreparedStatement ins = conn.prepareStatement("INSERT OR REPLACE INTO missions (uuid, day, mission_id, progress, claimed) VALUES (?,?,?,?,?)")) {
                    for (Map.Entry<String, int[]> e : d.missions.entrySet()) {
                        ins.setString(1, d.uuid.toString()); ins.setInt(2, d.missionDay); ins.setString(3, e.getKey());
                        ins.setInt(4, e.getValue()[0]); ins.setInt(5, e.getValue()[1]);
                        ins.addBatch();
                    }
                    ins.executeBatch();
                }
                conn.commit();
            } catch (SQLException ex) {
                conn.rollback();
                throw ex;
            } finally {
                conn.setAutoCommit(true);
            }
            return null;
        });
        logFail("save " + d.name, f);
        return f;
    }

    public void logEssence(UUID uuid, long delta, String reason) {
        logFail("essence log", submit(() -> {
            try (PreparedStatement ps = conn.prepareStatement("INSERT INTO essence_log (uuid, delta, reason, ts) VALUES (?,?,?,?)")) {
                ps.setString(1, uuid.toString()); ps.setLong(2, delta); ps.setString(3, reason); ps.setLong(4, System.currentTimeMillis());
                ps.executeUpdate();
            }
            return null;
        }));
    }

    // ---------------------------------------------------------------- server missions
    public CompletableFuture<Map<String, Integer>> loadServerProgress(int day) {
        return submit(() -> {
            Map<String, Integer> m = new HashMap<>();
            try (PreparedStatement ps = conn.prepareStatement("SELECT mission_id, progress FROM server_missions WHERE day=?")) {
                ps.setInt(1, day);
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) m.put(rs.getString(1), rs.getInt(2)); }
            }
            try (Statement s = conn.createStatement()) {
                s.execute("DELETE FROM server_missions WHERE day < " + (day - 3));
                s.execute("DELETE FROM missions WHERE day < " + (day - 3));
            }
            return m;
        });
    }

    public CompletableFuture<Void> saveServerProgress(int day, String id, int progress) {
        CompletableFuture<Void> f = submit(() -> {
            try (PreparedStatement ps = conn.prepareStatement("INSERT OR REPLACE INTO server_missions (day, mission_id, progress) VALUES (?,?,?)")) {
                ps.setInt(1, day); ps.setString(2, id); ps.setInt(3, progress);
                ps.executeUpdate();
            }
            return null;
        });
        logFail("server mission", f);
        return f;
    }

    // ---------------------------------------------------------------- leaderboard
    public CompletableFuture<List<Map.Entry<String, Long>>> leaderboard(String column, int limit) {
        return submit(() -> {
            if (!LB_COLUMNS.contains(column)) throw new IllegalArgumentException("bad column " + column);
            List<Map.Entry<String, Long>> out = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement("SELECT name, " + column + " AS v FROM players WHERE " + column + " > 0 ORDER BY v DESC, name ASC LIMIT ?")) {
                ps.setInt(1, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) out.add(Map.entry(String.valueOf(rs.getString(1)), rs.getLong(2)));
                }
            }
            return out;
        });
    }

    // ---------------------------------------------------------------- backup / shutdown
    public void backup() {
        int keep = plugin.cfg.main().getInt("storage.backup.keep", 10);
        logFail("backup", submit(() -> {
            File dir = new File(plugin.getDataFolder(), "backups");
            dir.mkdirs();
            File target = new File(dir, "data-" + new SimpleDateFormat("yyyyMMdd-HHmmss").format(new java.util.Date()) + ".db");
            try (Statement s = conn.createStatement()) {
                s.execute("VACUUM INTO '" + target.getAbsolutePath().replace("'", "''") + "'");
            }
            File[] all = dir.listFiles((d, n) -> n.startsWith("data-") && n.endsWith(".db"));
            if (all != null && all.length > keep) {
                Arrays.sort(all, Comparator.comparing(File::getName));
                for (int i = 0; i < all.length - keep; i++) //noinspection ResultOfMethodCallIgnored
                    all[i].delete();
            }
            return null;
        }));
    }

    public void close() {
        if (exec == null) return;
        exec.shutdown();
        try { if (!exec.awaitTermination(20, TimeUnit.SECONDS)) plugin.getLogger().warning("Database queue did not drain in time."); }
        catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
        try { if (conn != null) conn.close(); } catch (SQLException ignored) { }
    }

    // ---------------------------------------------------------------- helpers
    private static Set<String> csv(String s) {
        Set<String> out = new HashSet<>();
        if (s == null || s.isBlank()) return out;
        for (String p : s.split(",")) if (!p.isBlank()) out.add(p.trim());
        return out;
    }

    private static String capsString(PlayerData d) {
        StringBuilder sb = new StringBuilder().append(d.capDay).append('|');
        boolean first = true;
        for (Map.Entry<String, Long> e : d.caps.entrySet()) {
            if (!first) sb.append(',');
            sb.append(e.getKey()).append('=').append(e.getValue());
            first = false;
        }
        return sb.toString();
    }

    private static void parseCaps(PlayerData d, String s) {
        if (s == null || !s.contains("|")) return;
        String[] parts = s.split("\\|", 2);
        try { d.capDay = Integer.parseInt(parts[0]); } catch (NumberFormatException e) { return; }
        if (parts.length < 2 || parts[1].isBlank()) return;
        for (String kv : parts[1].split(",")) {
            String[] x = kv.split("=");
            if (x.length == 2) { try { d.caps.put(x[0], Long.parseLong(x[1])); } catch (NumberFormatException ignored) { } }
        }
    }
}
