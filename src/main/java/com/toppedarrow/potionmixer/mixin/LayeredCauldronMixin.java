package com.toppedarrow.potionmixer.mixin;

import com.toppedarrow.potionmixer.PotionMixer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Protects mixed cauldrons from rain refill, dripstone refill, and burning-entity evaporation.
@Mixin(LayeredCauldronBlock.class)
public class LayeredCauldronMixin {
    @Inject(method = "handlePrecipitation", at = @At("HEAD"), cancellable = true)
    private void blockRainRefill(BlockState state, Level level, BlockPos pos,
            Biome.Precipitation precipitation, CallbackInfo ci) {
        if (!level.isClientSide() && PotionMixer.hasMixedCauldron(level, pos)) {
            ci.cancel();
        }
    }

    @Inject(method = "receiveStalactiteDrip", at = @At("HEAD"), cancellable = true)
    private void blockDripRefill(BlockState state, Level level, BlockPos pos,
            Fluid fluid, CallbackInfo ci) {
        if (!level.isClientSide() && PotionMixer.hasMixedCauldron(level, pos)) {
            ci.cancel();
        }
    }

    @Inject(method = "handleEntityOnFireInside", at = @At("HEAD"), cancellable = true)
    private void blockFireEvaporation(BlockState state, Level level, BlockPos pos, CallbackInfo ci) {
        if (!level.isClientSide() && PotionMixer.hasMixedCauldron(level, pos)) {
            ci.cancel();
        }
    }
}
