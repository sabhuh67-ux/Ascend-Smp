package com.ascend.smp.abilities;

public final class Ability {
    public interface Executor { boolean run(AbilityContext c) throws Exception; }

    public final String id, origin, name, description, icon;
    public final int stage;
    public final double cooldown, damage, duration, range, power;
    public final boolean enabled;
    public final Executor exec;

    public Ability(String id, String origin, String name, String description, String icon, int stage,
                   double cooldown, double damage, double duration, double range, double power,
                   boolean enabled, Executor exec) {
        this.id = id; this.origin = origin; this.name = name; this.description = description; this.icon = icon;
        this.stage = stage; this.cooldown = cooldown; this.damage = damage; this.duration = duration;
        this.range = range; this.power = power; this.enabled = enabled; this.exec = exec;
    }

    public boolean isEclipse() { return "eclipse".equals(id); }
}
