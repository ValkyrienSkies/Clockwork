package org.valkyrienskies.clockwork.content.adventure.fauna.spider

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.Vec3i
import net.minecraft.core.particles.BlockParticleOption
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.core.registries.Registries
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import net.minecraft.resources.ResourceKey
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.tags.DamageTypeTags
import net.minecraft.tags.FluidTags
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.player.Player
import net.minecraft.world.entity.projectile.Projectile
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING
import net.minecraft.world.level.block.LiquidBlock
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import org.joml.Vector3d
import org.valkyrienskies.clockwork.ClockworkBlocks
import org.valkyrienskies.clockwork.ClockworkConfig
import org.valkyrienskies.clockwork.ClockworkEntities
import org.valkyrienskies.clockwork.ClockworkMod
import org.valkyrienskies.core.api.VsBeta
import org.valkyrienskies.core.api.ships.LoadedServerShip
import org.valkyrienskies.core.api.util.GameTickOnly
import org.valkyrienskies.mod.common.getLoadedShipManagingPos
import org.valkyrienskies.mod.common.transformAabbToWorld
import org.valkyrienskies.mod.common.util.IEntityDraggingInformationProvider
import org.valkyrienskies.mod.common.util.toMinecraft
import org.valkyrienskies.mod.common.world.clipIncludeShips
import java.util.Collections
import java.util.UUID
import java.util.WeakHashMap
import kotlin.math.floor
import kotlin.math.roundToLong

@OptIn(GameTickOnly::class, VsBeta::class)
class WanderliteSpiderCoreBlockEntity(type: BlockEntityType<WanderliteSpiderCoreBlockEntity>, pos: BlockPos, state: BlockState) :
    SmartBlockEntity(type, pos, state) {
    private val config get() = ClockworkConfig.SERVER.wanderliteSpider
    private class Leg(var health: Float, var regrowAt: Long = 0) {
        val segments = arrayOfNulls<WanderliteSpiderLegEntity>(SpiderLeg.SEGMENTS)
        private val projectiles = Collections.newSetFromMap(WeakHashMap<Entity, Boolean>())
        private val hurtUntil = HashMap<Any, Long>()

        fun accepts(source: DamageSource, tick: Long): Boolean {
            val direct = source.directEntity
            val explosion = source.`is`(DamageTypeTags.IS_EXPLOSION)
            if (!explosion && direct != null && (direct is Projectile || source.`is`(DamageTypeTags.IS_PROJECTILE)))
                return projectiles.add(direct)
            hurtUntil.values.removeIf { it <= tick }
            val key = if (explosion) source else direct?.id ?: source.type()
            return hurtUntil.putIfAbsent(key, tick + if (explosion) 1L else 5L) == null
        }
    }
    private data class HuntTarget(val player: Player, val pos: Vec3, val visible: Boolean)

    private val legs = Array(SpiderLeg.entries.size) { Leg(config.legMaxHealth.toFloat()) }
    private var attachedShip: LoadedServerShip? = null
    private var controller: WanderliteSpiderController? = null
    private var pathfinder: SpiderPathfinder? = null
    private var collapsed = false
    private var ownerUuid: UUID? = null
    private var targetUuid: UUID? = null
    private var crippledFeedings = 0
    private var lastBite = 0L
    private var lastSnap = Long.MIN_VALUE
    private var hadTarget = false
    private var nextChitter = 0L
    private var nextLook = 0L
    private var lookUntil = 0L
    private var lookAt: Vec3? = null
    private var previousPose: WanderliteSpiderController.Pose? = null
    internal var windup = false
        private set
    internal var biteTicks = 0
        private set
    internal var seat: WanderliteSpiderSeatEntity? = null
        private set

    override fun addBehaviours(behaviours: MutableList<BlockEntityBehaviour>) {}

    override fun tick() {
        super.tick()
        if (biteTicks > 0) biteTicks--
        val world = level as? ServerLevel ?: return
        clearFace(world)
        val ship = world.getLoadedShipManagingPos(blockPos)
        if (ship !== attachedShip) {
            if (attachedShip != null) detach()
            attachedShip = ship
            if (ship != null) {
                controller = ship.getAttachment(WanderliteSpiderController::class.java)
                    ?: WanderliteSpiderController(collapsed).also { ship.setAttachment(it) }
                pathfinder = SpiderPathfinder(world, ship.id)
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
        val tamed = blockState.getValue(WanderliteSpiderCoreBlock.TAMED)
        val onDeck = world.players().filter {
            it.isAlive && (tamed || !it.isCreative) && !it.isSpectator && standingOn(it, ship.id)
        }
        val riderOnBack = !tamed && !collapsed && Integer.bitCount(mask) >= 3 && onDeck.isNotEmpty()
        if (riderOnBack && pose?.rodeo == true && pose.bucks != (previousPose?.bucks ?: 0L)) {
            val side = ship.kinematics.rotation.transform(Vector3d(facing.stepZ.toDouble(), 0.0, -facing.stepX.toDouble()))
            if (pose.bucks % 2 == 0L) side.negate()
            for (player in onDeck) {
                val outward = Vector3d(player.x - center.x, 0.0, player.z - center.z)
                if (outward.lengthSquared() > 0.04) outward.normalize() else outward.set(side)
                outward.fma(0.35, side).normalize(0.55)
                player.push(outward.x, 0.29, outward.z)
                player.hurtMarked = true
            }
        }
        val huntTarget = if (tamed || riderOnBack) {
            targetUuid = null
            null
        } else hunt(world, ship, center, facing, mask)
        val prey = huntTarget?.pos
        if (prey != null && !hadTarget) {
            sound(world, center, SoundEvents.SPIDER_AMBIENT, 0.9f, 0.8f)
            sound(world, center, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.6f, 0.78f)
        }
        hadTarget = prey != null
        val driver = seat?.takeIf { it.isVehicle && !it.isRemoved }
        val water = waterSurface(world, center, ship.kinematics.scaling.x())
        val forward = ship.kinematics.rotation.transform(Vector3d(facing.stepX.toDouble(), 0.0, facing.stepZ.toDouble()))
        val canPathfind = driver == null && !riderOnBack && !collapsed && Integer.bitCount(mask) >= 3 && !tamed
        val navOrder = pathfinder?.tick(
            ship = ship,
            corePos = blockPos,
            center = center,
            forward = forward,
            pose = pose,
            waterSurfaceY = water,
            aggroRange = config.aggroRange,
            prey = huntTarget?.player,
            preyPos = prey,
            canMove = canPathfind,
            allowWander = !tamed && onDeck.isEmpty(),
        )
        val idle = prey == null && navOrder == null && driver == null && onDeck.isEmpty()
        val interest = if (idle) idleLook(world, center, tamed, ship.id) else null
        updateSounds(world, center, tamed, idle, pose)
        if (pose?.swimming == true && water.isFinite() && world.gameTime % 4 == 0L) {
            val slot = SpiderLeg.entries[(world.gameTime / 4 % legs.size).toInt()]
            if (slot.alive(mask and pose.paddling)) {
                val toe = pose.feet[slot.ordinal]
                world.sendParticles(ParticleTypes.SPLASH, toe.x, water, toe.z, 3, 0.12, 0.02, 0.12, 0.03)
                world.sendParticles(ParticleTypes.BUBBLE, toe.x, minOf(water - 0.1, toe.y), toe.z, 2, 0.1, 0.06, 0.1, 0.01)
                if (world.gameTime % 32 == 0L) sound(world, center, SoundEvents.GENERIC_SWIM, 0.3f, 0.9f)
            }
        }
        control.command = WanderliteSpiderController.Command(
            core = blockPos,
            facing = facing,
            alive = mask,
            throttle = driver?.forward ?: 0,
            steer = driver?.steer ?: 0,
            tamed = tamed,
            sprinting = driver?.sprinting == true,
            riderOnBack = riderOnBack,
            moveTarget = navOrder?.waypoint,
            moveFinal = navOrder?.finalNode ?: true,
            moveSpeedScale = navOrder?.speedScale ?: 1.0,
            climbTarget = navOrder?.climbTarget ?: false,
            prey = prey,
            preyVisible = huntTarget?.visible ?: false,
            lookAt = interest,
            jump = driver?.jump ?: 0L,
            bite = lastBite,
            waterSurfaceY = water,
        )
    }

    private fun waterSurface(world: ServerLevel, center: Vector3d, scale: Double): Double {
        val low = maxOf(world.minBuildHeight, floor(center.y - SpiderLeg.RIDE_HEIGHT * scale).toInt())
        val high = minOf(world.maxBuildHeight - 1, floor(center.y + 1.5 * scale).toInt())
        val pos = BlockPos.MutableBlockPos()
        var highest = Double.NEGATIVE_INFINITY
        for (sample in WATER_SAMPLES) {
            val x = floor(center.x + sample.x * 0.8).toInt()
            val z = floor(center.z + sample.z * 0.8).toInt()
            for (y in high downTo low) {
                pos.set(x, y, z)
                val fluid = world.getFluidState(pos)
                if (fluid.`is`(FluidTags.WATER)) {
                    highest = maxOf(highest, y + fluid.getHeight(world, pos).toDouble())
                    break
                }
            }
        }
        return if (highest.isFinite()) highest else Double.NaN
    }

    internal fun clearFace(world: ServerLevel) {
        val front = blockPos.relative(blockState.getValue(FACING))
        if (!world.isLoaded(front)) return
        val state = world.getBlockState(front)
        if (state.isAir || state.getDestroySpeed(world, front) < 0f) return
        val cleared = if (state.block is LiquidBlock) world.setBlockAndUpdate(front, Blocks.AIR.defaultBlockState())
            else world.destroyBlock(front, true)
        if (cleared) snapAtBlock(world)
    }

    internal fun snapAtBlock(world: ServerLevel) {
        if (lastSnap == world.gameTime) return
        lastSnap = world.gameTime
        biteTicks = 6
        sendData()
        sound(world, worldPoint(world), SoundEvents.FOX_BITE, 0.8f, 1.1f)
    }

    private fun standingOn(entity: LivingEntity, shipId: Long): Boolean {
        val drag = (entity as IEntityDraggingInformationProvider).draggingInformation
        return !entity.isPassenger && drag.lastShipStoodOn == shipId && drag.ticksSinceStoodOnShip <= 2 && drag.isEntityBeingDraggedByAShip()
    }

    private fun idleLook(world: ServerLevel, center: Vector3d, tamed: Boolean, shipId: Long): Vec3? {
        val now = world.gameTime
        if (now >= nextLook) {
            nextLook = now + 65 + world.random.nextInt(105)
            lookUntil = now + 25 + world.random.nextInt(30)
            val range = if (tamed) 9.0 else (config.aggroRange + 4.0).coerceIn(9.0, 32.0)
            val point = center.toMinecraft()
            val nearby = world.getEntitiesOfClass(LivingEntity::class.java, AABB.ofSize(point, 2 * range, 2 * range, 2 * range)) {
                it.isAlive && !it.isSpectator && (it is Player || it is Mob) && it.distanceToSqr(point) <= range * range &&
                    !standingOn(it, shipId)
            }
            lookAt = nearby.minByOrNull { it.distanceToSqr(point) }?.position()
        }
        return if (now < lookUntil) lookAt else null
    }

    private fun updateSounds(world: ServerLevel, center: Vector3d, tamed: Boolean, idle: Boolean, pose: WanderliteSpiderController.Pose?) {
        val last = previousPose
        previousPose = pose
        val opening = !tamed && pose?.pounce == WanderliteSpiderController.Pounce.WINDUP
        var sync = windup != opening
        windup = opening
        if (opening && sync) {
            sound(world, center, SoundEvents.SPIDER_AMBIENT, 1f, 1.38f)
            sound(world, center, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.65f, 1.2f)
        }
        if (pose != null) {
            if (!tamed && pose.pounce == WanderliteSpiderController.Pounce.LAUNCH && pose.pounce != last?.pounce) {
                biteTicks = 8
                sync = true
                sound(world, center, SoundEvents.FOX_BITE, 1f, 0.95f)
                sound(world, center, SoundEvents.SPIDER_AMBIENT, 0.85f, 1.55f)
                sound(world, center, SoundEvents.AMETHYST_BLOCK_CHIME, 0.65f, 1.45f)
            }
            if (pose.touchdowns != (last?.touchdowns ?: 0L)) {
                val volume = (0.16 + 0.018 * pose.speed.coerceAtMost(15.0)).toFloat()
                val pitch = 1.05f + world.random.nextFloat() * 0.25f
                sound(world, center, SoundEvents.SPIDER_STEP, volume, pitch)
                sound(world, center, SoundEvents.AMETHYST_CLUSTER_STEP, volume * 0.48f, pitch + 0.28f)
            }
            if (!tamed && pose.bucks != (last?.bucks ?: 0L)) {
                biteTicks = 6
                sync = true
                sound(world, center, SoundEvents.SPIDER_AMBIENT, 0.78f, 1.22f)
            }
            if (pose.heaves != (last?.heaves ?: 0L)) {
                sound(world, center, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.88f, 0.55f)
                sound(world, center, SoundEvents.SPIDER_AMBIENT, 0.7f, 0.72f)
                world.sendParticles(ParticleTypes.ELECTRIC_SPARK, center.x, center.y, center.z, 12, 0.65, 0.3, 0.65, 0.06)
            }
        }
        if (world.gameTime >= nextChitter) {
            if (idle && nextChitter != 0L) {
                val pitch = if (tamed) 1.46f else 1.03f
                sound(world, center, SoundEvents.SPIDER_AMBIENT, if (tamed) 0.25f else 0.38f, pitch)
                sound(world, center, SoundEvents.AMETHYST_BLOCK_CHIME, 0.16f, pitch + 0.15f)
                if (biteTicks == 0) biteTicks = 4
                sync = true
            }
            nextChitter = world.gameTime + 100 + world.random.nextInt(101)
        }
        if (sync) sendData()
    }

    private fun sound(world: ServerLevel, point: Vector3d, event: SoundEvent, volume: Float, pitch: Float) {
        world.playSound(null, point.x, point.y, point.z, event, SoundSource.NEUTRAL, volume, pitch)
    }

    private fun updateLegs(world: ServerLevel, ship: LoadedServerShip, center: Vector3d, facing: Direction,
                           pose: WanderliteSpiderController.Pose?): Int {
        val scale = ship.kinematics.scaling.x()
        val up = ship.kinematics.rotation.transform(Vector3d(0.0, 1.0, 0.0))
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
            val toe = pose?.feet?.get(slot.ordinal)?.let { Vector3d(it) }
                ?: Vector3d(center).fma(scale, outward).fma(-SpiderLeg.RIDE_HEIGHT * scale, up)
            SpiderLeg.clampReach(hip, toe, SpiderLeg.REACH * scale * 0.995)
            val knee = SpiderLeg.knee(hip, toe, outward.normalize(), up, scale)
            val load = pose?.strain ?: 0.0
            for (segment in leg.segments.indices) {
                val existing = leg.segments[segment]?.takeUnless { it.isRemoved }
                val entity = existing ?: ClockworkEntities.WANDERLITE_SPIDER_LEG.create(world)?.also {
                    it.bind(blockPos, ship.id, slot, segment)
                } ?: continue
                entity.update(facing, toe, SpiderLeg.segmentCenter(segment, hip, knee, toe), growth, load, scale.toFloat())
                if (existing == null && world.addFreshEntity(entity)) leg.segments[segment] = entity
            }
            if (load > 0.75 && growth == 1f && world.random.nextInt(if (load > 1.0) 48 else 140) == 0) {
                world.sendParticles(ParticleTypes.ELECTRIC_SPARK, knee.x, knee.y, knee.z, 2, 0.09, 0.08, 0.09, 0.02)
                world.playSound(null, knee.x, knee.y, knee.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.35f, 0.65f)
            }
        }
        return mask
    }

    internal fun owns(entity: WanderliteSpiderLegEntity) = entity.slot?.let { legs[it.ordinal].segments.getOrNull(entity.segment) === entity } == true

    internal fun damage(entity: WanderliteSpiderLegEntity, source: DamageSource, amount: Float): Boolean {
        val world = level as? ServerLevel ?: return false
        val slot = entity.slot ?: return false
        val leg = legs[slot.ordinal]
        if (!owns(entity) || leg.health <= 0f || !leg.accepts(source, world.gameTime)) return false
        leg.health = (leg.health - amount).coerceAtLeast(0f)
        val shattered = leg.health == 0f
        if (shattered) {
            leg.regrowAt = world.gameTime + (config.legRegenSeconds * 20).roundToLong().coerceAtLeast(1)
            for (segment in leg.segments) {
                segment?.growth = 0f
                segment?.clearFire()
            }
            controller?.let { control ->
                control.command = control.command?.let { it.copy(alive = it.alive and (1 shl slot.ordinal).inv()) }
            }
        }
        val point = entity.boundingBox.center
        SpiderImpact.from(world, source, amount, point)?.let { controller?.queueImpact(it) }
        leg.segments[0]?.let { world.broadcastEntityEvent(it, 2) }
        world.sendParticles(BlockParticleOption(ParticleTypes.BLOCK, ClockworkBlocks.WANDERLITE_BLOCK.defaultState),
            point.x, point.y, point.z, if (shattered) 28 else 5, 0.18, 0.18, 0.18, if (shattered) 0.18 else 0.04)
        world.playSound(null, point.x, point.y, point.z, if (shattered) SoundEvents.AMETHYST_CLUSTER_BREAK else SoundEvents.AMETHYST_BLOCK_HIT,
            SoundSource.BLOCKS, if (shattered) 1f else 0.7f, 0.85f + world.random.nextFloat() * 0.3f)
        setChanged()
        return true
    }

    private fun hunt(world: ServerLevel, ship: LoadedServerShip, center: Vector3d, facing: Direction, mask: Int): HuntTarget? {
        val origin = center.toMinecraft()
        val range = config.aggroRange
        if (range <= 0.0) {
            targetUuid = null
            return null
        }
        val leashRange = maxOf(range * 1.4, range + 6.0)
        val valid: (Player) -> Boolean = { it.isAlive && !it.isSpectator && !it.isCreative }
        val locked = targetUuid?.let { world.getPlayerByUUID(it) }?.takeIf {
            valid(it) && it.distanceToSqr(origin.x, origin.y, origin.z) <= leashRange * leashRange
        }
        val closest = world.getNearestPlayer(origin.x, origin.y, origin.z, range) { it is Player && valid(it) }
        val player = when {
            locked == null -> closest
            closest != null && closest !== locked &&
                closest.distanceToSqr(origin.x, origin.y, origin.z) < locked.distanceToSqr(origin.x, origin.y, origin.z) * 0.4 -> closest
            else -> locked
        }
        targetUuid = player?.uuid
        if (player == null) return null
        val bounds = world.transformAabbToWorld(player.boundingBox)
        val target = bounds.center
        val local = SpiderLeg.center(blockPos).add(0.70 * facing.stepX, -0.12, 0.70 * facing.stepZ)
        val mouth = ship.shipToWorld.transformPosition(local).toMinecraft()
        val nearest = Vec3(mouth.x.coerceIn(bounds.minX, bounds.maxX), mouth.y.coerceIn(bounds.minY, bounds.maxY), mouth.z.coerceIn(bounds.minZ, bounds.maxZ))
        val visible = world.clipIncludeShips(ClipContext(mouth, nearest, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).type == HitResult.Type.MISS
        val weak = collapsed || Integer.bitCount(mask) <= 2
        val reach = (if (weak) 0.32 else 0.65) * ship.kinematics.scaling.x()
        if (bounds.distanceToSqr(mouth) > reach * reach || (lastBite != 0L && world.gameTime - lastBite < 24) ||
            target.subtract(origin).dot(mouth.subtract(origin)) <= 0.0 || !visible) return HuntTarget(player, target, visible)
        lastBite = world.gameTime
        biteTicks = 8
        sendData()
        val type = world.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(BITE)
        if (player.hurt(DamageSource(type, mouth), (config.biteDamage * if (weak) 0.35 else 1.0).toFloat())) {
            player.knockback(if (weak) 0.18 else 0.65, origin.x - target.x, origin.z - target.z)
            player.hurtMarked = true
        }
        world.playSound(null, mouth.x, mouth.y, mouth.z, SoundEvents.FOX_BITE, SoundSource.HOSTILE, 0.95f, 0.7f)
        return HuntTarget(player, target, true)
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
            targetUuid = null
            world.setBlockAndUpdate(blockPos, blockState.setValue(WanderliteSpiderCoreBlock.TAMED, true))
            pathfinder?.reset()
            controller?.let {
                it.command = it.command?.copy(tamed = true, moveTarget = null, climbTarget = false, prey = null, preyVisible = false, riderOnBack = false)
            }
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

    internal fun canMount(world: Level): Boolean {
        val above = blockPos.above()
        val higher = blockPos.above(2)
        return world.getBlockState(above).getCollisionShape(world, above).isEmpty ||
            world.getBlockState(higher).getCollisionShape(world, higher).isEmpty
    }

    internal fun mount(player: Player) {
        val world = level as? ServerLevel ?: return
        if (seat?.isVehicle == true || player.isPassenger || !canMount(world) || world.getLoadedShipManagingPos(blockPos) == null) return
        seat?.discard()
        val mount = ClockworkEntities.WANDERLITE_SPIDER_SEAT.create(world) ?: return
        mount.setPos(blockPos.x + 0.5, blockPos.y + 0.5, blockPos.z + 0.5)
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
        targetUuid = null
        pathfinder?.reset()
        pathfinder = null
        previousPose = null
        hadTarget = false
        for (leg in legs) {
            for (segment in leg.segments) segment?.discard()
            leg.segments.fill(null)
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
            tag.putBoolean("Windup", windup)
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
            windup = tag.getBoolean("Windup")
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
        private val WATER_SAMPLES = listOf(Vec3i.ZERO) + Direction.Plane.HORIZONTAL.map { it.normal }
        private val BITE = ResourceKey.create(Registries.DAMAGE_TYPE, ClockworkMod.asResource("wanderlite_spider_bite"))
    }
}
