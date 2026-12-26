package com.toppedarrow.potionmixer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

public class CauldronMix {
    public static final int FLAG_GLOW = 1;
    public static final int FLAG_HIDDEN = 2;
    public static final int FLAG_EYE = 4;
    public static final int FLAG_HONEY = 8;
    public static final int FLAG_DIPPED = 16;

    public int potions;
    public boolean glow;
    public boolean dipped;
    public boolean eye;
    public boolean honey;
    public int apples;
    public boolean hidden;
    public int flesh;
    public final Map<Holder<MobEffect>, MobEffectInstance> effects = new LinkedHashMap<>();

    public boolean isCuring() {
        return eye || honey;
    }

    public boolean isCuringComplete() {
        return eye && honey;
    }

    public boolean isElixir() {
        return apples > 0;
    }

    public boolean isUnfinished(ModConfig config) {
        return (apples > 0 && apples < config.goldenApplesForElixir)
                || (eye != honey);
    }

    public boolean isBoosted() {
        if (!effects.containsKey(MobEffects.NAUSEA)) {
            return false;
        }
        if (apples > 0) {
            return true;
        }
        return effects.values().stream()
                .anyMatch(e -> e.getEffect().value().isBeneficial()
                        && PotionFactory.scalesWithAmplifier(e.getEffect()));
    }

    public boolean canStrengthen() {
        if (glow || isElixir() || isCuring()) {
            return false;
        }
        return effects.values().stream()
                .anyMatch(e -> e.getAmplifier() == 0
                        && PotionFactory.scalesWithAmplifier(e.getEffect()));
    }

    public int colour() {
        if (hidden) return 0x555555;
        if (apples > 0) return 0xFFD700;
        if (eye || honey) return 0xFFFFFF;
        int r = 0;
        int g = 0;
        int b = 0;
        int n = 0;
        for (Holder<MobEffect> effect : effects.keySet()) {
            int c = effect.value().getColor();
            r += (c >> 16) & 255;
            g += (c >> 8) & 255;
            b += c & 255;
            n++;
        }
        return n == 0 ? 0x3F76E4 : ((r / n) << 16) | ((g / n) << 8) | (b / n);
    }

    public ModAttachments.SavedCauldron toSaved(GlobalPos pos) {
        int flags = (glow ? FLAG_GLOW : 0)
                | (hidden ? FLAG_HIDDEN : 0)
                | (eye ? FLAG_EYE : 0)
                | (honey ? FLAG_HONEY : 0)
                | (dipped ? FLAG_DIPPED : 0);
        return new ModAttachments.SavedCauldron(
                pos, potions, flesh, apples, flags, new ArrayList<>(effects.values()));
    }

    public static CauldronMix fromSaved(ModAttachments.SavedCauldron saved) {
        CauldronMix mix = new CauldronMix();
        mix.potions = saved.potions();
        mix.flesh = saved.flesh();
        mix.apples = saved.apples();
        mix.glow = (saved.flags() & FLAG_GLOW) != 0;
        mix.hidden = (saved.flags() & FLAG_HIDDEN) != 0;
        mix.eye = (saved.flags() & FLAG_EYE) != 0;
        mix.honey = (saved.flags() & FLAG_HONEY) != 0;
        mix.dipped = (saved.flags() & FLAG_DIPPED) != 0;
        for (MobEffectInstance effect : saved.effects()) {
            mix.effects.put(effect.getEffect(), effect);
        }
        return mix;
    }
}
