package org.valkyrienskies.clockwork.content.contraptions.propeller.blades.item

import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.Entity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.SwordItem
import net.minecraft.world.item.Tier
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.Level

class BladeItem(tier: Tier, attackDamageModifier: Int, attackSpeedModifier: Float, properties: Properties) : SwordItem(tier, attackDamageModifier, attackSpeedModifier, properties) {

    override fun appendHoverText(stack: ItemStack, level: Level?, lines: MutableList<Component>, flag: TooltipFlag) {
        super.appendHoverText(stack, level, lines, flag)
        lines.add(Component.translatable("item.vs_clockwork.propeller_blade.length", length(stack)).withStyle(ChatFormatting.GRAY))
    }

    override fun inventoryTick(stack: ItemStack, level: Level, entity: Entity, slotId: Int, isSelected: Boolean) {
        // TODO: replace this with something better
        if (stack.orCreateTag.getDouble("BladeLength") == 0.0) stack.tag!!.putDouble("BladeLength",1.0)

        super.inventoryTick(stack, level, entity, slotId, isSelected)
    }

    override fun getDefaultInstance(): ItemStack {
        val instance = super.getDefaultInstance()
        instance.orCreateTag.putDouble("BladeLength",1.0)
        return instance
    }

    companion object {
        fun length(stack: ItemStack): Double {
            val length = stack.tag?.getDouble("BladeLength") ?: 0.0
            return if (length == 0.0) 1.0 else length
        }
    }
}
