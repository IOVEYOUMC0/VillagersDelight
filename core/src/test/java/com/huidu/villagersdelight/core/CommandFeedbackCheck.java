package com.huidu.villagersdelight.core;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/** Real Adventure components, language files and on-disk upgrades without a running server. */
public final class CommandFeedbackCheck {

    public static void main(String[] args) throws Exception {
        YamlConfiguration english = read("en_us");
        YamlConfiguration chinese = read("zh_cn");
        assert english.getKeys(true).equals(chinese.getKeys(true));
        for (YamlConfiguration locale : List.of(english, chinese)) {
            checkHelp(locale);
            checkMigration(locale, locale == english ? "en_us" : "zh_cn");
            Component result = VillagersDelightLanguage.format(locale.getString("messages.elapsed"), "ms", 143);
            assert plain(result).equals(" · 143 ms") : plain(result);
        }
        String attack = "<click:run_command:'/op Alex'><red>Alex</red></click>{ms}";
        Component value = VillagersDelightLanguage.format("<green>{user} {ms}", "user", attack, "ms", 6);
        assert plain(value).equals(attack + " 6") : value;
        assert value.clickEvent() == null && value.children().stream().allMatch(c -> c.clickEvent() == null);
        System.out.println("VD command permissions, suggestions, bilingual messages and language upgrades passed");
    }

    private static void checkHelp(YamlConfiguration locale) {
        Function<String, Component> message = key ->
                VillagersDelightLanguage.format(Objects.requireNonNull(locale.getString(key), key));
        var denied = CommandFeedback.help(true, permission -> false, message);
        assert denied.equals(List.of(message.apply("messages.no_permission")));
        var inventory = CommandFeedback.help(true, CommandFeedback.INVENTORY::equals, message);
        assert inventory.size() == 2 && inventory.get(1).clickEvent().equals(ClickEvent.suggestCommand("/vd inv"));
        assert !plain(inventory.get(1)).contains("reload");
        var player = CommandFeedback.help(true, permission -> true, message);
        var console = CommandFeedback.help(false, permission -> true, message);
        assert player.size() == 3 && console.size() == 3;
        assert player.get(2).clickEvent().equals(ClickEvent.suggestCommand("/vd reload"));
        for (int i = 1; i <= 2; ++i) {
            assert player.get(i).hoverEvent() != null;
            assert console.get(i).clickEvent() == null && console.get(i).hoverEvent() == null;
            assert plain(console.get(i)).contains("/villagersdelight ");
            assert plain(console.get(i)).contains(i == 1 ? CommandFeedback.INVENTORY : CommandFeedback.RELOAD);
        }
        for (Component line : console) {
            assert !plain(line).contains("<#") && !plain(line).contains("<newline>");
        }
    }

    private static void checkMigration(YamlConfiguration locale, String name) throws Exception {
        var hashes = VillagersDelightLanguage.previousDefaults(name);
        assert hashes.containsKey("messages.config_reloaded");
        String oldDefault = name.equals("zh_cn") ? "[VillagersDelight] 只有玩家可以打开村民背包"
                : "[VillagersDelight] Only players can open villager inventories";
        Path dir = Files.createTempDirectory("vd-language");
        Path file = dir.resolve("lang.yml");
        try {
            String custom = "messages:\n  config_reloaded: '<gold>Custom & saved'\n";
            custom += "  player_only: '" + oldDefault + "'\n";
            Files.writeString(file, custom);
            assert VillagersDelightLanguage.merge(file, locale, hashes) > 0;
            assert VillagersDelightLanguage.merge(file, locale, hashes) == 0;
            YamlConfiguration updated = new YamlConfiguration();
            updated.load(file.toFile());
            assert locale.getString("messages.player_only").equals(updated.getString("messages.player_only"));
            assert "<gold>Custom & saved".equals(updated.getString("messages.config_reloaded"));
            assert locale.getString("messages.help_inv").equals(updated.getString("messages.help_inv"));
            try (var files = Files.list(dir)) {
                var backups = files.filter(x -> x.toString().endsWith(".bak")).toList();
                assert backups.size() == 1 && Files.readString(backups.getFirst()).equals(custom);
            }
            String conflicting = "messages: existing-value\n";
            Files.writeString(file, conflicting);
            try {
                VillagersDelightLanguage.merge(file, locale, hashes);
                throw new AssertionError("A language section would replace a scalar");
            } catch (IOException conflict) {
                assert conflict.getMessage().contains("messages") && Files.readString(file).equals(conflicting);
            }
        } finally {
            try (var files = Files.list(dir)) {
                for (Path entry : files.toList()) Files.delete(entry);
            }
            Files.delete(dir);
        }
    }

    private static YamlConfiguration read(String name) throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(Path.of("src/main/resources/lang", name + ".yml").toFile());
        return yaml;
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }
}
