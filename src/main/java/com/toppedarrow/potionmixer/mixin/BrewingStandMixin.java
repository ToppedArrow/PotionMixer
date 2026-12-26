package com.toppedarrow.potionmixer.mixin;

import com.toppedarrow.potionmixer.ModConfig;
import com.toppedarrow.potionmixer.PotionFactory;
import com.toppedarrow.potionmixer.PotionMixer;
import com.toppedarrow.potionmixer.PotionTags;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Supports dynamic brewing conversions for mod potions:
// - Gunpowder: Potion -> Splash Potion
// - Dragon's Breath: Splash Potion -> Lingering Potion
// - Redstone: Potion of Nausea -> Extended Potion of Nausea
@Mixin(BrewingStandBlockEntity.class)
public abstract class BrewingStandMixin {
    @Shadow
    private NonNullList<ItemStack> items;

    @Inject(method = "isBrewable", at = @At("RETURN"), cancellable = true)
    private static void checkModBrewable(ServerLevel level, BrewingStandBlockEntity blockEntity,
            CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) return;
        NonNullList<ItemStack> slots = ((BrewingStandMixin) (Object) blockEntity).items;
        ItemStack reagent = slots.get(3);
        if (reagent.isEmpty()) return;
        for (int i = 0; i < 3; i++) {
            if (PotionFactory.canBrewDynamic(slots.get(i), reagent, PotionMixer.config())) {
                cir.setReturnValue(true);
                return;
            }
        }
    }

    @Inject(
            method = "doBrew",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;shrink(I)V"))
    private static void brewModPotions(ServerLevel level, BlockPos pos,
            BrewingStandBlockEntity blockEntity, CallbackInfo ci) {
        NonNullList<ItemStack> slots = ((BrewingStandMixin) (Object) blockEntity).items;
        ItemStack reagent = slots.get(3);
        if (reagent.isEmpty()) return;
        ModConfig config = PotionMixer.config();
        for (int i = 0; i < 3; i++) {
            ItemStack input = slots.get(i);
            if (PotionFactory.canBrewDynamic(input, reagent, config)) {
                slots.set(i, PotionFactory.brewDynamic(input, reagent, config));
            } else if (reagent.is(Items.POISONOUS_POTATO)
                    && config.nauseaDurationTicks != 600
                    && PotionTags.isNauseaBrew(input)
                    && !PotionTags.isExtended(input)) {
                // Honor custom nauseaDurationTicks from config for JSON-brewed Nausea potions.
                input.set(DataComponents.POTION_CONTENTS, new PotionContents(
                        Optional.empty(),
                        Optional.empty(),
                        List.of(new MobEffectInstance(MobEffects.NAUSEA, config.nauseaDurationTicks, 0)),
                        Optional.empty()));
            }
        }
    }
}
