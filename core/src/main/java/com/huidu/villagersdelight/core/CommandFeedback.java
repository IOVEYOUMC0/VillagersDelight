package com.huidu.villagersdelight.core;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/** The same permission names control visibility and execution. Buttons suggest a command without executing it. */
final class CommandFeedback {
    static final String RELOAD = "villagersdelight.reload";
    static final String INVENTORY = "villagersdelight.inventory";

    private CommandFeedback() {}

    static List<Component> help(boolean player, Predicate<String> allowed, Function<String, Component> message) {
        List<Component> lines = new ArrayList<>();
        if (allowed.test(INVENTORY)) {
            lines.add(entry(player, message, "inv", "/vd inv", INVENTORY));
        }
        if (allowed.test(RELOAD)) {
            lines.add(entry(player, message, "reload", "/vd reload", RELOAD));
        }
        if (lines.isEmpty()) return List.of(message.apply("messages.no_permission"));
        lines.addFirst(message.apply("messages.help_title"));
        return lines;
    }

    private static Component entry(boolean player, Function<String, Component> message, String action,
                                   String command, String permission) {
        Component line = message.apply("messages.help_" + action);
        Component details = message.apply("messages.help_" + action + "_hint").appendNewline()
                .append(message.apply("messages.permission")).append(Component.text(permission));
        if (!player) return line.appendNewline().append(details);
        return line.hoverEvent(details).clickEvent(ClickEvent.suggestCommand(command));
    }
}
