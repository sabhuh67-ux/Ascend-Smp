package com.ascend.smp.hud;

import com.ascend.smp.AscendSMP;
import com.ascend.smp.abilities.Ability;
import com.ascend.smp.origins.Origin;
import com.ascend.smp.player.PlayerData;
import com.ascend.smp.utilities.Text;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;

import java.util.*;

/**
 * Minimal, change-driven HUD: sidebar (Essence / Missions) updates only when values change; BossBar is shown only
 * while the Core is held; ActionBar only sends when the ability/cooldown text actually changes.
 */
public final class HudManager {
    private final AscendSMP plugin;
    private final Map<UUID, Scoreboard> boards = new HashMap<>();
    private final Map<UUID, BossBar> bars = new HashMap<>();
    private final Set<UUID> barShown = new HashSet<>();
    private final Map<UUID, String> lastBar = new HashMap<>();

    public HudManager(AscendSMP plugin) { this.plugin = plugin; }

    // ---------------------------------------------------------------- scoreboard + bossbar content
    public void refresh(Player p) {
        PlayerData d = plugin.players.get(p);
        if (d == null) return;
        refreshScoreboard(p, d);
        updateBossBar(p, d);
    }

    private void refreshScoreboard(Player p, PlayerData d) {
        if (!plugin.cfg.main().getBoolean("hud.scoreboard", true) || !d.hud || d.origin == null) { clearScoreboard(p); return; }
        if (Bukkit.getScoreboardManager() == null) return;
        Scoreboard sb = boards.computeIfAbsent(p.getUniqueId(), k -> Bukkit.getScoreboardManager().getNewScoreboard());
        Objective obj = sb.getObjective("ascend");
        if (obj == null) obj = sb.registerNewObjective("ascend", Criteria.DUMMY, Text.c("&5&lASCEND SMP"));
        obj.displayName(Text.c("&5&lASCEND SMP"));
        obj.setDisplaySlot(DisplaySlot.SIDEBAR);
        for (String e : new ArrayList<>(sb.getEntries())) sb.resetScores(e);
        int total = plugin.cfg.get("missions.yml").getInt("settings.personal-count", 3);
        List<String> lines = List.of(
                "&dEssence: &f" + Text.num(d.essence),
                "&dMissions: &f" + plugin.missions.completedToday(d) + "/" + Math.min(total, d.todayIds.size()),
                "&dStage: &f" + plugin.evolution.stage(d.stage).name);
        int score = lines.size();
        for (String l : lines) obj.getScore(Text.legacy(l)).setScore(score--);
        if (p.getScoreboard() != sb) p.setScoreboard(sb);
    }

    private void clearScoreboard(Player p) {
        Scoreboard sb = boards.remove(p.getUniqueId());
        if (sb != null && p.getScoreboard() == sb && Bukkit.getScoreboardManager() != null) {
            p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
        }
    }

    private BossBar bar(Player p, PlayerData d) {
        BossBar b = bars.computeIfAbsent(p.getUniqueId(),
                k -> BossBar.bossBar(Text.c(" "), 0f, BossBar.Color.PURPLE, BossBar.Overlay.PROGRESS));
        Origin o = plugin.origins.get(d.origin);
        int max = plugin.evolution.maxStage();
        b.name(Text.c("&5&lASCEND &8| " + (o == null ? "&7None" : o.colored()) + " &7• &f"
                + plugin.evolution.stage(d.stage).name + " &8(" + d.stage + "/" + max + ")"));
        float prog = 1f;
        if (d.stage < max) {
            long need = plugin.evolution.stage(d.stage + 1).cost;
            prog = need <= 0 ? 1f : (float) Math.min(1.0, (double) d.essence / need);
        }
        b.progress(Math.max(0f, Math.min(1f, prog)));
        return b;
    }

    private boolean barEnabled() { return "held".equalsIgnoreCase(plugin.cfg.main().getString("hud.bossbar", "held")); }

    private void updateBossBar(Player p, PlayerData d) {
        if (!barEnabled() || d.origin == null) { hideBar(p); return; }
        boolean holding = plugin.cores.isCore(p.getInventory().getItemInMainHand());
        if (holding) {
            BossBar b = bar(p, d);
            if (barShown.add(p.getUniqueId())) p.showBossBar(b);
        } else hideBar(p);
    }

    private void hideBar(Player p) {
        BossBar b = bars.get(p.getUniqueId());
        if (b != null && barShown.remove(p.getUniqueId())) p.hideBossBar(b);
    }

    /** Called when the held slot changes (before the switch completes, so we look at the new slot). */
    public void onHeldChange(Player p, int newSlot) {
        PlayerData d = plugin.players.get(p);
        if (d == null || d.origin == null || !barEnabled()) return;
        boolean holding = plugin.cores.isCore(p.getInventory().getItem(newSlot));
        if (holding) { BossBar b = bar(p, d); if (barShown.add(p.getUniqueId())) p.showBossBar(b); }
        else { hideBar(p); lastBar.remove(p.getUniqueId()); }
    }

    // ---------------------------------------------------------------- action bar
    public void forceRefreshBar(Player p) { lastBar.remove(p.getUniqueId()); }

    /** Runs once per second per player; only does work/sends when something changed. */
    public void tick(Player p, PlayerData d) {
        if (d.origin == null) return;
        updateBossBar(p, d);
        if (!plugin.cfg.main().getBoolean("hud.actionbar", true)
                || !plugin.cores.isCore(p.getInventory().getItemInMainHand())) { lastBar.remove(p.getUniqueId()); return; }
        Ability a = plugin.abilities.selected(d);
        if (a == null) return;
        long rem = plugin.abilities.remainingMs(d, a);
        String key = a.id + ":" + (rem > 0 ? (long) Math.ceil(rem / 1000.0) : "ready");
        if (key.equals(lastBar.get(p.getUniqueId()))) return;
        lastBar.put(p.getUniqueId(), key);
        p.sendActionBar(Text.c(a.name + " &8| " + plugin.abilities.stateText(d, a)));
    }

    public void remove(Player p) {
        hideBar(p);
        bars.remove(p.getUniqueId());
        barShown.remove(p.getUniqueId());
        lastBar.remove(p.getUniqueId());
        boards.remove(p.getUniqueId());
    }

    public void shutdown() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            hideBar(p);
            clearScoreboard(p);
        }
        bars.clear(); barShown.clear(); lastBar.clear(); boards.clear();
    }
}
