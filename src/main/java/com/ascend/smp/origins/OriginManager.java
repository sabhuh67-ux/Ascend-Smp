package com.ascend.smp.origins;

import com.ascend.smp.AscendSMP;
import com.ascend.smp.player.PlayerData;
import com.ascend.smp.utilities.ItemBuilder;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;

import java.time.Duration;
import java.util.*;

public final class OriginManager {
    private final AscendSMP plugin;
    private final Map<String, Origin> origins = new LinkedHashMap<>();
    private final Random rng = new Random();

    public OriginManager(AscendSMP plugin) { this.plugin = plugin; reload(); }

    public void reload() {
        Map<String, Origin> fresh = new LinkedHashMap<>();
        ConfigurationSection root = plugin.cfg.get("origins.yml").getConfigurationSection("origins");
        List<String> allowed = plugin.cfg.main().getStringList("origin.allowed");
        if (root != null) {
            for (String id : root.getKeys(false)) {
                if (!allowed.isEmpty() && !allowed.contains(id)) continue;
                ConfigurationSection s = root.getConfigurationSection(id);
                if (s == null) continue;
                Set<DamageCause> immune = new HashSet<>();
                for (String c : s.getStringList("immune")) {
                    try { immune.add(DamageCause.valueOf(c.toUpperCase(Locale.ROOT))); }
                    catch (IllegalArgumentException e) { plugin.getLogger().warning("origins.yml: unknown damage cause '" + c + "' for " + id); }
                }
                Map<DamageCause, Double> vuln = new HashMap<>();
                ConfigurationSection v = s.getConfigurationSection("vulnerable");
                if (v != null) for (String c : v.getKeys(false)) {
                    try { vuln.put(DamageCause.valueOf(c.toUpperCase(Locale.ROOT)), v.getDouble(c, 1.0)); }
                    catch (IllegalArgumentException e) { plugin.getLogger().warning("origins.yml: unknown damage cause '" + c + "' for " + id); }
                }
                fresh.put(id, new Origin(id, s.getString("display", id), s.getString("color", "&d"),
                        s.getString("theme", ""), s.getString("tagline", ""),
                        ItemBuilder.mat(s.getString("material"), Material.NETHER_STAR), s.getInt("custom-model-data", 0),
                        s.getStringList("strengths"), s.getStringList("weaknesses"), immune, vuln));
            }
        }
        if (fresh.isEmpty()) plugin.getLogger().severe("No origins loaded - check origins.yml and origin.allowed in config.yml!");
        origins.clear();
        origins.putAll(fresh);
    }

    public Origin get(String id) { return id == null ? null : origins.get(id); }
    public Collection<Origin> all() { return origins.values(); }

    public Origin random() {
        List<Origin> l = new ArrayList<>(origins.values());
        return l.isEmpty() ? null : l.get(rng.nextInt(l.size()));
    }

    public boolean chooseMode() { return "CHOOSE".equalsIgnoreCase(plugin.cfg.main().getString("origin.assignment-mode", "RANDOM")); }

    /** Assigns an origin (first join / admin) and (re)issues a freshly serialised Core. */
    public void assign(Player p, PlayerData d, Origin o, boolean announce) {
        d.origin = o.id;
        d.selectedAbility = null;
        d.coreSerial = UUID.randomUUID().toString();
        d.coreGiven = false;
        d.dirty = true;
        plugin.abilities.syncUnlocks(d);
        plugin.cores.enforce(p);
        plugin.hud.refresh(p);
        if (announce) {
            p.showTitle(Title.title(Component.text(""), plugin.cfg.plain("origin-title", "origin", o.colored()),
                    Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(600))));
            p.sendMessage(plugin.cfg.msg("origin-assigned", "origin", o.colored(), "tagline", o.tagline));
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        }
    }
}
