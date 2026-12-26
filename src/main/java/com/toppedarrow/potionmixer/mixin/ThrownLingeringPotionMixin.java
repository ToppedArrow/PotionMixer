package com.toppedarrow.potionmixer.mixin;

import com.toppedarrow.potionmixer.ModAttachments;
import com.toppedarrow.potionmixer.PotionTags;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownLingeringPotion;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(ThrownLingeringPotion.class)
public class ThrownLingeringPotionMixin {
    @ModifyArg(
            method = "onHitAsPotion",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerLevel;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"),
            index = 0)
    private Entity attachCloudData(Entity entity) {
        if (entity instanceof AreaEffectCloud cloud) {
            ItemStack stack = ((ThrownLingeringPotion) (Object) this).getItem();
            if (PotionTags.isSpecial(stack)) {
                cloud.setAttached(ModAttachments.CLOUD_DATA, new ModAttachments.CloudData(
                        PotionTags.crashSeconds(stack),
                        PotionTags.isBlind(stack),
                        PotionTags.isCure(stack)));
            }
        }
        return entity;
    }
}
