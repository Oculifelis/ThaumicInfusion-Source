package com.thaumaturgicinfusion.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thaumaturgicinfusion.world.InfusionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Fallable;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Infused sand, gravel and the like keep their infusion while they fall, where they land, and on the item if they break. */
@Mixin(FallingBlockEntity.class)
abstract class FallingBlockEntityMixin {
    @Inject(method = "fall", at = @At("RETURN"))
    private static void ti$startFalling(Level level, BlockPos pos, BlockState state, CallbackInfoReturnable<FallingBlockEntity> cir) {
        InfusionEvents.onStartFalling(level, pos, state, cir.getReturnValue());
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"))
    private boolean ti$landed(Level level, BlockPos pos, BlockState state, int flags, Operation<Boolean> original) {
        boolean placed = original.call(level, pos, state, flags);
        if (placed)
            InfusionEvents.onLanded((FallingBlockEntity) (Object) this, level, pos, state);
        return placed;
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/Fallable;onLand(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/entity/item/FallingBlockEntity;)V"))
    private void ti$afterLanding(Fallable block, Level level, BlockPos pos, BlockState state, BlockState replaced,
            FallingBlockEntity self, Operation<Void> original) {
        original.call(block, level, pos, state, replaced, self);
        InfusionEvents.afterLanding(self, level, pos, state);
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/item/FallingBlockEntity;spawnAtLocation(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/ItemLike;)Lnet/minecraft/world/entity/item/ItemEntity;"))
    private ItemEntity ti$brokeOnLanding(FallingBlockEntity self, ServerLevel level, ItemLike item, Operation<ItemEntity> original) {
        return InfusionEvents.onFallenDrop(self, original.call(self, level, item));
    }
}
