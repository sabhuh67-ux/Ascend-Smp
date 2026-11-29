package com.ascend.smp.abilities;

import com.ascend.smp.AscendSMP;
import org.bukkit.configuration.ConfigurationSection;

import java.util.*;

/** Executors are code; every number/text/stage comes from abilities.yml so balance is fully configurable. */
public final class AbilityRegistry {
    private final AscendSMP plugin;
    private final Map<String, Ability.Executor> executors = AbilityImpl.all();
    private final Map<String, Ability> abilities = new LinkedHashMap<>();

    public AbilityRegistry(AscendSMP plugin) { this.plugin = plugin; reload(); }

    /** New abilities: add an executor via register(...) and a matching section in abilities.yml. */
    public void register(String id, Ability.Executor exec) { executors.put(id, exec); reload(); }

    public void reload() {
        Map<String, Ability> fresh = new LinkedHashMap<>();
        ConfigurationSection root = plugin.cfg.get("abilities.yml").getConfigurationSection("abilities");
        for (Map.Entry<String, Ability.Executor> e : executors.entrySet()) {
            ConfigurationSection s = root == null ? null : root.getConfigurationSection(e.getKey());
            if (s == null) { plugin.getLogger().warning("abilities.yml has no section for '" + e.getKey() + "' - ability disabled."); continue; }
            fresh.put(e.getKey(), new Ability(e.getKey(), s.getString("origin", "*"), s.getString("name", e.getKey()),
                    s.getString("description", ""), s.getString("icon", "NETHER_STAR"), s.getInt("stage", 1),
                    Math.max(1, s.getDouble("cooldown", 10)), s.getDouble("damage", 0), s.getDouble("duration", 0),
                    s.getDouble("range", 0), s.getDouble("power", 0), s.getBoolean("enabled", true), e.getValue()));
        }
        abilities.clear();
        abilities.putAll(fresh);
    }

    public Ability get(String id) { return id == null ? null : abilities.get(id); }
    public Collection<Ability> all() { return abilities.values(); }

    /** Standard (non-Eclipse) abilities of an origin, ordered by unlock stage. */
    public List<Ability> forOrigin(String origin) {
        List<Ability> out = new ArrayList<>();
        for (Ability a : abilities.values()) if (a.origin.equals(origin) && a.enabled) out.add(a);
        out.sort(Comparator.comparingInt(a -> a.stage));
        return out;
    }
}
