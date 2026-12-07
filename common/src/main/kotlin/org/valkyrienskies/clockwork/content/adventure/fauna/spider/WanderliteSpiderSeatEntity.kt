package org.valkyrienskies.clockwork.content.adventure.fauna.spider

import com.simibubi.create.content.contraptions.actors.seat.SeatEntity
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Pose
import net.minecraft.world.level.Level
import net.minecraft.world.phys.Vec3
import org.valkyrienskies.mod.common.toWorldCoordinates
import org.valkyrienskies.mod.common.util.ShipAwareCollisionUtil

class WanderliteSpiderSeatEntity(type: EntityType<*>, level: Level) : SeatEntity(type, level) {
    init { noPhysics = true }

    internal var forward = 0
        private set
    internal var steer = 0
        private set
    internal var jump = 0L
        private set
    internal var sprinting = false
        private set
    private var jumpHeld = false
    private var lastInput = 0L

    internal fun control(forward: Int, steer: Int, hopping: Boolean, sprinting: Boolean) {
        this.forward = forward
        this.steer = steer
        this.sprinting = sprinting
        lastInput = level().gameTime
        // Every press gets a fresh id, even when two land in the same server tick.
        if (hopping && !jumpHeld) jump = maxOf(lastInput, jump + 1)
        jumpHeld = hopping
    }

    override fun tick() {
        if (level().isClientSide) return
        val core = level().getBlockEntity(blockPosition()) as? WanderliteSpiderCoreBlockEntity
        if (!isVehicle || core?.seat !== this || !core.blockState.getValue(WanderliteSpiderCoreBlock.SADDLED) || !core.canMount(level())) {
            ejectPassengers()
            discard()
        } else if (level().gameTime - lastInput > 12) {
            forward = 0
            steer = 0
            sprinting = false
            jumpHeld = false
        }
    }

    override fun getPassengersRidingOffset() = 0.39 + collisionTop(blockPosition().above())

    override fun getDismountLocationForPassenger(passenger: LivingEntity): Vec3 {
        val above = blockPosition().above()
        if (collisionTop(above) > 0.0) {
            val top = if (collisionTop(above.above()) > 0.0) above.above() else above
            val candidates = listOf(top) + Direction.Plane.HORIZONTAL.map { above.relative(it) }
            for (cell in candidates) {
                val local = Vec3.atBottomCenterOf(cell).add(0.0, collisionTop(cell) + 0.08, 0.0)
                val spot = level().toWorldCoordinates(local)
                val bounds = passenger.getDimensions(Pose.STANDING).makeBoundingBox(spot)
                // VS syncs player dismounts from shipyard coordinates.
                if (ShipAwareCollisionUtil.noCollisionIncludingShips(level(), passenger, bounds))
                    return if (passenger is ServerPlayer) local else spot
            }
        }
        return super.getDismountLocationForPassenger(passenger)
    }

    private fun collisionTop(pos: BlockPos): Double {
        val shape = level().getBlockState(pos).getCollisionShape(level(), pos)
        return if (shape.isEmpty) 0.0 else shape.max(Direction.Axis.Y)
    }
}
