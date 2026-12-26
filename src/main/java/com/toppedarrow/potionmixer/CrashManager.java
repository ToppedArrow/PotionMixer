package com.toppedarrow.potionmixer;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;

public class CrashManager {
    private final ModConfig config;
    private final AlchemistProgression progression;

    public CrashManager(ModConfig config, AlchemistProgression progression) {
        this.config = config;
        this.progression = progression;
    }

    // Called from DrinkMixin at HEAD of ItemStack.finishUsingItem before stack is shrunk.
    public void onDrink(ServerPlayer player, ItemStack stack) {
        if (!player.isAlive() || stack.isEmpty()) return;
        progression.trackConsumption(player, stack);

        if (PotionTags.isCure(stack)) {
            cure(player, true);
            return;
        }
        int seconds = PotionTags.crashSeconds(stack);
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (seconds <= 0 || contents == null) return;

        applyCrashFromContents(player, contents, 1.0, 1.0f, seconds, PotionTags.isBlind(stack), false);
    }

    // Called from ThrownSplashPotionMixin for each player actually hit within vanilla splash radius.
    public void onSplashHit(ServerPlayer player, ItemStack stack, double proximityScale,
            float durationScale, boolean isThrower) {
        if (!player.isAlive() || stack.isEmpty()) return;
        if (PotionTags.isCure(stack)) {
            // Only notify the thrower if there's no active crash; never spam innocent bystanders.
            cure(player, isThrower);
            return;
        }
        int seconds = PotionTags.crashSeconds(stack);
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (seconds <= 0 || contents == null) return;

        applyCrashFromContents(player, contents, proximityScale, durationScale,
                seconds, PotionTags.isBlind(stack), false);
    }

    // Called from AreaEffectCloudMixin when a cloud actually applies effects to a player.
    public void onCloudHit(ServerPlayer player, PotionContents contents,
            float durationScale, ModAttachments.CloudData data) {
        if (!player.isAlive() || data == null) return;
        if (data.cure()) {
            cure(player, false);
            return;
        }
        if (data.crashSeconds() <= 0 || contents == null) return;
        applyCrashFromContents(player, contents, 1.0, durationScale,
                data.crashSeconds(), data.blind(), true);
    }

    // Called from ArrowMixin in Arrow.doPostHurtEffects when a tipped arrow hits a player.
    public void onArrowHit(ServerPlayer player, ItemStack pickupStack, float durationScale) {
        if (!player.isAlive() || pickupStack.isEmpty()) return;
        if (PotionTags.isCure(pickupStack)) {
            cure(player, false);
            return;
        }
        int seconds = PotionTags.crashSeconds(pickupStack);
        PotionContents contents = pickupStack.get(DataComponents.POTION_CONTENTS);
        if (seconds <= 0 || contents == null) return;

        applyCrashFromContents(player, contents, 1.0, durationScale,
                seconds, PotionTags.isBlind(pickupStack), false);
    }

    private void applyCrashFromContents(ServerPlayer player, PotionContents contents,
            double proximityScale, float durationScale,
            int crashSeconds, boolean blind, boolean fromCloud) {
        Set<Holder<MobEffect>> boosted = new LinkedHashSet<>();
        int delay = 0;
        boolean hasAnyBeneficial = false;

        for (MobEffectInstance effect : contents.getAllEffects()) {
            MobEffect mobEffect = effect.getEffect().value();
            if (!mobEffect.isBeneficial()) continue;
            hasAnyBeneficial = true;
            if (mobEffect.isInstantaneous()) {
                // Instant beneficial effects (e.g. Instant Health) do not stay active,
                // so they don't contribute delay (crash begins immediately if nothing else is active).
                continue;
            }
            int scaledDuration = (int) (proximityScale * effect.getDuration() * durationScale + 0.5);
            if (proximityScale < 1.0 && scaledDuration <= 20) {
                // Vanilla splash skips non-instantaneous effects with <= 20 ticks remaining.
                continue;
            }
            boosted.add(effect.getEffect());
            delay = Math.max(delay, scaledDuration);
        }

        if (!hasAnyBeneficial) return;
        owe(player, boosted, delay, crashSeconds * 20, blind, fromCloud);
    }

    public void owe(ServerPlayer player, Set<Holder<MobEffect>> boosted,
            int delay, int addedLeftTicks, boolean blind, boolean fromCloud) {
        ModAttachments.Crash old = player.getAttached(ModAttachments.CRASH);
        ModAttachments.Crash next = mergeCrash(
                old, boosted, delay, addedLeftTicks, blind, fromCloud,
                config.maxStackedCrashSeconds * 20);
        player.setAttached(ModAttachments.CRASH, next);
    }

    // Pure merge logic extracted for testability.
    public static ModAttachments.Crash mergeCrash(
            ModAttachments.Crash old,
            Set<Holder<MobEffect>> incomingBoosted,
            int incomingDelay,
            int incomingLeftTicks,
            boolean incomingBlind,
            boolean fromCloud,
            int maxLeftTicks) {
        Set<Holder<MobEffect>> mergedBoosted = new LinkedHashSet<>(incomingBoosted);
        int delay = Math.max(0, incomingDelay);
        int left = Math.min(maxLeftTicks, Math.max(1, incomingLeftTicks));
        boolean blind = incomingBlind;

        if (old != null) {
            mergedBoosted.addAll(old.boosted());
            blind = blind || old.blind();
            if (old.delay() <= 0) {
                // Never allow a new boosted potion to pause an already-active crash!
                delay = 0;
                left = fromCloud
                        ? Math.max(old.left(), left)
                        : Math.min(maxLeftTicks, old.left() + left);
            } else {
                delay = Math.max(delay, old.delay());
                left = fromCloud
                        ? Math.max(old.left(), left)
                        : Math.min(maxLeftTicks, old.left() + left);
            }
        }
        return new ModAttachments.Crash(List.copyOf(mergedBoosted), delay, left, blind);
    }

    // Returns true if an active crash was actually cured.
    public boolean cure(ServerPlayer player, boolean notifyIfNotCrashing) {
        ModAttachments.Crash c = player.getAttached(ModAttachments.CRASH);
        if (c == null || c.delay() > 0) {
            if (notifyIfNotCrashing) {
                ModText.actionBar(player, ModText.tr(
                        "message.potion-mixer.no_crash_yet",
                        "There's no crash to cure yet"));
            }
            return false;
        }
        player.removeAttached(ModAttachments.CRASH);
        player.removeEffect(MobEffects.NAUSEA);
        if (c.blind()) {
            player.removeEffect(MobEffects.BLINDNESS);
        }
        AlchemistProgression.awardAdvancement(player, "cure_crash");
        return true;
    }

    public boolean isActivelyCrashing(ServerPlayer player) {
        ModAttachments.Crash c = player.getAttached(ModAttachments.CRASH);
        return c != null && c.delay() <= 0;
    }

    public void tick(ServerPlayer player) {
        ModAttachments.Crash c = player.getAttached(ModAttachments.CRASH);
        if (c == null || !player.isAlive()) return;
        if (c.delay() > 0) {
            // Good effects gone early (milk) means the crash starts now
            boolean active = c.boosted().stream().anyMatch(player::hasEffect);
            player.setAttached(ModAttachments.CRASH, new ModAttachments.Crash(
                    c.boosted(), active ? c.delay() - 1 : 0, c.left(), c.blind()));
            return;
        }
        MobEffectInstance now = player.getEffect(MobEffects.NAUSEA);
        if (now == null || now.getDuration() < c.left() - 5) {
            player.addEffect(new MobEffectInstance(MobEffects.NAUSEA, c.left(), 0));
        }
        if (c.blind()) {
            MobEffectInstance dark = player.getEffect(MobEffects.BLINDNESS);
            if (dark == null || dark.getDuration() < c.left() - 5) {
                player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, c.left(), 0));
            }
        }
        if (c.left() <= 1) {
            player.removeAttached(ModAttachments.CRASH);
        } else {
            player.setAttached(ModAttachments.CRASH,
                    new ModAttachments.Crash(c.boosted(), 0, c.left() - 1, c.blind()));
        }
    }
}
