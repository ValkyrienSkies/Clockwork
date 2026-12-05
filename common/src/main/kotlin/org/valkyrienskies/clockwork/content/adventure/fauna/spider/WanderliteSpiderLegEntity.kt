package org.valkyrienskies.clockwork.content.adventure.fauna.spider

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket
import net.minecraft.network.syncher.EntityDataAccessor
import net.minecraft.network.syncher.EntityDataSerializers
import net.minecraft.network.syncher.SynchedEntityData
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.Pose
import net.minecraft.world.level.Level
import org.joml.Vector3d
import org.joml.Vector3dc
import org.joml.Vector3f
import org.valkyrienskies.core.api.util.GameTickOnly
import org.valkyrienskies.mod.common.getLoadedShipManagingPos

@OptIn(GameTickOnly::class)
class WanderliteSpiderLegEntity(type: EntityType<*>, level: Level) : Entity(type, level) {
    init {
        isNoGravity = true
        blocksBuilding = false
    }

    internal val corePos: BlockPos get() = entityData.get(CORE)
    internal val facing: Direction get() = entityData.get(FACING)
    internal val slot get() = SpiderLeg.entries.getOrNull(entityData.get(SLOT))
    internal val shipId get() = entityData.get(SHIP)
    internal val segment get() = entityData.get(SEGMENT)
    internal var growth: Float
        get() = entityData.get(GROWTH)
        set(value) = entityData.set(GROWTH, value)
    internal val strain get() = entityData.get(STRAIN) / 100.0
    internal var hurtTicks = 0
        private set
    private var previousFoot: Vector3d? = null
    private var currentFoot: Vector3d? = null

    internal fun bind(core: BlockPos, shipId: Long, slot: SpiderLeg, segment: Int) {
        entityData.set(CORE, core)
        entityData.set(SHIP, shipId)
        entityData.set(SLOT, slot.ordinal)
        entityData.set(SEGMENT, segment)
    }

    internal fun update(facing: Direction, toe: Vector3dc, center: Vector3dc, size: Float, load: Double, scale: Float) {
        if (segment == 0) {
            entityData.set(FACING, facing)
            val cell = BlockPos.containing(toe.x(), toe.y(), toe.z())
            entityData.set(FOOT_CELL, cell)
            entityData.set(FOOT_OFFSET, Vector3f((toe.x() - cell.x).toFloat(), (toe.y() - cell.y).toFloat(), (toe.z() - cell.z).toFloat()))
            entityData.set(STRAIN, (load * 100.0).toInt().coerceIn(0, 200))
        }
        entityData.set(SCALE, scale)
        growth = size
        setPos(center.x(), center.y() - bbHeight * 0.5, center.z())
    }

    override fun getDimensions(pose: Pose) = super.getDimensions(pose).scale(entityData.get(SCALE))

    override fun onSyncedDataUpdated(key: EntityDataAccessor<*>) {
        super.onSyncedDataUpdated(key)
        if (key == SCALE) refreshDimensions()
    }

    private fun syncedFoot(): Vector3d {
        val cell = entityData.get(FOOT_CELL)
        val offset = entityData.get(FOOT_OFFSET)
        return Vector3d(cell.x + offset.x.toDouble(), cell.y + offset.y.toDouble(), cell.z + offset.z.toDouble())
    }

    internal fun renderFoot(partial: Float): Vector3d {
        val current = currentFoot ?: return syncedFoot()
        return Vector3d(previousFoot ?: current).lerp(current, partial.toDouble())
    }

    override fun tick() {
        super.tick()
        if (hurtTicks > 0) hurtTicks--
        val world = level() as? ServerLevel
        if (world == null) {
            if (segment == 0 && slot != null) {
                previousFoot = currentFoot
                currentFoot = syncedFoot()
            }
        } else {
            if (growth < 1f && remainingFireTicks > 0) clearFire()
            if (!world.isLoaded(corePos) || world.getLoadedShipManagingPos(corePos)?.id != shipId ||
                (world.getBlockEntity(corePos) as? WanderliteSpiderCoreBlockEntity)?.owns(this) != true) discard()
        }
    }

    override fun isPickable() = !isRemoved && growth >= 1f
    override fun displayFireAnimation() = growth >= 1f && segment == 0 && super.displayFireAnimation()
    override fun fireImmune() = growth < 1f || super.fireImmune()
    override fun isPushable() = false
    override fun getBoundingBoxForCulling() = boundingBox.inflate(SpiderLeg.REACH * entityData.get(SCALE))
    override fun hurt(source: DamageSource, amount: Float): Boolean {
        if (!isPickable || isInvulnerableTo(source) || !amount.isFinite() || amount <= 0f) return false
        val world = level() as? ServerLevel ?: return true
        return (world.getBlockEntity(corePos) as? WanderliteSpiderCoreBlockEntity)?.damage(this, source, amount) == true
    }

    override fun handleEntityEvent(event: Byte) {
        if (event.toInt() == 2) hurtTicks = 7 else super.handleEntityEvent(event)
    }

    override fun defineSynchedData() {
        entityData.define(CORE, BlockPos.ZERO)
        entityData.define(SHIP, -1L)
        entityData.define(SLOT, -1)
        entityData.define(FACING, Direction.NORTH)
        entityData.define(FOOT_CELL, BlockPos.ZERO)
        entityData.define(FOOT_OFFSET, Vector3f())
        entityData.define(GROWTH, 1f)
        entityData.define(STRAIN, 0)
        entityData.define(SEGMENT, 0)
        entityData.define(SCALE, 1f)
    }

    override fun readAdditionalSaveData(tag: CompoundTag) {}
    override fun addAdditionalSaveData(tag: CompoundTag) {}
    override fun getAddEntityPacket() = ClientboundAddEntityPacket(this)

    companion object {
        private val CORE = SynchedEntityData.defineId(WanderliteSpiderLegEntity::class.java, EntityDataSerializers.BLOCK_POS)
        private val SHIP = SynchedEntityData.defineId(WanderliteSpiderLegEntity::class.java, EntityDataSerializers.LONG)
        private val SLOT = SynchedEntityData.defineId(WanderliteSpiderLegEntity::class.java, EntityDataSerializers.INT)
        private val FACING = SynchedEntityData.defineId(WanderliteSpiderLegEntity::class.java, EntityDataSerializers.DIRECTION)
        private val FOOT_CELL = SynchedEntityData.defineId(WanderliteSpiderLegEntity::class.java, EntityDataSerializers.BLOCK_POS)
        private val FOOT_OFFSET = SynchedEntityData.defineId(WanderliteSpiderLegEntity::class.java, EntityDataSerializers.VECTOR3)
        private val GROWTH = SynchedEntityData.defineId(WanderliteSpiderLegEntity::class.java, EntityDataSerializers.FLOAT)
        private val STRAIN = SynchedEntityData.defineId(WanderliteSpiderLegEntity::class.java, EntityDataSerializers.INT)
        private val SEGMENT = SynchedEntityData.defineId(WanderliteSpiderLegEntity::class.java, EntityDataSerializers.INT)
        private val SCALE = SynchedEntityData.defineId(WanderliteSpiderLegEntity::class.java, EntityDataSerializers.FLOAT)
    }
}
