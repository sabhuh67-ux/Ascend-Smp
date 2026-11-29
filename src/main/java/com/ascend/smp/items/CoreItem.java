package com.ascend.smp.items;

import com.ascend.smp.AscendSMP;
import com.ascend.smp.origins.Origin;
import com.ascend.smp.player.PlayerData;
import com.ascend.smp.utilities.Text;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.Material;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The Origin Core. Identity lives in the PersistentDataContainer (marker + owner UUID + serial + origin),
 * never in the name/lore. A Core is only "valid" if owner AND serial AND origin match the player's stored data.
 */
public final class CoreItem {
    private final AscendSMP plugin;
    private final NamespacedKey kCore, kOwner, kSerial, kOrigin;

    public CoreItem(AscendSMP plugin) {
        this.plugin = plugin;
        kCore = new NamespacedKey(plugin, "core");
        kOwner = new NamespacedKey(plugin, "core_owner");
        kSerial = new NamespacedKey(plugin, "core_serial");
        kOrigin = new NamespacedKey(plugin, "core_origin");
    }

    public boolean isCore(ItemStack it) {
        if (it == null || it.getType() == Material.AIR || !it.hasItemMeta()) return false;
        return it.getItemMeta().getPersistentDataContainer().has(kCore, PersistentDataType.BYTE);
    }

    private boolean valid(ItemStack it, PlayerData d, UUID owner) {
        PersistentDataContainer c = it.getItemMeta().getPersistentDataContainer();
        return owner.toString().equals(c.get(kOwner, PersistentDataType.STRING))
                && d.coreSerial != null && d.coreSerial.equals(c.get(kSerial, PersistentDataType.STRING))
                && d.origin != null && d.origin.equals(c.get(kOrigin, PersistentDataType.STRING));
    }

    public ItemStack create(Player p, PlayerData d, Origin o) {
        ItemStack it = new ItemStack(o.material);
        ItemMeta m = it.getItemMeta();
        String stageName = plugin.evolution.stage(d.stage).name;
        m.displayName(Text.c(o.color + "&l" + o.display + " Origin Core"));
        List<String> lore = new ArrayList<>();
        lore.add("&8" + o.theme + " Origin");
        lore.add("&7" + o.tagline);
        lore.add(" ");
        lore.add("&dStage: &f" + stageName + " &8(" + d.stage + "/" + plugin.evolution.maxStage() + ")");
        lore.add(" ");
        lore.add("&5▸ &dRight-click &7to use your ability");
        lore.add("&5▸ &dShift + Right-click &7to cycle ability");
        lore.add("&5▸ &dShift + F &7to open the Progression Menu");
        lore.add(" ");
        lore.add("&8Soulbound to " + p.getName() + " - cannot be dropped or lost");
        m.lore(Text.c(lore));
        m.setUnbreakable(true);
        m.setEnchantmentGlintOverride(true);
        m.setMaxStackSize(1);
        m.addItemFlags(ItemFlag.values());
        if (o.modelData > 0) m.setCustomModelData(o.modelData);
        PersistentDataContainer c = m.getPersistentDataContainer();
        c.set(kCore, PersistentDataType.BYTE, (byte) 1);
        c.set(kOwner, PersistentDataType.STRING, p.getUniqueId().toString());
        c.set(kSerial, PersistentDataType.STRING, d.coreSerial);
        c.set(kOrigin, PersistentDataType.STRING, o.id);
        it.setItemMeta(m);
        return it;
    }

    /**
     * Guarantees exactly one valid Core in the player's storage slots (0-35) and removes every other copy:
     * duplicates, cores of other players, stale-serial cores, cores in armor/offhand/crafting grid.
     * Restores the Core if it is missing. Safe to call any time on the main thread.
     */
    public void enforce(Player p) {
        PlayerData d = plugin.players.get(p);
        if (d == null || d.origin == null) return;
        Origin o = plugin.origins.get(d.origin);
        if (o == null) return;
        if (d.coreSerial == null) { d.coreSerial = UUID.randomUUID().toString(); d.dirty = true; }

        boolean kept = false;
        ItemStack cursor = p.getItemOnCursor();
        if (isCore(cursor)) {
            if (valid(cursor, d, p.getUniqueId())) kept = true; else p.setItemOnCursor(null);
        }
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i <= 40; i++) {
            ItemStack it = inv.getItem(i);
            if (!isCore(it)) continue;
            if (!kept && i <= 35 && valid(it, d, p.getUniqueId())) kept = true;
            else inv.setItem(i, null);
        }
        Inventory top = p.getOpenInventory().getTopInventory();
        if (top.getType() == InventoryType.CRAFTING) {
            for (int i = 0; i < top.getSize(); i++) if (isCore(top.getItem(i))) top.setItem(i, null);
        }
        if (!kept) place(p, d, o);
    }

    private void place(Player p, PlayerData d, Origin o) {
        PlayerInventory inv = p.getInventory();
        int slot = Math.max(0, Math.min(8, plugin.cfg.main().getInt("core.slot", 0)));
        ItemStack displaced = inv.getItem(slot);
        if (displaced != null && displaced.getType() != Material.AIR) {
            int free = inv.firstEmpty();
            if (free >= 0 && free <= 35) inv.setItem(free, displaced);
            else p.getWorld().dropItemNaturally(p.getLocation(), displaced);
        }
        inv.setItem(slot, create(p, d, o));
        if (!d.coreGiven) { d.coreGiven = true; d.dirty = true; }
    }

    /** Admin recovery: invalidates every old copy (new serial) and issues a fresh Core. */
    public void reissue(Player p) {
        PlayerData d = plugin.players.get(p);
        if (d == null || d.origin == null) return;
        d.coreSerial = UUID.randomUUID().toString();
        d.dirty = true;
        enforce(p);
    }

    /** Re-renders the Core's lore (e.g. after evolving) without changing identity. */
    public void refresh(Player p) {
        PlayerData d = plugin.players.get(p);
        if (d == null || d.origin == null) return;
        Origin o = plugin.origins.get(d.origin);
        if (o == null) return;
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i <= 35; i++) {
            ItemStack it = inv.getItem(i);
            if (isCore(it) && valid(it, d, p.getUniqueId())) { inv.setItem(i, create(p, d, o)); return; }
        }
    }
}
