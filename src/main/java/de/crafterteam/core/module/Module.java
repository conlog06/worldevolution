package de.crafterteam.core.module;

import io.papermc.paper.plugin.lifecycle.event.LifecycleEventManager;
import org.bukkit.Server;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.logging.Logger;

/**
 * Ein Teil von WorldEvolution (Core, Bank, Ränge, Social, Admin, AntiCheat).
 * Früher eigene Plugins – jetzt laufen alle im EINEN WorldEvolution-Plugin.
 * Bietet dieselben Methoden wie ein JavaPlugin (getConfig, getLogger, …), jedes Modul hat seine eigene Datei
 * (z. B. plugins/WorldEvolution/bank.yml). Bukkit-APIs, die ein Plugin brauchen, bekommen {@link #plugin()}.
 */
public abstract class Module {

    private final JavaPlugin plugin;
    private final String name;
    private final String file;
    private final String legacyFolder;
    private final Logger logger;
    private YamlConfiguration config;

    /**
     * @param name         Anzeigename ("Bank")
     * @param file         Config-Datei im WorldEvolution-Ordner ("bank.yml")
     * @param legacyFolder alter Plugin-Ordner ("CrafterBank") – dessen config.yml wird beim ersten Start übernommen
     */
    protected Module(JavaPlugin plugin, String name, String file, String legacyFolder) {
        this.plugin = plugin;
        this.name = name;
        this.file = file;
        this.legacyFolder = legacyFolder;
        this.logger = new Logger(plugin.getLogger().getName() + "/" + name, null) {
            @Override
            public void log(java.util.logging.LogRecord record) {
                record.setMessage("[" + name + "] " + record.getMessage());
                plugin.getLogger().log(record);
            }
        };
        logger.setParent(plugin.getLogger());
    }

    public void onLoad() {
    }

    public abstract void onEnable();

    public void onDisable() {
    }

    /* ── JavaPlugin-ähnliche Methoden ─────────────── */

    public final JavaPlugin plugin() {
        return plugin;
    }

    public final String name() {
        return name;
    }

    public Logger getLogger() {
        return logger;
    }

    public Server getServer() {
        return plugin.getServer();
    }

    public File getDataFolder() {
        return plugin.getDataFolder();
    }

    public LifecycleEventManager<org.bukkit.plugin.Plugin> getLifecycleManager() {
        return plugin.getLifecycleManager();
    }

    public FileConfiguration getConfig() {
        if (config == null) reloadConfig();
        return config;
    }

    public void saveDefaultConfig() {
        File target = new File(plugin.getDataFolder(), file);
        if (target.exists()) return;
        target.getParentFile().mkdirs();
        // alte Einzel-Plugin-Config übernehmen (plugins/CrafterBank/config.yml → plugins/WorldEvolution/bank.yml)
        File legacy = legacyFolder == null ? null
                : new File(plugin.getDataFolder().getParentFile(), legacyFolder + "/config.yml");
        try {
            if (legacy != null && legacy.isFile()) {
                Files.copy(legacy.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                plugin.getLogger().info(legacyFolder + "/config.yml → WorldEvolution/" + file + " übernommen.");
                return;
            }
            try (InputStream in = plugin.getResource(file)) {
                if (in != null) Files.copy(in, target.toPath());
            }
        } catch (Exception e) {
            plugin.getLogger().warning(file + " konnte nicht angelegt werden: " + e.getMessage());
        }
    }

    public void reloadConfig() {
        File target = new File(plugin.getDataFolder(), file);
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(target);
        try (InputStream in = plugin.getResource(file)) {
            if (in != null) {
                cfg.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8)));
            }
        } catch (Exception ignored) {
        }
        this.config = cfg;
    }

    public void saveConfig() {
        try {
            getConfig().save(new File(plugin.getDataFolder(), file));
        } catch (Exception e) {
            logger.warning(file + " konnte nicht gespeichert werden: " + e.getMessage());
        }
    }
}
