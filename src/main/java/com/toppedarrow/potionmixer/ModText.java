package com.toppedarrow.potionmixer;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;

public final class ModText {
    private ModText() {}

    public static MutableComponent tr(String key, String fallback, Object... args) {
        return Component.translatableWithFallback(key, fallback, args);
    }

    public static MutableComponent noItalic(MutableComponent component) {
        return component.withStyle(style -> style.withItalic(false));
    }

    public static MutableComponent lore(String key, String fallback, ChatFormatting color, Object... args) {
        return tr(key, fallback, args)
                .withStyle(style -> style.withItalic(false).withColor(color));
    }

    public static void chat(Player player, Component text) {
        player.sendSystemMessage(text);
    }

    public static void actionBar(Player player, Component text) {
        player.sendOverlayMessage(text);
    }

    public static Component formatEffectName(MobEffectInstance effect) {
        Component base = Component.translatable(effect.getEffect().value().getDescriptionId());
        int amplifier = effect.getAmplifier();
        if (amplifier <= 0) {
            return base;
        }
        Component potency = amplifier <= 5
                ? Component.translatable("potion.potency." + amplifier)
                : Component.literal(Integer.toString(amplifier + 1));
        return Component.translatable("potion.withAmplifier", base, potency);
    }

    public static Component formatInspectLine(MobEffectInstance effect) {
        Component name = Component.translatable(effect.getEffect().value().getDescriptionId());
        int level = effect.getAmplifier() + 1;
        if (effect.getEffect().value().isInstantaneous()) {
            return tr("message.potion-mixer.inspect.effect_instant",
                    "%s level %s (instant)", name, level);
        }
        return tr("message.potion-mixer.inspect.effect",
                "%s level %s, %ss", name, level, effect.getDuration() / 20);
    }
}
