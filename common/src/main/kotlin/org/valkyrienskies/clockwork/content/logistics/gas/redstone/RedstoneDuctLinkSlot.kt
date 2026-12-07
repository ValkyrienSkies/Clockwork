package org.valkyrienskies.clockwork.content.logistics.gas.redstone

import com.mojang.blaze3d.vertex.PoseStack
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform
import dev.engine_room.flywheel.lib.transform.TransformStack
import net.createmod.catnip.math.VecHelper
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.level.LevelAccessor
import net.minecraft.world.level.block.RotatedPillarBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.Vec3

/**
 * Places the two redstone link frequency slots on the brass plate of the Redstone Duct model.
 *
 * In the unrotated model (axis=z) the plate sits on top (y = 15) with the red slot centred at (6, 8) and the blue
 * slot at (10, 8). The blockstate rotates that model by y=90 for axis=x and x=90 for axis=y, so the slots follow.
 */
class RedstoneDuctLinkSlot(first: Boolean) : ValueBoxTransform.Dual(first) {

    override fun getLocalOffset(level: LevelAccessor, pos: BlockPos, state: BlockState): Vec3 {
        val along = if (isFirst) 6.0 else 10.0
        return when (axis(state)) {
            // Model y=90: (x, y, z) -> (16 - z, y, x); the plate stays on top with its slots running along Z.
            Direction.Axis.X -> VecHelper.voxelSpace(8.0, SURFACE, along)
            // Model x=90: (x, y, z) -> (x, z, 16 - y); the plate faces north with its slots running along X.
            Direction.Axis.Y -> VecHelper.voxelSpace(along, 8.0, 16.0 - SURFACE)
            Direction.Axis.Z -> VecHelper.voxelSpace(along, SURFACE, 8.0)
        }
    }

    override fun rotate(level: LevelAccessor, pos: BlockPos, state: BlockState, ms: PoseStack) {
        val transform = TransformStack.of(ms)
        when (axis(state)) {
            Direction.Axis.X -> transform.rotateYDegrees(90f).rotateXDegrees(90f)
            // Value boxes face north by default, which already matches the plate.
            Direction.Axis.Y -> Unit
            Direction.Axis.Z -> transform.rotateXDegrees(90f)
        }
    }

    override fun getScale(): Float = 0.45f

    private fun axis(state: BlockState): Direction.Axis =
        if (state.hasProperty(RotatedPillarBlock.AXIS)) state.getValue(RotatedPillarBlock.AXIS) else Direction.Axis.Z

    companion object {
        /** Just above the plate's top face (y = 15) so items and outlines never z-fight with it. */
        private const val SURFACE = 15.05
    }
}
