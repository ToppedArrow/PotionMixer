package com.toppedarrow.potionmixer.mixin;

import com.toppedarrow.potionmixer.PotionMixer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Prevents pistons from pushing a mixed cauldron away from its stored mix state.
@Mixin(PistonBaseBlock.class)
public class PistonBaseBlockMixin {
    @Inject(method = "isPushable", at = @At("HEAD"), cancellable = true)
    private static void preventPushingMixedCauldron(BlockState state, Level level, BlockPos pos,
            Direction direction, boolean allowDestroy, Direction pistonFacing,
            CallbackInfoReturnable<Boolean> cir) {
        if (!level.isClientSide() && state.is(Blocks.WATER_CAULDRON)
                && PotionMixer.hasMixedCauldron(level, pos)) {
            cir.setReturnValue(false);
        }
    }
}
