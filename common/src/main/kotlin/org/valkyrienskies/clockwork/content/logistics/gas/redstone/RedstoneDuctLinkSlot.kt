package org.valkyrienskies.clockwork.content.logistics.gas.redstone

import com.mojang.blaze3d.vertex.PoseStack
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform
import dev.engine_room.flywheel.lib.transform.TransformStack
import net.minecraft.core.BlockPos
import net.minecraft.world.level.LevelAccessor
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.Vec3

class RedstoneDuctLinkSlot(first: Boolean) : ValueBoxTransform.Dual(first) {

    override fun getLocalOffset(level: LevelAccessor, pos: BlockPos, state: BlockState): Vec3 =
        RedstoneDuctBlock.orientation(state).point(if (isFirst) 6.0 else 10.0, 15.05, 8.0).scale(1.0 / 16)

    override fun rotate(level: LevelAccessor, pos: BlockPos, state: BlockState, ms: PoseStack) {
        val orientation = RedstoneDuctBlock.orientation(state)
        val transform = TransformStack.of(ms)
        transform.rotateYDegrees(-orientation.yaw.toFloat())
        transform.rotateXDegrees(-orientation.pitch.toFloat())
        if (orientation.side) transform.rotateZDegrees(-90f)
        transform.rotateXDegrees(90f)
    }

    override fun getScale(): Float = 0.45f
}
