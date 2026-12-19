package com.thaumaturgicinfusion.test;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

final class Port {
    private Port() {
    }

    static void insert(ServerLevel level, BlockPos pos, ItemStack stack) {
        if (!level.getCapability(Capabilities.ItemHandler.BLOCK, pos, null).insertItem(0, stack, false).isEmpty())
            throw new IllegalStateException("not inserted");
    }

    static int fillWater(ServerLevel level, BlockPos pos, int amount) {
        return level.getCapability(Capabilities.FluidHandler.BLOCK, pos, null)
                .fill(new FluidStack(Fluids.WATER, amount), IFluidHandler.FluidAction.SIMULATE);
    }

    static int drainWater(ServerLevel level, BlockPos pos, int amount) {
        return level.getCapability(Capabilities.FluidHandler.BLOCK, pos, null).drain(amount, IFluidHandler.FluidAction.SIMULATE).getAmount();
    }
}
