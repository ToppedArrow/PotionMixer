package com.toppedarrow.potionmixer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.TooltipDisplay;

public final class PotionFactory {
    private PotionFactory() {}

    // Vanilla effects whose amplifier has no gameplay effect beyond level I.
    private static final Set<Holder<MobEffect>> NON_SCALING_EFFECTS = Set.of(
            MobEffects.FIRE_RESISTANCE,
            MobEffects.WATER_BREATHING,
            MobEffects.INVISIBILITY,
            MobEffects.NIGHT_VISION,
            MobEffects.SLOW_FALLING,
            MobEffects.GLOWING,
            MobEffects.CONDUIT_POWER,
            MobEffects.DOLPHINS_GRACE,
            MobEffects.NAUSEA,
            MobEffects.BLINDNESS,
            MobEffects.DARKNESS
    );

    public static boolean scalesWithAmplifier(Holder<MobEffect> effect) {
        return !NON_SCALING_EFFECTS.contains(effect);
    }

    public static List<MobEffectInstance> elixirEffects(ModConfig config) {
        int duration = config.elixirDurationTicks;
        List<MobEffectInstance> good = new ArrayList<>(9);
        for (Holder<MobEffect> effect : List.of(
                MobEffects.SPEED,
                MobEffects.STRENGTH,
                MobEffects.HASTE,
                MobEffects.JUMP_BOOST,
                MobEffects.REGENERATION,
                MobEffects.RESISTANCE,
                MobEffects.FIRE_RESISTANCE,
                MobEffects.WATER_BREATHING,
                MobEffects.NIGHT_VISION)) {
            good.add(new MobEffectInstance(effect, duration, 0));
        }
        return good;
    }

    public static boolean isNauseaOnly(ItemStack stack) {
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (contents == null) return false;
        List<MobEffectInstance> list = new ArrayList<>();
        contents.getAllEffects().forEach(list::add);
        return !list.isEmpty() && list.stream()
                .allMatch(e -> e.getEffect().equals(MobEffects.NAUSEA));
    }

    public static ItemStack makePotion(Component name, List<MobEffectInstance> effects) {
        ItemStack stack = new ItemStack(Items.POTION);
        stack.set(DataComponents.POTION_CONTENTS, new PotionContents(
                Optional.empty(), Optional.empty(), effects, Optional.empty()));
        stack.set(DataComponents.CUSTOM_NAME, ModText.noItalic(name.copy()));
        PotionTags.update(stack, tag -> tag.putBoolean(PotionTags.MOD_MARKER, true));
        return stack;
    }

    public static ItemStack makeNauseaPotion(Item item, boolean extended, ModConfig config) {
        int duration = extended ? config.extendedNauseaDurationTicks : config.nauseaDurationTicks;
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.POTION_CONTENTS, new PotionContents(
                Optional.empty(),
                Optional.empty(),
                List.of(new MobEffectInstance(MobEffects.NAUSEA, duration, 0)),
                Optional.empty()));
        Component baseName = ModText.tr("item.potion-mixer.nausea_potion", "Potion of Nausea");
        Component name;
        if (item == Items.SPLASH_POTION) {
            name = ModText.tr("item.potion-mixer.splash_prefix", "Splash %s", baseName);
        } else if (item == Items.LINGERING_POTION) {
            name = ModText.tr("item.potion-mixer.lingering_prefix", "Lingering %s", baseName);
        } else {
            name = baseName;
        }
        stack.set(DataComponents.CUSTOM_NAME, ModText.noItalic(name.copy()));
        PotionTags.update(stack, tag -> {
            tag.putBoolean(PotionTags.MOD_MARKER, true);
            tag.putBoolean(PotionTags.NAUSEA, true);
            if (extended) {
                tag.putBoolean(PotionTags.EXTENDED, true);
            }
        });
        return stack;
    }

    public static ItemStack makeCurePotion() {
        Component name = ModText.tr("item.potion-mixer.crash_cure", "Crash Cure");
        ItemStack stack = makePotion(name, List.of());
        stack.set(DataComponents.POTION_CONTENTS, new PotionContents(
                Optional.empty(), Optional.of(0xFFFFFF), List.of(), Optional.empty()));
        // Hide vanilla's "No Effects" line; our lore explains the cure instead
        stack.set(DataComponents.TOOLTIP_DISPLAY, TooltipDisplay.DEFAULT
                .withHidden(DataComponents.POTION_CONTENTS, true));
        stack.set(DataComponents.LORE, new ItemLore(List.of(
                ModText.lore("tooltip.potion-mixer.crash_cure",
                        "Clears an active potion crash", ChatFormatting.AQUA))));
        PotionTags.update(stack, tag -> {
            tag.putBoolean(PotionTags.MOD_MARKER, true);
            tag.putBoolean(PotionTags.CURE, true);
        });
        return stack;
    }

    public static Component describe(boolean boosted, List<MobEffectInstance> effects) {
        MutableComponent list = Component.empty();
        for (int i = 0; i < effects.size(); i++) {
            if (i > 0) list.append(" + ");
            list.append(ModText.formatEffectName(effects.get(i)));
        }
        MutableComponent full = boosted
                ? ModText.tr("item.potion-mixer.boosted_potion_of", "Boosted Potion of %s", list)
                : ModText.tr("item.potion-mixer.potion_of", "Potion of %s", list);
        return ModText.noItalic(full);
    }

    // Never mutates the passed CauldronMix so dipping arrows or inspecting stays side-effect free.
    public static ItemStack bottle(CauldronMix mix, ModConfig config) {
        Map<Holder<MobEffect>, MobEffectInstance> combined = new LinkedHashMap<>();
        if (mix.apples > 0) {
            for (MobEffectInstance e : elixirEffects(config)) {
                combined.put(e.getEffect(), e);
            }
        }
        combined.putAll(mix.effects);

        boolean boosted = mix.isBoosted();
        List<MobEffectInstance> out = new ArrayList<>();
        for (MobEffectInstance e : combined.values()) {
            // In a boosted potion the nausea is saved for the crash
            if (boosted && e.getEffect().equals(MobEffects.NAUSEA)) continue;
            int level = e.getAmplifier();
            boolean scalable = scalesWithAmplifier(e.getEffect());
            if (mix.glow && level == 0 && scalable) {
                level = 1; // glowstone: up to II
            }
            if (boosted && e.getEffect().value().isBeneficial() && scalable) {
                level++;
            }
            out.add(new MobEffectInstance(e.getEffect(), e.getDuration(), level));
        }

        ItemStack stack = makePotion(describe(boosted, out), out);
        int crashSeconds = boosted ? config.crashSecondsForFlesh(mix.flesh) : 0;
        boolean blind = mix.apples > 0 && boosted;

        if (mix.apples > 0) {
            Component elixirName = boosted
                    ? ModText.tr("item.potion-mixer.boosted_golden_elixir", "Boosted Golden Elixir")
                    : ModText.tr("item.potion-mixer.golden_elixir", "Golden Elixir");
            stack.set(DataComponents.CUSTOM_NAME, ModText.noItalic(elixirName.copy()));
            stack.set(DataComponents.POTION_CONTENTS, new PotionContents(
                    Optional.empty(), Optional.of(0xFFD700), out, Optional.empty()));
        }

        if (boosted && !mix.hidden) {
            stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            stack.set(DataComponents.LORE, crashLore(crashSeconds, blind));
        }

        if (mix.hidden) {
            stack.set(DataComponents.CUSTOM_NAME, ModText.noItalic(
                    ModText.tr("item.potion-mixer.mysterious_potion", "Mysterious Potion")));
            stack.set(DataComponents.POTION_CONTENTS, new PotionContents(
                    Optional.empty(), Optional.of(0x555555), out, Optional.empty()));
            stack.set(DataComponents.TOOLTIP_DISPLAY, TooltipDisplay.DEFAULT
                    .withHidden(DataComponents.POTION_CONTENTS, true));
            stack.remove(DataComponents.LORE);
            stack.remove(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
        }

        PotionTags.update(stack, tag -> {
            tag.putBoolean(PotionTags.MOD_MARKER, true);
            tag.putBoolean(PotionTags.MIXED, true);
            if (mix.apples > 0) tag.putBoolean(PotionTags.ELIXIR, true);
            if (blind) tag.putBoolean(PotionTags.BLIND, true);
            if (boosted) tag.putInt(PotionTags.CRASH, crashSeconds);
            if (mix.glow) tag.putBoolean(PotionTags.GLOW, true);
            if (mix.hidden) tag.putBoolean(PotionTags.HIDDEN, true);
        });

        return stack;
    }

    public static ItemStack dipArrows(ItemStack potion, int count) {
        ItemStack arrows = new ItemStack(Items.TIPPED_ARROW, count);
        arrows.set(DataComponents.POTION_CONTENTS, potion.get(DataComponents.POTION_CONTENTS));
        arrows.set(DataComponents.CUSTOM_DATA, potion.get(DataComponents.CUSTOM_DATA));
        arrows.set(DataComponents.TOOLTIP_DISPLAY, potion.get(DataComponents.TOOLTIP_DISPLAY));

        Boolean glint = potion.get(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
        if (glint != null) {
            arrows.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, glint);
        }

        boolean hidden = PotionTags.isHidden(potion);
        int crash = PotionTags.crashSeconds(potion);
        int arrowCrash = crash > 0 ? Math.max(5, crash / 4) : 0;
        if (arrowCrash > 0) {
            PotionTags.update(arrows, tag -> tag.putInt(PotionTags.CRASH, arrowCrash));
            if (!hidden) {
                arrows.set(DataComponents.LORE, crashLore(arrowCrash, PotionTags.isBlind(potion)));
            }
        } else if (PotionTags.isCure(potion) && !hidden) {
            arrows.set(DataComponents.LORE, new ItemLore(List.of(
                    ModText.lore("tooltip.potion-mixer.crash_cure_arrow",
                            "Clears an active crash on hit", ChatFormatting.AQUA))));
        }

        Component label;
        if (hidden) {
            label = ModText.tr("item.potion-mixer.mysterious_arrow", "Mysterious Arrow");
        } else {
            Component name = potion.get(DataComponents.CUSTOM_NAME);
            Component inner = name != null ? name : potion.getHoverName();
            label = ModText.tr("item.potion-mixer.arrow_prefix", "Arrow: %s", inner);
        }
        arrows.set(DataComponents.CUSTOM_NAME, ModText.noItalic(label.copy()));
        return arrows;
    }

    public static ItemLore crashLore(int seconds, boolean blind) {
        Component line = blind
                ? ModText.lore("tooltip.potion-mixer.crash_blind",
                        "Crash: %ss Nausea & Blindness", ChatFormatting.RED, seconds)
                : ModText.lore("tooltip.potion-mixer.crash",
                        "Crash: %ss Nausea", ChatFormatting.RED, seconds);
        return new ItemLore(List.of(line));
    }

    public static boolean canBrewDynamic(ItemStack input, ItemStack reagent, ModConfig config) {
        if (input.isEmpty() || reagent.isEmpty() || !PotionTags.isModPotion(input)) {
            return false;
        }
        if (input.is(Items.POTION) && reagent.is(Items.GUNPOWDER)) {
            return true;
        }
        if (input.is(Items.SPLASH_POTION) && reagent.is(Items.DRAGON_BREATH)) {
            return true;
        }
        return config.allowBrewingNauseaExtension
                && reagent.is(Items.REDSTONE)
                && PotionTags.isNauseaBrew(input)
                && !PotionTags.isExtended(input)
                && (input.is(Items.POTION) || input.is(Items.SPLASH_POTION)
                        || input.is(Items.LINGERING_POTION));
    }

    public static ItemStack brewDynamic(ItemStack input, ItemStack reagent, ModConfig config) {
        if (config.allowBrewingNauseaExtension
                && reagent.is(Items.REDSTONE)
                && PotionTags.isNauseaBrew(input)
                && !PotionTags.isExtended(input)) {
            ItemStack out = input.copy();
            out.set(DataComponents.POTION_CONTENTS, new PotionContents(
                    Optional.empty(),
                    Optional.empty(),
                    List.of(new MobEffectInstance(MobEffects.NAUSEA,
                            config.extendedNauseaDurationTicks, 0)),
                    Optional.empty()));
            PotionTags.update(out, tag -> tag.putBoolean(PotionTags.EXTENDED, true));
            return out;
        }

        boolean toSplash = input.is(Items.POTION) && reagent.is(Items.GUNPOWDER);
        boolean toLingering = input.is(Items.SPLASH_POTION) && reagent.is(Items.DRAGON_BREATH);
        if (!toSplash && !toLingering) {
            return input;
        }

        ItemStack out = input.transmuteCopy(toSplash ? Items.SPLASH_POTION : Items.LINGERING_POTION);
        Component base = input.get(DataComponents.CUSTOM_NAME);
        if (base != null) {
            Component stripped = toLingering ? stripSplashPrefix(base) : base;
            Component prefixed = toSplash
                    ? ModText.tr("item.potion-mixer.splash_prefix", "Splash %s", stripped)
                    : ModText.tr("item.potion-mixer.lingering_prefix", "Lingering %s", stripped);
            out.set(DataComponents.CUSTOM_NAME, ModText.noItalic(prefixed.copy()));
        }
        return out;
    }

    private static Component stripSplashPrefix(Component name) {
        // Handle our own translatable Splash prefix cleanly
        if (name.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc
                && "item.potion-mixer.splash_prefix".equals(tc.getKey())
                && tc.getArgs().length == 1
                && tc.getArgs()[0] instanceof Component inner) {
            return inner;
        }
        // Handle legacy sibling-based "Splash " prefix
        String plain = name.getString();
        if (!name.getSiblings().isEmpty() && plain.startsWith("Splash ")) {
            return name.getSiblings().get(0);
        }
        // Handle anvil-renamed "Splash Foo" -> "Foo"
        if (plain.startsWith("Splash ") && plain.length() > "Splash ".length()) {
            return Component.literal(plain.substring("Splash ".length()));
        }
        return name;
    }
}
