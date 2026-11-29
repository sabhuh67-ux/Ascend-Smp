package com.ascend.smp.commands;

import com.ascend.smp.AscendSMP;
import com.ascend.smp.abilities.Ability;
import com.ascend.smp.gui.MenuType;
import com.ascend.smp.origins.Origin;
import com.ascend.smp.player.PlayerData;
import com.ascend.smp.utilities.Text;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;

public final class AscendCommand implements CommandExecutor, TabCompleter {
    private static final List<String> PLAYER_SUBS = List.of("help", "menu", "hud");
    private static final List<String> ADMIN_SUBS = List.of("reload", "givecore", "setorigin", "essence", "evolution",
            "unlock", "reset", "stats", "debug", "setlocation", "setaltar");
    private static final long MAX_AMOUNT = 1_000_000_000L;

    private final AscendSMP plugin;

    public AscendCommand(AscendSMP plugin) { this.plugin = plugin; }

    private static String perm(String sub) {
        return "ascend.admin." + (sub.equals("setlocation") || sub.equals("setaltar") ? "setup" : sub);
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (a.length == 0) {
            if (s instanceof Player p) plugin.menus.open(p, MenuType.OVERVIEW); else help(s);
            return true;
        }
        String sub = a[0].toLowerCase(Locale.ROOT);
        if (ADMIN_SUBS.contains(sub) && !s.hasPermission(perm(sub))) { plugin.cfg.send(s, "no-permission"); return true; }
        try {
            switch (sub) {
                case "help" -> help(s);
                case "menu" -> { if (s instanceof Player p) plugin.menus.open(p, MenuType.OVERVIEW); else plugin.cfg.send(s, "player-only"); }
                case "hud" -> hud(s);
                case "reload" -> { plugin.reloadAll(); plugin.cfg.send(s, "reloaded"); }
                case "givecore" -> givecore(s, a);
                case "setorigin" -> setorigin(s, a);
                case "essence" -> essence(s, a);
                case "evolution" -> evolution(s, a);
                case "unlock" -> unlock(s, a);
                case "reset" -> reset(s, a);
                case "stats" -> stats(s, a);
                case "debug" -> debug(s, a);
                case "setlocation" -> setlocation(s, a);
                case "setaltar" -> setaltar(s);
                default -> plugin.cfg.send(s, "unknown-command");
            }
        } catch (Exception ex) {
            plugin.getLogger().warning("Command error: " + ex);
            plugin.cfg.send(s, "command-error");
        }
        return true;
    }

    // ------------------------------------------------------------------ helpers
    private void help(CommandSender s) {
        s.sendMessage(plugin.cfg.plain("help-header"));
        s.sendMessage(plugin.cfg.plain("help-player"));
        if (s.hasPermission("ascend.admin")) s.sendMessage(plugin.cfg.plain("help-admin"));
    }

    private Player target(CommandSender s, String name) {
        Player t = Bukkit.getPlayerExact(name);
        if (t == null || plugin.players.get(t) == null) { plugin.cfg.send(s, "unknown-player", "player", name); return null; }
        return t;
    }

    private Long amount(CommandSender s, String raw, boolean allowZero) {
        try {
            long v = Long.parseLong(raw);
            if (v < (allowZero ? 0 : 1) || v > MAX_AMOUNT) throw new NumberFormatException();
            return v;
        } catch (NumberFormatException e) {
            plugin.cfg.send(s, "invalid-number", "value", raw);
            return null;
        }
    }

    // ------------------------------------------------------------------ player
    private void hud(CommandSender s) {
        if (!(s instanceof Player p)) { plugin.cfg.send(s, "player-only"); return; }
        PlayerData d = plugin.players.get(p);
        if (d == null) return;
        d.hud = !d.hud;
        d.dirty = true;
        plugin.hud.refresh(p);
        plugin.cfg.send(p, d.hud ? "hud-on" : "hud-off");
    }

    // ------------------------------------------------------------------ admin
    private void givecore(CommandSender s, String[] a) {
        if (a.length < 2) { plugin.cfg.send(s, "usage", "usage", "/ascend givecore <player>"); return; }
        Player t = target(s, a[1]);
        if (t == null) return;
        PlayerData d = plugin.players.get(t);
        if (d.origin == null) { plugin.cfg.send(s, "target-no-origin", "player", t.getName()); return; }
        plugin.cores.reissue(t);
        plugin.cfg.send(s, "core-given", "player", t.getName());
    }

    private void setorigin(CommandSender s, String[] a) {
        if (a.length < 3) { plugin.cfg.send(s, "usage", "usage", "/ascend setorigin <player> <origin>"); return; }
        Player t = target(s, a[1]);
        if (t == null) return;
        Origin o = plugin.origins.get(a[2].toLowerCase(Locale.ROOT));
        if (o == null) { plugin.cfg.send(s, "unknown-origin", "origin", a[2]); return; }
        plugin.origins.assign(t, plugin.players.get(t), o, true);
        plugin.cfg.send(s, "origin-set", "player", t.getName(), "origin", o.colored());
    }

    private void essence(CommandSender s, String[] a) {
        if (a.length < 3) { plugin.cfg.send(s, "usage", "usage", "/ascend essence <give|take|set|check> <player> [amount]"); return; }
        String op = a[1].toLowerCase(Locale.ROOT);
        Player t = target(s, a[2]);
        if (t == null) return;
        PlayerData d = plugin.players.get(t);
        switch (op) {
            case "check" -> plugin.cfg.send(s, "essence-balance", "player", t.getName(), "amount", Text.num(d.essence));
            case "give", "take", "set" -> {
                if (a.length < 4) { plugin.cfg.send(s, "usage", "usage", "/ascend essence " + op + " <player> <amount>"); return; }
                Long v = amount(s, a[3], op.equals("set"));
                if (v == null) return;
                long result;
                if (op.equals("give")) plugin.essence.grant(t, v, "admin-give");
                else if (op.equals("take")) plugin.essence.take(t, v);
                else plugin.essence.set(t, v);
                result = plugin.players.get(t).essence;
                plugin.cfg.send(s, "essence-changed", "player", t.getName(), "amount", Text.num(result));
            }
            default -> plugin.cfg.send(s, "usage", "usage", "/ascend essence <give|take|set|check> <player> [amount]");
        }
    }

    private void evolution(CommandSender s, String[] a) {
        if (a.length < 3) { plugin.cfg.send(s, "usage", "usage", "/ascend evolution <set|check> <player> [stage]"); return; }
        Player t = target(s, a[2]);
        if (t == null) return;
        PlayerData d = plugin.players.get(t);
        if (a[1].equalsIgnoreCase("check")) {
            plugin.cfg.send(s, "evolution-check", "player", t.getName(), "stage", plugin.evolution.stage(d.stage).name, "n", String.valueOf(d.stage));
        } else if (a[1].equalsIgnoreCase("set")) {
            if (a.length < 4) { plugin.cfg.send(s, "usage", "usage", "/ascend evolution set <player> <stage>"); return; }
            int max = plugin.evolution.maxStage();
            int st;
            try { st = Integer.parseInt(a[3]); } catch (NumberFormatException e) { plugin.cfg.send(s, "invalid-number", "value", a[3]); return; }
            if (st < 1 || st > max) { plugin.cfg.send(s, "invalid-stage", "max", String.valueOf(max)); return; }
            if (st < d.stage) d.unlocked.removeIf(id -> !id.equals("eclipse"));
            plugin.evolution.applyStage(t, d, st, true);
            plugin.cfg.send(s, "evolution-set", "player", t.getName(), "stage", plugin.evolution.stage(st).name);
        } else plugin.cfg.send(s, "usage", "usage", "/ascend evolution <set|check> <player> [stage]");
    }

    private void unlock(CommandSender s, String[] a) {
        if (a.length < 3) { plugin.cfg.send(s, "usage", "usage", "/ascend unlock <player> <ability|eclipse|all>"); return; }
        Player t = target(s, a[1]);
        if (t == null) return;
        PlayerData d = plugin.players.get(t);
        String what = a[2].toLowerCase(Locale.ROOT);
        if (what.equals("eclipse")) {
            d.eclUnlocked = true; d.unlocked.add("eclipse");
        } else if (what.equals("all")) {
            for (Ability ab : plugin.registry.forOrigin(d.origin)) d.unlocked.add(ab.id);
            d.eclUnlocked = true; d.unlocked.add("eclipse");
        } else {
            Ability ab = plugin.registry.get(what);
            if (ab == null) { plugin.cfg.send(s, "unknown-ability", "ability", what); return; }
            d.unlocked.add(ab.id);
        }
        d.dirty = true;
        plugin.hud.refresh(t);
        plugin.cfg.send(s, "unlocked", "player", t.getName(), "what", what);
    }

    private void reset(CommandSender s, String[] a) {
        if (a.length < 3) { plugin.cfg.send(s, "usage", "usage", "/ascend reset <player> <progress|cooldowns|eclipse|all>"); return; }
        Player t = target(s, a[1]);
        if (t == null) return;
        PlayerData d = plugin.players.get(t);
        String what = a[2].toLowerCase(Locale.ROOT);
        boolean all = what.equals("all");
        if (!all && !Set.of("progress", "cooldowns", "eclipse").contains(what)) {
            plugin.cfg.send(s, "usage", "usage", "/ascend reset <player> <progress|cooldowns|eclipse|all>"); return;
        }
        if (all || what.equals("cooldowns")) d.cooldowns.clear();
        if (all || what.equals("eclipse")) {
            d.eclLocations.clear(); d.eclFragments.clear();
            d.eclBoss = d.eclChallengeDone = d.eclAltar = d.eclTrialDone = d.eclUnlocked = false;
            d.eclStreak = 0; d.unlocked.remove("eclipse");
        }
        if (all || what.equals("progress")) {
            d.stage = 1; d.essence = 0; d.missionsCompleted = 0; d.selectedAbility = null;
            d.unlocked.clear(); d.missions.clear(); d.caps.clear();
            plugin.missions.ensureDay(d);
        }
        if (all) { d.kills = d.deaths = d.mobKills = 0; d.essenceEarned = d.essenceSpent = 0; }
        d.dirty = true;
        plugin.abilities.syncUnlocks(d);
        plugin.cores.refresh(t);
        plugin.hud.refresh(t);
        plugin.cfg.send(s, "reset-done", "player", t.getName(), "what", what);
    }

    private void stats(CommandSender s, String[] a) {
        Player t;
        if (a.length >= 2) t = target(s, a[1]);
        else if (s instanceof Player p) t = p;
        else { plugin.cfg.send(s, "usage", "usage", "/ascend stats <player>"); return; }
        if (t == null) return;
        PlayerData d = plugin.players.get(t);
        Origin o = plugin.origins.get(d.origin);
        s.sendMessage(plugin.cfg.plain("stats-header", "player", t.getName()));
        s.sendMessage(plugin.cfg.plain("stats-line", "k", "Origin", "v", o == null ? "none" : o.colored()));
        s.sendMessage(plugin.cfg.plain("stats-line", "k", "Stage", "v", plugin.evolution.stage(d.stage).name + " (" + d.stage + "/" + plugin.evolution.maxStage() + ")"));
        s.sendMessage(plugin.cfg.plain("stats-line", "k", "Essence", "v", Text.num(d.essence) + " (earned " + Text.num(d.essenceEarned) + ", spent " + Text.num(d.essenceSpent) + ")"));
        s.sendMessage(plugin.cfg.plain("stats-line", "k", "Kills / Deaths", "v", d.kills + " / " + d.deaths));
        s.sendMessage(plugin.cfg.plain("stats-line", "k", "Hostile mobs", "v", String.valueOf(d.mobKills)));
        s.sendMessage(plugin.cfg.plain("stats-line", "k", "Missions completed", "v", String.valueOf(d.missionsCompleted)));
        long done = plugin.eclipse.steps(d).stream().filter(x -> x.done).count();
        s.sendMessage(plugin.cfg.plain("stats-line", "k", "Eclipse", "v", (d.eclUnlocked ? "AWAKENED" : done + "/8 steps")));
    }

    private void debug(CommandSender s, String[] a) {
        s.sendMessage(plugin.cfg.plain("stats-header", "player", "ASCEND SMP debug"));
        s.sendMessage(plugin.cfg.plain("stats-line", "k", "Version", "v", plugin.getPluginMeta().getVersion()));
        s.sendMessage(plugin.cfg.plain("stats-line", "k", "Java / Server", "v", System.getProperty("java.version") + " / " + Bukkit.getVersion()));
        s.sendMessage(plugin.cfg.plain("stats-line", "k", "Origins / Abilities", "v", plugin.origins.all().size() + " / " + plugin.registry.all().size()));
        s.sendMessage(plugin.cfg.plain("stats-line", "k", "Cached players", "v", String.valueOf(plugin.players.online())));
        s.sendMessage(plugin.cfg.plain("stats-line", "k", "Eclipse locations set", "v", plugin.eclipse.configuredLocationIds().size() + "/" + plugin.eclipse.allLocationIds().size()));
        s.sendMessage(plugin.cfg.plain("stats-line", "k", "Eclipse altar set", "v", String.valueOf(plugin.eclipse.altarConfigured())));
        if (a.length >= 2) {
            Player t = target(s, a[1]);
            if (t != null) {
                PlayerData d = plugin.players.get(t);
                s.sendMessage(plugin.cfg.plain("stats-line", "k", t.getName() + " unlocked", "v", String.join(", ", d.unlocked)));
                s.sendMessage(plugin.cfg.plain("stats-line", "k", "Combat tagged", "v", plugin.combat.isTagged(t) ? plugin.combat.remaining(t) + "s" : "no"));
                s.sendMessage(plugin.cfg.plain("stats-line", "k", "Cooldowns", "v", String.valueOf(d.cooldowns.size())));
            }
        }
    }

    private void setlocation(CommandSender s, String[] a) {
        if (!(s instanceof Player p)) { plugin.cfg.send(s, "player-only"); return; }
        if (a.length < 2) { plugin.cfg.send(s, "usage", "usage", "/ascend setlocation <id>"); return; }
        String id = a[1].toLowerCase(Locale.ROOT);
        if (plugin.eclipse.setLocation(id, p.getLocation())) plugin.cfg.send(s, "location-set", "id", id);
        else plugin.cfg.send(s, "location-invalid");
    }

    private void setaltar(CommandSender s) {
        if (!(s instanceof Player p)) { plugin.cfg.send(s, "player-only"); return; }
        Block b = p.getTargetBlockExact(6);
        if (b == null) { plugin.cfg.send(s, "altar-look"); return; }
        if (plugin.eclipse.setAltar(b)) plugin.cfg.send(s, "altar-set");
        else plugin.cfg.send(s, "command-error");
    }

    // ------------------------------------------------------------------ tab completion
    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String alias, String[] a) {
        List<String> out = new ArrayList<>();
        if (a.length == 1) {
            out.addAll(PLAYER_SUBS);
            for (String sub : ADMIN_SUBS) if (s.hasPermission(perm(sub))) out.add(sub);
        } else {
            String sub = a[0].toLowerCase(Locale.ROOT);
            if (!ADMIN_SUBS.contains(sub) || !s.hasPermission(perm(sub))) return List.of();
            boolean playerArg1 = Set.of("givecore", "setorigin", "unlock", "reset", "stats", "debug").contains(sub);
            if (a.length == 2) {
                if (playerArg1) for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
                else if (sub.equals("essence")) out.addAll(List.of("give", "take", "set", "check"));
                else if (sub.equals("evolution")) out.addAll(List.of("set", "check"));
                else if (sub.equals("setlocation")) out.addAll(plugin.eclipse.allLocationIds());
            } else if (a.length == 3) {
                switch (sub) {
                    case "setorigin" -> plugin.origins.all().forEach(o -> out.add(o.id));
                    case "unlock" -> { plugin.registry.all().forEach(x -> out.add(x.id)); out.add("all"); }
                    case "reset" -> out.addAll(List.of("progress", "cooldowns", "eclipse", "all"));
                    case "essence", "evolution" -> { for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName()); }
                    default -> { }
                }
            } else if (a.length == 4 && sub.equals("evolution") && a[1].equalsIgnoreCase("set")) {
                for (int i = 1; i <= plugin.evolution.maxStage(); i++) out.add(String.valueOf(i));
            }
        }
        String last = a[a.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(x -> !x.toLowerCase(Locale.ROOT).startsWith(last));
        Collections.sort(out);
        return out;
    }
}
