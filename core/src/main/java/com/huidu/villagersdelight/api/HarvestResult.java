package com.huidu.villagersdelight.api;

import org.bukkit.inventory.ItemStack;

import java.util.List;

/**
 * Result of block.Block).
 *
 * The returned stacks are copies owned by the caller. harvest(Block) spawns the same
 * drops at the harvested block as well; use harvestPreview(Block) (or
 * harvest(Block, false)) when only copies are wanted. When harvested is false the
 * block was not a configured mature crop and was left untouched.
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
