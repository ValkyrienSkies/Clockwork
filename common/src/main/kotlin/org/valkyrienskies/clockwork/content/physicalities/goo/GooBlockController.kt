package org.valkyrienskies.clockwork.content.physicalities.goo

import net.minecraft.core.BlockPos
import net.minecraft.core.particles.BlockParticleOption
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.util.Mth
import org.joml.Vector3d
import org.joml.Vector3dc
import org.valkyrienskies.clockwork.ClockworkBlocks
import org.valkyrienskies.core.api.VsBeta
import org.valkyrienskies.core.api.bodies.PhysVsBody
import org.valkyrienskies.core.api.bodies.properties.BodyKinematics
import org.valkyrienskies.core.api.event.RegisteredListener
import org.valkyrienskies.core.api.events.CollisionEvent
import org.valkyrienskies.core.api.physics.ContactPoint
import org.valkyrienskies.core.api.util.GameTickOnly
import org.valkyrienskies.core.api.util.PhysTickOnly
import org.valkyrienskies.core.api.world.PhysLevel
import org.valkyrienskies.core.internal.world.VsiPhysLevel
import org.valkyrienskies.mod.api.vsApi
import org.valkyrienskies.mod.common.dimensionId
import org.valkyrienskies.mod.common.shipObjectWorld
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.abs

@OptIn(VsBeta::class, PhysTickOnly::class)
internal object GooBlockController {
    private const val EDGE_TOLERANCE = 0.01
    private val dimensions = ConcurrentHashMap<String, Dimension>()
    private var persistentContacts: RegisteredListener? = null

    private class Dimension(@Volatile var groundId: Long?) {
        val blocks = ConcurrentHashMap.newKeySet<Long>()
        val impacts = ConcurrentLinkedQueue<Impact>()

        // Only the physics thread touches these.
        val before = HashMap<Long, BodyKinematics>()
        val impulses = ArrayDeque<Bounce>()
        val cooldowns = HashMap<Pair<Long, Long>, Long>()
        var step = 0L
    }

    private class Collider(val body: PhysVsBody?, val before: BodyKinematics?, val hasBlocks: Boolean) {
        val motion = body?.kinematics
        val dynamicId = body?.takeUnless { it.isStatic }?.id

        fun inversePointMass(point: Vector3dc, normal: Vector3dc): Double? {
            if (body == null || motion == null || body.isStatic) return 0.0
            return GooBouncePhysics.inversePointMass(body.inertiaData, motion, point, normal)
        }
    }

    private data class Contact(val point: Vector3d, val normal: Vector3d, val incomingVelocity: Vector3d)
    private data class Bounce(val bodyA: Long?, val bodyB: Long?, val point: Vector3dc, val impulse: Vector3dc)
    private data class Impact(val point: Vector3dc, val speed: Double)

    @OptIn(GameTickOnly::class)
    fun register(level: ServerLevel, pos: BlockPos) {
        val state = dimensions.computeIfAbsent(level.dimensionId) { Dimension(level.shipObjectWorld.dimensionToGroundBodyIdImmutable[it]) }
        if (state.blocks.add(pos.asLong()) && persistentContacts == null) {
            persistentContacts = vsApi.collisionPersistEvent.on(::onCollision)
        }
    }

    fun remove(level: ServerLevel, pos: BlockPos) {
        val blocks = dimensions[level.dimensionId]?.blocks ?: return
        if (blocks.remove(pos.asLong()) && blocks.isEmpty() && dimensions.values.all { it.blocks.isEmpty() }) {
            stopPersistentContacts()
        }
    }

    fun clear() {
        stopPersistentContacts()
        dimensions.clear()
    }

    private fun stopPersistentContacts() {
        persistentContacts?.unregister()
        persistentContacts = null
    }

    @PhysTickOnly
    fun physicsTick(level: PhysLevel, delta: Double) {
        val state = dimensions[level.dimension] ?: return
        if (!delta.isFinite() || delta <= 0.0) return
        while (state.impulses.isNotEmpty()) {
            val bounce = state.impulses.removeFirst()
            val force = bounce.impulse.div(delta, Vector3d())
            if (!force.isFinite) continue
            bounce.bodyA?.let(level::getBodyById)?.takeUnless { it.isStatic }?.applyWorldForce(force, bounce.point)
            bounce.bodyB?.let(level::getBodyById)?.takeUnless { it.isStatic }?.applyWorldForce(force.negate(Vector3d()), bounce.point)
        }

        state.before.clear()
        if (state.blocks.isEmpty()) {
            state.cooldowns.clear()
            return
        }
        state.step++
        state.cooldowns.values.removeIf { it <= state.step }
        for (ship in (level as VsiPhysLevel).getAllPhysShips()) {
            if (!ship.isStatic && !ship.isSleeping) state.before[ship.id] = ship.kinematics
        }
    }

    @PhysTickOnly
    fun onCollision(event: CollisionEvent) {
        val state = dimensions[event.dimensionId] ?: return
        if (state.blocks.isEmpty()) return
        val idA = event.shipIdA
        val idB = event.shipIdB
        val pair = if (idA < idB) idA to idB else idB to idA
        if (pair in state.cooldowns) return
        val a = collider(event.physLevel, state, idA) ?: return
        val b = collider(event.physLevel, state, idB) ?: return
        if (a.dynamicId == null && b.dynamicId == null) return
        val (point, normal, incomingVelocity) = gooContact(state.blocks, event.contactPoints, a, b) ?: return
        val incoming = -incomingVelocity.dot(normal)
        if (!incoming.isFinite() || incoming < GooBouncePhysics.MIN_IMPACT_SPEED) return
        val outgoing = GooBouncePhysics.pointVelocity(point, a.motion)
            .sub(GooBouncePhysics.pointVelocity(point, b.motion)).dot(normal)
        val inverseA = a.inversePointMass(point, normal) ?: return
        val inverseB = b.inversePointMass(point, normal) ?: return
        val impulse = GooBouncePhysics.correctiveImpulse(incoming, outgoing, inverseA + inverseB) ?: return
        if (impulse > 0.0) state.impulses.addLast(Bounce(a.dynamicId, b.dynamicId, point, normal.mul(impulse)))
        state.cooldowns[pair] = state.step + 2
        state.impacts.add(Impact(point, incoming))
    }

    private fun collider(level: PhysLevel, state: Dimension, id: Long): Collider? {
        if (id == state.groundId) return Collider(null, null, true)
        val body = level.getBodyById(id) ?: return null
        return Collider(body, state.before[id] ?: body.prevTickKinematics, level.getShipById(id) != null)
    }

    private fun gooContact(blocks: Set<Long>, contacts: Collection<ContactPoint>, a: Collider, b: Collider): Contact? {
        val point = Vector3d()
        val normal = Vector3d()
        val velocity = Vector3d()
        var count = 0
        for (contact in contacts) {
            if (!contact.position.isFinite || !contact.separation.isFinite()) continue
            val direction = contact.normal.normalize(Vector3d())
            if (!direction.isFinite) continue
            val before = GooBouncePhysics.pointVelocity(contact.position, a.motion, a.before)
                .sub(GooBouncePhysics.pointVelocity(contact.position, b.motion, b.before))
            val relative = if (before.isFinite) before else contact.velocity
            val speed = -relative.dot(direction)
            if (!speed.isFinite() || abs(speed) < GooBouncePhysics.MIN_IMPACT_SPEED) continue
            // The impulse on A points into A's goo face, or out of B's.
            val sign = outwardSign(blocks, a, contact, direction)?.let { -it }
                ?: outwardSign(blocks, b, contact, direction) ?: continue
            if (speed * sign <= 0.0) continue
            point.add(contact.position)
            normal.fma(sign, direction)
            velocity.add(relative)
            count++
        }
        if (count == 0 || normal.lengthSquared() < 1e-12) return null
        return Contact(point.div(count.toDouble()), normal.normalize(), velocity.div(count.toDouble()))
    }

    private fun outwardSign(blocks: Set<Long>, collider: Collider, contact: ContactPoint, normal: Vector3dc): Double? {
        if (!collider.hasBlocks) return null
        val point = Vector3d(contact.position)
        val direction = Vector3d(normal)
        collider.motion?.toModel?.let {
            it.transformPosition(point)
            it.transformDirection(direction)
            if (direction.lengthSquared() > 1e-12) direction.normalize()
        }
        if (!point.isFinite || !direction.isFinite) return null
        val depth = abs(contact.separation.toDouble()) + EDGE_TOLERANCE
        return gooFace(blocks, point, direction, 0.0)
            ?: gooFace(blocks, point, direction, depth)
            ?: gooFace(blocks, point, direction, -depth)
    }

    private fun gooFace(blocks: Set<Long>, point: Vector3d, direction: Vector3d, offset: Double): Double? {
        val px = point.x + offset * direction.x
        val py = point.y + offset * direction.y
        val pz = point.z + offset * direction.z
        for (x in Mth.floor(px - EDGE_TOLERANCE)..Mth.floor(px + EDGE_TOLERANCE)) {
            for (y in Mth.floor(py - EDGE_TOLERANCE)..Mth.floor(py + EDGE_TOLERANCE)) {
                for (z in Mth.floor(pz - EDGE_TOLERANCE)..Mth.floor(pz + EDGE_TOLERANCE)) {
                    if (BlockPos.asLong(x, y, z) !in blocks) continue
                    val side = direction.dot(point.x - x - 0.5, point.y - y - 0.5, point.z - z - 0.5)
                    if (side.isFinite() && side != 0.0) return if (side > 0.0) 1.0 else -1.0
                }
            }
        }
        return null
    }

    @OptIn(GameTickOnly::class)
    fun tick(level: ServerLevel) {
        val state = dimensions[level.dimensionId] ?: return
        if (state.blocks.isEmpty() && state.impacts.isEmpty()) return
        state.groundId = level.shipObjectWorld.dimensionToGroundBodyIdImmutable[level.dimensionId]
        while (true) {
            val (point, speed) = state.impacts.poll() ?: break
            val volume = (0.35 + speed * 0.1).coerceAtMost(2.0).toFloat()
            val pitch = (1.2 - speed * 0.025).coerceAtLeast(0.65).toFloat()
            level.playSound(null, point.x(), point.y(), point.z(), SoundEvents.SLIME_BLOCK_FALL, SoundSource.BLOCKS, volume, pitch)
            level.sendParticles(BlockParticleOption(ParticleTypes.BLOCK, ClockworkBlocks.GOO_BLOCK.defaultState),
                point.x(), point.y(), point.z(), (4 + speed * 3).coerceAtMost(48.0).toInt(),
                0.18, 0.18, 0.18, (speed * 0.035).coerceAtMost(0.4))
        }
    }
}
