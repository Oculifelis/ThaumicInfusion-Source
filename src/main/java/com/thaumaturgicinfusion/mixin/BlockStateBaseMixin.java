package com.thaumaturgicinfusion.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.thaumaturgicinfusion.effect.BlockProps;
import com.thaumaturgicinfusion.world.InfusionEvents;
import com.thaumaturgicinfusion.world.InfusionHooks;
import com.thaumaturgicinfusion.world.InfusionIndex;
import com.thaumaturgicinfusion.world.Resolved;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Potentia signal, Spiritus/Limus/Tenebrae collision and Arbor's half shape, on the methods without a NeoForge hook. */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateBaseMixin {
    @Unique
    private BlockProps ti$props(BlockGetter level, BlockPos pos) {
        return InfusionHooks.props(level, pos, (BlockState) (Object) this);
    }

    @Inject(method = "getSignal", at = @At("RETURN"), cancellable = true)
    private void ti$signal(BlockGetter level, BlockPos pos, Direction direction, CallbackInfoReturnable<Integer> cir) {
        BlockProps p = ti$props(level, pos);
        if (p != null && p.signal > cir.getReturnValue())
            cir.setReturnValue(p.signal);
    }

    @Inject(method = "getDirectSignal", at = @At("RETURN"), cancellable = true)
    private void ti$directSignal(BlockGetter level, BlockPos pos, Direction direction, CallbackInfoReturnable<Integer> cir) {
        BlockProps p = ti$props(level, pos);
        if (p != null && p.signal > cir.getReturnValue())
            cir.setReturnValue(p.signal);
    }

    @Unique
    private VoxelShape ti$collision(BlockGetter level, BlockPos pos, VoxelShape shape) {
        BlockProps p = ti$props(level, pos);
        if (p == null)
            return shape;
        if (p.noCollision || p.visibility == BlockProps.Visibility.DARK && InfusionHooks.hiddenByLight(level, pos))
            return Shapes.empty();
        return p.halfShape && !shape.isEmpty() ? InfusionHooks.HALF : shape;
    }

    @Inject(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("RETURN"), cancellable = true)
    private void ti$collision2(BlockGetter level, BlockPos pos, CallbackInfoReturnable<VoxelShape> cir) {
        cir.setReturnValue(ti$collision(level, pos, cir.getReturnValue()));
    }

    @Inject(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("RETURN"), cancellable = true)
    private void ti$collision3(BlockGetter level, BlockPos pos, CollisionContext context, CallbackInfoReturnable<VoxelShape> cir) {
        cir.setReturnValue(ti$collision(level, pos, cir.getReturnValue()));
    }

    @Inject(method = "getShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("RETURN"), cancellable = true)
    private void ti$shape(BlockGetter level, BlockPos pos, CollisionContext context, CallbackInfoReturnable<VoxelShape> cir) {
        BlockProps p = ti$props(level, pos);
        if (p != null && p.halfShape && !cir.getReturnValue().isEmpty())
            cir.setReturnValue(InfusionHooks.HALF);
    }

    /** An infused block blown up keeps its infusion on the drop and spills its stored items. */
    @WrapMethod(method = "onExplosionHit")
    private void ti$exploded(Level level, BlockPos pos, Explosion explosion, BiConsumer<ItemStack, BlockPos> drops, Operation<Void> original) {
        InfusionIndex index = InfusionIndex.peek(level);
        Resolved infused = index == null ? null : index.get(pos, (BlockState) (Object) this);
        if (infused == null || !(level instanceof ServerLevel server)) {
            original.call(level, pos, explosion, drops);
            return;
        }
        List<ItemStack> loot = new ArrayList<>();
        original.call(level, pos, explosion, (BiConsumer<ItemStack, BlockPos>) (stack, at) -> loot.add(stack));
        InfusionEvents.onExploded(server, pos, infused, loot);
        loot.forEach(stack -> drops.accept(stack, pos));
    }
}
