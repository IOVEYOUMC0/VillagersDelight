package com.huidu.villagersdelight.core;

import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;

// Thin wrapper over the CraftEngine Bukkit API used by the villager AI. Keeps all CE access in one
// place so the NMS layer only sees plain Bukkit types and FDCrop.
public final class CeBlockAccess {

    private CeBlockAccess() {
    }

    // Low-frequency Bukkit-side lookup of a custom block state at a location.
    @Nullable
    public static ImmutableBlockState customStateAt(Block block) {
        return CraftEngineBlocks.getCustomBlockState(block);
    }

    /** The configured crop behind a live block, or null. */
    @Nullable
    public static FDCrop cropAt(Block block) {
        ImmutableBlockState state = customStateAt(block);
        return state == null ? null : CropRegistry.cropOf(state);
    }

    /**
     * Validates the configured soil/water requirement for a live planting target. Vanilla farmland is
     * always accepted for dry crops; CE soils use the crop's configured soil set and extra soils.
     */
    public static boolean canPlantAt(Block target, FDCrop crop) {
        if (target == null || crop == null) {
            return false;
        }
        if (target.getType().isAir()) {
            if (crop.water() != null) {
                return false;
            }
            Block below = target.getRelative(BlockFace.DOWN);
            if (below.getType() == Material.FARMLAND) {
                return true;
            }
            ImmutableBlockState belowState = customStateAt(below);
            return belowState != null && CropRegistry.canPlantOn(crop, belowState);
        }
        if (!target.isLiquid() || crop.water() == null) {
            return false;
        }
        String waterId = crop.water().toString();
        if ("minecraft:water".equals(waterId) && target.getType() != Material.WATER) {
            return false;
        }
        // A water crop also checks the fluid bed against its configured soils.
        Block bed = target.getRelative(BlockFace.DOWN);
        String bedId = bed.getType().getKey().toString();
        if (crop.soils().stream().anyMatch(id -> id.toString().equals(bedId))) {
            return true;
        }
        ImmutableBlockState bedState = customStateAt(bed);
        return bedState != null && CropRegistry.canPlantOn(crop, bedState);
    }

    /** Places a configured crop block at age 0 using a string id; false for an invalid/unknown id. */
    public static boolean placeCrop(Block block, String blockId, int age, boolean playSound) {
        if (block == null || blockId == null) {
            return false;
        }
        try {
            return placeCrop(block.getLocation(), Key.of(blockId), age, playSound);
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    /** Resets a TALL crop's lower half after its upper half was harvested. */
    public static boolean resetTallLower(Block lower, FDCrop crop) {
        if (lower == null || crop == null) {
            return false;
        }
        ImmutableBlockState state = customStateAt(lower);
        if (state == null || !crop.blockId().equals(state.owner().value().id()) || crop.isUpperHalf(state)) {
            return false;
        }
        ImmutableBlockState reset = crop.resetAfterUpperHarvest(state);
        return reset != state && placeState(lower, reset);
    }

    // Places a custom crop at its first growth stage. Returns false if the block id is unknown.
    public static boolean placeCrop(Location location, Key blockId, int age, boolean playSound) {
        BlockDefinition definition = CraftEngineBlocks.byId(blockId);
        if (definition == null) {
            return false;
        }
        ImmutableBlockState state = definition.defaultState();
        Property<Integer> ageProperty = BlockBehaviorFactory.getOptionalProperty(definition, "age", Integer.class);
        if (ageProperty != null) {
            state = state.with(ageProperty, age);
        }
        return CraftEngineBlocks.place(location, state, playSound);
    }

    // Some CE versions acknowledge that the target was custom even when Level.removeBlock failed.
    // A harvested crop must leave only air or its underlying fluid, never a replacement plant.
    static boolean removeBlock(Block block, FDCrop crop, ImmutableBlockState expected) {
        if (expected == null || crop == null) return false;
        return confirmRemoval(
                () -> customStateAt(block) == expected && CropRegistry.matureCropOf(expected) == crop,
                () -> CraftEngineBlocks.remove(block),
                () -> customStateAt(block) == null && (block.getType().isAir() || block.isLiquid()));
    }

    static boolean confirmRemoval(BooleanSupplier matches, BooleanSupplier remove, BooleanSupplier cleared) {
        return matches.getAsBoolean() && remove.getAsBoolean() && cleared.getAsBoolean();
    }

    // Places a specific custom block state (e.g. a reset lower half after harvesting the upper one).
    public static boolean placeState(Block block, ImmutableBlockState state) {
        return CraftEngineBlocks.place(block.getLocation(), state, false);
    }

    // NMS-level block state a custom block would occupy, for use as the "to-be-placed" state in
    // Bukkit pre-placement events. Returns null if the block id is unknown.
    @Nullable
    public static Object placeStateMinecraft(Key blockId) {
        BlockDefinition definition = CraftEngineBlocks.byId(blockId);
        return definition == null ? null : definition.defaultState().customBlockState().minecraftState();
    }
}
