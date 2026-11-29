package com.ascend.smp;

import com.ascend.smp.abilities.AbilityManager;
import com.ascend.smp.abilities.AbilityRegistry;
import com.ascend.smp.combat.CombatManager;
import com.ascend.smp.commands.AscendCommand;
import com.ascend.smp.configuration.ConfigManager;
import com.ascend.smp.database.Database;
import com.ascend.smp.eclipse.EclipseManager;
import com.ascend.smp.essence.EssenceManager;
import com.ascend.smp.evolution.EvolutionManager;
import com.ascend.smp.gui.MenuHolder;
import com.ascend.smp.gui.MenuManager;
import com.ascend.smp.hud.HudManager;
import com.ascend.smp.items.CoreItem;
import com.ascend.smp.listeners.*;
import com.ascend.smp.missions.MissionManager;
import com.ascend.smp.origins.OriginManager;
import com.ascend.smp.player.PlayerData;
import com.ascend.smp.player.PlayerDataManager;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;

public final class AscendSMP extends JavaPlugin {
    public ConfigManager cfg;
    public Database db;
    public PlayerDataManager players;
    public OriginManager origins;
    public CoreItem cores;
    public AbilityRegistry registry;
    public AbilityManager abilities;
    public EssenceManager essence;
    public EvolutionManager evolution;
    public MissionManager missions;
    public EclipseManager eclipse;
    public CombatManager combat;
    public HudManager hud;
    public MenuManager menus;

    private PlayerListener playerListener;
    private final List<BukkitTask> tasks = new ArrayList<>();
    private int tickCounter;
    private boolean started;

    @Override
    public void onEnable() {
        try {
            cfg = new ConfigManager(this);
            cfg.load();
            db = new Database(this);
            db.init();
            players = new PlayerDataManager(this);
            origins = new OriginManager(this);
            cores = new CoreItem(this);
            registry = new AbilityRegistry(this);
            abilities = new AbilityManager(this);
            essence = new EssenceManager(this);
            evolution = new EvolutionManager(this);
            missions = new MissionManager(this);
            eclipse = new EclipseManager(this);
            combat = new CombatManager(this);
            hud = new HudManager(this);
            menus = new MenuManager(this);
        } catch (Throwable t) {
            getLogger().log(Level.SEVERE, "ASCEND SMP failed to start - disabling.", t);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        started = true;

        playerListener = new PlayerListener(this);
        var pm = getServer().getPluginManager();
        pm.registerEvents(playerListener, this);
        pm.registerEvents(new CoreListener(this), this);
        pm.registerEvents(new AbilityListener(this), this);
        pm.registerEvents(new CombatListener(this), this);
        pm.registerEvents(new ProgressListener(this), this);
        pm.registerEvents(new GuiListener(this), this);

        PluginCommand cmd = getCommand("ascend");
        if (cmd != null) {
            AscendCommand ac = new AscendCommand(this);
            cmd.setExecutor(ac);
            cmd.setTabCompleter(ac);
        }

        tasks.add(getServer().getScheduler().runTaskTimer(this, this::tick, 20L, 20L));
        long autosave = Math.max(1, cfg.main().getLong("storage.autosave-minutes", 3)) * 1200L;
        tasks.add(getServer().getScheduler().runTaskTimer(this, () -> { players.saveDirty(); missions.saveServer(); }, autosave, autosave));
        if (cfg.main().getBoolean("storage.backup.enabled", true)) {
            long every = Math.max(1, cfg.main().getLong("storage.backup.interval-hours", 12)) * 72000L;
            tasks.add(getServer().getScheduler().runTaskTimer(this, () -> db.backup(), 600L, every));
        }

        for (Player p : Bukkit.getOnlinePlayers()) playerListener.setup(p);   // plugin (re)loaded while players are online
        getLogger().info("ASCEND SMP enabled: " + origins.all().size() + " origins, " + registry.all().size() + " abilities.");
    }

    /** Runs once per second: only light, bounded work per player. */
    private void tick() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            PlayerData d = players.get(p);
            if (d == null) continue;
            try {
                hud.tick(p, d);
                eclipse.tick(p, d);
                missions.tickPlay(p, d);
            } catch (Throwable t) {
                getLogger().log(Level.WARNING, "Tick error for " + p.getName(), t);
            }
        }
        missions.checkRollover();
        if (++tickCounter % 30 == 0) { combat.purge(); players.purgePending(); }
    }

    public void reloadAll() {
        cfg.load();
        origins.reload();
        registry.reload();
        evolution.reload();
        missions.reload();
        eclipse.reload();
        menus.reload();
        for (Player p : Bukkit.getOnlinePlayers()) {
            PlayerData d = players.get(p);
            if (d == null) continue;
            missions.ensureDay(d);
            abilities.syncUnlocks(d);
            cores.refresh(p);
            hud.refresh(p);
        }
    }

    @Override
    public void onDisable() {
        for (BukkitTask t : tasks) t.cancel();
        tasks.clear();
        if (!started) { if (db != null) db.close(); return; }
        try {
            eclipse.shutdown();
            hud.shutdown();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getOpenInventory().getTopInventory().getHolder() instanceof MenuHolder) p.closeInventory();
            }
            players.saveAll();
            missions.saveServer();
        } catch (Throwable t) {
            getLogger().log(Level.SEVERE, "Error while saving on shutdown", t);
        } finally {
            db.close();   // drains the save queue before closing, so nothing is lost
        }
    }
}
