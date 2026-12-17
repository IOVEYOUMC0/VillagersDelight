package com.huidu.villagersdelight.core;

import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Key;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

// The published configuration and its derived indexes serve all regions. A crop is usable only
// when its CE block has a numeric age, growth or stage property.
public final class CropRegistry {

    private static volatile CropRegistry instance;

    private final VillagersDelightConfig config;
    private final Map<Key, FDCrop> crops;
    private final Set<Key> extraSoils;
    // Derived indexes. The villager farm scan asks these questions once per scanned cell, and every
    // input is fixed for the lifetime of a snapshot, so they are built once instead of scanned linearly.
    private final Map<Key, FDCrop> cropsBySeed;
    private final List<FDCrop> waterCrops;
    private final Set<Key> plantableSoils;

    private CropRegistry(VillagersDelightConfig config, Map<Key, FDCrop> crops) {
        this.config = config;
        this.crops = Map.copyOf(crops);
        this.extraSoils = config.extraSoils();
        Map<Key, FDCrop> bySeed = new HashMap<>();
        List<FDCrop> water = new ArrayList<>();
        Set<Key> soilIndex = new HashSet<>(this.extraSoils);
        for (FDCrop crop : crops.values()) {
            if (crop.seedItem() != null) {
                bySeed.putIfAbsent(crop.seedItem(), crop);
            }
            if (crop.water() != null) {
                water.add(crop);
            }
            soilIndex.addAll(crop.soils());
        }
        this.cropsBySeed = Map.copyOf(bySeed);
        this.waterCrops = List.copyOf(water);
        this.plantableSoils = Set.copyOf(soilIndex);
    }

    VillagersDelightConfig config() {
        return config;
    }

    public static void reload(VillagersDelightPlugin plugin) {
        synchronized (plugin) {
            VillagersDelightConfig cfg = plugin.config();
            if (cfg != null && plugin.isEnabled()) reload(cfg);
        }
    }

    static CropRegistry reload(VillagersDelightConfig cfg) {
        return reload(cfg, () -> {
            CraftEngine engine = CraftEngine.instance();
            return engine != null && !engine.isEnabling() && !engine.isReloading()
                    && !CraftEngineBlocks.loadedBlocks().isEmpty();
        }, CropRegistry::resolveCrops);
    }

    // The config and its derived indexes share one publication. CE can start rebuilding while
    // definitions are being resolved, so check again before exposing the candidate to region ticks.
    static CropRegistry reload(VillagersDelightConfig cfg, BooleanSupplier ready,
                               Function<VillagersDelightConfig, Map<Key, FDCrop>> resolve) {
        boolean needsBlocks = cfg.crops().keySet().stream().anyMatch(id -> !cfg.isCropDisabled(id));
        if (needsBlocks && !ready.getAsBoolean()) throw notReady();
        CropRegistry candidate = new CropRegistry(cfg, resolve.apply(cfg));
        if (needsBlocks && !ready.getAsBoolean()) throw notReady();
        instance = candidate;
        return candidate;
    }

    private static VillagersDelightConfig.CraftEngineNotReadyException notReady() {
        return new VillagersDelightConfig.CraftEngineNotReadyException("CraftEngine blocks are not ready");
    }

    @Nullable
    public static CropRegistry instance() {
        return instance;
    }

    // Drops the snapshot so the static lookups answer null instead of serving crops from a plugin that is
    // no longer enabled. Any injected behaviour still referenced by a villager brain then treats the
    // block as an unknown crop rather than acting on stale rules.
    public static void reset() {
        instance = null;
    }

    // Fast path for the NMS layer: resolves the crop behind a raw NMS block state, or null.
    @Nullable
    public static FDCrop cropOf(ImmutableBlockState state) {
        CropRegistry reg = instance;
        if (reg == null || state == null) {
            return null;
        }
        return reg.crops.get(state.owner().value().id());
    }

    @Nullable
    public static FDCrop cropById(Key blockId) {
        CropRegistry reg = instance;
        return reg == null ? null : reg.crops.get(blockId);
    }

    /** Public-api helper: string id overload without forcing callers onto CraftEngine's Key. */
    @Nullable
    public static FDCrop cropById(String blockId) {
        if (blockId == null) {
            return null;
        }
        try {
            return cropById(Key.of(blockId));
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    /** Public-api helper: string seed id overload. */
    @Nullable
    public static FDCrop cropBySeed(String seedItemId) {
        if (seedItemId == null) {
            return null;
        }
        try {
            return cropBySeed(Key.of(seedItemId));
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    /** Immutable snapshot of the configured global extra soils. */
    public static Set<Key> extraSoilsSnapshot() {
        CropRegistry reg = instance;
        return reg == null ? Set.of() : Set.copyOf(reg.extraSoils);
    }

    /** Immutable snapshot of every soil accepted by at least one configured crop. */
    public static Set<Key> plantableSoilsSnapshot() {
        CropRegistry reg = instance;
        return reg == null ? Set.of() : Set.copyOf(reg.plantableSoils);
    }

    // Returns the crop behind a raw NMS block state only if it is mature (harvestable).
    @Nullable
    public static FDCrop matureCropOf(ImmutableBlockState state) {
        CropRegistry reg = instance;
        if (reg == null || state == null) {
            return null;
        }
        FDCrop crop = reg.crops.get(state.owner().value().id());
        return crop != null && crop.isMature(state) ? crop : null;
    }

    // Finds the crop a seed item (CE custom or vanilla) plants, or null.
    @Nullable
    public static FDCrop cropBySeed(Key seedItem) {
        CropRegistry reg = instance;
        if (reg == null || seedItem == null) {
            return null;
        }
        return reg.cropsBySeed.get(seedItem);
    }

    // Whether the CE soil block below a planting spot is allowed for the given crop. Vanilla
    // farmland is handled by the NMS layer itself and is always allowed.
    public static boolean canPlantOn(FDCrop crop, ImmutableBlockState belowState) {
        CropRegistry reg = instance;
        if (reg == null || crop == null || belowState == null) {
            return false;
        }
        return crop.soils().contains(belowState.owner().value().id());
    }

    // Whether the CE soil below a planting spot can host at least one configured crop. Used for
    // selecting planting targets in the villager scan.
    public static boolean isPlantableSoil(ImmutableBlockState belowState) {
        CropRegistry reg = instance;
        if (reg == null || belowState == null) {
            return false;
        }
        return reg.plantableSoils.contains(belowState.owner().value().id());
    }

    // All configured crops that plant on a fluid (water configured). Used to match a fluid spot
    // that any of them can plant on; each crop carries its own fluid and soil rules.
    public static List<FDCrop> waterCrops() {
        CropRegistry reg = instance;
        if (reg == null) {
            return List.of();
        }
        return reg.waterCrops;
    }

    public int cropCount() {
        return this.crops.size();
    }

    public List<FDCrop> allCrops() {
        return new ArrayList<>(this.crops.values());
    }

    private static Map<Key, FDCrop> resolveCrops(VillagersDelightConfig cfg) {
        Map<Key, FDCrop> crops = new HashMap<>();
        for (Map.Entry<Key, VillagersDelightConfig.CropEntry> entry : cfg.crops().entrySet()) {
            Key id = entry.getKey();
            if (cfg.isCropDisabled(id)) {
                continue;
            }
            BlockDefinition definition = CraftEngineBlocks.byId(id);
            if (definition == null) {
                VillagersDelightPlugin.debug("crop " + id + " skipped: CE block not loaded");
                continue;
            }
            Property<?> ageProperty = findAgeProperty(definition);
            if (ageProperty == null) {
                VillagersDelightPlugin.debug("crop " + id + " skipped: no numeric age/growth/stage property");
                continue;
            }
            int ageMax = maxOf(ageProperty);
            boolean hasHalf = definition.hasProperty("half");
            Set<Key> soils = new HashSet<>(entry.getValue().soils());
            soils.addAll(cfg.extraSoils());
            crops.put(id, new FDCrop(id, ageMax, hasHalf, entry.getValue().seed(), Set.copyOf(soils), parseHarvestMode(entry.getValue().harvestMode()), entry.getValue().water(), entry.getValue().plantBlock()));
            VillagersDelightPlugin.debug("crop " + id + " registered (age max " + ageMax + ", seed " + entry.getValue().seed() + ", soils " + soils + ")");
        }
        return crops;
    }

    private static int maxOf(Property<?> property) {
        int max = 0;
        for (Object value : property.possibleValues()) {
            if (value instanceof Number number && number.intValue() > max) {
                max = number.intValue();
            }
        }
        return max;
    }

    @Nullable
    private static Property<?> findAgeProperty(BlockDefinition definition) {
        for (String name : new String[]{"age", "growth", "stage"}) {
            if (!definition.hasProperty(name)) {
                continue;
            }
            Property<?> property = definition.getProperty(name);
            if (property != null && maxOf(property) > 0) {
                return property;
            }
        }
        return null;
    }

    private static FDCrop.HarvestMode parseHarvestMode(String raw) {
        if (raw == null) {
            return FDCrop.HarvestMode.BREAK;
        }
        String mode = raw.trim().toLowerCase();
        if (mode.equals("pick")) {
            return FDCrop.HarvestMode.PICK;
        }
        if (mode.equals("tall")) {
            return FDCrop.HarvestMode.TALL;
        }
        return FDCrop.HarvestMode.BREAK;
    }
}
