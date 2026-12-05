package org.valkyrienskies.clockwork.content.physicalities.goo

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState

class GooBlockEntity(type: BlockEntityType<*>, pos: BlockPos, state: BlockState) : SmartBlockEntity(type, pos, state) {
    private var registeredLevel: ServerLevel? = null
    private var registeredPos = pos.immutable()

    override fun addBehaviours(behaviours: MutableList<BlockEntityBehaviour>) {}

    override fun clearRemoved() {
        super.clearRemoved()
        register()
    }

    override fun initialize() {
        super.initialize()
        register()
    }

    override fun tick() {
        super.tick()
        register()
    }

    private fun register() {
        val world = level as? ServerLevel ?: return
        if (world === registeredLevel && blockPos == registeredPos) return
        unregister()
        registeredLevel = world
        registeredPos = blockPos.immutable()
        GooBlockController.register(world, registeredPos)
    }

    override fun invalidate() {
        unregister()
        super.invalidate()
    }

    override fun onChunkUnloaded() {
        unregister()
        super.onChunkUnloaded()
    }

    private fun unregister() {
        val world = registeredLevel ?: return
        registeredLevel = null
        // A replacement block entity can already own this position.
        val current = world.chunkSource.getChunkNow(registeredPos.x shr 4, registeredPos.z shr 4)?.blockEntities?.get(registeredPos)
        if (current === this || current !is GooBlockEntity) GooBlockController.remove(world, registeredPos)
    }
}
