package com.ascend.smp.gui;

import com.ascend.smp.AscendSMP;
import com.ascend.smp.abilities.Ability;
import com.ascend.smp.eclipse.EclipseManager;
import com.ascend.smp.evolution.EvolutionManager.Req;
import com.ascend.smp.evolution.EvolutionManager.Stage;
import com.ascend.smp.missions.MissionDef;
import com.ascend.smp.origins.Origin;
import com.ascend.smp.player.PlayerData;
import com.ascend.smp.utilities.ItemBuilder;
import com.ascend.smp.utilities.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Builds every menu from real inventory slots (5 rows). Every clickable item has an action; info items have none. */
public final class MenuManager {
    private static final MenuType[] TABS = {MenuType.OVERVIEW, MenuType.ABILITIES, MenuType.EVOLUTION,
            MenuType.MISSIONS, MenuType.ECLIPSE, MenuType.STATS};
    private static final int[] TRIO = {20, 22, 24};
    private static final int[] LIST = {19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};
    private static final int[] ORIGIN_SLOTS = {19, 21, 23, 25, 28, 30, 32, 34};
    private static final String[] LB_COLS = {"kills", "essence_earned", "missions_completed"};

    private final AscendSMP plugin;
    private final Map<UUID, Integer> reopenCount = new HashMap<>();
    private final Map<String, List<Map.Entry<String, Long>>> lb = new HashMap<>();
    private long lbTime;

    public MenuManager(AscendSMP plugin) { this.plugin = plugin; }

    public void reload() { lbTime = 0; }

    private YamlConfiguration gui() { return plugin.cfg.get("gui.yml"); }

    public void open(Player p, MenuType type) { open(p, type, null); }

    public void open(Player p, MenuType type, String arg) {
        PlayerData d = plugin.players.get(p);
        if (d == null) return;
        boolean selection = type == MenuType.ORIGIN_SELECT || type == MenuType.ORIGIN_CONFIRM;
        if (d.origin == null && !selection) {
            if (plugin.origins.chooseMode()) open(p, MenuType.ORIGIN_SELECT, null);
            return;
        }
        if (d.origin != null && selection) return;
        if (!selection && plugin.cfg.main().getBoolean("combat.block-gui", true) && plugin.combat.isTagged(p)) {
            p.sendActionBar(plugin.cfg.plain("combat-gui-blocked", "seconds", String.valueOf(plugin.combat.remaining(p))));
            return;
        }
        if (type == MenuType.ECLIPSE && !plugin.eclipse.isRevealed(d)) {
            p.sendActionBar(plugin.cfg.plain("eclipse-hidden"));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.5f, 0.5f);
            return;
        }
        if (type == MenuType.LEADERBOARD) { fetchLeaderboards(() -> { if (p.isOnline()) showLeaderboard(p, d); }); return; }

        MenuHolder h = new MenuHolder(type, p.getUniqueId());
        h.inv = Bukkit.createInventory(h, 45, Text.c(Text.replace(gui().getString("title", "&5&lASCEND SMP &8» &d{tab}"), "tab", tabName(type))));
        switch (type) {
            case OVERVIEW -> overview(h, p, d);
            case ABILITIES -> abilities(h, p, d);
            case ABILITY_DETAIL -> abilityDetail(h, p, d, arg);
            case EVOLUTION -> evolution(h, p, d);
            case EVOLUTION_DETAIL -> evolutionDetail(h, p, d);
            case MISSIONS -> missions(h, p, d);
            case ECLIPSE -> eclipse(h, p, d);
            case ECLIPSE_DETAIL -> eclipseDetail(h, p, d, arg);
            case STATS -> stats(h, p, d);
            case ORIGIN_SELECT -> originSelect(h, p);
            case ORIGIN_CONFIRM -> originConfirm(h, p, arg);
            default -> { return; }
        }
        if (gui().getBoolean("fill-empty", true)) {
            ItemStack base = ItemBuilder.of(ItemBuilder.mat(gui().getString("fillers.base"), Material.BLACK_STAINED_GLASS_PANE)).name(" ").build();
            for (int i = 0; i < 45; i++) if (h.inv.getItem(i) == null) h.inv.setItem(i, base);
        }
        p.openInventory(h.inv);
    }

    private String tabName(MenuType t) {
        return switch (t) {
            case OVERVIEW -> "Overview"; case ABILITIES -> "Abilities"; case ABILITY_DETAIL -> "Ability";
            case EVOLUTION -> "Evolution"; case EVOLUTION_DETAIL -> "Evolve"; case MISSIONS -> "Missions";
            case ECLIPSE, ECLIPSE_DETAIL -> "Eclipse"; case STATS -> "Stats"; case LEADERBOARD -> "Leaderboards";
            case ORIGIN_SELECT -> "Choose Your Origin"; case ORIGIN_CONFIRM -> "Confirm Origin";
        };
    }

    /** Re-opens the origin picker if a player closes it without choosing (bounded so it can never trap anyone). */
    public void onClose(Player p, MenuHolder h) {
        if (h.type != MenuType.ORIGIN_SELECT && h.type != MenuType.ORIGIN_CONFIRM) return;
        PlayerData d = plugin.players.get(p);
        if (d == null || d.origin != null) { reopenCount.remove(p.getUniqueId()); return; }
        int n = reopenCount.merge(p.getUniqueId(), 1, Integer::sum);
        if (n > 5) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline() && !(p.getOpenInventory().getTopInventory().getHolder() instanceof MenuHolder)) open(p, MenuType.ORIGIN_SELECT);
        });
    }

    public void forget(UUID id) { reopenCount.remove(id); }

    // ---------------------------------------------------------------- frame
    private void frame(MenuHolder h, Player p, PlayerData d, MenuType active, MenuType backTo) {
        YamlConfiguration g = gui();
        Origin o = plugin.origins.get(d.origin);
        h.set(0, ItemBuilder.of(ItemBuilder.mat(g.getString("header-material"), Material.NETHER_STAR))
                .name("&5&lASCEND SMP").lore("&dProgression Menu", " ", "&7Origin: " + (o == null ? "&8None" : o.colored()),
                        "&7Stage: &f" + plugin.evolution.stage(d.stage).name).build(), null);
        Material accent = ItemBuilder.mat(g.getString("fillers.accent"), Material.PURPLE_STAINED_GLASS_PANE);
        Material selected = ItemBuilder.mat(g.getString("fillers.selected"), Material.MAGENTA_STAINED_GLASS_PANE);
        for (int i = 9; i <= 17; i++) h.inv.setItem(i, ItemBuilder.of(accent).name(" ").build());
        for (MenuType tab : TABS) {
            int slot = g.getInt("tabs." + tab.name() + ".slot", 1 + tab.ordinal());
            String nm = g.getString("tabs." + tab.name() + ".name", tab.name());
            Material mat = ItemBuilder.mat(g.getString("tabs." + tab.name() + ".material"), Material.PAPER);
            boolean sel = tab == active;
            ItemStack item;
            if (tab == MenuType.ECLIPSE && !plugin.eclipse.isRevealed(d)) {
                item = ItemBuilder.of(Material.GRAY_DYE).name("&8???").lore("&8Something stirs in the void...").build();
            } else {
                item = ItemBuilder.of(mat).name((sel ? "&d&l" : "&7") + nm).lore(sel ? "&5▸ Viewing" : "&8Click to open").glow(sel).build();
            }
            h.set(slot, item, e -> { if (tab == active && backTo == null) return; open(p, tab); });
            if (sel) h.inv.setItem(9 + slot, ItemBuilder.of(selected).name(" ").build());
        }
        h.set(8, ItemBuilder.of(Material.BARRIER).name("&c&lClose").lore("&7Close this menu").build(), e -> p.closeInventory());
        if (backTo != null) h.set(36, ItemBuilder.of(Material.ARROW).name("&d« Back").lore("&7Return to the previous menu").build(), e -> open(p, backTo));
    }

    private String bar(double r) { return Text.bar(r, 12, "&d▰", "&8▰"); }

    // ---------------------------------------------------------------- OVERVIEW
    private void overview(MenuHolder h, Player p, PlayerData d) {
        frame(h, p, d, MenuType.OVERVIEW, null);
        Origin o = plugin.origins.get(d.origin);
        int max = plugin.evolution.maxStage();
        Stage st = plugin.evolution.stage(d.stage);
        List<String> ol = new ArrayList<>();
        ol.add("&8" + o.theme); ol.add("&7" + o.tagline); ol.add(" ");
        for (String s : o.strengths) ol.add("&a+ &7" + s);
        for (String s : o.weaknesses) ol.add("&c- &7" + s);
        h.set(19, ItemBuilder.of(o.material).name(o.color + "&l" + o.display + " Origin").lore(ol).glow(true).build(), null);

        List<String> el = new ArrayList<>();
        el.add("&7Stage: &d" + st.name + " &8(" + d.stage + "/" + max + ")");
        if (d.stage < max) {
            long need = plugin.evolution.stage(d.stage + 1).cost;
            el.add(" ");
            el.add(bar(need <= 0 ? 1 : (double) d.essence / need));
            el.add("&7Next: &f" + plugin.evolution.stage(d.stage + 1).name);
        } else el.add("&dMaximum stage reached");
        el.add(" "); el.add("&5▸ &7Click to open Evolution");
        h.set(21, ItemBuilder.of(Material.EXPERIENCE_BOTTLE).name("&dEvolution Stage").lore(el).build(), e -> open(p, MenuType.EVOLUTION));

        h.set(22, ItemBuilder.of(Material.AMETHYST_SHARD).name("&dEssence: &f" + Text.num(d.essence))
                .lore("&7Earned: &f" + Text.num(d.essenceEarned), "&7Spent: &f" + Text.num(d.essenceSpent)).build(), null);

        int total = Math.min(plugin.cfg.get("missions.yml").getInt("settings.personal-count", 3), d.todayIds.size());
        h.set(23, ItemBuilder.of(Material.BOOK).name("&dDaily Missions: &f" + plugin.missions.completedToday(d) + "/" + total)
                .lore("&7Resets in: &f" + Text.time(plugin.missions.secondsUntilReset()), " ", "&5▸ &7Click to open Missions").build(),
                e -> open(p, MenuType.MISSIONS));

        Ability a = plugin.abilities.selected(d);
        if (a != null) {
            h.set(31, ItemBuilder.of(ItemBuilder.mat(a.icon, Material.NETHER_STAR)).name("&dSelected: " + a.name)
                    .lore("&7" + a.description, " ", "&7Cooldown: &f" + Text.time((long) plugin.abilities.effectiveCooldown(d, a)),
                            "&7Status: " + plugin.abilities.stateText(d, a), " ", "&5▸ &7Click to manage abilities").glow(true).build(),
                    e -> open(p, MenuType.ABILITIES));
        }
        h.set(40, ItemBuilder.of(Material.PAPER).name("&5▸ &dRight-click your Origin Core to activate ability!")
                .lore("&7Shift + Right-click cycles abilities", "&7Shift + F opens this menu").build(), null);
    }

    // ---------------------------------------------------------------- ABILITIES
    private void abilities(MenuHolder h, Player p, PlayerData d) {
        frame(h, p, d, MenuType.ABILITIES, null);
        List<Ability> list = plugin.registry.forOrigin(d.origin);
        Ability sel = plugin.abilities.selected(d);
        for (int i = 0; i < list.size() && i < TRIO.length; i++) h.set(TRIO[i], abilityIcon(d, list.get(i), sel), clickAbility(p, list.get(i)));
        Ability ecl = plugin.registry.get("eclipse");
        if (ecl != null && plugin.eclipse.isRevealed(d)) {
            if (plugin.abilities.isAvailable(d, ecl)) h.set(31, abilityIcon(d, ecl, sel), clickAbility(p, ecl));
            else h.set(31, ItemBuilder.of(Material.GRAY_DYE).name("&8???").lore("&8The final awakening has not begun.").build(), null);
        }
        h.set(40, ItemBuilder.of(Material.PAPER).name("&7Left-click: &dselect &8| &7Right-click: &ddetails").build(), null);
    }

    private ItemStack abilityIcon(PlayerData d, Ability a, Ability sel) {
        boolean av = plugin.abilities.isAvailable(d, a);
        boolean isSel = sel != null && sel.id.equals(a.id);
        List<String> l = new ArrayList<>();
        l.add("&7" + a.description); l.add(" ");
        if (av) {
            l.add("&7Cooldown: &f" + Text.time((long) plugin.abilities.effectiveCooldown(d, a)));
            l.add("&7Status: " + plugin.abilities.stateText(d, a));
            l.add(isSel ? "&d✦ Selected" : "&5▸ &7Click to select");
        } else {
            l.add("&c🔒 Locked &7- reach &f" + plugin.evolution.stage(a.stage).name + " &8(stage " + a.stage + ")");
        }
        l.add("&5▸ &7Right-click for details");
        return ItemBuilder.of(av ? ItemBuilder.mat(a.icon, Material.NETHER_STAR) : Material.GRAY_DYE).name(a.name).lore(l).glow(isSel).build();
    }

    private java.util.function.Consumer<org.bukkit.event.inventory.InventoryClickEvent> clickAbility(Player p, Ability a) {
        return e -> {
            if (e.isRightClick()) { open(p, MenuType.ABILITY_DETAIL, a.id); return; }
            PlayerData d = plugin.players.get(p);
            if (d == null || !plugin.abilities.isAvailable(d, a)) { p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.5f, 0.5f); return; }
            if (plugin.cfg.main().getBoolean("combat.block-progression", true) && plugin.combat.isTagged(p)) {
                p.sendActionBar(plugin.cfg.plain("combat-action-blocked", "seconds", String.valueOf(plugin.combat.remaining(p)))); return;
            }
            plugin.abilities.select(p, a);
            open(p, MenuType.ABILITIES);
        };
    }

    private void abilityDetail(MenuHolder h, Player p, PlayerData d, String id) {
        Ability a = plugin.registry.get(id);
        if (a == null) { open(p, MenuType.ABILITIES); return; }
        frame(h, p, d, MenuType.ABILITIES, MenuType.ABILITIES);
        Stage st = plugin.evolution.stage(d.stage);
        boolean av = plugin.abilities.isAvailable(d, a);
        List<String> l = new ArrayList<>();
        l.add("&7" + a.description); l.add(" ");
        l.add("&7Base cooldown: &f" + Text.time((long) a.cooldown) + " &8(yours: " + Text.time((long) plugin.abilities.effectiveCooldown(d, a)) + ")");
        if (a.damage > 0) l.add("&7Damage / strength: &f" + String.format(Locale.US, "%.1f", a.damage * st.damageMult));
        if (a.duration > 0) l.add("&7Duration: &f" + String.format(Locale.US, "%.1fs", a.duration * st.durationMult));
        if (a.range > 0) l.add("&7Range: &f" + String.format(Locale.US, "%.1f", a.range) + " blocks");
        l.add("&7Unlocks at: &f" + (a.isEclipse() ? "Eclipse awakening" : plugin.evolution.stage(a.stage).name));
        l.add("&7Status: " + (av ? "&aUnlocked" : "&cLocked"));
        h.set(22, ItemBuilder.of(ItemBuilder.mat(a.icon, Material.NETHER_STAR)).name(a.name).lore(l).glow(av).build(), null);
        Ability sel = plugin.abilities.selected(d);
        if (av && (sel == null || !sel.id.equals(a.id))) {
            h.set(31, ItemBuilder.of(Material.EMERALD).name("&a&lSelect this ability").lore("&7Right-click your Core to use it").build(), e -> {
                if (plugin.cfg.main().getBoolean("combat.block-progression", true) && plugin.combat.isTagged(p)) {
                    p.sendActionBar(plugin.cfg.plain("combat-action-blocked", "seconds", String.valueOf(plugin.combat.remaining(p)))); return;
                }
                plugin.abilities.select(p, a);
                open(p, MenuType.ABILITY_DETAIL, a.id);
            });
        } else if (av) {
            h.set(31, ItemBuilder.of(Material.NETHER_STAR).name("&d✦ Currently selected").glow(true).build(), null);
        }
    }

    // ---------------------------------------------------------------- EVOLUTION
    private void evolution(MenuHolder h, Player p, PlayerData d) {
        frame(h, p, d, MenuType.EVOLUTION, null);
        int max = plugin.evolution.maxStage();
        int[] slots = {19, 20, 21, 22, 23, 24, 25};
        for (int i = 1; i <= max && i <= slots.length; i++) {
            Stage s = plugin.evolution.stage(i);
            boolean done = i < d.stage, cur = i == d.stage, next = i == d.stage + 1;
            Material m = cur ? Material.NETHER_STAR : done ? Material.AMETHYST_SHARD : next ? Material.EXPERIENCE_BOTTLE : Material.GRAY_DYE;
            List<String> l = new ArrayList<>();
            l.add(cur ? "&d✦ Current stage" : done ? "&a✔ Reached" : next ? "&e▸ Next stage" : "&8Locked"); l.add(" ");
            for (String perk : s.perks) l.add("&7• " + perk);
            for (Ability a : plugin.registry.forOrigin(d.origin)) if (a.stage == i && i > 1) l.add("&5✦ Unlocks: " + a.name);
            if (next) { l.add(" "); l.add("&5▸ &7Click to view requirements"); }
            h.set(slots[i - 1], ItemBuilder.of(m).name((cur ? "&d&l" : "&7") + s.name + " &8(" + i + "/" + max + ")").lore(l).glow(cur || done).build(),
                    next ? e -> open(p, MenuType.EVOLUTION_DETAIL) : null);
        }
        if (d.stage < max) {
            long need = plugin.evolution.stage(d.stage + 1).cost;
            h.set(31, ItemBuilder.of(Material.AMETHYST_SHARD).name("&dEssence: &f" + Text.num(d.essence) + (need > 0 ? " &8/ &f" + Text.num(need) : ""))
                    .lore(bar(need <= 0 ? 1 : (double) d.essence / need)).build(), null);
        }
    }

    private void evolutionDetail(MenuHolder h, Player p, PlayerData d) {
        if (d.stage >= plugin.evolution.maxStage()) { open(p, MenuType.EVOLUTION); return; }
        frame(h, p, d, MenuType.EVOLUTION, MenuType.EVOLUTION);
        Stage next = plugin.evolution.stage(d.stage + 1);
        int[] slots = {19, 20, 21, 22};
        List<Req> reqs = plugin.evolution.requirements(d, next);
        for (int i = 0; i < reqs.size() && i < slots.length; i++) {
            Req r = reqs.get(i);
            h.set(slots[i], ItemBuilder.of(r.met() ? Material.LIME_DYE : Material.RED_DYE).name((r.met() ? "&a✔ " : "&c✘ ") + r.label)
                    .lore("&7" + Text.num(Math.min(r.have, r.need)) + " / " + Text.num(r.need), bar(r.need <= 0 ? 1 : (double) r.have / r.need)).build(), null);
        }
        List<String> rl = new ArrayList<>();
        for (String perk : next.perks) rl.add("&7• " + perk);
        if (next.rewardEssence > 0) rl.add("&7• Reward: &d+" + Text.num(next.rewardEssence) + " Essence");
        h.set(24, ItemBuilder.of(Material.BOOK).name("&dRewards: " + next.name).lore(rl).build(), null);
        if (plugin.evolution.canEvolve(d)) {
            h.set(31, ItemBuilder.of(Material.NETHER_STAR).name("&a&lEVOLVE").lore("&7Spend &d" + Text.num(next.cost) + " Essence", "&7to become &f" + next.name).glow(true).build(), e -> {
                if (plugin.evolution.evolve(p)) open(p, MenuType.EVOLUTION); else open(p, MenuType.EVOLUTION_DETAIL);
            });
        } else {
            h.set(31, ItemBuilder.of(Material.BARRIER).name("&cRequirements not met").lore("&7Complete every requirement above.").build(), null);
        }
    }

    // ---------------------------------------------------------------- MISSIONS
    private void missions(MenuHolder h, Player p, PlayerData d) {
        frame(h, p, d, MenuType.MISSIONS, null);
        plugin.missions.ensureDay(d);
        for (int i = 0; i < d.todayIds.size() && i < TRIO.length; i++) {
            MissionDef m = plugin.missions.find(d.todayIds.get(i));
            if (m == null) continue;
            int[] pr = plugin.missions.progressOf(d, m);
            boolean done = pr[0] >= m.amount;
            h.set(TRIO[i], ItemBuilder.of(done ? Material.ENCHANTED_BOOK : Material.WRITABLE_BOOK).name("&dMission " + (i + 1))
                    .lore("&7" + m.description, " ", bar((double) pr[0] / m.amount), "&7Progress: &f" + pr[0] + "/" + m.amount,
                            "&7Reward: &d" + m.reward + " Essence", done ? "&a✔ Completed" : "&eIn progress").glow(done).build(), null);
        }
        MissionDef s = plugin.missions.serverMission();
        if (s != null) {
            int[] pr = plugin.missions.progressOf(d, s);
            int global = plugin.missions.serverProgress();
            boolean done = global >= s.amount;
            String status = done ? (pr[1] == 1 ? "&a✔ Reward claimed" : pr[0] < s.minContribution ? "&cContribute " + s.minContribution + "+ to earn the reward" : "&aComplete!") : "&eIn progress";
            h.set(31, ItemBuilder.of(Material.NETHER_STAR).name("&5&lServer Mission")
                    .lore("&7" + s.description, " ", bar((double) global / s.amount), "&7Server progress: &f" + global + "/" + s.amount,
                            "&7Your contribution: &f" + pr[0] + " &8(min " + s.minContribution + ")", "&7Reward: &d" + s.reward + " Essence", status).glow(done).build(), null);
        }
        h.set(40, ItemBuilder.of(Material.CLOCK).name("&7Missions reset in &f" + Text.time(plugin.missions.secondsUntilReset())).build(), null);
    }

    // ---------------------------------------------------------------- ECLIPSE
    private void eclipse(MenuHolder h, Player p, PlayerData d) {
        frame(h, p, d, MenuType.ECLIPSE, null);
        List<EclipseManager.Step> steps = plugin.eclipse.steps(d);
        Material[] icons = {Material.NETHER_STAR, Material.BOOK, Material.COMPASS, Material.WITHER_SKELETON_SKULL,
                Material.DIAMOND_SWORD, Material.ECHO_SHARD, Material.BEACON, Material.DRAGON_EGG};
        for (int i = 0; i < steps.size() && i < 8; i++) {
            EclipseManager.Step s = steps.get(i);
            List<String> l = new ArrayList<>();
            l.add(s.done ? "&a✔ Complete" : "&c✘ Incomplete"); l.add("&7" + s.detail);
            boolean detail = i == 2 || i == 5;
            if (detail) { l.add(" "); l.add("&5▸ &7Click for details"); }
            final String arg = i == 2 ? "locations" : "fragments";
            h.set(19 + i, ItemBuilder.of(icons[i]).name((s.done ? "&d" : "&7") + (i + 1) + ". " + s.name).lore(l).glow(s.done).build(),
                    detail ? e -> open(p, MenuType.ECLIPSE_DETAIL, arg) : null);
        }
        h.set(31, ItemBuilder.of(d.eclUnlocked ? Material.NETHER_STAR : Material.GRAY_DYE)
                .name(d.eclUnlocked ? "&5&lECLIPSE AWAKENED" : "&8The awakening is incomplete")
                .lore(d.eclUnlocked ? "&7Select Eclipse in the Abilities tab." : "&7Complete all eight steps.").glow(d.eclUnlocked).build(), null);
        h.set(40, ItemBuilder.of(Material.PAPER).name("&8Seek the altar once the first six steps are done.").build(), null);
    }

    private void eclipseDetail(MenuHolder h, Player p, PlayerData d, String arg) {
        frame(h, p, d, MenuType.ECLIPSE, MenuType.ECLIPSE);
        int i = 0;
        if ("locations".equals(arg)) {
            for (String id : plugin.eclipse.configuredLocationIds()) {
                if (i >= LIST.length) break;
                boolean found = d.eclLocations.contains(id);
                h.set(LIST[i++], ItemBuilder.of(found ? Material.FILLED_MAP : Material.MAP).name(found ? "&d" + plugin.eclipse.locationName(id) : "&8???")
                        .lore(found ? "&a✔ Discovered" : "&8Not yet discovered").glow(found).build(), null);
            }
            if (i == 0) h.set(22, ItemBuilder.of(Material.BARRIER).name("&7No locations are set up yet").lore("&8An admin must run /ascend setlocation").build(), null);
        } else {
            for (String id : plugin.eclipse.fragmentIds()) {
                if (i >= LIST.length) break;
                boolean have = d.eclFragments.contains(id);
                h.set(LIST[i++], ItemBuilder.of(have ? Material.ECHO_SHARD : Material.GRAY_DYE).name(have ? plugin.eclipse.fragmentName(id) : "&8??? Fragment")
                        .lore(have ? "&a✔ Collected" : "&8Not yet found").glow(have).build(), null);
            }
        }
    }

    // ---------------------------------------------------------------- STATS + LEADERBOARD
    private void stats(MenuHolder h, Player p, PlayerData d) {
        frame(h, p, d, MenuType.STATS, null);
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        if (head.getItemMeta() instanceof SkullMeta sm) { sm.setOwningPlayer(p); head.setItemMeta(sm); }
        double kdr = d.deaths == 0 ? d.kills : (double) d.kills / d.deaths;
        ItemStack headItem = ItemBuilder.of(Material.PLAYER_HEAD).name("&dCombat").lore("&7Player kills: &f" + d.kills, "&7Deaths: &f" + d.deaths,
                "&7K/D: &f" + String.format(Locale.US, "%.2f", kdr), "&7Hostile mobs: &f" + Text.num(d.mobKills)).build();
        if (headItem.getItemMeta() instanceof SkullMeta sm2) { sm2.setOwningPlayer(p); headItem.setItemMeta(sm2); }
        h.set(20, headItem, null);
        h.set(22, ItemBuilder.of(Material.AMETHYST_SHARD).name("&dEssence").lore("&7Balance: &f" + Text.num(d.essence),
                "&7Earned: &f" + Text.num(d.essenceEarned), "&7Spent: &f" + Text.num(d.essenceSpent)).build(), null);
        Origin o = plugin.origins.get(d.origin);
        List<String> pl = new ArrayList<>(List.of("&7Origin: " + (o == null ? "&8None" : o.colored()),
                "&7Stage: &f" + plugin.evolution.stage(d.stage).name + " &8(" + d.stage + "/" + plugin.evolution.maxStage() + ")",
                "&7Missions completed: &f" + d.missionsCompleted));
        if (plugin.eclipse.isRevealed(d)) {
            long done = plugin.eclipse.steps(d).stream().filter(s -> s.done).count();
            pl.add("&7Eclipse: &5" + done + "/8 steps");
        }
        h.set(24, ItemBuilder.of(Material.BOOK).name("&dProgress").lore(pl).build(), null);
        h.set(31, ItemBuilder.of(Material.GOLDEN_HELMET).name("&d&lLeaderboards").lore("&7See the top players", " ", "&5▸ &7Click to open").build(),
                e -> open(p, MenuType.LEADERBOARD));
    }

    private void fetchLeaderboards(Runnable then) {
        long ttl = plugin.cfg.main().getLong("leaderboards.cache-seconds", 60) * 1000L;
        if (!lb.isEmpty() && System.currentTimeMillis() - lbTime < ttl) { then.run(); return; }
        int size = Math.max(3, Math.min(10, plugin.cfg.main().getInt("leaderboards.size", 10)));
        List<CompletableFuture<List<Map.Entry<String, Long>>>> fs = new ArrayList<>();
        for (String c : LB_COLS) fs.add(plugin.db.leaderboard(c, size));
        CompletableFuture.allOf(fs.toArray(new CompletableFuture[0])).whenComplete((v, t) ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (t == null) {
                        for (int i = 0; i < LB_COLS.length; i++) lb.put(LB_COLS[i], fs.get(i).join());
                        lbTime = System.currentTimeMillis();
                    }
                    then.run();
                }));
    }

    private void showLeaderboard(Player p, PlayerData d) {
        MenuHolder h = new MenuHolder(MenuType.LEADERBOARD, p.getUniqueId());
        h.inv = Bukkit.createInventory(h, 45, Text.c(Text.replace(gui().getString("title", "{tab}"), "tab", "Leaderboards")));
        frame(h, p, d, MenuType.STATS, MenuType.STATS);
        String[] names = {"&dTop Player Kills", "&dTop Essence Earned", "&dTop Missions Completed"};
        Material[] mats = {Material.IRON_SWORD, Material.AMETHYST_SHARD, Material.BOOK};
        for (int i = 0; i < LB_COLS.length; i++) {
            List<String> l = new ArrayList<>();
            List<Map.Entry<String, Long>> rows = lb.getOrDefault(LB_COLS[i], List.of());
            if (rows.isEmpty()) l.add("&8No data yet");
            int rank = 1;
            for (Map.Entry<String, Long> r : rows) l.add("&d#" + rank++ + " &f" + r.getKey() + " &8- &d" + Text.num(r.getValue()));
            h.set(TRIO[i], ItemBuilder.of(mats[i]).name(names[i]).lore(l).build(), null);
        }
        if (gui().getBoolean("fill-empty", true)) {
            ItemStack base = ItemBuilder.of(ItemBuilder.mat(gui().getString("fillers.base"), Material.BLACK_STAINED_GLASS_PANE)).name(" ").build();
            for (int i = 0; i < 45; i++) if (h.inv.getItem(i) == null) h.inv.setItem(i, base);
        }
        p.openInventory(h.inv);
    }

    // ---------------------------------------------------------------- ORIGIN SELECTION
    private void originSelect(MenuHolder h, Player p) {
        h.set(4, ItemBuilder.of(Material.NETHER_STAR).name("&5&lChoose your Origin")
                .lore("&7This decides your Core and abilities.", "&7Click an Origin to preview it.").glow(true).build(), null);
        int i = 0;
        for (Origin o : plugin.origins.all()) {
            if (i >= ORIGIN_SLOTS.length) break;
            List<String> l = new ArrayList<>();
            l.add("&8" + o.theme); l.add("&7" + o.tagline); l.add(" ");
            for (String s : o.strengths) l.add("&a+ &7" + s);
            for (String s : o.weaknesses) l.add("&c- &7" + s);
            l.add(" "); l.add("&5▸ &7Click to select");
            h.set(ORIGIN_SLOTS[i++], ItemBuilder.of(o.material).name(o.color + "&l" + o.display).lore(l).build(), e -> open(p, MenuType.ORIGIN_CONFIRM, o.id));
        }
    }

    private void originConfirm(MenuHolder h, Player p, String id) {
        Origin o = plugin.origins.get(id);
        if (o == null) { open(p, MenuType.ORIGIN_SELECT); return; }
        List<String> l = new ArrayList<>();
        l.add("&8" + o.theme); l.add("&7" + o.tagline); l.add(" ");
        for (String s : o.strengths) l.add("&a+ &7" + s);
        for (String s : o.weaknesses) l.add("&c- &7" + s);
        l.add(" ");
        for (Ability a : plugin.registry.forOrigin(o.id)) l.add("&5✦ " + a.name + " &8(" + plugin.evolution.stage(a.stage).name + ")");
        h.set(22, ItemBuilder.of(o.material).name(o.color + "&l" + o.display + " Origin").lore(l).glow(true).build(), null);
        h.set(30, ItemBuilder.of(Material.LIME_CONCRETE).name("&a&lConfirm").lore("&7Become " + o.colored()).build(), e -> {
            PlayerData d = plugin.players.get(p);
            if (d == null || d.origin != null) return;
            plugin.origins.assign(p, d, o, true);
            p.closeInventory();
        });
        h.set(32, ItemBuilder.of(Material.RED_CONCRETE).name("&c&lCancel").lore("&7Back to the Origin list").build(), e -> open(p, MenuType.ORIGIN_SELECT));
    }
}
