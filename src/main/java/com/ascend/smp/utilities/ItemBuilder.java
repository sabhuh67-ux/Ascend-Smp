package com.ascend.smp.utilities;

import org.bukkit.Material;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class ItemBuilder {
    private final ItemStack stack;
    private String name;
    private final List<String> lore = new ArrayList<>();
    private boolean glow;

    public ItemBuilder(Material m) {
        this.stack = new ItemStack(m == null ? Material.STONE : m);
    }

    public static ItemBuilder of(Material m) { return new ItemBuilder(m); }

    public static Material mat(String name, Material fallback) {
        if (name == null) return fallback;
        Material m = Material.matchMaterial(name);
        return m == null ? fallback : m;
    }

    public ItemBuilder name(String n) { this.name = n; return this; }
    public ItemBuilder lore(String... l) { lore.addAll(Arrays.asList(l)); return this; }
    public ItemBuilder lore(List<String> l) { lore.addAll(l); return this; }
    public ItemBuilder glow(boolean g) { this.glow = g; return this; }
    public ItemBuilder amount(int a) { stack.setAmount(Math.max(1, Math.min(64, a))); return this; }

    public ItemStack build() {
        ItemMeta m = stack.getItemMeta();
        if (m == null) return stack;
        if (name != null) m.displayName(Text.c(name));
        if (!lore.isEmpty()) m.lore(Text.c(lore));
        if (glow) m.setEnchantmentGlintOverride(true);
        m.addItemFlags(ItemFlag.values());
        stack.setItemMeta(m);
        return stack;
    }
}
