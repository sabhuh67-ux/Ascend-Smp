package com.ascend.smp.configuration;

import com.ascend.smp.AscendSMP;
import com.ascend.smp.utilities.Text;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ConfigManager {
    public static final List<String> NAMES = List.of(
            "config.yml", "origins.yml", "abilities.yml", "evolution.yml",
            "missions.yml", "eclipse.yml", "messages.yml", "gui.yml");

    private final AscendSMP plugin;
    private final Map<String, YamlConfiguration> files = new HashMap<>();

    public ConfigManager(AscendSMP plugin) { this.plugin = plugin; }

    public void load() {
        plugin.getDataFolder().mkdirs();
        Map<String, YamlConfiguration> fresh = new HashMap<>();
        for (String n : NAMES) fresh.put(n, read(n));
        files.clear();
        files.putAll(fresh);
    }

    private YamlConfiguration read(String n) {
        File f = new File(plugin.getDataFolder(), n);
        if (!f.exists()) plugin.saveResource(n, false);
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        try (InputStream in = plugin.getResource(n)) {
            if (in != null) {
                y.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8)));
            }
        } catch (IOException ex) {
            plugin.getLogger().warning("Could not read bundled defaults for " + n + ": " + ex.getMessage());
        }
        return y;
    }

    public YamlConfiguration get(String name) { return files.get(name); }
    public YamlConfiguration main() { return files.get("config.yml"); }

    public void save(String name) throws IOException {
        YamlConfiguration y = files.get(name);
        if (y != null) y.save(new File(plugin.getDataFolder(), name));
    }

    public String raw(String key) {
        return files.get("messages.yml").getString(key, "&c[missing message: " + key + "]");
    }

    public Component msg(String key, String... kv) {
        return Text.c(raw("prefix") + Text.replace(raw(key), kv));
    }

    public Component plain(String key, String... kv) {
        return Text.c(Text.replace(raw(key), kv));
    }

    public void send(CommandSender s, String key, String... kv) {
        s.sendMessage(msg(key, kv));
    }
}
