package org.valkyrienskies.clockwork.content.adventure.fauna.spider

import net.minecraft.core.Direction
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionResult
import net.minecraft.world.item.Item
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import org.joml.Quaterniond
import org.joml.Vector3d
import org.joml.primitives.AABBd
import org.valkyrienskies.clockwork.ClockworkBlocks
import org.valkyrienskies.mod.common.dimensionId
import org.valkyrienskies.mod.common.getShipsIntersecting
import org.valkyrienskies.mod.common.shipObjectWorld
import org.valkyrienskies.mod.common.toWorldCoordinates
import org.valkyrienskies.mod.common.util.floorToInt
import org.valkyrienskies.mod.common.util.toBlockPos
import org.valkyrienskies.mod.common.util.toJOML
import org.valkyrienskies.mod.common.util.toMinecraft
import org.valkyrienskies.mod.common.vsCore
import org.valkyrienskies.mod.common.yRange

class WanderliteSpiderSpawnEggItem(properties: Properties) : Item(properties) {
    override fun useOn(context: UseOnContext): InteractionResult {
        val level = context.level as? ServerLevel ?: return InteractionResult.SUCCESS
        val face = context.clickedFace
        val surface = context.clickLocation.add(Vec3.atLowerCornerOf(face.normal).scale(if (face.axis.isHorizontal) 0.65 else 0.0))
        val spot = level.toWorldCoordinates(surface).add(0.0, if (face == Direction.DOWN) -0.55 else SpiderLeg.RIDE_HEIGHT, 0.0)
        val box = AABB.ofSize(spot, 1.0, 1.0, 1.0)
        if (box.minY < level.minBuildHeight || box.maxY > level.maxBuildHeight || !level.worldBorder.isWithinBounds(box) ||
            !level.noCollision(box) || level.getShipsIntersecting(box).any {
                !level.noCollision(AABBd(box.toJOML()).transform(it.worldToShip).toMinecraft())
            }) return InteractionResult.FAIL

        val world = level.shipObjectWorld
        val ship = world.createNewShipAtBlock(spot.toJOML().floorToInt(), false, 1.0, level.dimensionId)
        val core = ship.chunkClaim.getCenterBlockCoordinates(level.yRange).toBlockPos()
        ship.unsafeSetTransform(vsCore.newBodyTransform(spot.toJOML(), Quaterniond(), Vector3d(1.0), SpiderLeg.center(core)))
        val state = ClockworkBlocks.WANDERLITE_SPIDER_CORE.defaultState
            .setValue(HorizontalDirectionalBlock.FACING, context.horizontalDirection)
        if (!level.setBlock(core, state, Block.UPDATE_ALL)) {
            world.deleteShip(ship)
            return InteractionResult.FAIL
        }
        ship.isStatic = false
        if (context.player?.abilities?.instabuild != true) context.itemInHand.shrink(1)
        return InteractionResult.CONSUME
    }
}
