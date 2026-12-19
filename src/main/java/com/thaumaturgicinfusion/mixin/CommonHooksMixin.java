package com.thaumaturgicinfusion.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.thaumaturgicinfusion.world.InfusionEvents;
import java.util.List;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CommonHooks.class, remap = false)
abstract class CommonHooksMixin {
    // NeoForge restores the original count for the place event. The second setCount commits an accepted use.
    @Inject(method = "onPlaceItemIntoWorld", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;setCount(I)V", ordinal = 1))
    private static void ti$acceptedPlacement(UseOnContext context, CallbackInfoReturnable<InteractionResult> result,
            @Local(ordinal = 1) ItemStack beforeUse, @Local List<BlockSnapshot> changes) {
        if (!changes.isEmpty())
            InfusionEvents.onItemPlaced(context, beforeUse, changes.getFirst().getPos(), changes.getFirst().getState());
    }
}
