package org.valkyrienskies.clockwork.content.contraptions.propeller.blades.item

import com.simibubi.create.content.kinetics.saw.CuttingRecipe
import com.simibubi.create.content.processing.recipe.ProcessingRecipeBuilder
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.crafting.RecipeSerializer
import org.valkyrienskies.clockwork.ClockworkRecipes

class CuttingBladeRecipe(params: ProcessingRecipeBuilder.ProcessingRecipeParams) : CuttingRecipe(params) {
    // Keep Create's cutting type for the saw and JEI, but sync our serializer to clients.
    override fun getSerializer(): RecipeSerializer<*> = ClockworkRecipes.ClockworkRecipeTypes.BLADE_CUTTING.getSerializer()

    fun cutBlade(input: ItemStack): List<ItemStack> {
        val half = BladeItem.length(input) / 2
        if (half < 0.25) return listOf(input.copyWithCount(1))

        // Only one half inherits enchantments and other custom data.
        val original = input.copyWithCount(1)
        val offcut = ItemStack(input.item)
        offcut.damageValue = input.damageValue
        original.orCreateTag.putDouble("BladeLength", half)
        offcut.orCreateTag.putDouble("BladeLength", half)
        return listOf(original, offcut)
    }
}
