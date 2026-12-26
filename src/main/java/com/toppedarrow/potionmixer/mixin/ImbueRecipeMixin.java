package com.toppedarrow.potionmixer.mixin;

import com.toppedarrow.potionmixer.PotionTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.ImbueRecipe;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Mod lingering potions can't be crafted into tipped arrows via ImbueRecipe:
// dip arrows in a cauldron instead (immune to anvil-rename bypasses).
@Mixin(ImbueRecipe.class)
public class ImbueRecipeMixin {
    @Inject(
            method = "matches(Lnet/minecraft/world/item/crafting/CraftingInput;Lnet/minecraft/world/level/Level;)Z",
            at = @At("HEAD"),
            cancellable = true)
    private void blockModPotions(CraftingInput input, Level level,
            CallbackInfoReturnable<Boolean> cir) {
        if (input.width() != 3 || input.height() != 3) return;
        ItemStack center = input.getItem(1, 1);
        if (PotionTags.isModPotion(center)) {
            cir.setReturnValue(false);
        }
    }
}
