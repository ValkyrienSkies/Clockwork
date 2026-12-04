package org.valkyrienskies.clockwork.content.adventure.fauna.spider

import com.simibubi.create.AllTags.AllItemTags
import com.simibubi.create.foundation.block.IBE
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BooleanProperty
import net.minecraft.world.phys.BlockHitResult
import org.valkyrienskies.clockwork.ClockworkBlockEntities
import org.valkyrienskies.clockwork.ClockworkItems

class WanderliteSpiderCoreBlock(properties: Properties) : HorizontalDirectionalBlock(properties), IBE<WanderliteSpiderCoreBlockEntity> {
    init {
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(TAMED, false).setValue(SADDLED, false))
    }

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        builder.add(FACING, TAMED, SADDLED)
    }

    override fun use(state: BlockState, level: Level, pos: BlockPos, player: Player, hand: InteractionHand, hit: BlockHitResult): InteractionResult {
        val core = getBlockEntity(level, pos) ?: return InteractionResult.PASS
        val stack = player.getItemInHand(hand)
        if (stack.item is BlockItem || AllItemTags.WRENCH.matches(stack)) return InteractionResult.PASS
        val tamed = state.getValue(TAMED)
        val saddled = state.getValue(SADDLED)
        val client = level.isClientSide
        when {
            !tamed && stack.`is`(ClockworkItems.WANDERLITE_CRYSTAL.get()) -> if (!client) core.feed(player, stack)
            tamed && !saddled && stack.`is`(Items.SADDLE) -> if (!client) core.saddle(player, stack)
            !saddled || !tamed -> return InteractionResult.PASS
            player.handSlots.any { it.item is BlockItem || AllItemTags.WRENCH.matches(it) } ->
                return InteractionResult.PASS
            player.isShiftKeyDown && stack.isEmpty -> if (!client) core.unsaddle(player)
            player.isShiftKeyDown -> return InteractionResult.PASS
            else -> if (!client) core.mount(player)
        }
        return InteractionResult.sidedSuccess(client)
    }

    override fun onRemove(state: BlockState, level: Level, pos: BlockPos, next: BlockState, moving: Boolean) {
        if (state.block !== next.block && state.getValue(SADDLED) && !level.isClientSide)
            popResource(level, pos, ItemStack(Items.SADDLE))
        IBE.onRemove(state, level, pos, next)
    }

    override fun getBlockEntityClass() = WanderliteSpiderCoreBlockEntity::class.java
    override fun getBlockEntityType(): BlockEntityType<out WanderliteSpiderCoreBlockEntity> = ClockworkBlockEntities.WANDERLITE_SPIDER_CORE.get()

    companion object {
        val TAMED = BooleanProperty.create("tamed")
        val SADDLED = BooleanProperty.create("saddled")
    }
}
