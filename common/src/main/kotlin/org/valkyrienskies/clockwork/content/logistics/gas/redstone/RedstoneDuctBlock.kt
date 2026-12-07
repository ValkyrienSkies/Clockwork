package org.valkyrienskies.clockwork.content.logistics.gas.redstone

import com.simibubi.create.api.contraption.transformable.TransformableBlock
import com.simibubi.create.content.contraptions.StructureTransform
import com.simibubi.create.content.equipment.wrench.IWrenchable
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock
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
import net.minecraft.world.level.block.Mirror
import net.minecraft.world.level.block.Rotation
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.VoxelShape
import org.valkyrienskies.clockwork.ClockworkBlockEntities
import org.valkyrienskies.clockwork.ClockworkMod
import org.valkyrienskies.clockwork.content.logistics.gas.duct.DuctPlacementHelper
import org.valkyrienskies.clockwork.content.logistics.gas.duct.IDuct

class RedstoneDuctBlock(properties: Properties) : Block(properties), IDuct, IBE<RedstoneDuctBlockEntity>, IWrenchable, TransformableBlock {

    init {
        registerDefaultState(withOrientation(defaultBlockState(), Direction.UP, Direction.Axis.Z).setValue(POWER, 0))
    }

    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape =
        orientation(state).shape

    override fun getStateForPlacement(context: BlockPlaceContext): BlockState {
        val face = context.clickedFace
        val horizontal = context.horizontalDirection
        if (context.player?.isShiftKeyDown == true) {
            val axis = if (horizontal.axis != face.axis) horizontal.axis else horizontal.clockWise.axis
            return withOrientation(defaultBlockState(), face, axis)
        }
        val preferred = DuctPlacementHelper.getPreferredAxis(context)
        if (preferred != null) {
            val facing = context.nearestLookingDirections.first { it.axis != preferred }.opposite
            return withOrientation(defaultBlockState(), facing, preferred)
        }
        return if (face.axis.isVertical) withOrientation(defaultBlockState(), face, horizontal.axis)
        else withOrientation(defaultBlockState(), Direction.UP, face.axis)
    }

    override fun canConnectTo(self: BlockPos, other: BlockPos, direction: Direction, level: BlockGetter) =
        direction.axis == getDuctAxis(level.getBlockState(self))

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
        super.createBlockStateDefinition(builder.add(FACING, AXIS_ALONG_FIRST_COORDINATE, POWER))
    }

    override fun onPlace(state: BlockState, level: Level, pos: BlockPos, oldState: BlockState, movedByPiston: Boolean) {
        super.onPlace(state, level, pos, oldState, movedByPiston)
        nodePlace(state, level, pos, oldState, movedByPiston)
        if (level.isClientSide) return
        // Power changes re-place the same block every time the signal moves; only rebuild edges when ports moved.
        if (oldState.`is`(this) && getDuctAxis(oldState) == getDuctAxis(state)) return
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
                } else if (getDuctAxis(state) != getDuctAxis(newState)) {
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

    private inline fun reorient(state: BlockState, apply: (Direction) -> Direction): BlockState {
        val pipe = Direction.get(Direction.AxisDirection.POSITIVE, getDuctAxis(state))
        return withOrientation(state, apply(state.getValue(FACING)), apply(pipe).axis)
    }

    override fun getRotatedBlockState(originalState: BlockState, targetedFace: Direction) =
        reorient(originalState) { it.getClockWise(targetedFace.axis) }

    override fun rotate(state: BlockState, rotation: Rotation) = reorient(state, rotation::rotate)

    override fun mirror(state: BlockState, mirror: Mirror) = reorient(state, mirror::mirror)

    override fun transform(state: BlockState, transform: StructureTransform) =
        reorient(state) { transform.rotateFacing(transform.mirrorFacing(it)) }

    companion object {
        val POWER = BlockStateProperties.POWER
        val FACING = BlockStateProperties.FACING
        val AXIS_ALONG_FIRST_COORDINATE = DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE

        private fun firstAxis(facing: Direction) =
            if (facing.axis == Direction.Axis.X) Direction.Axis.Y else Direction.Axis.X

        fun axisAlongFirst(facing: Direction, ductAxis: Direction.Axis): Boolean {
            require(ductAxis != facing.axis)
            return ductAxis == firstAxis(facing)
        }

        fun getDuctAxis(state: BlockState): Direction.Axis {
            val facing = state.getValue(FACING)
            if (state.getValue(AXIS_ALONG_FIRST_COORDINATE)) return firstAxis(facing)
            return if (facing.axis == Direction.Axis.Z) Direction.Axis.Y else Direction.Axis.Z
        }

        fun withOrientation(state: BlockState, facing: Direction, ductAxis: Direction.Axis): BlockState =
            state.setValue(FACING, facing).setValue(AXIS_ALONG_FIRST_COORDINATE, axisAlongFirst(facing, ductAxis))

        private val orientations = Direction.entries.associateWith { facing ->
            Direction.Axis.entries.filter { it != facing.axis }.associateWith { RedstoneDuctOrientation(facing, it) }
        }

        internal fun orientation(state: BlockState) =
            orientations.getValue(state.getValue(FACING)).getValue(getDuctAxis(state))
    }
}
