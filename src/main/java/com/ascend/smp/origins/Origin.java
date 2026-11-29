package com.ascend.smp.origins;

import org.bukkit.Material;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;

import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Origin {
    public final String id, display, color, theme, tagline;
    public final Material material;
    public final int modelData;
    public final List<String> strengths, weaknesses;
    public final Set<DamageCause> immune;
    public final Map<DamageCause, Double> vulnerable;

    public Origin(String id, String display, String color, String theme, String tagline, Material material,
                  int modelData, List<String> strengths, List<String> weaknesses,
                  Set<DamageCause> immune, Map<DamageCause, Double> vulnerable) {
        this.id = id; this.display = display; this.color = color; this.theme = theme; this.tagline = tagline;
        this.material = material; this.modelData = modelData; this.strengths = strengths; this.weaknesses = weaknesses;
        this.immune = immune; this.vulnerable = vulnerable;
    }

    public String colored() { return color + display; }
}
