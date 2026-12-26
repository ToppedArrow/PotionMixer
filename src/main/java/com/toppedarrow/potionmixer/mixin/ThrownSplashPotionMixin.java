package com.toppedarrow.potionmixer.mixin;

import com.toppedarrow.potionmixer.PotionMixer;
import com.toppedarrow.potionmixer.PotionTags;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownSplashPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ThrownSplashPotion.class)
public class ThrownSplashPotionMixin {
    @Inject(method = "onHitAsPotion", at = @At("TAIL"))
    private void onSplashImpact(ServerLevel level, ItemStack itemStack, HitResult hitResult,
            CallbackInfo ci) {
        if (!PotionTags.isSpecial(itemStack) || PotionMixer.crashManager() == null) {
            return;
        }
        ThrownSplashPotion self = (ThrownSplashPotion) (Object) this;
        float durationScale = itemStack.getOrDefault(DataComponents.POTION_DURATION_SCALE, 1.0f);
        AABB hitBox = self.getBoundingBox().move(hitResult.getLocation().subtract(self.position()));
        AABB searchBox = hitBox.inflate(4.0, 2.0, 4.0);
        float margin = ProjectileUtil.computeMargin(self);
        List<ServerPlayer> players = level.getEntitiesOfClass(ServerPlayer.class, searchBox);
        for (ServerPlayer player : players) {
            if (!player.isAffectedByPotions()) continue;
            double distSq = hitBox.distanceToSqr(player.getBoundingBox().inflate(margin));
            if (distSq < 16.0) {
                double proximity = 1.0 - Math.sqrt(distSq) / 4.0;
                PotionMixer.crashManager().onSplashHit(
                        player, itemStack, proximity, durationScale, player == self.getOwner());
            }
        }
    }
}
