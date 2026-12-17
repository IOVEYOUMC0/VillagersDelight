package com.huidu.villagersdelight.core;

import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.item.BukkitItem;
import net.momirealms.craftengine.bukkit.world.BukkitExistingBlock;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.context.ContextHolder;
import net.momirealms.craftengine.core.plugin.context.EventTrigger;
import net.momirealms.craftengine.core.plugin.context.PlayerOptionalContext;
import net.momirealms.craftengine.core.plugin.context.function.Function;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;
import net.momirealms.craftengine.core.world.Position;
import net.momirealms.craftengine.core.world.World;
import net.momirealms.craftengine.core.world.WorldPosition;
import org.bukkit.block.Block;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

/** One loot roll on the owning region. CE exp entries can spawn orbs while evaluating the table. */
public final class CeHarvest {

    private final Block block;
    private final ImmutableBlockState state;
    private final World world;
    private final World capture;
    private final List<Item> items = new ArrayList<>();
    private final List<Runnable> experience = new ArrayList<>();

    private CeHarvest(Block block, ImmutableBlockState state) {
        this.block = block;
        this.state = state;
        this.world = BukkitAdaptor.adapt(block.getWorld());
        this.capture = captureDrops(world, items, experience);
    }

    // Keep POSITION.world(), WORLD and the loot context on the same proxy. Break functions may
    // have other effects, so a preview must never execute those functions even with this proxy.
    static World captureDrops(World real, List<Item> items, List<Runnable> experience) {
        return (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[]{World.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("dropExp") && args != null && args.length == 2
                            && args[0] instanceof Position pos && args[1] instanceof Integer amount) {
                        experience.add(() -> real.dropExp(pos, amount));
                        return null;
                    }
                    if (method.getName().equals("dropItemNaturally") && args != null && args.length == 2
                            && args[1] instanceof Item item) {
                        items.add(item);
                        return null;
                    }
                    try {
                        return method.invoke(real, args);
                    } catch (InvocationTargetException invocation) {
                        throw invocation.getCause();
                    }
                });
    }

    private WorldPosition position(World target) {
        return new WorldPosition(target, block.getX() + 0.5, block.getY() + 0.5, block.getZ() + 0.5);
    }

    private ContextHolder.Builder context(World target) {
        return ContextHolder.builder()
                .withParameter(DirectContextParameters.WORLD, target)
                .withParameter(DirectContextParameters.BLOCK, new BukkitExistingBlock(block))
                .withParameter(DirectContextParameters.POSITION, position(target))
                .withParameter(DirectContextParameters.CUSTOM_BLOCK_STATE, state);
    }

    private boolean roll() {
        try {
            items.addAll(state.getDrops(context(capture).build(), capture, null));
            return true;
        } catch (RuntimeException | LinkageError failure) {
            VillagersDelightPlugin.debug("harvest: CE loot lookup failed at " + block + ": " + failure);
            return false;
        }
    }

    private void finish(World target) {
        try {
            Function.execute(PlayerOptionalContext.of(null, context(target)),
                    state.owner().value().eventFunctions(EventTrigger.BLOCK_BREAK));
        } catch (RuntimeException | LinkageError failure) {
            VillagersDelightPlugin.debug("harvest: CE break function failed at " + block + ": " + failure);
        }
        for (Runnable award : experience) {
            try {
                award.run();
            } catch (RuntimeException | LinkageError failure) {
                VillagersDelightPlugin.debug("harvest: CE experience failed at " + block + ": " + failure);
            }
        }
    }

    /** Null means no harvest. An empty table can still have event-only loot. */
    @Nullable
    public static List<ItemStack> collect(Block block, FDCrop crop, ImmutableBlockState state, boolean preview) {
        CeHarvest harvest = new CeHarvest(block, state);
        if (!harvest.roll()) return null;
        if (!preview) {
            if (!CeBlockAccess.removeBlock(block, crop, state)) return null;
            harvest.finish(harvest.capture);
        }
        List<ItemStack> drops = new ArrayList<>(harvest.items.size());
        for (Item item : harvest.items) {
            if (item instanceof BukkitItem bukkitItem) {
                ItemStack stack = bukkitItem.getBukkitItem();
                if (stack != null && !stack.isEmpty()) drops.add(stack.clone());
            }
        }
        return drops;
    }

    /** Villagers let CE deliver break-function loot directly in the real world. */
    public static boolean breakForVillager(Block block, FDCrop crop, ImmutableBlockState state) {
        CeHarvest harvest = new CeHarvest(block, state);
        if (!harvest.roll() || !CeBlockAccess.removeBlock(block, crop, state)) return false;
        WorldPosition position = harvest.position(harvest.world);
        for (Item item : harvest.items) {
            try {
                harvest.world.dropItemNaturally(position, item);
            } catch (RuntimeException | LinkageError failure) {
                VillagersDelightPlugin.debug("harvest: CE drop failed at " + block + ": " + failure);
            }
        }
        harvest.finish(harvest.world);
        return true;
    }
}
