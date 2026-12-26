package com.toppedarrow.potionmixer;

import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public class CauldronManager {
    private static final String LIQUID_ENTITY_TAG = "pm_liquid";
    private static final Transformation LIQUID_TRANSFORM = new Transformation(
            new Vector3f(-0.075f, 0.0f, 0.375f),
            new Quaternionf(-0.70710677f, 0.0f, 0.0f, 0.70710677f),
            new Vector3f(6.0f, 3.0f, 1.0f),
            new Quaternionf(0.0f, 0.0f, 0.0f, 1.0f));

    private record Layer(UUID id, int look) {}

    private final ModConfig config;
    private final AlchemistProgression progression;
    private final Map<GlobalPos, CauldronMix> mixes = new HashMap<>();
    private final Map<GlobalPos, Layer> layers = new HashMap<>();
    private final List<Entity> stale = new ArrayList<>();
    private boolean dirty;
    private int ticks;

    public CauldronManager(ModConfig config, AlchemistProgression progression) {
        this.config = config;
        this.progression = progression;
    }

    public boolean hasMix(Level level, BlockPos pos) {
        return mixes.containsKey(GlobalPos.of(level.dimension(), pos));
    }

    public CauldronMix getMix(Level level, BlockPos pos) {
        return mixes.get(GlobalPos.of(level.dimension(), pos));
    }

    private void putMix(GlobalPos key, CauldronMix mix) {
        mixes.put(key, mix);
        dirty = true;
    }

    private void removeMix(GlobalPos key) {
        if (mixes.remove(key) != null) {
            dirty = true;
        }
    }

    public void saveIfDirty(MinecraftServer server) {
        if (dirty) {
            save(server);
        }
    }

    public void save(MinecraftServer server) {
        List<ModAttachments.SavedCauldron> list = new ArrayList<>(mixes.size());
        mixes.forEach((pos, mix) -> list.add(mix.toSaved(pos)));
        server.overworld().setAttached(ModAttachments.CAULDRONS, list);
        dirty = false;
    }

    public void load(MinecraftServer server) {
        mixes.clear();
        layers.clear();
        stale.clear();
        ticks = 0;
        dirty = false;
        List<ModAttachments.SavedCauldron> list = server.overworld().getAttached(ModAttachments.CAULDRONS);
        if (list == null) return;
        for (ModAttachments.SavedCauldron saved : list) {
            mixes.put(saved.pos(), CauldronMix.fromSaved(saved));
        }
    }

    public void onEntityLoad(Entity entity) {
        if (entity.entityTags().contains(LIQUID_ENTITY_TAG)
                && layers.values().stream().noneMatch(layer -> layer.id().equals(entity.getUUID()))) {
            stale.add(entity);
        }
    }

    public void tick(MinecraftServer server) {
        pruneAndSyncLayers(server);
        if (config.cauldronParticles && ++ticks % 8 == 0) {
            spawnParticles(server);
        }
        saveIfDirty(server);
    }

    private void pruneAndSyncLayers(MinecraftServer server) {
        if (!stale.isEmpty()) {
            stale.forEach(Entity::discard);
            stale.clear();
        }

        // Prune broken or emptied cauldrons immediately every tick so there is no resurrection window.
        mixes.entrySet().removeIf(entry -> {
            ServerLevel level = server.getLevel(entry.getKey().dimension());
            if (level == null) {
                dirty = true;
                return true;
            }
            BlockPos pos = entry.getKey().pos();
            if (!level.isLoaded(pos)) return false;
            if (!level.getBlockState(pos).is(Blocks.WATER_CAULDRON)) {
                dirty = true;
                return true;
            }
            return false;
        });

        // Remove display layers whose mix is gone or disabled by config.
        layers.entrySet().removeIf(entry -> {
            ServerLevel level = server.getLevel(entry.getKey().dimension());
            if (level == null) return true;
            BlockPos pos = entry.getKey().pos();
            if (config.cauldronLiquidDisplay && mixes.containsKey(entry.getKey())
                    && (!level.isLoaded(pos)
                            || level.getBlockState(pos).is(Blocks.WATER_CAULDRON))) {
                return false;
            }
            Entity old = level.getEntity(entry.getValue().id());
            if (old != null) old.discard();
            return true;
        });

        if (!config.cauldronLiquidDisplay) return;

        mixes.forEach((key, mix) -> {
            ServerLevel level = server.getLevel(key.dimension());
            BlockPos pos = key.pos();
            if (level == null || !level.isLoaded(pos)
                    || !level.areEntitiesLoaded(ChunkPos.pack(pos))) {
                return;
            }
            BlockState state = level.getBlockState(pos);
            if (!state.is(Blocks.WATER_CAULDRON)) return;
            int water = state.getValue(LayeredCauldronBlock.LEVEL);
            int colour = mix.colour();
            int look = colour * 4 + water;
            Layer layer = layers.get(key);
            Entity old = layer == null ? null : level.getEntity(layer.id());
            if (old != null && layer.look() == look) return;
            if (old != null) old.discard();
            spawnLayer(level, key, colour, water, look);
        });
    }

    private void spawnLayer(ServerLevel level, GlobalPos key, int colour, int water, int look) {
        Display.TextDisplay display = new Display.TextDisplay(EntityTypes.TEXT_DISPLAY, level);
        display.setTransformation(LIQUID_TRANSFORM);
        display.setText(Component.literal(" "));
        display.setBackgroundColor(0xE0000000 | colour);
        display.setBillboardConstraints(Display.BillboardConstraints.FIXED);
        BlockPos pos = key.pos();
        display.setPos(pos.getX() + 0.5,
                pos.getY() + (6 + 3 * water) / 16.0 + 0.005,
                pos.getZ() + 0.5);
        display.addTag(LIQUID_ENTITY_TAG);
        // Remember it first so ENTITY_LOAD recognizes it as ours.
        layers.put(key, new Layer(display.getUUID(), look));
        level.addFreshEntity(display);
    }

    private void spawnParticles(MinecraftServer server) {
        mixes.forEach((key, mix) -> {
            ServerLevel level = server.getLevel(key.dimension());
            BlockPos pos = key.pos();
            if (level == null || !level.isLoaded(pos)) return;
            if (!level.getBlockState(pos).is(Blocks.WATER_CAULDRON)) return;

            puff(level, pos, new DustParticleOptions(mix.colour(), 1.0f), 3);
            if (mix.hidden) {
                // Hidden cauldrons should not leak glowstone, rotten flesh, or nausea particles.
                return;
            }
            if (mix.glow) puff(level, pos, ParticleTypes.WAX_ON, 2);
            if (mix.flesh > 0) puff(level, pos, ParticleTypes.BUBBLE_POP, mix.flesh * 2);
            if (mix.effects.containsKey(MobEffects.NAUSEA)) {
                puff(level, pos, ParticleTypes.SNEEZE, 1);
            }
        });
    }

    private static void puff(ServerLevel level, BlockPos pos, ParticleOptions particle, int count) {
        level.sendParticles(particle, pos.getX() + 0.5, pos.getY() + 1.05,
                pos.getZ() + 0.5, count, 0.2, 0.1, 0.2, 0.01);
    }

    private static void inspectEffects(Player player, Iterable<MobEffectInstance> effects) {
        for (MobEffectInstance effect : effects) {
            ModText.chat(player, ModText.formatInspectLine(effect));
        }
    }

    public InteractionResult useBlock(Player player, Level world,
            InteractionHand hand, BlockHitResult hit) {
        if (world.isClientSide() || player.isSpectator()) {
            return InteractionResult.PASS;
        }

        BlockPos pos = hit.getBlockPos();
        BlockState state = world.getBlockState(pos);
        GlobalPos key = GlobalPos.of(world.dimension(), pos.immutable());
        boolean empty = state.is(Blocks.CAULDRON);

        if (!state.is(Blocks.WATER_CAULDRON)) {
            removeMix(key);
        }
        if (!empty && !state.is(Blocks.WATER_CAULDRON)) {
            return InteractionResult.PASS;
        }

        CauldronMix mix = mixes.get(key);
        ItemStack held = player.getItemInHand(hand);
        boolean alchemist = progression.hasAlchemist(player, config);

        // 1. Alchemist inspection: sneak + empty main hand
        if (hand == InteractionHand.MAIN_HAND && held.isEmpty()
                && player.isShiftKeyDown() && alchemist) {
            if (mix != null) {
                inspectCauldron(player, mix);
                return InteractionResult.SUCCESS_SERVER;
            }
            ItemStack other = player.getOffhandItem();
            if (empty && inspectHeldPotion(player, other)) {
                return InteractionResult.SUCCESS_SERVER;
            }
        }

        // 2. Empty/dump a mixed cauldron intentionally: sneak + empty bucket or sponge
        if (mix != null && player.isShiftKeyDown()
                && (held.is(Items.BUCKET) || held.is(Items.SPONGE))) {
            removeMix(key);
            world.setBlockAndUpdate(pos, Blocks.CAULDRON.defaultBlockState());
            world.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1.0f, 0.8f);
            world.gameEvent(player, GameEvent.FLUID_PICKUP, pos);
            player.awardStat(Stats.USE_CAULDRON);
            ModText.actionBar(player, ModText.tr(
                    "message.potion-mixer.cauldron_emptied", "Emptied the cauldron"));
            return InteractionResult.SUCCESS_SERVER;
        }

        // 3. Dip arrows: each water level coats arrowsPerCauldronLevel arrows
        if (held.is(Items.ARROW) && mix != null) {
            if (mix.isUnfinished(config)) {
                ModText.actionBar(player, ModText.tr(
                        "message.potion-mixer.unfinished", "The mixture isn't finished"));
                return InteractionResult.FAIL;
            }
            int water = state.getValue(LayeredCauldronBlock.LEVEL);
            int perLevel = config.arrowsPerCauldronLevel;
            int count = Math.min(held.getCount(), water * perLevel);
            ItemStack sourcePotion = mix.isCuringComplete()
                    ? PotionFactory.makeCurePotion()
                    : PotionFactory.bottle(mix, config);
            ItemStack arrows = PotionFactory.dipArrows(sourcePotion, count);
            held.consume(count, player);
            if (!player.getInventory().add(arrows)) {
                player.drop(arrows, false, Prediction.SERVER_ONLY);
            }

            int usedLevels = (count + perLevel - 1) / perLevel;
            int left = water - usedLevels;
            if (left > 0) {
                mix.dipped = true;
                dirty = true;
                world.setBlockAndUpdate(pos, Blocks.WATER_CAULDRON.defaultBlockState()
                        .setValue(LayeredCauldronBlock.LEVEL, left));
            } else {
                removeMix(key);
                world.setBlockAndUpdate(pos, Blocks.CAULDRON.defaultBlockState());
            }
            world.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1.0f, 1.3f);
            world.gameEvent(player, GameEvent.FLUID_PICKUP, pos);
            player.awardStat(Stats.USE_CAULDRON);
            if (player instanceof ServerPlayer sp) {
                AlchemistProgression.awardAdvancement(sp, "dip_arrows");
            }
            return InteractionResult.SUCCESS_SERVER;
        }

        // After dipping arrows, only more arrows (or sneak-dumping above) can interact
        if (mix != null && mix.dipped && !held.isEmpty()) {
            ModText.actionBar(player, ModText.tr(
                    "message.potion-mixer.already_dipped",
                    "Only arrows can use what's left in this cauldron"));
            return InteractionResult.FAIL;
        }

        // 4. Bottle a mix
        if (held.is(Items.GLASS_BOTTLE) && mix != null) {
            if (mix.apples > 0 && mix.apples < config.goldenApplesForElixir) {
                ModText.actionBar(player, ModText.tr(
                        "message.potion-mixer.needs_apples",
                        "It needs %s more golden apples",
                        config.goldenApplesForElixir - mix.apples));
                return InteractionResult.FAIL;
            }
            if (mix.isCuring() && !mix.isCuringComplete()) {
                ModText.actionBar(player, mix.eye
                        ? ModText.tr("message.potion-mixer.needs_honey", "It needs a honey bottle")
                        : ModText.tr("message.potion-mixer.needs_eye", "It needs a fermented spider eye"));
                return InteractionResult.FAIL;
            }
            boolean wasCuring = mix.isCuring();
            boolean wasBoosted = !wasCuring && mix.isBoosted();
            boolean wasElixir = !wasCuring && mix.isElixir();

            ItemStack result = wasCuring
                    ? PotionFactory.makeCurePotion()
                    : PotionFactory.bottle(mix, config);
            player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, result));
            removeMix(key);
            world.setBlockAndUpdate(pos, Blocks.CAULDRON.defaultBlockState());
            world.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1.0f, 1.0f);
            world.gameEvent(player, GameEvent.FLUID_PICKUP, pos);
            player.awardStat(Stats.USE_CAULDRON);

            if (player instanceof ServerPlayer sp) {
                if (!wasCuring) {
                    AlchemistProgression.awardAdvancement(sp, "mix_potion");
                }
                if (wasBoosted) {
                    AlchemistProgression.awardAdvancement(sp, "boost_potion");
                }
                if (wasElixir) {
                    AlchemistProgression.awardAdvancement(sp, "golden_elixir");
                }
            }
            return InteractionResult.SUCCESS_SERVER;
        }

        // 5. Rotten flesh: extends crash on boosted mixtures
        if (held.is(Items.ROTTEN_FLESH) && mix != null) {
            if (!mix.isBoosted()) {
                ModText.actionBar(player, ModText.tr(
                        "message.potion-mixer.flesh_needs_boost",
                        "Add Nausea and a beneficial effect first"));
                return InteractionResult.FAIL;
            }
            if (mix.flesh >= config.maxRottenFlesh) {
                ModText.actionBar(player, ModText.tr(
                        "message.potion-mixer.flesh_max", "It can't get any worse"));
                return InteractionResult.FAIL;
            }
            mix.flesh++;
            dirty = true;
            consumeWithAlchemistChance(held, player, world, alchemist);
            world.playSound(null, pos, SoundEvents.BOTTLE_EMPTY, SoundSource.BLOCKS, 1.0f, 0.5f);
            world.gameEvent(player, GameEvent.FLUID_PLACE, pos);
            player.awardStat(Stats.USE_CAULDRON);
            return InteractionResult.SUCCESS_SERVER;
        }

        // 6. Crash Cure ingredients (Fermented Spider Eye + Honey Bottle)
        boolean isEye = held.is(Items.FERMENTED_SPIDER_EYE);
        boolean isHoney = held.is(Items.HONEY_BOTTLE);
        boolean curing = mix != null && mix.isCuring();
        if (isEye || isHoney) {
            if (empty || curing) {
                if (!alchemist) {
                    ModText.actionBar(player, ModText.tr(
                            "message.potion-mixer.alchemist_only",
                            "Only an Alchemist knows how to brew this"));
                    return InteractionResult.FAIL;
                }
                if (mix == null) mix = new CauldronMix();
                if (isEye ? mix.eye : mix.honey) {
                    ModText.actionBar(player, ModText.tr(
                            "message.potion-mixer.already_added", "That has already been added"));
                    return InteractionResult.FAIL;
                }
                if (isEye) {
                    mix.eye = true;
                    held.consume(1, player);
                } else {
                    mix.honey = true;
                    player.setItemInHand(hand, ItemUtils.createFilledResult(
                            held, player, new ItemStack(Items.GLASS_BOTTLE)));
                }
                putMix(key, mix);
                world.setBlockAndUpdate(pos, Blocks.WATER_CAULDRON.defaultBlockState()
                        .setValue(LayeredCauldronBlock.LEVEL, 1));
                world.playSound(null, pos, SoundEvents.BOTTLE_EMPTY, SoundSource.BLOCKS, 1.0f, 1.0f);
                world.gameEvent(player, GameEvent.FLUID_PLACE, pos);
                player.awardStat(Stats.USE_CAULDRON);
                return InteractionResult.SUCCESS_SERVER;
            } else if (mix != null) {
                ModText.actionBar(player, ModText.tr(
                        "message.potion-mixer.cannot_add_here",
                        "You can't add that to this mixture"));
                return InteractionResult.FAIL;
            }
        }
        if (curing && (held.is(Items.POTION) || held.is(Items.SPLASH_POTION)
                || held.is(Items.GLOWSTONE_DUST) || held.is(Items.INK_SAC)
                || held.is(Items.GOLDEN_APPLE))) {
            ModText.actionBar(player, ModText.tr(
                    "message.potion-mixer.cannot_add_here",
                    "You can't add that to this mixture"));
            return InteractionResult.FAIL;
        }

        // 7. Golden Elixir (full plain water cauldron + 8 golden apples)
        boolean fullWater = state.is(Blocks.WATER_CAULDRON)
                && state.getValue(LayeredCauldronBlock.LEVEL) == 3;
        if (held.is(Items.GOLDEN_APPLE)) {
            if (mix == null ? fullWater : mix.apples > 0) {
                if (!alchemist) {
                    ModText.actionBar(player, ModText.tr(
                            "message.potion-mixer.alchemist_only",
                            "Only an Alchemist knows how to brew this"));
                    return InteractionResult.FAIL;
                }
                if (mix == null) mix = new CauldronMix();
                if (mix.apples >= config.goldenApplesForElixir) {
                    ModText.actionBar(player, ModText.tr(
                            "message.potion-mixer.apples_full",
                            "The golden elixir is ready to bottle"));
                    return InteractionResult.FAIL;
                }
                mix.apples++;
                held.consume(1, player);
                putMix(key, mix);
                world.playSound(null, pos, SoundEvents.BOTTLE_EMPTY, SoundSource.BLOCKS, 1.0f, 1.5f);
                world.gameEvent(player, GameEvent.FLUID_PLACE, pos);
                player.awardStat(Stats.USE_CAULDRON);
                ModText.actionBar(player, ModText.tr(
                        "message.potion-mixer.apples_progress",
                        "Golden apples: %s/%s",
                        mix.apples, config.goldenApplesForElixir));
                return InteractionResult.SUCCESS_SERVER;
            }
            if (mix != null || state.is(Blocks.WATER_CAULDRON)) {
                ModText.actionBar(player, ModText.tr(
                        "message.potion-mixer.apples_need_full_water",
                        "Golden apples require a full cauldron of plain water"));
                return InteractionResult.FAIL;
            }
        }
        // Nothing else can be added to a golden apple brew except Nausea (and optional Ink Sac / Rotten Flesh)
        if (mix != null && mix.apples > 0 && (held.is(Items.GLOWSTONE_DUST)
                || ((held.is(Items.POTION) || held.is(Items.SPLASH_POTION))
                        && !PotionFactory.isNauseaOnly(held)))) {
            ModText.actionBar(player, ModText.tr(
                    "message.potion-mixer.cannot_add_here",
                    "You can't add that to this mixture"));
            return InteractionResult.FAIL;
        }

        // 8. Glowstone Dust: strengthens level I scalable effects to II
        if (held.is(Items.GLOWSTONE_DUST) && mix != null) {
            if (mix.glow) {
                ModText.actionBar(player, ModText.tr(
                        "message.potion-mixer.already_strengthened", "Already strengthened"));
                return InteractionResult.FAIL;
            }
            if (!mix.canStrengthen()) {
                ModText.actionBar(player, ModText.tr(
                        "message.potion-mixer.nothing_to_strengthen",
                        "Nothing in this cauldron can be strengthened"));
                return InteractionResult.FAIL;
            }
            mix.glow = true;
            dirty = true;
            consumeWithAlchemistChance(held, player, world, alchemist);
            world.playSound(null, pos, SoundEvents.BOTTLE_EMPTY, SoundSource.BLOCKS, 1.0f, 1.5f);
            world.gameEvent(player, GameEvent.FLUID_PLACE, pos);
            player.awardStat(Stats.USE_CAULDRON);
            return InteractionResult.SUCCESS_SERVER;
        }

        // 9. Ink Sac: hides potion color and tooltip
        if (held.is(Items.INK_SAC) && mix != null) {
            if (!alchemist) {
                ModText.actionBar(player, ModText.tr(
                        "message.potion-mixer.alchemist_only",
                        "Only an Alchemist knows how to brew this"));
                return InteractionResult.FAIL;
            }
            if (mix.hidden) {
                ModText.actionBar(player, ModText.tr(
                        "message.potion-mixer.already_hidden", "The mixture is already murky"));
                return InteractionResult.FAIL;
            }
            mix.hidden = true;
            dirty = true;
            held.consume(1, player);
            world.playSound(null, pos, SoundEvents.BOTTLE_EMPTY, SoundSource.BLOCKS, 1.0f, 0.8f);
            world.gameEvent(player, GameEvent.FLUID_PLACE, pos);
            player.awardStat(Stats.USE_CAULDRON);
            ModText.actionBar(player, ModText.tr(
                    "message.potion-mixer.turned_murky", "The mixture turns murky"));
            return InteractionResult.SUCCESS_SERVER;
        }

        // 10. Pouring Potions / Splash Potions
        if (held.is(Items.POTION) || held.is(Items.SPLASH_POTION)) {
            PotionContents contents = held.get(DataComponents.POTION_CONTENTS);
            List<MobEffectInstance> added = new ArrayList<>();
            if (contents != null) {
                contents.getAllEffects().forEach(added::add);
            }

            if (added.isEmpty()) {
                // Water/awkward/mundane bottle on a mixed cauldron MUST be blocked so it
                // can't raise the water level and duplicate tipped arrows!
                if (mix != null) {
                    ModText.actionBar(player, ModText.tr(
                            "message.potion-mixer.cannot_dilute",
                            "You can't dilute a potion mixture"));
                    return InteractionResult.FAIL;
                }
                return InteractionResult.PASS;
            }

            // Don't pour into a cauldron that holds ordinary water
            if (!empty && mix == null) {
                ModText.actionBar(player, ModText.tr(
                        "message.potion-mixer.needs_empty_cauldron",
                        "Pour potions into an empty cauldron"));
                return InteractionResult.FAIL;
            }

            if (PotionTags.cannotReMix(held, config)) {
                ModText.actionBar(player, ModText.tr(
                        "message.potion-mixer.cannot_remix",
                        "That potion can't be mixed again"));
                return InteractionResult.FAIL;
            }

            boolean isNew = (mix == null);
            CauldronMix target = isNew ? new CauldronMix() : mix;
            boolean onlyNausea = added.stream()
                    .allMatch(e -> e.getEffect().equals(MobEffects.NAUSEA));
            boolean changes = false;
            for (MobEffectInstance e : added) {
                MobEffectInstance old = target.effects.get(e.getEffect());
                if (old == null || e.getAmplifier() > old.getAmplifier()
                        || e.getDuration() > old.getDuration()) {
                    changes = true;
                }
            }
            if (!changes || (!onlyNausea && target.potions >= config.maxPotionsPerCauldron)) {
                ModText.actionBar(player, changes
                        ? ModText.tr("message.potion-mixer.cauldron_full", "The cauldron is full")
                        : ModText.tr("message.potion-mixer.adds_nothing", "That adds nothing"));
                return InteractionResult.FAIL;
            }

            for (MobEffectInstance e : added) {
                target.effects.merge(e.getEffect(), e, (a, b) -> new MobEffectInstance(
                        a.getEffect(),
                        Math.max(a.getDuration(), b.getDuration()),
                        Math.max(a.getAmplifier(), b.getAmplifier())));
            }
            if (!onlyNausea) {
                target.potions++;
            }
            putMix(key, target);

            int level = target.apples > 0 ? 3 : Math.min(3, Math.max(1, target.potions));
            world.setBlockAndUpdate(pos, Blocks.WATER_CAULDRON.defaultBlockState()
                    .setValue(LayeredCauldronBlock.LEVEL, level));
            world.playSound(null, pos, SoundEvents.BOTTLE_EMPTY, SoundSource.BLOCKS, 1.0f, 1.0f);
            world.gameEvent(player, GameEvent.FLUID_PLACE, pos);
            player.awardStat(Stats.USE_CAULDRON);
            player.setItemInHand(hand, ItemUtils.createFilledResult(
                    held, player, new ItemStack(Items.GLASS_BOTTLE)));
            return InteractionResult.SUCCESS_SERVER;
        }

        // 11. Protect mixed cauldrons from all remaining vanilla water-cauldron interactions
        // (empty/water/lava/powder-snow buckets, leather armor, banners, shulker boxes, etc.)
        if (mix != null && !held.isEmpty()) {
            if (held.is(Items.BUCKET)) {
                ModText.actionBar(player, ModText.tr(
                        "message.potion-mixer.sneak_bucket_hint",
                        "Sneak with a bucket to dump this cauldron"));
                return InteractionResult.FAIL;
            }
            if (isVanillaCauldronModifier(held)) {
                ModText.actionBar(player, ModText.tr(
                        "message.potion-mixer.cannot_alter",
                        "You can't use that on a potion mixture"));
                return InteractionResult.FAIL;
            }
        }

        return InteractionResult.PASS;
    }

    private void inspectCauldron(Player player, CauldronMix mix) {
        if (!mix.isCuring() && !mix.isElixir()) {
            ModText.chat(player, ModText.tr("message.potion-mixer.inspect.potions",
                    "Potions: %s/%s", mix.potions, config.maxPotionsPerCauldron));
        }
        if (mix.apples > 0) {
            ModText.chat(player, ModText.tr("message.potion-mixer.inspect.apples",
                    "Golden apples: %s/%s", mix.apples, config.goldenApplesForElixir));
        }
        inspectEffects(player, mix.effects.values());
        if (mix.eye) {
            ModText.chat(player, ModText.tr("message.potion-mixer.inspect.eye",
                    "Fermented spider eye"));
        }
        if (mix.honey) {
            ModText.chat(player, ModText.tr("message.potion-mixer.inspect.honey", "Honey"));
        }
        if (mix.glow) {
            ModText.chat(player, ModText.tr("message.potion-mixer.inspect.glow",
                    "Glowstone added"));
        }
        if (mix.hidden) {
            ModText.chat(player, ModText.tr("message.potion-mixer.inspect.hidden",
                    "Hidden with ink"));
        }
        if (mix.isBoosted()) {
            int crash = config.crashSecondsForFlesh(mix.flesh);
            ModText.chat(player, mix.isElixir()
                    ? ModText.tr("message.potion-mixer.inspect.crash_blind",
                            "Crash: %ss (Nausea & Blindness)", crash)
                    : ModText.tr("message.potion-mixer.inspect.crash",
                            "Crash: %ss", crash));
        }
    }

    private boolean inspectHeldPotion(Player player, ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (PotionTags.isCure(stack)) {
            ModText.chat(player, ModText.tr("message.potion-mixer.inspect.cure",
                    "Crash Cure (clears an active crash)"));
            return true;
        }
        PotionContents inside = stack.get(DataComponents.POTION_CONTENTS);
        if (inside == null) return false;
        boolean hasAny = false;
        for (MobEffectInstance effect : inside.getAllEffects()) {
            ModText.chat(player, ModText.formatInspectLine(effect));
            hasAny = true;
        }
        int crash = PotionTags.crashSeconds(stack);
        if (crash > 0) {
            ModText.chat(player, PotionTags.isBlind(stack)
                    ? ModText.tr("message.potion-mixer.inspect.crash_blind",
                            "Crash: %ss (Nausea & Blindness)", crash)
                    : ModText.tr("message.potion-mixer.inspect.crash",
                            "Crash: %ss", crash));
            hasAny = true;
        }
        if (!hasAny) {
            ModText.chat(player, ModText.tr("message.potion-mixer.inspect.empty",
                    "No active effects"));
        }
        return true;
    }

    private void consumeWithAlchemistChance(ItemStack held, Player player, Level world, boolean alchemist) {
        if (!alchemist || world.getRandom().nextDouble() >= config.alchemistSaveIngredientChance) {
            held.consume(1, player);
        }
    }

    private static boolean isVanillaCauldronModifier(ItemStack stack) {
        if (stack.is(Items.WATER_BUCKET)
                || stack.is(Items.LAVA_BUCKET)
                || stack.is(Items.POWDER_SNOW_BUCKET)
                || stack.is(Items.POTION)) {
            return true;
        }
        if (stack.has(DataComponents.DYED_COLOR)
                || stack.has(DataComponents.BANNER_PATTERNS)) {
            return true;
        }
        // Colored shulker boxes can be washed in water cauldrons
        return stack.getItem() instanceof net.minecraft.world.item.BlockItem blockItem
                && blockItem.getBlock() instanceof net.minecraft.world.level.block.ShulkerBoxBlock;
    }
}
