package com.ascend.smp.abilities;

import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.*;

/** The ability library. Every method returns true when the ability was used (cooldown starts). */
final class AbilityImpl {
    private static final Random RNG = new Random();
    private static final Set<EntityType> UNDEAD = EnumSet.of(EntityType.ZOMBIE, EntityType.SKELETON, EntityType.WITHER_SKELETON,
            EntityType.PHANTOM, EntityType.DROWNED, EntityType.HUSK, EntityType.STRAY, EntityType.ZOMBIFIED_PIGLIN,
            EntityType.ZOGLIN, EntityType.WITHER, EntityType.ZOMBIE_VILLAGER, EntityType.SKELETON_HORSE, EntityType.ZOMBIE_HORSE);

    private AbilityImpl() {}

    static Map<String, Ability.Executor> all() {
        Map<String, Ability.Executor> m = new LinkedHashMap<>();
        m.put("flame_burst", AbilityImpl::flameBurst);
        m.put("fire_dash", AbilityImpl::fireDash);
        m.put("inferno_nova", AbilityImpl::infernoNova);
        m.put("lightning_strike", AbilityImpl::lightningStrike);
        m.put("static_surge", AbilityImpl::staticSurge);
        m.put("thunderstorm", AbilityImpl::thunderstorm);
        m.put("shadow_step", AbilityImpl::shadowStep);
        m.put("void_grasp", AbilityImpl::voidGrasp);
        m.put("event_horizon", AbilityImpl::eventHorizon);
        m.put("ground_slam", AbilityImpl::groundSlam);
        m.put("iron_skin", AbilityImpl::ironSkin);
        m.put("colossus", AbilityImpl::colossus);
        m.put("gust_leap", AbilityImpl::gustLeap);
        m.put("cyclone", AbilityImpl::cyclone);
        m.put("tailwind", AbilityImpl::tailwind);
        m.put("tidal_wave", AbilityImpl::tidalWave);
        m.put("aqua_renewal", AbilityImpl::aquaRenewal);
        m.put("maelstrom", AbilityImpl::maelstrom);
        m.put("thorn_burst", AbilityImpl::thornBurst);
        m.put("regrowth", AbilityImpl::regrowth);
        m.put("verdant_prison", AbilityImpl::verdantPrison);
        m.put("solar_flare", AbilityImpl::solarFlare);
        m.put("healing_light", AbilityImpl::healingLight);
        m.put("daybreak", AbilityImpl::daybreak);
        m.put("eclipse", AbilityImpl::eclipse);
        return m;
    }

    // ------------------------------------------------------------------ EMBER
    static boolean flameBurst(AbilityContext c) {
        Player p = c.player;
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        double range = c.range();
        for (LivingEntity e : Fx.enemies(c.plugin, p, range)) {
            Vector to = e.getLocation().add(0, e.getHeight() / 2, 0).toVector().subtract(eye.toVector());
            if (to.lengthSquared() == 0 || to.normalize().dot(dir) < 0.6) continue;
            Fx.hit(p, e, c.damage());
            e.setFireTicks(Math.max(e.getFireTicks(), c.durationTicks()));
        }
        for (double d = 1; d <= range; d += 0.8) {
            p.getWorld().spawnParticle(Particle.FLAME, eye.clone().add(dir.clone().multiply(d)), 4, d * 0.06, d * 0.06, d * 0.06, 0.01);
        }
        Fx.sound(p.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 1f, 0.8f);
        return true;
    }

    static boolean fireDash(AbilityContext c) {
        Player p = c.player;
        Vector dir = p.getEyeLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 1e-4) dir = new Vector(0, 0, 1);
        p.setVelocity(dir.normalize().multiply(c.power() / 10.0).setY(0.25));
        Fx.sound(p.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 1f, 1.4f);
        Set<UUID> hit = new HashSet<>();
        Fx.repeat(c.plugin, p, 2, 6, i -> {
            p.getWorld().spawnParticle(Particle.FLAME, p.getLocation().add(0, 0.8, 0), 12, 0.3, 0.4, 0.3, 0.02);
            for (LivingEntity e : Fx.enemies(c.plugin, p, c.range())) {
                if (!hit.add(e.getUniqueId())) continue;
                Fx.hit(p, e, c.damage());
                e.setFireTicks(60);
            }
        });
        return true;
    }

    static boolean infernoNova(AbilityContext c) {
        Player p = c.player;
        for (LivingEntity e : Fx.enemies(c.plugin, p, c.range())) {
            Fx.hit(p, e, c.damage());
            e.setVelocity(Fx.away(p.getLocation(), e.getLocation()).multiply(1.2).setY(0.5));
            e.setFireTicks(Math.max(e.getFireTicks(), c.durationTicks()));
        }
        for (int i = 1; i <= 3; i++) Fx.ring(p.getLocation(), Particle.FLAME, c.range() * i / 3.0, 32);
        p.getWorld().spawnParticle(Particle.EXPLOSION, p.getLocation().add(0, 1, 0), 1);
        Fx.sound(p.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.2f);
        return true;
    }

    // ------------------------------------------------------------------ VOLT
    static boolean lightningStrike(AbilityContext c) {
        Player p = c.player;
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection();
        RayTraceResult r = p.getWorld().rayTrace(eye, dir, c.range(), FluidCollisionMode.NEVER, true, 0.5,
                en -> Fx.valid(c.plugin, p, en));
        Location target = r != null ? r.getHitPosition().toLocation(p.getWorld())
                : eye.clone().add(dir.clone().multiply(c.range()));
        p.getWorld().strikeLightningEffect(target);
        for (Entity e : target.getWorld().getNearbyEntities(target, 3.5, 3.5, 3.5)) {
            if (Fx.valid(c.plugin, p, e)) Fx.hit(p, (LivingEntity) e, c.damage());
        }
        return true;
    }

    static boolean staticSurge(AbilityContext c) {
        Player p = c.player;
        Fx.effect(p, PotionEffectType.SPEED, c.durationTicks(), 1);
        List<LivingEntity> list = Fx.enemies(c.plugin, p, c.range());
        list.sort(Comparator.comparingDouble(e -> e.getLocation().distanceSquared(p.getLocation())));
        Location prev = p.getLocation().add(0, 1, 0);
        int n = 0;
        for (LivingEntity e : list) {
            if (n++ >= Math.max(1, c.power())) break;
            Location t = e.getLocation().add(0, e.getHeight() / 2, 0);
            Fx.line(prev, t, Particle.ELECTRIC_SPARK);
            Fx.hit(p, e, c.damage());
            prev = t;
        }
        Fx.sound(p.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.5f, 1.8f);
        return true;
    }

    static boolean thunderstorm(AbilityContext c) {
        Player p = c.player;
        Fx.sound(p.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.8f, 1f);
        Fx.repeat(c.plugin, p, 10, Math.max(1, c.durationTicks() / 10), i -> {
            List<LivingEntity> list = Fx.enemies(c.plugin, p, c.range());
            if (list.isEmpty()) return;
            LivingEntity t = list.get(RNG.nextInt(list.size()));
            p.getWorld().strikeLightningEffect(t.getLocation());
            Fx.hit(p, t, c.damage());
        });
        return true;
    }

    // ------------------------------------------------------------------ VOID
    static boolean shadowStep(AbilityContext c) {
        Player p = c.player;
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        double max = c.range();
        RayTraceResult rr = p.getWorld().rayTraceBlocks(eye, dir, max, FluidCollisionMode.NEVER, true);
        double dist = rr == null ? max : Math.max(0, eye.toVector().distance(rr.getHitPosition()) - 0.8);
        Location base = p.getLocation();
        Location dest = null;
        for (double d = dist; d >= 1; d -= 0.5) {
            Location t = base.clone().add(dir.clone().multiply(d));
            if (Fx.safe(t)) { dest = t; break; }
        }
        if (dest == null) { p.sendActionBar(c.plugin.cfg.plain("ability-no-room")); return false; }
        p.getWorld().spawnParticle(Particle.PORTAL, base.clone().add(0, 1, 0), 40, 0.4, 0.8, 0.4, 0.3);
        p.teleport(dest);
        p.getWorld().spawnParticle(Particle.PORTAL, dest.clone().add(0, 1, 0), 40, 0.4, 0.8, 0.4, 0.3);
        Fx.sound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1f);
        return true;
    }

    static boolean voidGrasp(AbilityContext c) {
        Player p = c.player;
        for (LivingEntity e : Fx.enemies(c.plugin, p, c.range())) {
            Vector pull = p.getLocation().toVector().subtract(e.getLocation().toVector());
            if (pull.length() > 1.5) e.setVelocity(pull.normalize().multiply(0.9).setY(0.25));
            Fx.effect(e, PotionEffectType.SLOWNESS, c.durationTicks(), 1);
            Fx.hit(p, e, c.damage());
            Fx.line(e.getLocation().add(0, 1, 0), p.getLocation().add(0, 1, 0), Particle.PORTAL);
        }
        Fx.sound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 0.5f);
        return true;
    }

    static boolean eventHorizon(AbilityContext c) {
        Player p = c.player;
        Fx.sound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.6f, 0.6f);
        Fx.repeat(c.plugin, p, 20, Math.max(1, c.durationTicks() / 20), i -> {
            Fx.ring(p.getLocation(), Particle.PORTAL, c.range(), 28);
            for (LivingEntity e : Fx.enemies(c.plugin, p, c.range())) {
                Fx.effect(e, PotionEffectType.DARKNESS, 60, 0);
                Fx.effect(e, PotionEffectType.SLOWNESS, 40, 1);
                Fx.hit(p, e, c.damage());
                Vector pull = p.getLocation().toVector().subtract(e.getLocation().toVector());
                if (pull.length() > 2) e.setVelocity(pull.normalize().multiply(0.35));
            }
        });
        return true;
    }

    // ------------------------------------------------------------------ TITAN
    static boolean groundSlam(AbilityContext c) {
        Player p = c.player;
        for (LivingEntity e : Fx.enemies(c.plugin, p, c.range())) {
            Fx.hit(p, e, c.damage());
            e.setVelocity(Fx.away(p.getLocation(), e.getLocation()).multiply(0.4).setY(0.9));
        }
        Fx.ring(p.getLocation(), Particle.CLOUD, c.range() * 0.6, 24);
        Fx.ring(p.getLocation(), Particle.CLOUD, c.range(), 36);
        p.getWorld().spawnParticle(Particle.EXPLOSION, p.getLocation(), 1);
        Fx.sound(p.getLocation(), Sound.ENTITY_IRON_GOLEM_DAMAGE, 1f, 0.6f);
        Fx.sound(p.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 0.5f, 0.8f);
        return true;
    }

    static boolean ironSkin(AbilityContext c) {
        Player p = c.player;
        Fx.effect(p, PotionEffectType.RESISTANCE, c.durationTicks(), c.power());
        Fx.effect(p, PotionEffectType.SLOWNESS, c.durationTicks(), 0);
        p.getWorld().spawnParticle(Particle.CRIT, p.getLocation().add(0, 1, 0), 25, 0.4, 0.8, 0.4, 0.1);
        Fx.sound(p.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.7f, 1.4f);
        return true;
    }

    static boolean colossus(AbilityContext c) {
        Player p = c.player;
        Fx.effect(p, PotionEffectType.STRENGTH, c.durationTicks(), c.power());
        Fx.effect(p, PotionEffectType.ABSORPTION, c.durationTicks(), 2);
        Fx.effect(p, PotionEffectType.RESISTANCE, c.durationTicks(), 0);
        Fx.effect(p, PotionEffectType.SLOWNESS, c.durationTicks(), 0);
        Fx.ring(p.getLocation(), Particle.CRIT, 1.5, 20);
        Fx.sound(p.getLocation(), Sound.ENTITY_IRON_GOLEM_DAMAGE, 1f, 0.5f);
        return true;
    }

    // ------------------------------------------------------------------ ZEPHYR
    static boolean gustLeap(AbilityContext c) {
        Player p = c.player;
        Vector v = p.getEyeLocation().getDirection().setY(0);
        if (v.lengthSquared() < 1e-4) v = new Vector(0, 0, 0); else v.normalize();
        p.setVelocity(v.multiply(c.power() / 10.0).setY(0.9));
        Fx.effect(p, PotionEffectType.SLOW_FALLING, c.durationTicks(), 0);
        p.getWorld().spawnParticle(Particle.CLOUD, p.getLocation(), 25, 0.4, 0.1, 0.4, 0.05);
        Fx.sound(p.getLocation(), Sound.ENTITY_PHANTOM_FLAP, 1f, 1.5f);
        return true;
    }

    static boolean cyclone(AbilityContext c) {
        Player p = c.player;
        for (LivingEntity e : Fx.enemies(c.plugin, p, c.range())) {
            Fx.hit(p, e, c.damage());
            e.setVelocity(Fx.away(p.getLocation(), e.getLocation()).multiply(1.4).setY(0.5));
            Fx.effect(e, PotionEffectType.LEVITATION, c.durationTicks(), 0);
        }
        Fx.ring(p.getLocation(), Particle.CLOUD, c.range(), 36);
        Fx.ring(p.getLocation(), Particle.CLOUD, c.range() * 0.5, 20);
        Fx.sound(p.getLocation(), Sound.ENTITY_PHANTOM_FLAP, 1f, 0.6f);
        return true;
    }

    static boolean tailwind(AbilityContext c) {
        Player p = c.player;
        Fx.effect(p, PotionEffectType.SPEED, c.durationTicks(), c.power());
        Fx.effect(p, PotionEffectType.JUMP_BOOST, c.durationTicks(), 1);
        Fx.effect(p, PotionEffectType.SLOW_FALLING, c.durationTicks(), 0);
        Fx.ring(p.getLocation(), Particle.CLOUD, 1.2, 16);
        Fx.sound(p.getLocation(), Sound.ENTITY_PHANTOM_FLAP, 1f, 1.2f);
        return true;
    }

    // ------------------------------------------------------------------ TIDE
    static boolean tidalWave(AbilityContext c) {
        Player p = c.player;
        Vector dir = p.getEyeLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 1e-4) dir = new Vector(0, 0, 1);
        dir.normalize();
        Set<UUID> hit = new HashSet<>();
        Location base = p.getLocation().add(0, 1, 0);
        for (int i = 1; i <= (int) c.range(); i++) {
            Location l = base.clone().add(dir.clone().multiply(i));
            p.getWorld().spawnParticle(Particle.SPLASH, l, 14, 0.8, 0.5, 0.8, 0.1);
            for (Entity e : p.getWorld().getNearbyEntities(l, 1.6, 1.6, 1.6)) {
                if (!Fx.valid(c.plugin, p, e) || !hit.add(e.getUniqueId())) continue;
                Fx.hit(p, (LivingEntity) e, c.damage());
                e.setVelocity(dir.clone().multiply(1.1).setY(0.35));
            }
        }
        Fx.sound(p.getLocation(), Sound.ENTITY_PLAYER_SPLASH, 1f, 0.7f);
        return true;
    }

    static boolean aquaRenewal(AbilityContext c) {
        Player p = c.player;
        Fx.effect(p, PotionEffectType.INSTANT_HEALTH, 1, c.power());
        Fx.effect(p, PotionEffectType.REGENERATION, c.durationTicks(), 1);
        Fx.effect(p, PotionEffectType.WATER_BREATHING, c.durationTicks() * 2, 0);
        p.setFireTicks(0);
        p.getWorld().spawnParticle(Particle.SPLASH, p.getLocation().add(0, 1, 0), 40, 0.5, 0.8, 0.5, 0.1);
        Fx.sound(p.getLocation(), Sound.ENTITY_DOLPHIN_SPLASH, 1f, 1.2f);
        return true;
    }

    static boolean maelstrom(AbilityContext c) {
        Player p = c.player;
        Fx.sound(p.getLocation(), Sound.ENTITY_PLAYER_SPLASH, 1f, 0.5f);
        Fx.repeat(c.plugin, p, 5, Math.max(1, c.durationTicks() / 5), i -> {
            Fx.ring(p.getLocation(), Particle.SPLASH, c.range() * (0.4 + 0.6 * ((i % 4) / 3.0)), 20);
            for (LivingEntity e : Fx.enemies(c.plugin, p, c.range())) {
                Vector to = p.getLocation().toVector().subtract(e.getLocation().toVector()).setY(0);
                if (to.lengthSquared() < 1e-4) continue;
                to.normalize();
                Vector tangent = new Vector(-to.getZ(), 0, to.getX()).multiply(0.5);
                e.setVelocity(to.multiply(0.3).add(tangent).setY(0.1));
                if (i % 4 == 0) Fx.hit(p, e, c.damage());
            }
        });
        return true;
    }

    // ------------------------------------------------------------------ BLOOM
    static boolean thornBurst(AbilityContext c) {
        Player p = c.player;
        for (LivingEntity e : Fx.enemies(c.plugin, p, c.range())) {
            Fx.hit(p, e, c.damage());
            Fx.effect(e, PotionEffectType.POISON, c.durationTicks(), 0);
        }
        Fx.ring(p.getLocation(), Particle.HAPPY_VILLAGER, c.range(), 30);
        Fx.ring(p.getLocation(), Particle.HAPPY_VILLAGER, c.range() * 0.5, 16);
        Fx.sound(p.getLocation(), Sound.BLOCK_GRASS_BREAK, 1f, 0.7f);
        return true;
    }

    static boolean regrowth(AbilityContext c) {
        Player p = c.player;
        Fx.effect(p, PotionEffectType.INSTANT_HEALTH, 1, 0);
        Fx.effect(p, PotionEffectType.REGENERATION, c.durationTicks(), c.power());
        Fx.effect(p, PotionEffectType.ABSORPTION, c.durationTicks(), 0);
        p.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, p.getLocation().add(0, 1, 0), 30, 0.5, 0.8, 0.5, 0.1);
        Fx.sound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.2f);
        return true;
    }

    static boolean verdantPrison(AbilityContext c) {
        Player p = c.player;
        List<LivingEntity> targets = Fx.enemies(c.plugin, p, c.range());
        for (LivingEntity e : targets) {
            Fx.effect(e, PotionEffectType.SLOWNESS, c.durationTicks(), 6);
            Fx.effect(e, PotionEffectType.WEAKNESS, c.durationTicks(), 0);
            Fx.hit(p, e, c.damage());
        }
        Fx.repeat(c.plugin, p, 20, Math.max(1, c.durationTicks() / 20), i -> {
            for (LivingEntity e : targets) {
                if (!e.isValid() || e.isDead() || i == 0) continue;
                e.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, e.getLocation().add(0, 0.5, 0), 8, 0.3, 0.5, 0.3, 0);
                Fx.hit(p, e, c.damage());
            }
        });
        Fx.ring(p.getLocation(), Particle.HAPPY_VILLAGER, c.range(), 30);
        Fx.sound(p.getLocation(), Sound.BLOCK_GRASS_BREAK, 1f, 0.4f);
        return true;
    }

    // ------------------------------------------------------------------ RADIANT
    static boolean solarFlare(AbilityContext c) {
        Player p = c.player;
        for (LivingEntity e : Fx.enemies(c.plugin, p, c.range())) {
            double mult = UNDEAD.contains(e.getType()) ? 1.5 : 1.0;
            Fx.hit(p, e, c.damage() * mult);
            Fx.effect(e, PotionEffectType.BLINDNESS, c.durationTicks(), 0);
            Fx.effect(e, PotionEffectType.GLOWING, c.durationTicks() * 2, 0);
        }
        p.getWorld().spawnParticle(Particle.END_ROD, p.getLocation().add(0, 1, 0), 60, c.range() / 3, 0.6, c.range() / 3, 0.05);
        Fx.sound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1f, 1.6f);
        return true;
    }

    static boolean healingLight(AbilityContext c) {
        Player p = c.player;
        Fx.effect(p, PotionEffectType.INSTANT_HEALTH, 1, c.power());
        Fx.effect(p, PotionEffectType.REGENERATION, c.durationTicks(), 1);
        for (PotionEffectType t : new PotionEffectType[]{PotionEffectType.POISON, PotionEffectType.WITHER,
                PotionEffectType.BLINDNESS, PotionEffectType.NAUSEA, PotionEffectType.WEAKNESS, PotionEffectType.SLOWNESS}) {
            p.removePotionEffect(t);
        }
        p.getWorld().spawnParticle(Particle.END_ROD, p.getLocation().add(0, 1, 0), 35, 0.5, 0.9, 0.5, 0.05);
        Fx.sound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.5f);
        return true;
    }

    static boolean daybreak(AbilityContext c) {
        Player p = c.player;
        for (LivingEntity e : Fx.enemies(c.plugin, p, c.range())) {
            Fx.hit(p, e, c.damage());
            Fx.effect(e, PotionEffectType.GLOWING, c.durationTicks(), 0);
            e.removePotionEffect(PotionEffectType.INVISIBILITY);
        }
        Fx.effect(p, PotionEffectType.SPEED, c.durationTicks(), 1);
        for (int i = 1; i <= 3; i++) Fx.ring(p.getLocation(), Particle.END_ROD, c.range() * i / 3.0, 32);
        Fx.sound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1f, 0.8f);
        return true;
    }

    // ------------------------------------------------------------------ ECLIPSE (ultimate)
    static boolean eclipse(AbilityContext c) {
        Player p = c.player;
        int dur = c.durationTicks();
        Fx.effect(p, PotionEffectType.STRENGTH, dur, c.power());
        Fx.effect(p, PotionEffectType.RESISTANCE, dur, 0);
        Fx.effect(p, PotionEffectType.SPEED, dur, 0);
        Fx.sound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1f, 0.5f);
        Fx.repeat(c.plugin, p, 10, Math.max(1, dur / 10), i -> {
            Fx.ring(p.getLocation(), Particle.SOUL_FIRE_FLAME, c.range(), 24);
            Fx.ring(p.getLocation(), Particle.PORTAL, c.range() * 0.5, 14);
            for (LivingEntity e : Fx.enemies(c.plugin, p, c.range())) {
                Fx.effect(e, PotionEffectType.DARKNESS, 40, 0);
                Fx.effect(e, PotionEffectType.SLOWNESS, 40, 1);
                if (i % 2 == 0) Fx.hit(p, e, c.damage());
            }
        });
        return true;
    }
}
