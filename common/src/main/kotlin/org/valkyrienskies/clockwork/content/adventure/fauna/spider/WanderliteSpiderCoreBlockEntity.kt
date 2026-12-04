package org.valkyrienskies.clockwork.content.adventure.fauna.spider

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.BlockParticleOption
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.core.registries.Registries
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import net.minecraft.resources.ResourceKey
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import org.joml.Vector3d
import org.valkyrienskies.clockwork.ClockworkBlocks
import org.valkyrienskies.clockwork.ClockworkConfig
import org.valkyrienskies.clockwork.ClockworkEntities
import org.valkyrienskies.clockwork.ClockworkMod
import org.valkyrienskies.core.api.ships.LoadedServerShip
import org.valkyrienskies.mod.common.getLoadedShipManagingPos
import org.valkyrienskies.mod.common.transformAabbToWorld
import org.valkyrienskies.mod.common.util.toMinecraft
import org.valkyrienskies.mod.common.world.clipIncludeShips
import java.util.UUID
import kotlin.math.roundToLong

class WanderliteSpiderCoreBlockEntity(type: BlockEntityType<WanderliteSpiderCoreBlockEntity>, pos: BlockPos, state: BlockState) :
    SmartBlockEntity(type, pos, state) {
    private val config get() = ClockworkConfig.SERVER.wanderliteSpider
    private class Leg(var health: Float, var regrowAt: Long = 0, var entity: WanderliteSpiderLegEntity? = null)
    private val legs = Array(SpiderLeg.entries.size) { Leg(config.legMaxHealth.toFloat()) }
    private var attachedShip: LoadedServerShip? = null
    private var controller: WanderliteSpiderController? = null
    private var collapsed = false
    private var ownerUuid: UUID? = null
    private var crippledFeedings = 0
    private var lastBite = 0L
    internal var biteTicks = 0
        private set
    internal var seat: WanderliteSpiderSeatEntity? = null
        private set

    override fun addBehaviours(behaviours: MutableList<BlockEntityBehaviour>) {}

    override fun tick() {
        super.tick()
        if (biteTicks > 0) biteTicks--
        val world = level as? ServerLevel ?: return
        val ship = world.getLoadedShipManagingPos(blockPos)
        if (ship !== attachedShip) {
            if (attachedShip != null) detach()
            attachedShip = ship
            if (ship != null) {
                controller = ship.getAttachment(WanderliteSpiderController::class.java)
                    ?: WanderliteSpiderController(collapsed).also { ship.setAttachment(it) }
            }
        }
        val control = controller ?: return
        if (ship == null) return
        val pose = control.pose
        if (pose != null && pose.collapsed != collapsed) {
            collapsed = pose.collapsed
            setChanged()
        }
        val facing = blockState.getValue(FACING)
        val center = ship.shipToWorld.transformPosition(SpiderLeg.center(blockPos))
        val mask = updateLegs(world, ship, center, facing, pose)
        val prey = if (blockState.getValue(WanderliteSpiderCoreBlock.TAMED)) null else hunt(world, ship, center, facing, mask)
        val driver = seat?.takeIf { it.isVehicle && !it.isRemoved }
        control.command = WanderliteSpiderController.Command(blockPos, facing, mask, driver?.forward ?: 0,
            driver?.steer ?: 0, prey, driver?.jump ?: 0L, lastBite)
    }

    private fun updateLegs(world: ServerLevel, ship: LoadedServerShip, center: Vector3d, facing: Direction,
                           pose: WanderliteSpiderController.Pose?): Int {
        val scale = ship.kinematics.scaling.x()
        var mask = 0
        for (slot in SpiderLeg.entries) {
            val leg = legs[slot.ordinal]
            if (leg.regrowAt > 0 && world.gameTime >= leg.regrowAt) {
                leg.regrowAt = 0
                leg.health = config.legMaxHealth.toFloat()
                setChanged()
            }
            if (leg.health > 0f) mask = mask or (1 shl slot.ordinal)
            val growTicks = minOf(60.0, config.legRegenSeconds * 20.0)
            val growth = if (leg.regrowAt == 0L) 1f else (1.0 - (leg.regrowAt - world.gameTime) / growTicks).coerceIn(0.0, 0.999).toFloat()
            val hip = ship.shipToWorld.transformPosition(slot.hip(blockPos, facing))
            val outward = ship.kinematics.rotation.transform(slot.stance(facing))
            val toe = pose?.feet?.get(slot.ordinal) ?: Vector3d(center).fma(scale, outward).add(0.0, -SpiderLeg.RIDE_HEIGHT * scale, 0.0)
            val knee = SpiderLeg.knee(hip, toe, outward.normalize(), scale)
            val load = pose?.strain ?: 0.0
            val entity = leg.entity
            if (entity != null && !entity.isRemoved) {
                entity.update(facing, toe, knee, growth, load)
            } else {
                val fresh = ClockworkEntities.WANDERLITE_SPIDER_LEG.create(world) ?: continue
                fresh.bind(blockPos, ship.id, slot)
                fresh.update(facing, toe, knee, growth, load)
                if (world.addFreshEntity(fresh)) leg.entity = fresh
            }
            if (load > 0.75 && growth == 1f && world.random.nextInt(if (load > 1.0) 48 else 140) == 0) {
                world.sendParticles(ParticleTypes.ELECTRIC_SPARK, knee.x, knee.y, knee.z, 2, 0.09, 0.08, 0.09, 0.02)
                world.playSound(null, knee.x, knee.y, knee.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.35f, 0.65f)
            }
        }
        return mask
    }

    internal fun owns(entity: WanderliteSpiderLegEntity) = entity.slot?.let { legs[it.ordinal].entity === entity } == true

    internal fun damage(entity: WanderliteSpiderLegEntity, amount: Float): Boolean {
        val world = level as? ServerLevel ?: return false
        val leg = entity.slot?.let { legs[it.ordinal] } ?: return false
        if (leg.entity !== entity || leg.health <= 0f) return false
        leg.health = (leg.health - amount).coerceAtLeast(0f)
        val shattered = leg.health == 0f
        if (shattered) {
            leg.regrowAt = world.gameTime + (config.legRegenSeconds * 20).roundToLong().coerceAtLeast(1)
            entity.growth = 0f
            controller?.let { control ->
                control.command = control.command?.let { it.copy(alive = it.alive and (1 shl entity.slot!!.ordinal).inv()) }
            }
        }
        val point = entity.boundingBox.center
        world.broadcastEntityEvent(entity, 2)
        world.sendParticles(BlockParticleOption(ParticleTypes.BLOCK, ClockworkBlocks.WANDERLITE_BLOCK.defaultState),
            point.x, point.y, point.z, if (shattered) 28 else 5, 0.18, 0.18, 0.18, if (shattered) 0.18 else 0.04)
        world.playSound(null, point.x, point.y, point.z, if (shattered) SoundEvents.AMETHYST_CLUSTER_BREAK else SoundEvents.AMETHYST_BLOCK_HIT,
            SoundSource.BLOCKS, if (shattered) 1f else 0.7f, 0.85f + world.random.nextFloat() * 0.3f)
        setChanged()
        return true
    }

    private fun hunt(world: ServerLevel, ship: LoadedServerShip, center: Vector3d, facing: Direction, mask: Int): Vec3? {
        val origin = center.toMinecraft()
        val range = config.aggroRange
        val player = world.getNearestPlayer(origin.x, origin.y, origin.z, range) {
            it is Player && it.isAlive && !it.isSpectator && !it.isCreative
        } ?: return null
        val bounds = world.transformAabbToWorld(player.boundingBox)
        val target = bounds.center
        val local = SpiderLeg.center(blockPos).add(0.70 * facing.stepX, -0.12, 0.70 * facing.stepZ)
        val mouth = ship.shipToWorld.transformPosition(local).toMinecraft()
        val weak = collapsed || Integer.bitCount(mask) <= 2
        val reach = (if (weak) 0.32 else 0.65) * ship.kinematics.scaling.x()
        if (bounds.distanceToSqr(mouth) > reach * reach || (lastBite != 0L && world.gameTime - lastBite < 24) ||
            target.subtract(origin).dot(mouth.subtract(origin)) <= 0.0) return target
        val nearest = Vec3(mouth.x.coerceIn(bounds.minX, bounds.maxX), mouth.y.coerceIn(bounds.minY, bounds.maxY), mouth.z.coerceIn(bounds.minZ, bounds.maxZ))
        if (world.clipIncludeShips(ClipContext(mouth, nearest, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).type != HitResult.Type.MISS) return target
        lastBite = world.gameTime
        biteTicks = 8
        sendData()
        val type = world.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(BITE)
        if (player.hurt(DamageSource(type, mouth), (config.biteDamage * if (weak) 0.35 else 1.0).toFloat())) {
            player.knockback(if (weak) 0.18 else 0.65, origin.x - target.x, origin.z - target.z)
            player.hurtMarked = true
        }
        world.playSound(null, mouth.x, mouth.y, mouth.z, SoundEvents.FOX_BITE, SoundSource.HOSTILE, 0.95f, 0.7f)
        return target
    }

    internal fun feed(player: Player, stack: ItemStack) {
        val world = level as? ServerLevel ?: return
        if (!player.abilities.instabuild) stack.shrink(1)
        val crippled = collapsed || legs.count { it.health > 0f } <= 2
        if (crippled) crippledFeedings++
        val success = (crippled && crippledFeedings >= 3) || world.random.nextFloat() < if (crippled) 0.5f else 0.15f
        val center = worldPoint(world)
        if (success) {
            ownerUuid = player.uuid
            world.setBlockAndUpdate(blockPos, blockState.setValue(WanderliteSpiderCoreBlock.TAMED, true))
            controller?.let { it.command = it.command?.copy(target = null) }
            world.playSound(null, center.x, center.y, center.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 1f, 1.3f)
        }
        world.sendParticles(if (success) ParticleTypes.HEART else ParticleTypes.ELECTRIC_SPARK,
            center.x, center.y + 0.55, center.z, if (success) 8 else 4, 0.36, 0.18, 0.36, 0.03)
        setChanged()
    }

    private fun worldPoint(world: ServerLevel): Vector3d {
        val center = SpiderLeg.center(blockPos)
        return world.getLoadedShipManagingPos(blockPos)?.shipToWorld?.transformPosition(center) ?: center
    }

    internal fun saddle(player: Player, stack: ItemStack) {
        val world = level as? ServerLevel ?: return
        world.setBlockAndUpdate(blockPos, blockState.setValue(WanderliteSpiderCoreBlock.SADDLED, true))
        if (!player.abilities.instabuild) stack.shrink(1)
        val p = worldPoint(world)
        world.playSound(null, p.x, p.y, p.z, SoundEvents.HORSE_SADDLE, SoundSource.NEUTRAL, 0.9f, 1.0f)
    }

    internal fun unsaddle(player: Player) {
        val world = level as? ServerLevel ?: return
        if (seat?.isVehicle == true) return
        world.setBlockAndUpdate(blockPos, blockState.setValue(WanderliteSpiderCoreBlock.SADDLED, false))
        val saddle = ItemStack(Items.SADDLE)
        if (!player.inventory.add(saddle)) player.drop(saddle, false)
    }

    internal fun mount(player: Player) {
        val world = level as? ServerLevel ?: return
        if (seat?.isVehicle == true || player.isPassenger || world.getLoadedShipManagingPos(blockPos) == null) return
        seat?.discard()
        val mount = ClockworkEntities.WANDERLITE_SPIDER_SEAT.create(world) ?: return
        mount.setPos(blockPos.x + 0.5, blockPos.y + 0.97, blockPos.z + 0.5)
        if (!world.addFreshEntity(mount)) return
        seat = mount
        if (!player.startRiding(mount, true)) mount.discard()
    }

    private fun detach() {
        controller?.let { control ->
            control.command = null
            attachedShip?.takeIf { it.getAttachment(WanderliteSpiderController::class.java) === control }
                ?.removeAttachment(WanderliteSpiderController::class.java)
        }
        controller = null
        attachedShip = null
        for (leg in legs) {
            leg.entity?.discard()
            leg.entity = null
        }
        seat?.ejectPassengers()
        seat?.discard()
        seat = null
    }

    override fun invalidate() {
        detach()
        super.invalidate()
    }

    override fun write(tag: CompoundTag, clientPacket: Boolean) {
        super.write(tag, clientPacket)
        if (clientPacket) {
            tag.putInt("BiteTicks", biteTicks)
            return
        }
        ownerUuid?.let { tag.putUUID("Owner", it) }
        tag.putInt("CrippledFeedings", crippledFeedings)
        tag.putBoolean("Collapsed", collapsed)
        tag.put("Legs", ListTag().apply {
            for (leg in legs) add(CompoundTag().apply {
                putFloat("Health", leg.health)
                putLong("RegrowAt", leg.regrowAt)
            })
        })
    }

    override fun read(tag: CompoundTag, clientPacket: Boolean) {
        super.read(tag, clientPacket)
        if (clientPacket) {
            biteTicks = tag.getInt("BiteTicks")
            return
        }
        ownerUuid = if (tag.hasUUID("Owner")) tag.getUUID("Owner") else null
        crippledFeedings = tag.getInt("CrippledFeedings")
        collapsed = tag.getBoolean("Collapsed")
        val saved = tag.getList("Legs", Tag.TAG_COMPOUND.toInt())
        for (i in 0 until minOf(saved.size, legs.size)) {
            val data = saved.getCompound(i)
            legs[i].regrowAt = data.getLong("RegrowAt")
            legs[i].health = if (legs[i].regrowAt > 0) 0f else data.getFloat("Health").coerceIn(0.01f, config.legMaxHealth.toFloat())
        }
    }

    companion object {
        private val BITE = ResourceKey.create(Registries.DAMAGE_TYPE, ClockworkMod.asResource("wanderlite_spider_bite"))
    }
}
