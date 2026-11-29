package com.ascend.smp.missions;

import java.util.List;

public final class MissionDef {
    public final String id, description;
    public final MissionType type;
    public final int amount, minContribution;
    public final long reward;
    public final List<String> materials;
    public final boolean server;

    public MissionDef(String id, MissionType type, int amount, long reward, String description,
                      List<String> materials, int minContribution, boolean server) {
        this.id = id; this.type = type; this.amount = Math.max(1, amount); this.reward = reward;
        this.description = description.replace("{amount}", String.valueOf(Math.max(1, amount)));
        this.materials = materials; this.minContribution = minContribution; this.server = server;
    }

    public boolean matches(String detail) {
        if (type != MissionType.MINE || materials.isEmpty()) return true;
        if (detail == null) return false;
        for (String m : materials) {
            if (m.startsWith("*") ? detail.endsWith(m.substring(1)) : detail.equals(m)) return true;
        }
        return false;
    }

    /** Key used inside PlayerData.missions. */
    public String key() { return server ? "server:" + id : id; }
}
