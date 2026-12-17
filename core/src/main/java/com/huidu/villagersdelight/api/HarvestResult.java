package com.huidu.villagersdelight.api;

import org.bukkit.inventory.ItemStack;

import java.util.List;

/**
 * A successful preview indicates a mature target. Its drops sample only the block loot table
 * and must not be granted to a player. A real harvest succeeds only after removal. The caller
 * may distribute the returned stacks only when using harvest(block, false).
 */
public record HarvestResult(boolean harvested, List<ItemStack> drops) {

    public HarvestResult {
        drops = drops == null ? List.of() : drops.stream().map(ItemStack::clone).toList();
    }

    @Override
    public List<ItemStack> drops() {
        return drops.stream().map(ItemStack::clone).toList();
    }

    public static HarvestResult failure() {
        return new HarvestResult(false, List.of());
    }

    public static HarvestResult success(List<ItemStack> drops) {
        return new HarvestResult(true, drops);
    }
}
