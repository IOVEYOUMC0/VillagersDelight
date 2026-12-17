package com.huidu.villagersdelight.core;

import net.momirealms.craftengine.core.util.Key;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Exercises publication with a controllable CE load window and real config and index objects. */
public final class CropRegistryReloadCheck {

    public static void main(String[] args) throws Exception {
        try {
            var first = config("old", false);
            var next = config("new", false);
            expectPending(() -> CropRegistry.reload(first, () -> false, cfg -> {
                throw new AssertionError("must not query a loading block registry");
            }));
            check(CropRegistry.instance() == null, "startup published an empty index");
            var previous = CropRegistry.reload(first, () -> true, CropRegistryReloadCheck::resolve);
            verify(previous, first, "old");

            var ready = new AtomicBoolean(true);
            var built = new CountDownLatch(1);
            var resume = new CountDownLatch(1);
            try (var worker = Executors.newSingleThreadExecutor()) {
                var attempt = worker.submit(() -> expectPending(() -> CropRegistry.reload(next, ready::get, cfg -> {
                    ready.set(false);
                    built.countDown();
                    await(resume);
                    return Map.of();
                })));
                try {
                    await(built);
                    verify(previous, first, "old");
                } finally {
                    resume.countDown();
                }
                attempt.get(5, TimeUnit.SECONDS);
            }
            verify(previous, first, "old");
            try {
                CropRegistry.reload(next, () -> true, cfg -> {
                    throw new IllegalStateException("resolution failure");
                });
                throw new AssertionError("failed block resolution was accepted");
            } catch (IllegalStateException expected) {
                check("resolution failure".equals(expected.getMessage()), "unexpected failure");
            }
            verify(previous, first, "old");
            ready.set(true);
            var updated = CropRegistry.reload(next, ready::get, CropRegistryReloadCheck::resolve);
            verify(updated, next, "new");
            check(CropRegistry.cropBySeed("test:old_seed") == null, "old seed survived the retry");

            var missing = CropRegistry.reload(next, () -> true, cfg -> Map.of());
            check(missing.cropCount() == 0, "uninstalled optional crops must be skipped once CE is ready");
            var disabled = config("new", true);
            var empty = CropRegistry.reload(disabled, () -> false, cfg -> Map.of());
            check(empty.config() == disabled && empty.cropCount() == 0, "explicitly disabled crops need no CE blocks");
        } finally {
            CropRegistry.reset();
        }
        check(CropRegistry.instance() == null && CropRegistry.waterCrops().isEmpty(), "reset retained a snapshot");
        System.out.println("VD crop registry publication and CE reload checks passed");
    }

    private static VillagersDelightConfig config(String name, boolean disabled) {
        var yaml = new YamlConfiguration();
        yaml.set("crops.test:" + name + ".seed", "test:" + name + "_seed");
        yaml.set("extra-soils", List.of("test:" + name + "_soil"));
        if (disabled) yaml.set("disabled-crops", List.of("test:" + name));
        return VillagersDelightConfig.load(yaml);
    }

    private static Map<Key, FDCrop> resolve(VillagersDelightConfig cfg) {
        Key id = cfg.crops().keySet().iterator().next();
        return Map.of(id, new FDCrop(id, 3, false, cfg.seedFor(id), cfg.extraSoils(),
                FDCrop.HarvestMode.BREAK, null, null));
    }

    private static void verify(CropRegistry registry, VillagersDelightConfig cfg, String name) {
        check(CropRegistry.instance() == registry && registry.config() == cfg, "config and index changed separately");
        FDCrop crop = CropRegistry.cropById("test:" + name);
        check(crop != null && CropRegistry.cropBySeed("test:" + name + "_seed") == crop, "seed index mismatch");
        check(CropRegistry.plantableSoilsSnapshot().equals(Set.of(Key.of("test:" + name + "_soil"))),
                "soil index mismatch");
    }

    private static void expectPending(Runnable attempt) {
        try {
            attempt.run();
            throw new AssertionError("published a registry during CE load");
        } catch (VillagersDelightConfig.CraftEngineNotReadyException expected) {
            // The caller schedules another attempt on this result.
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            check(latch.await(5, TimeUnit.SECONDS), "timed out waiting for reload");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        }
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
