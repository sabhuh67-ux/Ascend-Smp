package com.ascend.smp.abilities;

import com.ascend.smp.AscendSMP;
import com.ascend.smp.player.PlayerData;
import org.bukkit.entity.Player;

public final class AbilityContext {
    public final AscendSMP plugin;
    public final Player player;
    public final PlayerData data;
    public final Ability ability;
    private final double damageMult, durationMult;

    public AbilityContext(AscendSMP plugin, Player player, PlayerData data, Ability ability) {
        this.plugin = plugin; this.player = player; this.data = data; this.ability = ability;
        var st = plugin.evolution.stage(data.stage);
        this.damageMult = st.damageMult; this.durationMult = st.durationMult;
    }

    public double damage() { return ability.damage * damageMult; }
    public int durationTicks() { return (int) Math.max(0, Math.round(ability.duration * 20 * durationMult)); }
    public double range() { return ability.range; }
    public int power() { return (int) Math.round(ability.power); }
}
