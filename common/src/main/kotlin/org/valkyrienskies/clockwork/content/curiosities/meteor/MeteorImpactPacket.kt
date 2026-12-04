package org.valkyrienskies.clockwork.content.curiosities.meteor

import net.minecraft.network.FriendlyByteBuf
import net.minecraft.world.entity.player.Player
import org.valkyrienskies.clockwork.platform.api.network.ClientNetworkContext
import org.valkyrienskies.clockwork.platform.api.network.S2CCWPacket

class MeteorImpactPacket(
    private val x: Double, private val y: Double, private val z: Double,
    private val radius: Float, private val speed: Float
) : S2CCWPacket {
    override var player: Player? = null

    constructor(buffer: FriendlyByteBuf) : this(
        buffer.readDouble(), buffer.readDouble(), buffer.readDouble(), buffer.readFloat(), buffer.readFloat()
    )

    override fun handle(context: ClientNetworkContext) {
        context.enqueueWork { MeteorRenderer.onMeteorImpact(x, y, z, radius, speed) }
        context.setPacketHandled(true)
    }

    override fun write(buffer: FriendlyByteBuf) {
        buffer.writeDouble(x)
        buffer.writeDouble(y)
        buffer.writeDouble(z)
        buffer.writeFloat(radius)
        buffer.writeFloat(speed)
    }
}
