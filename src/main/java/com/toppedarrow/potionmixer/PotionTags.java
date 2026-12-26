package com.toppedarrow.potionmixer;

import java.util.function.Consumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

public final class PotionTags {
    private PotionTags() {}

    public static final String MOD_MARKER = "pm_mod";
    public static final String MIXED = "pm_mixed";
    public static final String NAUSEA = "pm_nausea";
    public static final String EXTENDED = "pm_extended";
    public static final String CRASH = "pm_crash";
    public static final String BLIND = "pm_blind";
    public static final String CURE = "pm_cure";
    public static final String GLOW = "pm_glow";
    public static final String HIDDEN = "pm_hidden";
    public static final String ELIXIR = "pm_elixir";

    public static void update(ItemStack stack, Consumer<CompoundTag> mutator) {
        CustomData existing = stack.get(DataComponents.CUSTOM_DATA);
        CompoundTag tag = existing != null ? existing.copyTag() : new CompoundTag();
        mutator.accept(tag);
        if (!tag.isEmpty()) {
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        }
    }

    public static int crashSeconds(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? 0 : data.copyTag().getIntOr(CRASH, 0);
    }

    public static boolean isBlind(ItemStack stack) {
        return getBoolean(stack, BLIND);
    }

    public static boolean isCure(ItemStack stack) {
        return getBoolean(stack, CURE);
    }

    public static boolean isElixir(ItemStack stack) {
        return getBoolean(stack, ELIXIR);
    }

    public static boolean isHidden(ItemStack stack) {
        return getBoolean(stack, HIDDEN);
    }

    public static boolean isStrengthened(ItemStack stack) {
        return getBoolean(stack, GLOW);
    }

    public static boolean isMixed(ItemStack stack) {
        return getBoolean(stack, MIXED);
    }

    public static boolean isNauseaBrew(ItemStack stack) {
        return getBoolean(stack, NAUSEA);
    }

    public static boolean isExtended(ItemStack stack) {
        return getBoolean(stack, EXTENDED);
    }

    public static boolean isSpecial(ItemStack stack) {
        return crashSeconds(stack) > 0 || isCure(stack);
    }

    // Recognizes both newly tagged potions and legacy pre-1.1 mod potions,
    // regardless of whether a player renamed or cleared their custom name in an anvil.
    public static boolean isModPotion(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return false;
        CompoundTag tag = data.copyTag();
        return tag.getBooleanOr(MOD_MARKER, false)
                || tag.getBooleanOr(MIXED, false)
                || tag.getBooleanOr(NAUSEA, false)
                || tag.getBooleanOr(CURE, false)
                || tag.getBooleanOr(GLOW, false)
                || tag.getBooleanOr(HIDDEN, false)
                || tag.getBooleanOr(ELIXIR, false)
                || tag.getIntOr(CRASH, 0) > 0;
    }

    public static boolean cannotReMix(ItemStack stack, ModConfig config) {
        if (crashSeconds(stack) > 0 || isStrengthened(stack)
                || isHidden(stack) || isElixir(stack) || isCure(stack)) {
            return true;
        }
        return !config.allowReMixingPlainPotions && isMixed(stack);
    }

    private static boolean getBoolean(ItemStack stack, String key) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().getBooleanOr(key, false);
    }
}
