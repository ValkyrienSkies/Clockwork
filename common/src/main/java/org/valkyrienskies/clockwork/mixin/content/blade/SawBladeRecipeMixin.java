package org.valkyrienskies.clockwork.mixin.content.blade;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.kinetics.saw.CuttingRecipe;
import com.simibubi.create.content.kinetics.saw.SawBlockEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.valkyrienskies.clockwork.content.contraptions.propeller.blades.item.CuttingBladeRecipe;

import java.util.List;

@Mixin(value = SawBlockEntity.class)
public abstract class SawBladeRecipeMixin {
    @WrapOperation(method = "applyRecipe", at = @At(value = "INVOKE", target = "Lcom/simibubi/create/content/kinetics/saw/CuttingRecipe;rollResults()Ljava/util/List;"), remap = false)
    private List<ItemStack> vs_clockwork$applyBladeRecipe(CuttingRecipe recipe, Operation<List<ItemStack>> original, @Local(ordinal = 0) ItemStack input) {
        if (recipe instanceof CuttingBladeRecipe bladeRecipe) {
            return bladeRecipe.cutBlade(input);
        } else {
            return original.call(recipe);
        }
    }
}
