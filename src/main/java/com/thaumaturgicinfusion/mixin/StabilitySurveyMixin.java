package com.thaumaturgicinfusion.mixin;

import com.leclowndu93150.thaumaturge.content.infusion.InfusionStabilitySurvey;
import com.thaumaturgicinfusion.world.InfusionWorld;
import com.thaumaturgicinfusion.world.Resolved;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Ordo: an infused block counts as an infusion stabiliser around the Thaumaturge altar. */
@Mixin(InfusionStabilitySurvey.class)
public abstract class StabilitySurveyMixin {
    @Inject(method = "isStabiliser", at = @At("HEAD"), cancellable = true)
    private static void ti$stabiliser(Level level, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        // Never loads a chunk: the survey checks that only after this.
        Resolved r = InfusionWorld.get(level, pos);
        if (r != null && r.props().stabiliser)
            cir.setReturnValue(true);
    }
}
