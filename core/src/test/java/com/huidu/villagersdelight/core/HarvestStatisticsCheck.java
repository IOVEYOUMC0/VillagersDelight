package com.huidu.villagersdelight.core;

import org.bukkit.plugin.Plugin;

import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.logging.Logger;

/** The optional API must be resolved once through FD's loader, without joining its classpath. */
public final class HarvestStatisticsCheck {
    private static int accepted;
    private static boolean fail;

    public static BiConsumer<String, Long> registerGlobal(Plugin plugin, String key) {
        assert plugin.getName().equals("VillagersDelight");
        assert key.equals("villagersdelight:crops_harvested");
        return (detail, amount) -> {
            assert detail.isEmpty() && amount == 1L;
            accepted++;
            if (fail) throw new NoClassDefFoundError("optional integration unloaded");
        };
    }

    public static void main(String[] args) {
        Plugin owner = plugin("VillagersDelight", true, HarvestStatisticsCheck.class.getClassLoader());
        HarvestStatistics.bind(owner, null);
        HarvestStatistics.record();
        assert !HarvestStatistics.connected();

        var probes = new AtomicInteger();
        ClassLoader fdLoader = new ClassLoader(HarvestStatisticsCheck.class.getClassLoader()) {
            @Override
            public Class<?> loadClass(String name) throws ClassNotFoundException {
                if (name.equals("com.huidu.farmersdelight.api.statistics.FarmersDelightStatistics")) {
                    return probes.incrementAndGet() == 1 ? Object.class : HarvestStatisticsCheck.class;
                }
                return super.loadClass(name);
            }
        };
        HarvestStatistics.bind(owner, plugin("FarmersDelight", false, fdLoader));
        assert probes.get() == 0;
        Plugin fd = plugin("FarmersDelight", true, fdLoader);
        HarvestStatistics.bind(owner, fd);
        assert !HarvestStatistics.connected() : "older FD has no registerGlobal";
        HarvestStatistics.record();
        assert accepted == 0;

        HarvestStatistics.bind(owner, fd);
        HarvestStatistics.bind(owner, fd);
        assert HarvestStatistics.connected();
        HarvestStatistics.record();
        HarvestStatistics.record();
        assert probes.get() == 2 && accepted == 2;
        HarvestStatistics.unbind();
        HarvestStatistics.record();
        assert accepted == 2;

        HarvestStatistics.bind(owner, fd);
        fail = true;
        HarvestStatistics.record();
        HarvestStatistics.record();
        assert accepted == 3 && !HarvestStatistics.connected() : "do not retry failed callbacks";
        System.out.println("VD optional harvest statistics checks passed");
    }

    private static Plugin plugin(String name, boolean enabled, ClassLoader loader) {
        return (Plugin) Proxy.newProxyInstance(loader, new Class<?>[]{Plugin.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getName" -> name;
                    case "isEnabled" -> enabled;
                    case "getLogger" -> Logger.getAnonymousLogger();
                    default -> throw new AssertionError(method.getName());
                });
    }
}
