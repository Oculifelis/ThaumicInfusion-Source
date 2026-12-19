package com.thaumaturgicinfusion.test;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

final class Port {
    private Port() {
    }

    static void insert(ServerLevel level, BlockPos pos, ItemStack stack) {
        try (Transaction tx = Transaction.openRoot()) {
            int in = level.getCapability(Capabilities.Item.BLOCK, pos, null).insert(0, ItemResource.of(stack), stack.getCount(), tx);
            if (in != stack.getCount())
                throw new IllegalStateException("inserted " + in);
            tx.commit();
        }
    }

    static int fillWater(ServerLevel level, BlockPos pos, int amount) {
        try (Transaction tx = Transaction.openRoot()) {
            return level.getCapability(Capabilities.Fluid.BLOCK, pos, null).insert(0, FluidResource.of(Fluids.WATER), amount, tx);
        }
    }

    static int drainWater(ServerLevel level, BlockPos pos, int amount) {
        try (Transaction tx = Transaction.openRoot()) {
            return level.getCapability(Capabilities.Fluid.BLOCK, pos, null).extract(0, FluidResource.of(Fluids.WATER), amount, tx);
        }
    }
}
