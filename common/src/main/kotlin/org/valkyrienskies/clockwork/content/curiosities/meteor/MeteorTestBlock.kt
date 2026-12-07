package org.valkyrienskies.clockwork.content.curiosities.meteor

import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.Vec3
import org.valkyrienskies.mod.common.toWorldCoordinates

class MeteorTestBlock(properties: Properties) : Block(properties) {
    override fun onPlace(state: BlockState, level: Level, pos: BlockPos, oldState: BlockState, isMoving: Boolean) {
        super.onPlace(state, level, pos, oldState, isMoving)
        if (level !is ServerLevel || oldState.block == this || isMoving) return
        val position = level.toWorldCoordinates(Vec3.atCenterOf(pos)).add(0.0, 100.0, 0.0)
        MeteorStorm.spawn(level, position, straightDown = true)
    }
}
