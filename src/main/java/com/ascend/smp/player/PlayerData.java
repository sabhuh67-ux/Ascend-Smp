package com.ascend.smp.player;

import java.util.*;

/** In-memory (cached) state for one player. All persistence goes through Database. */
public final class PlayerData {
    public final UUID uuid;
    public String name;
    public String origin, coreSerial, selectedAbility;
    public boolean coreGiven, hud = true;
    public long essence, essenceEarned, essenceSpent;
    public int stage = 1, kills, deaths, missionsCompleted, mobKills;
    public final Set<String> unlocked = new HashSet<>();
    public final Map<String, Long> cooldowns = new HashMap<>();
    public int capDay;
    public final Map<String, Long> caps = new HashMap<>();
    public int missionDay;
    public final Map<String, int[]> missions = new HashMap<>(); // id -> {progress, claimed}
    public List<String> todayIds = new ArrayList<>();            // not persisted (derived)
    public final Set<String> eclLocations = new HashSet<>();
    public final Set<String> eclFragments = new HashSet<>();
    public boolean eclBoss, eclChallengeDone, eclAltar, eclTrialDone, eclUnlocked;
    public int eclStreak;
    public long loadedAt = System.currentTimeMillis();
    public boolean dirty;

    public PlayerData(UUID uuid, String name) {
        this.uuid = uuid;
        this.name = name;
    }

    /** Deep copy used for async saving (so the DB thread never reads live state). */
    public PlayerData copy() {
        PlayerData c = new PlayerData(uuid, name);
        c.origin = origin; c.coreSerial = coreSerial; c.selectedAbility = selectedAbility;
        c.coreGiven = coreGiven; c.hud = hud;
        c.essence = essence; c.essenceEarned = essenceEarned; c.essenceSpent = essenceSpent;
        c.stage = stage; c.kills = kills; c.deaths = deaths;
        c.missionsCompleted = missionsCompleted; c.mobKills = mobKills;
        c.unlocked.addAll(unlocked);
        long now = System.currentTimeMillis();
        for (Map.Entry<String, Long> e : cooldowns.entrySet()) if (e.getValue() > now) c.cooldowns.put(e.getKey(), e.getValue());
        c.capDay = capDay; c.caps.putAll(caps);
        c.missionDay = missionDay;
        for (Map.Entry<String, int[]> e : missions.entrySet()) c.missions.put(e.getKey(), e.getValue().clone());
        c.eclLocations.addAll(eclLocations); c.eclFragments.addAll(eclFragments);
        c.eclBoss = eclBoss; c.eclChallengeDone = eclChallengeDone; c.eclAltar = eclAltar;
        c.eclTrialDone = eclTrialDone; c.eclUnlocked = eclUnlocked; c.eclStreak = eclStreak;
        return c;
    }
}
