package com.toppedarrow.potionmixer.mixin;

import com.toppedarrow.potionmixer.PotionMixer;
import com.toppedarrow.potionmixer.PotionTags;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Arrow.class)
public abstract class ArrowMixin {
    @Shadow
    private float getPotionDurationScale() {
        throw new AssertionError();
    }

    @Inject(method = "doPostHurtEffects", at = @At("TAIL"))
    private void onTippedArrowHit(LivingEntity target, CallbackInfo ci) {
        if (!(target instanceof ServerPlayer player) || !player.isAlive()
                || PotionMixer.crashManager() == null) {
            return;
        }
        Arrow self = (Arrow) (Object) this;
        ItemStack pickup = self.getPickupItemStackOrigin();
        if (PotionTags.isSpecial(pickup)) {
            PotionMixer.crashManager().onArrowHit(player, pickup, this.getPotionDurationScale());
        }
    }
}
