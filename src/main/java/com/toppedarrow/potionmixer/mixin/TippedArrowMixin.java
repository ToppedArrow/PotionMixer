package com.toppedarrow.potionmixer.mixin;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.TippedArrowRecipe;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// The mod's potions can't be crafted into arrows: dip them in a cauldron
@Mixin(TippedArrowRecipe.class)
public class TippedArrowMixin {
    @Inject(method = "matches(Lnet/minecraft/world/item/crafting/CraftingInput;Lnet/minecraft/world/level/Level;)Z",
            at = @At("HEAD"), cancellable = true)
    private void block(CraftingInput input, Level level,
            CallbackInfoReturnable<Boolean> cir) {
        if (input.width() != 3 || input.height() != 3) return;
        ItemStack potion = input.getItem(1, 1);
        PotionContents contents = potion.get(DataComponents.POTION_CONTENTS);
        if (contents != null && contents.potion().isEmpty()
                && potion.get(DataComponents.CUSTOM_NAME) != null)
            cir.setReturnValue(false);
    }
}
