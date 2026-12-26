package com.toppedarrow.potionmixer.mixin;

import com.toppedarrow.potionmixer.PotionMixer;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Awkward Potion + Poisonous Potato = Potion of Nausea
@Mixin(PotionBrewing.class)
public class BrewingMixin {
    private static boolean isAwkward(ItemStack stack) {
        PotionContents c = stack.get(DataComponents.POTION_CONTENTS);
        return stack.is(Items.POTION) && c != null && c.is(Potions.AWKWARD);
    }

    @Inject(method = "isIngredient", at = @At("HEAD"), cancellable = true)
    private void ingredient(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (stack.is(Items.POISONOUS_POTATO)) cir.setReturnValue(true);
    }

    @Inject(method = "hasMix", at = @At("HEAD"), cancellable = true)
    private void has(ItemStack input, ItemStack ingredient,
            CallbackInfoReturnable<Boolean> cir) {
        if (ingredient.is(Items.POISONOUS_POTATO) && isAwkward(input))
            cir.setReturnValue(true);
    }

    @Inject(method = "mix", at = @At("HEAD"), cancellable = true)
    private void brew(ItemStack ingredient, ItemStack input,
            CallbackInfoReturnable<ItemStack> cir) {
        if (ingredient.is(Items.POISONOUS_POTATO) && isAwkward(input))
            cir.setReturnValue(PotionMixer.makePotion("Potion of Nausea",
                    List.of(new MobEffectInstance(MobEffects.NAUSEA, 600, 0))));
    }
}
