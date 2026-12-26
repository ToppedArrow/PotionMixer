package com.toppedarrow.potionmixer;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.ImbueRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.spongepowered.asm.mixin.MixinEnvironment;

class PotionMixerTest {
    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        DataComponentMap defaultItemComponents = DataComponentMap.builder()
                .set(DataComponents.MAX_STACK_SIZE, 64)
                .build();
        BuiltInRegistries.ITEM.listElements().forEach(holder -> {
            if (!holder.areComponentsBound()) {
                holder.bindComponents(defaultItemComponents);
            }
        });
    }

    @Test
    void configSanitizesAndRoundTrips(@TempDir Path tempDir) throws Exception {
        Path cfgPath = tempDir.resolve("potion-mixer.json");
        ModConfig cfg = ModConfig.load(cfgPath);
        assertEquals(3, cfg.maxPotionsPerCauldron);
        assertEquals(20, cfg.baseCrashSeconds);
        assertFalse(cfg.allowReMixingPlainPotions);
        assertTrue(cfgPath.toFile().exists());

        cfg.maxPotionsPerCauldron = 999;
        cfg.baseCrashSeconds = -5;
        cfg.alchemistSaveIngredientChance = Double.NaN;
        cfg.save(cfgPath);

        ModConfig reloaded = ModConfig.load(cfgPath);
        assertEquals(9, reloaded.maxPotionsPerCauldron);
        assertEquals(1, reloaded.baseCrashSeconds);
        assertEquals(0.5, reloaded.alchemistSaveIngredientChance);

        // User-edited out-of-range JSON values are clamped on load
        Files.writeString(cfgPath, """
                {
                  "maxPotionsPerCauldron": 0,
                  "alchemistSaveIngredientChance": 5.0
                }
                """);
        ModConfig clamped = ModConfig.load(cfgPath);
        assertEquals(1, clamped.maxPotionsPerCauldron);
        assertEquals(1.0, clamped.alchemistSaveIngredientChance);
    }

    @Test
    void curePotionHidesVanillaNoEffectsAndHasLore() {
        ItemStack cure = PotionFactory.makeCurePotion();
        assertTrue(PotionTags.isCure(cure));
        assertTrue(PotionTags.isModPotion(cure));
        assertTrue(PotionTags.isSpecial(cure));

        TooltipDisplay display = cure.get(DataComponents.TOOLTIP_DISPLAY);
        assertNotNull(display);
        assertTrue(display.hiddenComponents().contains(DataComponents.POTION_CONTENTS));

        ItemLore lore = cure.get(DataComponents.LORE);
        assertNotNull(lore);
        assertFalse(lore.lines().isEmpty());

        ItemStack cureArrows = PotionFactory.dipArrows(cure, 4);
        assertTrue(PotionTags.isCure(cureArrows));
        assertNotNull(cureArrows.get(DataComponents.LORE));
    }

    @Test
    void plainMixedPotionCannotBeReMixedByDefault() {
        ModConfig config = ModConfig.defaults();
        CauldronMix mix = new CauldronMix();
        mix.potions = 3;
        mix.effects.put(MobEffects.SPEED, new MobEffectInstance(MobEffects.SPEED, 3600, 0));
        mix.effects.put(MobEffects.STRENGTH, new MobEffectInstance(MobEffects.STRENGTH, 3600, 0));
        mix.effects.put(MobEffects.JUMP_BOOST, new MobEffectInstance(MobEffects.JUMP_BOOST, 3600, 0));

        ItemStack bottled = PotionFactory.bottle(mix, config);
        assertTrue(PotionTags.isModPotion(bottled));
        assertTrue(PotionTags.isMixed(bottled));
        assertTrue(PotionTags.cannotReMix(bottled, config),
                "Plain mixed potions must not be re-mixed when allowReMixingPlainPotions is false");

        config.allowReMixingPlainPotions = true;
        assertFalse(PotionTags.cannotReMix(bottled, config));
    }

    @Test
    void anvilClearingCustomNameStillRecognizesModPotion() {
        ModConfig config = ModConfig.defaults();
        CauldronMix mix = new CauldronMix();
        mix.potions = 1;
        mix.effects.put(MobEffects.SPEED, new MobEffectInstance(MobEffects.SPEED, 3600, 0));
        mix.effects.put(MobEffects.NAUSEA, new MobEffectInstance(MobEffects.NAUSEA, 600, 0));

        ItemStack boosted = PotionFactory.bottle(mix, config);
        boosted.remove(DataComponents.CUSTOM_NAME);

        assertTrue(PotionTags.isModPotion(boosted),
                "Removing CUSTOM_NAME in an anvil must not bypass mod potion detection");
        assertTrue(PotionFactory.canBrewDynamic(boosted, new ItemStack(Items.GUNPOWDER), config));
    }

    @Test
    void bottleGoldenElixirDoesNotMutateMix() {
        ModConfig config = ModConfig.defaults();
        CauldronMix mix = new CauldronMix();
        mix.apples = 8;
        mix.effects.put(MobEffects.NAUSEA, new MobEffectInstance(MobEffects.NAUSEA, 600, 0));

        assertEquals(1, mix.effects.size());
        ItemStack elixir = PotionFactory.bottle(mix, config);
        assertEquals(1, mix.effects.size(), "bottle() must not mutate mix.effects");

        assertTrue(PotionTags.isElixir(elixir));
        assertTrue(PotionTags.isBlind(elixir));
        assertEquals(20, PotionTags.crashSeconds(elixir));
        assertEquals(Boolean.TRUE, elixir.get(DataComponents.ENCHANTMENT_GLINT_OVERRIDE));

        PotionContents contents = elixir.get(DataComponents.POTION_CONTENTS);
        assertNotNull(contents);
        List<MobEffectInstance> effects = new java.util.ArrayList<>();
        contents.getAllEffects().forEach(effects::add);
        assertEquals(9, effects.size());

        // Scalable effects should be boosted to II (amplifier 1), while single-level ones stay I (0)
        for (MobEffectInstance effect : effects) {
            if (PotionFactory.scalesWithAmplifier(effect.getEffect())) {
                assertEquals(1, effect.getAmplifier(),
                        "Scalable elixir effect should be boosted: " + effect.getEffect().getRegisteredName());
            } else {
                assertEquals(0, effect.getAmplifier(),
                        "Non-scaling effect should stay level I: " + effect.getEffect().getRegisteredName());
            }
        }

        // Lore should document the Nausea & Blindness crash
        ItemLore lore = elixir.get(DataComponents.LORE);
        assertNotNull(lore);
        assertFalse(lore.lines().isEmpty());
        assertTrue(lore.lines().get(0).getString().contains("20s"));
    }

    @Test
    void nonScalingEffectOnlyDoesNotTriggerFakeBoostOrGlowstone() {
        CauldronMix mix = new CauldronMix();
        mix.potions = 1;
        mix.effects.put(MobEffects.NIGHT_VISION, new MobEffectInstance(MobEffects.NIGHT_VISION, 3600, 0));
        assertFalse(mix.canStrengthen(), "Night Vision cannot be strengthened with glowstone");

        mix.effects.put(MobEffects.NAUSEA, new MobEffectInstance(MobEffects.NAUSEA, 600, 0));
        assertFalse(mix.isBoosted(), "Nausea + non-scaling Night Vision should not cause a fake boost");

        mix.effects.put(MobEffects.SPEED, new MobEffectInstance(MobEffects.SPEED, 3600, 0));
        assertTrue(mix.canStrengthen());
        assertTrue(mix.isBoosted());
    }

    @Test
    void hiddenPotionHidesTooltipGlintAndLore() {
        ModConfig config = ModConfig.defaults();
        CauldronMix mix = new CauldronMix();
        mix.potions = 1;
        mix.hidden = true;
        mix.effects.put(MobEffects.SPEED, new MobEffectInstance(MobEffects.SPEED, 3600, 0));
        mix.effects.put(MobEffects.NAUSEA, new MobEffectInstance(MobEffects.NAUSEA, 600, 0));

        ItemStack hidden = PotionFactory.bottle(mix, config);
        assertTrue(PotionTags.isHidden(hidden));
        assertNull(hidden.get(DataComponents.LORE));
        assertNull(hidden.get(DataComponents.ENCHANTMENT_GLINT_OVERRIDE));
        assertEquals(0x555555, mix.colour());

        ItemStack arrows = PotionFactory.dipArrows(hidden, 4);
        assertNull(arrows.get(DataComponents.LORE));
        assertEquals(5, PotionTags.crashSeconds(arrows));
        assertEquals("Mysterious Arrow", arrows.get(DataComponents.CUSTOM_NAME).getString());
    }

    @Test
    void dippedArrowsPreserveGlintAndScaleCrashAndLore() {
        ModConfig config = ModConfig.defaults();
        CauldronMix mix = new CauldronMix();
        mix.potions = 1;
        mix.flesh = 4; // 60s potion crash -> 15s arrow crash
        mix.effects.put(MobEffects.STRENGTH, new MobEffectInstance(MobEffects.STRENGTH, 3600, 0));
        mix.effects.put(MobEffects.NAUSEA, new MobEffectInstance(MobEffects.NAUSEA, 600, 0));

        ItemStack potion = PotionFactory.bottle(mix, config);
        assertEquals(60, PotionTags.crashSeconds(potion));

        ItemStack arrows = PotionFactory.dipArrows(potion, 8);
        assertEquals(8, arrows.getCount());
        assertEquals(15, PotionTags.crashSeconds(arrows));
        assertEquals(Boolean.TRUE, arrows.get(DataComponents.ENCHANTMENT_GLINT_OVERRIDE));
        ItemLore lore = arrows.get(DataComponents.LORE);
        assertNotNull(lore);
        assertTrue(lore.lines().get(0).getString().contains("15s"));
    }

    @Test
    void crashMergeNeverPausesActiveCrashAndCapsDuration() {
        ModAttachments.Crash active = new ModAttachments.Crash(
                List.of(MobEffects.SPEED), 0, 400, false);

        // Drinking another boosted potion during an active crash must NOT reset delay > 0
        ModAttachments.Crash afterDrink = CrashManager.mergeCrash(
                active, Set.of(MobEffects.STRENGTH), 3600, 400, true, false, 2400);
        assertEquals(0, afterDrink.delay(), "Active crash must not be paused by a new boosted potion");
        assertEquals(800, afterDrink.left());
        assertTrue(afterDrink.blind());
        assertTrue(afterDrink.boosted().contains(MobEffects.SPEED));
        assertTrue(afterDrink.boosted().contains(MobEffects.STRENGTH));

        // Cloud re-ticks should not endlessly stack duration
        ModAttachments.Crash afterCloud = CrashManager.mergeCrash(
                afterDrink, Set.of(MobEffects.SPEED), 600, 400, false, true, 2400);
        assertEquals(0, afterCloud.delay());
        assertEquals(800, afterCloud.left());

        // Stacking respects maxLeftTicks cap
        ModAttachments.Crash capped = CrashManager.mergeCrash(
                active, Set.of(MobEffects.STRENGTH), 100, 5000, false, false, 2400);
        assertEquals(2400, capped.left());
    }

    @Test
    void dynamicBrewingSupportsSplashLingeringAndNauseaExtension() {
        ModConfig config = ModConfig.defaults();
        ItemStack nausea = PotionFactory.makeNauseaPotion(Items.POTION, false, config);

        // Redstone extends Nausea
        assertTrue(PotionFactory.canBrewDynamic(nausea, new ItemStack(Items.REDSTONE), config));
        ItemStack extended = PotionFactory.brewDynamic(nausea, new ItemStack(Items.REDSTONE), config);
        assertTrue(PotionTags.isExtended(extended));
        assertFalse(PotionFactory.canBrewDynamic(extended, new ItemStack(Items.REDSTONE), config));

        // Gunpowder converts Potion -> Splash
        assertTrue(PotionFactory.canBrewDynamic(extended, new ItemStack(Items.GUNPOWDER), config));
        ItemStack splash = PotionFactory.brewDynamic(extended, new ItemStack(Items.GUNPOWDER), config);
        assertTrue(splash.is(Items.SPLASH_POTION));
        assertEquals("Splash Potion of Nausea", splash.get(DataComponents.CUSTOM_NAME).getString());

        // Dragon's Breath converts Splash -> Lingering without stacking "Lingering Splash"
        assertTrue(PotionFactory.canBrewDynamic(splash, new ItemStack(Items.DRAGON_BREATH), config));
        ItemStack lingering = PotionFactory.brewDynamic(splash, new ItemStack(Items.DRAGON_BREATH), config);
        assertTrue(lingering.is(Items.LINGERING_POTION));
        assertEquals("Lingering Potion of Nausea", lingering.get(DataComponents.CUSTOM_NAME).getString());

        // Anvil-renamed "Splash Boom" -> "Lingering Boom"
        ItemStack renamedSplash = splash.copy();
        renamedSplash.set(DataComponents.CUSTOM_NAME, Component.literal("Splash Boom"));
        ItemStack renamedLingering = PotionFactory.brewDynamic(
                renamedSplash, new ItemStack(Items.DRAGON_BREATH), config);
        assertEquals("Lingering Boom", renamedLingering.get(DataComponents.CUSTOM_NAME).getString());
    }

    @Test
    void savedCauldronRoundTripPreservesAllFlags() {
        CauldronMix mix = new CauldronMix();
        mix.potions = 2;
        mix.flesh = 3;
        mix.apples = 0;
        mix.glow = true;
        mix.hidden = true;
        mix.dipped = true;
        mix.effects.put(MobEffects.SPEED, new MobEffectInstance(MobEffects.SPEED, 1800, 1));

        GlobalPos pos = GlobalPos.of(Level.OVERWORLD, new BlockPos(10, 64, -20));
        ModAttachments.SavedCauldron saved = mix.toSaved(pos);
        CauldronMix restored = CauldronMix.fromSaved(saved);

        assertEquals(2, restored.potions);
        assertEquals(3, restored.flesh);
        assertTrue(restored.glow);
        assertTrue(restored.hidden);
        assertTrue(restored.dipped);
        assertFalse(restored.eye);
        assertFalse(restored.honey);
        assertEquals(1, restored.effects.size());
        assertEquals(1800, restored.effects.get(MobEffects.SPEED).getDuration());
    }

    @Test
    void allResourceJsonFilesAreValid() {
        String[] paths = {
                "assets/potion-mixer/lang/en_us.json",
                "data/potion-mixer/recipe/poisonous_potato.json",
                "data/potion-mixer/recipe/brewing/potion_awkward_poisonous_potato.json",
                "data/potion-mixer/recipe/brewing/splash_potion_awkward_poisonous_potato.json",
                "data/potion-mixer/recipe/brewing/lingering_potion_awkward_poisonous_potato.json",
                "data/potion-mixer/advancement/recipes/misc/poisonous_potato.json",
                "data/potion-mixer/advancement/mix_potion.json",
                "data/potion-mixer/advancement/dip_arrows.json",
                "data/potion-mixer/advancement/boost_potion.json",
                "data/potion-mixer/advancement/become_alchemist.json",
                "data/potion-mixer/advancement/golden_elixir.json",
                "data/potion-mixer/advancement/cure_crash.json",
                "fabric.mod.json",
                "potion-mixer.mixins.json"
        };
        ClassLoader cl = PotionMixer.class.getClassLoader();
        for (String path : paths) {
            try (InputStream is = cl.getResourceAsStream(path)) {
                assertNotNull(is, "Missing resource: " + path);
                JsonElement el = JsonParser.parseReader(new InputStreamReader(is, StandardCharsets.UTF_8));
                assertTrue(el.isJsonObject(), "Expected JSON object in: " + path);
            } catch (Exception e) {
                fail("Invalid JSON in " + path + ": " + e.getMessage());
            }
        }

        // Verify potion-mixer.mixins.json has no duplicate mixins and uses JAVA_25
        try (InputStream is = cl.getResourceAsStream("potion-mixer.mixins.json")) {
            JsonObject obj = JsonParser.parseReader(
                    new InputStreamReader(is, StandardCharsets.UTF_8)).getAsJsonObject();
            assertEquals("JAVA_25", obj.get("compatibilityLevel").getAsString());
            var mixins = obj.getAsJsonArray("mixins");
            Set<String> seen = new java.util.HashSet<>();
            for (JsonElement m : mixins) {
                assertTrue(seen.add(m.getAsString()), "Duplicate mixin entry: " + m.getAsString());
            }
        } catch (Exception e) {
            fail(e);
        }
    }

    @Test
    void allMixinsAuditAndApplyCleanly() {
        // Forces SpongePowered Mixin to load and transform every mixin target class,
        // failing immediately if any @Inject, @ModifyArg, or @Shadow descriptor is invalid.
        MixinEnvironment.getCurrentEnvironment().audit();
    }

    @Test
    void imbueRecipeMixinBlocksModPotionsEvenWithoutCustomName() {
        ImbueRecipe recipe = new ImbueRecipe(
                new Recipe.CommonInfo(true),
                new CraftingRecipe.CraftingBookInfo(CraftingBookCategory.MISC, ""),
                Ingredient.of(Items.LINGERING_POTION),
                Ingredient.of(Items.ARROW),
                new ItemStackTemplate(Items.TIPPED_ARROW, 8));

        // Vanilla lingering potion should still match ImbueRecipe
        ItemStack vanillaLingering = PotionContents.createItemStack(Items.LINGERING_POTION, Potions.SWIFTNESS);
        CraftingInput vanillaInput = gridWithCenter(vanillaLingering);
        assertTrue(recipe.matches(vanillaInput, null),
                "Vanilla lingering potions must still craft into tipped arrows");

        // Mod lingering potion must be blocked — even after clearing CUSTOM_NAME in an anvil
        ModConfig config = ModConfig.defaults();
        CauldronMix mix = new CauldronMix();
        mix.potions = 1;
        mix.effects.put(MobEffects.SPEED, new MobEffectInstance(MobEffects.SPEED, 3600, 0));
        mix.effects.put(MobEffects.NAUSEA, new MobEffectInstance(MobEffects.NAUSEA, 600, 0));
        ItemStack boosted = PotionFactory.bottle(mix, config);
        ItemStack splash = PotionFactory.brewDynamic(boosted, new ItemStack(Items.GUNPOWDER), config);
        ItemStack lingering = PotionFactory.brewDynamic(splash, new ItemStack(Items.DRAGON_BREATH), config);
        lingering.remove(DataComponents.CUSTOM_NAME);

        CraftingInput modInput = gridWithCenter(lingering);
        assertFalse(recipe.matches(modInput, null),
                "Mod lingering potions must be blocked by ImbueRecipeMixin even when renamed/cleared");
    }

    private static CraftingInput gridWithCenter(ItemStack center) {
        List<ItemStack> items = new java.util.ArrayList<>(9);
        for (int i = 0; i < 9; i++) {
            items.add(i == 4 ? center : new ItemStack(Items.ARROW));
        }
        return CraftingInput.of(3, 3, items);
    }
}
