package org.valkyrienskies.clockwork.content.adventure.fauna.spider

import net.minecraft.network.FriendlyByteBuf
import org.valkyrienskies.clockwork.platform.api.network.C2SCWPacket
import org.valkyrienskies.clockwork.platform.api.network.ServerNetworkContext

class SpiderControlPacket(private val seatId: Int, private val forward: Int, private val steer: Int,
                         private val jump: Boolean, private val sprinting: Boolean) : C2SCWPacket {
    constructor(buf: FriendlyByteBuf) : this(buf.readVarInt(), buf.readByte().toInt(), buf.readByte().toInt(),
        buf.readBoolean(), buf.isReadable && buf.readBoolean())

    override fun write(buffer: FriendlyByteBuf) {
        buffer.writeVarInt(seatId)
        buffer.writeByte(forward)
        buffer.writeByte(steer)
        buffer.writeBoolean(jump)
        buffer.writeBoolean(sprinting)
    }

    override fun handle(context: ServerNetworkContext) {
        context.enqueueWork {
            val player = context.sender
            val seat = player.vehicle as? WanderliteSpiderSeatEntity
            if (seat != null && seat.id == seatId && seat.firstPassenger === player && forward in -1..1 && steer in -1..1)
                seat.control(forward, steer, jump, sprinting)
        }
        context.setPacketHandled(true)
    }
}
