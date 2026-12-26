package com.toppedarrow.potionmixer.mixin;

import com.toppedarrow.potionmixer.ModAttachments;
import com.toppedarrow.potionmixer.PotionMixer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.alchemy.PotionContents;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AreaEffectCloud.class)
public abstract class AreaEffectCloudMixin {
    @Shadow
    private PotionContents potionContents;
    @Shadow
    private float potionDurationScale;
    @Shadow
    @Final
    private Map<Entity, Integer> victims;
    @Shadow
    private int duration;
    @Shadow
    private int reapplicationDelay;
    @Shadow
    private int durationOnUse;
    @Shadow
    private float radiusOnUse;

    @Shadow
    public abstract float getRadius();

    @Shadow
    public abstract void setRadius(float radius);

    @Inject(
            method = "serverTick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/item/alchemy/PotionContents;hasEffects()Z"),
            cancellable = true)
    private void applyModCloudEffects(ServerLevel level, CallbackInfo ci) {
        if (PotionMixer.crashManager() == null) return;
        AreaEffectCloud self = (AreaEffectCloud) (Object) this;
        ModAttachments.CloudData data = self.getAttached(ModAttachments.CLOUD_DATA);
        if (data == null || !data.isSpecial()) return;

        float radius = this.getRadius();
        float radiusSq = radius * radius;
        List<ServerPlayer> players = level.getEntitiesOfClass(
                ServerPlayer.class, self.getBoundingBox());

        if (data.cure()) {
            for (ServerPlayer player : players) {
                if (this.victims.containsKey(player) || !player.isAffectedByPotions()) continue;
                if (!PotionMixer.crashManager().isActivelyCrashing(player)) continue;
                double dx = player.getX() - self.getX();
                double dz = player.getZ() - self.getZ();
                if (dx * dx + dz * dz > radiusSq) continue;

                this.victims.put(player, self.tickCount + this.reapplicationDelay);
                PotionMixer.crashManager().onCloudHit(
                        player, this.potionContents, this.potionDurationScale, data);

                if (this.radiusOnUse != 0.0f) {
                    radius += this.radiusOnUse;
                    if (radius < 0.5f) {
                        self.discard();
                        ci.cancel();
                        return;
                    }
                    this.setRadius(radius);
                    radiusSq = radius * radius;
                }
                if (this.durationOnUse != 0 && this.duration != -1) {
                    this.duration += this.durationOnUse;
                    if (this.duration <= 0) {
                        self.discard();
                        ci.cancel();
                        return;
                    }
                }
            }
            // Prevent vanilla from clearing `victims` when potionContents has no vanilla effects.
            if (!this.potionContents.hasEffects()) {
                ci.cancel();
            }
            return;
        }

        if (data.crashSeconds() > 0 && this.potionContents.hasEffects() && !players.isEmpty()) {
            List<MobEffectInstance> effects = new ArrayList<>();
            this.potionContents.forEachEffect(effects::add, this.potionDurationScale);
            float simRadius = radius;
            float simRadiusSq = radiusSq;
            int simDuration = this.duration;
            for (ServerPlayer player : players) {
                if (this.victims.containsKey(player) || !player.isAffectedByPotions()) continue;
                if (effects.stream().noneMatch(player::canBeAffected)) continue;
                double dx = player.getX() - self.getX();
                double dz = player.getZ() - self.getZ();
                if (dx * dx + dz * dz <= simRadiusSq) {
                    PotionMixer.crashManager().onCloudHit(
                            player, this.potionContents, this.potionDurationScale, data);
                    if (this.radiusOnUse != 0.0f) {
                        simRadius += this.radiusOnUse;
                        if (simRadius < 0.5f) break;
                        simRadiusSq = simRadius * simRadius;
                    }
                    if (this.durationOnUse != 0 && simDuration != -1) {
                        simDuration += this.durationOnUse;
                        if (simDuration <= 0) break;
                    }
                }
            }
        }
    }
}
