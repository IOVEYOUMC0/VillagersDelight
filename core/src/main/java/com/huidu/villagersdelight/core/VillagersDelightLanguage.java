package com.huidu.villagersdelight.core;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Properties;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Small editable message bundle; files live in plugins/VillagersDelight/lang/. */
final class VillagersDelightLanguage {
    private static final Pattern ARGUMENT = Pattern.compile("\\{([a-zA-Z0-9_-]+)}");
    private final JavaPlugin plugin;
    private volatile Map<String, YamlConfiguration> files = Map.of();
    private volatile String selected = "en_us";

    VillagersDelightLanguage(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    void init() {
        File dir = new File(plugin.getDataFolder(), "lang");
        if (!dir.exists() && !dir.mkdirs()) {
            plugin.getLogger().warning("Unable to create language directory: " + dir);
        }
        for (String locale : new String[]{"zh_cn", "en_us"}) {
            File file = new File(dir, locale + ".yml");
            if (!file.exists()) {
                plugin.saveResource("lang/" + locale + ".yml", false);
                continue;
            }
            mergeMissingBundledKeys(file, locale);
        }
        reload();
    }

    private void mergeMissingBundledKeys(File file, String locale) {
        InputStream bundled = plugin.getResource("lang/" + locale + ".yml");
        if (bundled == null) return;
        try (InputStreamReader reader = new InputStreamReader(bundled, StandardCharsets.UTF_8)) {
            var source = new YamlConfiguration();
            source.load(reader);
            int added = merge(file.toPath(), source, previousDefaults(locale));
            if (added > 0) {
                plugin.getLogger().info("Updated " + added + " language keys in " + file.getName() + " (.bak saved)");
            }
        } catch (IOException | InvalidConfigurationException | RuntimeException e) {
            plugin.getLogger().warning("Failed to update language file " + file.getName() + ": " + e.getMessage());
        }
    }

    static Properties previousDefaults(String locale) throws IOException {
        Properties hashes = new Properties();
        try (var stream = VillagersDelightLanguage.class.getResourceAsStream(
                "/META-INF/villagersdelight/lang/" + locale + ".properties")) {
            if (stream != null) hashes.load(stream);
        }
        return hashes;
    }

    private static String sha256(String value) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }

    static int merge(Path file, YamlConfiguration source, Properties previous) throws IOException {
        String original = Files.readString(file);
        var existing = new YamlConfiguration();
        try {
            existing.loadFromString(original);
            LoaderOptions options = new LoaderOptions();
            options.setAllowDuplicateKeys(false);
            new Yaml(new SafeConstructor(options)).load(original);
        } catch (InvalidConfigurationException invalid) {
            existing = new YamlConfiguration();
        }
        int added = 0;
        for (String key : source.getKeys(true)) {
            if (existing.contains(key) && existing.isConfigurationSection(key) != source.isConfigurationSection(key)) {
                throw new IOException("Conflicting language section at " + key);
            }
            if (source.isConfigurationSection(key)) continue;
            if (existing.contains(key)) {
                String expected = previous.getProperty(key);
                if (expected == null || !(existing.get(key) instanceof String value)
                        || value.equals(source.get(key)) || !expected.equals(sha256(value))) continue;
            }
            existing.set(key, source.get(key));
            added++;
        }
        if (added == 0) return 0;

        Path temp = Files.createTempFile(file.getParent(), file.getFileName().toString(), ".tmp");
        try {
            Files.writeString(temp, existing.saveToString());
            if (!original.equals(Files.readString(file))) throw new IOException("Language file changed during merge");
            Path backup = Files.createTempFile(file.getParent(), file.getFileName() + ".", ".bak");
            Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
        return added;
    }

    void reload() {
        File dir = new File(plugin.getDataFolder(), "lang");
        Map<String, YamlConfiguration> loaded = new HashMap<>();
        File[] files = dir.listFiles((d, n) -> n.endsWith(".yml"));
        if (files != null) {
            for (File file : files) {
                try {
                    YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
                    loaded.put(file.getName().substring(0, file.getName().length() - 4).toLowerCase(Locale.ROOT), yaml);
                } catch (RuntimeException e) {
                    plugin.getLogger().warning("Failed to load language file " + file.getName() + ": " + e.getMessage());
                }
            }
        }
        String configured = plugin.getConfig().getString("language", "").trim().toLowerCase(Locale.ROOT);
        String locale = configured.isEmpty() ? Locale.getDefault().toString().toLowerCase(Locale.ROOT) : configured;
        if (!loaded.containsKey(locale)) {
            locale = locale.replace('-', '_');
        }
        if (!loaded.containsKey(locale)) {
            String prefix = locale.length() >= 2 ? locale.substring(0, 2) : locale;
            locale = loaded.keySet().stream().filter(k -> k.startsWith(prefix + "_")).findFirst().orElse("en_us");
        }
        selected = loaded.containsKey(locale) ? locale : loaded.keySet().stream().findFirst().orElse("en_us");
        this.files = Map.copyOf(loaded);
    }

    String get(String key, Object... args) {
        String value = null;
        YamlConfiguration selectedFile = files.get(selected);
        if (selectedFile != null) value = selectedFile.getString(key);
        if (value == null) {
            YamlConfiguration english = files.get("en_us");
            if (english != null) value = english.getString(key);
        }
        if (value == null) return key;
        for (int i = 0; i + 1 < args.length; i += 2) {
            value = value.replace("{" + args[i] + "}", String.valueOf(args[i + 1]));
        }
        return value;
    }

    Component component(String key, Object... args) {
        return format(get(key), args);
    }

    static Component format(String template, Object... args) {
        Component parsed = MiniMessage.miniMessage().deserialize(template);
        if (args.length == 0) return parsed;
        return parsed.replaceText(config -> config.match(ARGUMENT).replacement((match, builder) -> {
            for (int i = 0; i + 1 < args.length; i += 2) {
                if (match.group(1).equals(args[i])) return Component.text(String.valueOf(args[i + 1]));
            }
            return builder;
        }));
    }

    void send(CommandSender sender, String key) {
        send(sender, component(key));
    }

    static void send(CommandSender sender, Component line) {
        if (sender instanceof Player player) player.sendMessage(line);
        else sender.sendMessage(PlainTextComponentSerializer.plainText().serialize(line));
    }
}
