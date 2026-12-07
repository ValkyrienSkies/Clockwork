package org.valkyrienskies.clockwork.content.logistics.gas.redstone

import com.simibubi.create.content.equipment.wrench.IWrenchable
import com.simibubi.create.foundation.block.IBE
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.RotatedPillarBlock
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape
import org.valkyrienskies.clockwork.ClockworkBlockEntities
import org.valkyrienskies.clockwork.ClockworkMod
import org.valkyrienskies.clockwork.content.logistics.gas.duct.DuctPlacementHelper
import org.valkyrienskies.clockwork.content.logistics.gas.duct.IDuct

class RedstoneDuctBlock(properties: Properties) : RotatedPillarBlock(properties), IDuct, IBE<RedstoneDuctBlockEntity>, IWrenchable {

    init {
        registerDefaultState(defaultBlockState().setValue(POWER, 0))
    }

    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape =
        SHAPES.getValue(state.getValue(AXIS))

    override fun getStateForPlacement(context: BlockPlaceContext): BlockState {
        return DuctPlacementHelper.getStateForPillarPlacement(defaultBlockState(), context)
    }

    override fun canConnectTo(self: BlockPos, other: BlockPos, direction: Direction, level: BlockGetter) =
        direction.axis == level.getBlockState(self).getValue(AXIS)

    override fun use(state: BlockState, level: Level, pos: BlockPos, player: Player, hand: InteractionHand, hit: BlockHitResult): InteractionResult? {

        if (!player.getItemInHand(hand).isEmpty) return super.use(state, level, pos, player, hand, hit)

        if (level.isClientSide) {
            withBlockEntityDo(level, pos) {it.openScreen(player)}
        }

        return InteractionResult.SUCCESS
    }

    override fun isSignalSource(state: BlockState): Boolean {
        return true
    }

    override fun getDirectSignal(state: BlockState, level: BlockGetter, pos: BlockPos, direction: Direction): Int {
        return state.getSignal(level, pos, direction)
    }

    override fun getSignal(state: BlockState, level: BlockGetter, pos: BlockPos, direction: Direction): Int {
        return state.getValue(POWER)
    }

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        super.createBlockStateDefinition(builder.add(POWER))
    }

    override fun onPlace(state: BlockState, level: Level, pos: BlockPos, oldState: BlockState, movedByPiston: Boolean) {
        super.onPlace(state, level, pos, oldState, movedByPiston)
        nodePlace(state, level, pos, oldState, movedByPiston)
        if (level.isClientSide) return
        // Power changes re-place the same block every time the signal moves; only rebuild edges when ports moved.
        if (oldState.`is`(this) && oldState.getValue(AXIS) == state.getValue(AXIS)) return
        withBlockEntityDo(level, pos) { it.refreshConnections(level, pos) }
    }

    override fun neighborChanged(
        state: BlockState,
        level: Level,
        pos: BlockPos,
        neighborBlock: Block,
        neighborPos: BlockPos,
        movedByPiston: Boolean
    ) {
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston)
        if (level.isClientSide) return

        val direction = Direction.fromDelta(neighborPos.x - pos.x, neighborPos.y - pos.y, neighborPos.z - pos.z) ?: return
        withBlockEntityDo(level, pos) { it.updateConnection(level, pos, direction) }
    }

    override fun onRemove(state: BlockState, level: Level, pos: BlockPos, newState: BlockState, movedByPiston: Boolean) {
        val replaced = !state.`is`(newState.block)
        if (level.isClientSide) {
            // Power-only updates must keep the client node, otherwise its synced gas readings flicker away.
            if (replaced) nodeRemoveClient(state, level, pos)
        } else {
            withBlockEntityDo(level, pos) { be ->
                val kelvin = ClockworkMod.getKelvin(level)
                val nodePos = be.getDuctNodePosition()
                if (replaced) {
                    kelvin.removeNode(nodePos)
                } else if (state.getValue(AXIS) != newState.getValue(AXIS)) {
                    // Keep stored gas/heat on rotation, but discard edges through the old ports.
                    kelvin.getNodeAt(nodePos)?.getEdges()?.toList()?.forEach {
                        kelvin.removeEdge(it.nodeA, it.nodeB)
                    }
                    be.queueConnectionRefresh()
                }
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston)
    }

    override fun getBlockEntityClass(): Class<RedstoneDuctBlockEntity> {
        return RedstoneDuctBlockEntity::class.java
    }

    override fun getBlockEntityType(): BlockEntityType<out RedstoneDuctBlockEntity?>? {
       return ClockworkBlockEntities.REDSTONE_DUCT.get()
    }

    companion object {
        val POWER = BlockStateProperties.POWER

        // Baked from models/block/redstone_duct/block.json (axis=z) and rotated like the blockstate variants.
        private val SHAPES: Map<Direction.Axis, VoxelShape> = Direction.Axis.entries.associateWith { axis ->
            fun box(x1: Double, y1: Double, z1: Double, x2: Double, y2: Double, z2: Double): VoxelShape = when (axis) {
                Direction.Axis.Z -> Block.box(x1, y1, z1, x2, y2, z2)
                // y=90: (x, y, z) -> (16 - z, y, x)
                Direction.Axis.X -> Block.box(16.0 - z2, y1, x1, 16.0 - z1, y2, x2)
                // x=90: (x, y, z) -> (x, z, 16 - y)
                Direction.Axis.Y -> Block.box(x1, z1, 16.0 - y2, x2, z2, 16.0 - y1)
            }
            Shapes.or(
                box(3.0, 3.0, 0.0, 13.0, 13.0, 16.0), // pipe
                box(4.0, 2.0, 4.5, 12.0, 14.0, 11.5), // sensor housing
                box(4.0, 14.0, 5.0, 12.0, 15.0, 11.0), // redstone link plate
            ).optimize()
        }
    }
}
