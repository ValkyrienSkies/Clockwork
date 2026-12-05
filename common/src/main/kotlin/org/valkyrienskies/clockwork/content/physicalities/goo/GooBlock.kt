package org.valkyrienskies.clockwork.content.physicalities.goo

import com.simibubi.create.foundation.block.IBE
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes
import org.valkyrienskies.clockwork.ClockworkBlockEntities

class GooBlock(properties: Properties) : Block(properties.noOcclusion()), IBE<GooBlockEntity> {
    override fun onPlace(state: BlockState, level: Level, pos: BlockPos, oldState: BlockState, isMoving: Boolean) {
        super.onPlace(state, level, pos, oldState, isMoving)
        if (level is ServerLevel && !oldState.`is`(this)) GooBlockController.register(level, pos)
    }

    override fun onRemove(state: BlockState, level: Level, pos: BlockPos, newState: BlockState, isMoving: Boolean) {
        if (level is ServerLevel && !newState.`is`(this)) GooBlockController.remove(level, pos)
        super.onRemove(state, level, pos, newState, isMoving)
    }

    override fun fallOn(level: Level, state: BlockState, pos: BlockPos, entity: Entity, fallDistance: Float) =
        Blocks.SLIME_BLOCK.fallOn(level, state, pos, entity, fallDistance)

    override fun updateEntityAfterFallOn(level: BlockGetter, entity: Entity) =
        Blocks.SLIME_BLOCK.updateEntityAfterFallOn(level, entity)

    override fun skipRendering(state: BlockState, adjacentState: BlockState, direction: Direction) =
        adjacentState.`is`(this) || super.skipRendering(state, adjacentState, direction)

    override fun getVisualShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext) = Shapes.empty()
    override fun getShadeBrightness(state: BlockState, level: BlockGetter, pos: BlockPos) = 1.0f
    override fun propagatesSkylightDown(state: BlockState, level: BlockGetter, pos: BlockPos) = true

    override fun getBlockEntityClass(): Class<GooBlockEntity> {
        return GooBlockEntity::class.java
    }

    override fun getBlockEntityType(): BlockEntityType<out GooBlockEntity> {
        return ClockworkBlockEntities.GOO_BLOCK.get()
    }
}
