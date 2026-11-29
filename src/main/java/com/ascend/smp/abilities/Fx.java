package com.ascend.smp.abilities;

import com.ascend.smp.AscendSMP;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.*;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.IntConsumer;

/** Shared helpers: targeting, safe damage, bounded effects. */
public final class Fx {
    private static final Random RNG = new Random();
    private Fx() {}

    public static boolean valid(AscendSMP plugin, Player p, Entity ent) {
        if (!(ent instanceof LivingEntity le) || ent.equals(p)) return false;
        if (le instanceof ArmorStand || le.isDead() || !le.isValid()) return false;
        if (le instanceof Tameable t && t.isTamed() && t.getOwner() != null
                && t.getOwner().getUniqueId().equals(p.getUniqueId())) return false;
        if (le instanceof Player o) {
            if (o.getGameMode() == GameMode.SPECTATOR || o.getGameMode() == GameMode.CREATIVE) return false;
            if (!plugin.cfg.main().getBoolean("abilities.allow-pvp-damage", true)) return false;
            if (!p.getWorld().getPVP()) return false;
        }
        return true;
    }

    public static List<LivingEntity> enemies(AscendSMP plugin, Player p, double r) {
        List<LivingEntity> out = new ArrayList<>();
        if (r <= 0) return out;
        for (Entity e : p.getNearbyEntities(r, r, r)) {
            if (valid(plugin, p, e)) out.add((LivingEntity) e);
        }
        return out;
    }

    /** Damage through the normal event pipeline so protection plugins and combat tagging see it. */
    public static void hit(Player p, LivingEntity t, double dmg) {
        if (dmg > 0 && t.isValid() && !t.isDead()) t.damage(dmg, p);
    }

    public static void effect(LivingEntity e, PotionEffectType t, int ticks, int amp) {
        if (ticks <= 0) return;
        e.addPotionEffect(new PotionEffect(t, ticks, Math.max(0, amp), false, true, true));
    }

    public static void ring(Location c, Particle pt, double r, int points) {
        World w = c.getWorld();
        for (int i = 0; i < points; i++) {
            double a = 2 * Math.PI * i / points;
            w.spawnParticle(pt, c.getX() + Math.cos(a) * r, c.getY() + 0.2, c.getZ() + Math.sin(a) * r, 1, 0, 0, 0, 0);
        }
    }

    public static void line(Location a, Location b, Particle pt) {
        Vector v = b.toVector().subtract(a.toVector());
        double len = v.length();
        if (len < 0.1) return;
        v.normalize();
        for (double d = 0; d < len; d += 0.6) a.getWorld().spawnParticle(pt, a.clone().add(v.clone().multiply(d)), 1, 0, 0, 0, 0);
    }

    public static Vector away(Location from, Location to) {
        Vector v = to.toVector().subtract(from.toVector());
        v.setY(0);
        if (v.lengthSquared() < 1e-4) v = new Vector(RNG.nextDouble() - 0.5, 0, RNG.nextDouble() - 0.5);
        return v.normalize();
    }

    public static boolean safe(Location l) {
        Block f = l.getBlock(), h = f.getRelative(BlockFace.UP);
        return f.isPassable() && h.isPassable() && !f.isLiquid() && !h.isLiquid();
    }

    public static void sound(Location l, Sound s, float vol, float pitch) { l.getWorld().playSound(l, s, vol, pitch); }

    /** Bounded repeating task: stops after 'count' runs, or if the player leaves/dies. */
    public static void repeat(AscendSMP plugin, Player p, long interval, int count, IntConsumer body) {
        if (count <= 0) return;
        new BukkitRunnable() {
            int i = 0;
            @Override public void run() {
                if (!p.isOnline() || p.isDead() || i >= count) { cancel(); return; }
                try { body.accept(i++); } catch (Throwable t) { plugin.getLogger().warning("Ability task error: " + t); cancel(); }
            }
        }.runTaskTimer(plugin, 0L, Math.max(1L, interval));
    }
}
