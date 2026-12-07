package org.valkyrienskies.clockwork.content.curiosities.meteor

import net.minecraft.network.FriendlyByteBuf
import net.minecraft.world.entity.player.Player
import org.valkyrienskies.clockwork.platform.api.network.ClientNetworkContext
import org.valkyrienskies.clockwork.platform.api.network.S2CCWPacket

class MeteorShowerStatePacket(private val active: Boolean) : S2CCWPacket {
    override var player: Player? = null

    constructor(buffer: FriendlyByteBuf) : this(buffer.readBoolean())

    override fun handle(context: ClientNetworkContext) {
        context.enqueueWork { MeteorRenderer.setShowerActive(active) }
        context.setPacketHandled(true)
    }

    override fun write(buffer: FriendlyByteBuf) {
        buffer.writeBoolean(active)
    }
}
