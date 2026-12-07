package org.valkyrienskies.clockwork.content.logistics.gas.redstone

import net.minecraft.core.BlockPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.world.phys.Vec3
import org.valkyrienskies.clockwork.platform.api.network.C2SCWPacket
import org.valkyrienskies.clockwork.platform.api.network.ServerNetworkContext
import org.valkyrienskies.mod.common.toWorldCoordinates

class RedstoneDuctScreenPacket(val pos: BlockPos, val conditional: RedstoneDuctConditional): C2SCWPacket {

    constructor(buffer: FriendlyByteBuf) : this(
        buffer.readBlockPos(),
        RedstoneDuctConditional.deserialize(buffer.readNbt() ?: CompoundTag()),
    )

    override fun handle(context: ServerNetworkContext) {
        context.enqueueWork {
            val player = context.sender
            val level = player.level()
            if (!player.mayBuild() || !level.isLoaded(pos) || !level.mayInteract(player, pos)) return@enqueueWork
            if (player.distanceToSqr(level.toWorldCoordinates(Vec3.atCenterOf(pos))) > MAX_REACH_SQR) return@enqueueWork
            if (!conditional.comparisonValue.isFinite() || !conditional.rangeEnd.isFinite()) return@enqueueWork
            val be = level.getBlockEntity(pos) as? RedstoneDuctBlockEntity ?: return@enqueueWork

            // A disabled rule is stored as no rule at all, so the duct exposes no thinkable measurement.
            be.conditional = if (conditional.type.isNone()) null else conditional
            be.updatePower()
            be.notifyUpdate()
        }
        context.setPacketHandled(true)
    }

    override fun write(buffer: FriendlyByteBuf) {
        buffer.writeBlockPos(pos)
        buffer.writeNbt(conditional.serialize(CompoundTag()))
    }

    companion object {
        private const val MAX_REACH_SQR = 64.0
    }
}
