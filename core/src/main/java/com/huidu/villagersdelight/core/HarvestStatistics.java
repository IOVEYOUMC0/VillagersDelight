package com.huidu.villagersdelight.core;

import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;

import java.util.function.BiConsumer;

/** Optional global counter. Only the NMS farming behaviour reports completed harvests. */
public final class HarvestStatistics {
    private static final String API = "com.huidu.farmersdelight.api.statistics.FarmersDelightStatistics";
    private static final String KEY = "villagersdelight:crops_harvested";
    private static volatile BiConsumer<String, Long> counter;

    private HarvestStatistics() {}

    @SuppressWarnings("unchecked")
    static void bind(Plugin owner, @Nullable Plugin fd) {
        if (fd == null || !fd.isEnabled() || counter != null) return;
        try {
            // FD's loader resolves its own API. No FD classes cross the plugin boundary.
            Class<?> api = fd.getClass().getClassLoader().loadClass(API);
            Object registered = api.getMethod("registerGlobal", Plugin.class, String.class)
                    .invoke(null, owner, KEY);
            if (registered instanceof BiConsumer<?, ?> callback) {
                counter = (BiConsumer<String, Long>) callback;
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            owner.getLogger().fine("Optional FarmersDelight harvest statistics unavailable: " + unavailable);
        }
    }

    static void unbind() {
        // FarmersDelight removes the registration when its owner disables.
        counter = null;
    }

    public static boolean connected() {
        return counter != null;
    }

    public static void record() {
        var callback = counter;
        if (callback == null) return;
        try {
            callback.accept("", 1L);
        } catch (RuntimeException | LinkageError unavailable) {
            // Never interrupt a villager's harvest or retry a possibly accepted increment.
            counter = null;
        }
    }
}
