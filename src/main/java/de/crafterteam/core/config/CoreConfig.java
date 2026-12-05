package de.crafterteam.core.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.HashMap;
import java.util.Map;

/**
 * Typsicherer Zugriff auf die config.yml.
 */
public record CoreConfig(
        String prefix,
        String dbType,
        String primary,
        String secondary,
        String errorColor,
        String successColor,
        String dbHost,
        int dbPort,
        String dbName,
        String dbUser,
        String dbPassword,
        int dbPoolSize,
        Map<String, String> dbProperties,
        Map<String, String> messages
) {

    public static CoreConfig load(FileConfiguration cfg) {
        Map<String, String> props = new HashMap<>();
        ConfigurationSection propSec = cfg.getConfigurationSection("database.properties");
        if (propSec != null) {
            for (String key : propSec.getKeys(false)) {
                props.put(key, propSec.getString(key, ""));
            }
        }

        Map<String, String> messages = new HashMap<>();
        ConfigurationSection msgSec = cfg.getConfigurationSection("messages");
        if (msgSec != null) {
            for (String key : msgSec.getKeys(false)) {
                messages.put(key, msgSec.getString(key, key));
            }
        }

        return new CoreConfig(
                cfg.getString("design.prefix", "<gray>"),
                cfg.getString("database.type", "mysql").toLowerCase(),
                cfg.getString("design.primary", "#00d4ff"),
                cfg.getString("design.secondary", "#7b2ff7"),
                cfg.getString("design.error", "#ff4d6d"),
                cfg.getString("design.success", "#3ddc84"),
                cfg.getString("database.host", "localhost"),
                cfg.getInt("database.port", 3306),
                cfg.getString("database.database", "crafterteam"),
                cfg.getString("database.username", "root"),
                cfg.getString("database.password", ""),
                cfg.getInt("database.pool-size", 10),
                props,
                messages
        );
    }

    public String message(String key) {
        return messages.getOrDefault(key, key);
    }
}
