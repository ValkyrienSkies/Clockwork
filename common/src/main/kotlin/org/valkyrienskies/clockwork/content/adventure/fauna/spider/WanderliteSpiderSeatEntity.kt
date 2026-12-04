package org.valkyrienskies.clockwork.content.adventure.fauna.spider

import com.simibubi.create.content.contraptions.actors.seat.SeatEntity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.level.Level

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
        if (hopping && !jumpHeld) jump = lastInput
        jumpHeld = hopping
    }

    override fun tick() {
        if (level().isClientSide) return
        val core = level().getBlockEntity(blockPosition()) as? WanderliteSpiderCoreBlockEntity
        if (!isVehicle || core?.seat !== this || !core.blockState.getValue(WanderliteSpiderCoreBlock.SADDLED)) {
            ejectPassengers()
            discard()
        } else if (level().gameTime - lastInput > 12) {
            forward = 0
            steer = 0
            sprinting = false
            jumpHeld = false
        }
    }
}
