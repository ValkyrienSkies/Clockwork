package org.valkyrienskies.clockwork.content.adventure.fauna.spider

import com.simibubi.create.AllTags.AllItemTags
import com.simibubi.create.foundation.block.IBE
import dev.architectury.event.EventResult
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.BucketItem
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
        if (placesBlock(stack) || AllItemTags.WRENCH.matches(stack)) return InteractionResult.PASS
        val tamed = state.getValue(TAMED)
        val saddled = state.getValue(SADDLED)
        val client = level.isClientSide
        when {
            !tamed && stack.`is`(ClockworkItems.WANDERLITE_CRYSTAL.get()) -> if (!client) core.feed(player, stack)
            tamed && !saddled && stack.`is`(Items.SADDLE) -> if (!client) core.saddle(player, stack)
            !saddled || !tamed -> return InteractionResult.PASS
            player.handSlots.any { placesBlock(it) || AllItemTags.WRENCH.matches(it) } ->
                return InteractionResult.PASS
            player.isShiftKeyDown && stack.isEmpty -> if (!client) core.unsaddle(player)
            player.isShiftKeyDown -> return InteractionResult.PASS
            else -> if (!client) core.mount(player)
        }
        return InteractionResult.sidedSuccess(client)
    }

    override fun neighborChanged(state: BlockState, level: Level, pos: BlockPos, block: Block, fromPos: BlockPos, moving: Boolean) {
        super.neighborChanged(state, level, pos, block, fromPos, moving)
        if (level is ServerLevel && fromPos == pos.relative(state.getValue(FACING)))
            getBlockEntity(level, pos)?.clearFace(level)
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

        private fun placesBlock(stack: ItemStack) = stack.item is BlockItem || stack.item is BucketItem ||
            stack.`is`(Items.FLINT_AND_STEEL) || stack.`is`(Items.FIRE_CHARGE)

        internal fun guardFace(player: Player, hand: InteractionHand, pos: BlockPos, face: Direction): EventResult {
            if (!placesBlock(player.getItemInHand(hand))) return EventResult.pass()
            val level = player.level()
            val cell = if (level.getBlockState(pos).canBeReplaced()) pos else pos.relative(face)
            for (side in Direction.Plane.HORIZONTAL) {
                val core = cell.relative(side)
                val state = level.getBlockState(core)
                if (state.block !is WanderliteSpiderCoreBlock || state.getValue(FACING) != side.opposite) continue
                if (level is ServerLevel) {
                    (level.getBlockEntity(core) as? WanderliteSpiderCoreBlockEntity)?.snapAtBlock(level)
                    return EventResult.interruptFalse()
                }
                return EventResult.interruptTrue()
            }
            return EventResult.pass()
        }
    }
}
