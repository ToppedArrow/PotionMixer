package com.toppedarrow.potionmixer;

import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public class PotionMixer implements ModInitializer {
    public static final String MOD_ID = "potion-mixer";
    private static final int MAX_POTIONS = 3; // nausea is free

    private static class Mix {
        int potions;
        final Map<Holder<MobEffect>, MobEffectInstance> effects = new LinkedHashMap<>();
    }

    // Forgotten when the game or server restarts
    private final Map<GlobalPos, Mix> mixes = new HashMap<>();

    @Override
    public void onInitialize() {
        UseBlockCallback.EVENT.register(this::useBlock);
    }

    public static ItemStack makePotion(String name, List<MobEffectInstance> effects) {
        ItemStack stack = new ItemStack(Items.POTION);
        stack.set(DataComponents.POTION_CONTENTS, new PotionContents(
                Optional.empty(), Optional.empty(), effects, Optional.empty()));
        stack.set(DataComponents.CUSTOM_NAME,
                Component.literal(name).withStyle(s -> s.withItalic(false)));
        return stack;
    }

    private InteractionResult useBlock(Player player, Level world,
            InteractionHand hand, BlockHitResult hit) {
        if (world.isClientSide || player.isSpectator()) return InteractionResult.PASS;

        BlockPos pos = hit.getBlockPos();
        BlockState state = world.getBlockState(pos);
        GlobalPos key = GlobalPos.of(world.dimension(), pos.immutable());
        boolean empty = state.is(Blocks.CAULDRON);

        // Cauldron was emptied or broken: forget the old mix
        if (!state.is(Blocks.WATER_CAULDRON)) mixes.remove(key);
        if (!empty && !state.is(Blocks.WATER_CAULDRON)) return InteractionResult.PASS;

        Mix mix = mixes.get(key);
        ItemStack held = player.getItemInHand(hand);

        if (held.is(Items.GLASS_BOTTLE) && mix != null) {
            ItemStack result = makePotion("Mixed Potion",
                    new ArrayList<>(mix.effects.values()));
            player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, result));
            mixes.remove(key);
            world.setBlockAndUpdate(pos, Blocks.CAULDRON.defaultBlockState());
            world.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1, 1);
            return InteractionResult.SUCCESS_SERVER;
        }

        // Stop buckets from scooping up a mix as plain water
        if (held.is(Items.BUCKET) && mix != null) return InteractionResult.FAIL;

        if (!held.is(Items.POTION)) return InteractionResult.PASS;
        // Don't pour into a cauldron that holds ordinary water
        if (!empty && mix == null) return InteractionResult.PASS;

        PotionContents contents = held.get(DataComponents.POTION_CONTENTS);
        if (contents == null) return InteractionResult.PASS;
        List<MobEffectInstance> added = new ArrayList<>();
        contents.getAllEffects().forEach(added::add);
        if (added.isEmpty()) return InteractionResult.PASS; // water, awkward, etc.

        if (mix == null) mix = new Mix();
        boolean onlyNausea = added.stream()
                .allMatch(e -> e.getEffect().equals(MobEffects.NAUSEA));
        boolean changes = false;
        for (MobEffectInstance e : added) {
            MobEffectInstance old = mix.effects.get(e.getEffect());
            if (old == null || e.getAmplifier() > old.getAmplifier()
                    || e.getDuration() > old.getDuration()) changes = true;
        }
        if (!changes || (!onlyNausea && mix.potions >= MAX_POTIONS)) {
            player.displayClientMessage(Component.literal(
                    changes ? "The cauldron is full" : "That adds nothing"), true);
            return InteractionResult.FAIL;
        }

        for (MobEffectInstance e : added) {
            mix.effects.merge(e.getEffect(), e, (a, b) -> new MobEffectInstance(
                    a.getEffect(),
                    Math.max(a.getDuration(), b.getDuration()),
                    Math.max(a.getAmplifier(), b.getAmplifier())));
        }
        if (!onlyNausea) mix.potions++;
        mixes.put(key, mix);

        world.setBlockAndUpdate(pos, Blocks.WATER_CAULDRON.defaultBlockState()
                .setValue(LayeredCauldronBlock.LEVEL, Math.max(1, mix.potions)));
        world.playSound(null, pos, SoundEvents.BOTTLE_EMPTY, SoundSource.BLOCKS, 1, 1);
        player.setItemInHand(hand, ItemUtils.createFilledResult(
                held, player, new ItemStack(Items.GLASS_BOTTLE)));
        return InteractionResult.SUCCESS_SERVER;
    }
}
