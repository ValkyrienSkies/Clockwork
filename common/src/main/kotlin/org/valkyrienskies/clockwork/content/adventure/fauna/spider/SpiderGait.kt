package org.valkyrienskies.clockwork.content.adventure.fauna.spider

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import org.joml.Vector3d
import org.joml.Vector3dc
import org.valkyrienskies.core.api.VsBeta
import org.valkyrienskies.core.api.bodies.PhysVsBody
import org.valkyrienskies.core.api.physics.RayCastResult
import org.valkyrienskies.core.api.ships.PhysShip
import org.valkyrienskies.core.api.util.PhysTickOnly
import org.valkyrienskies.core.api.world.PhysLevel
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@OptIn(PhysTickOnly::class, VsBeta::class)
internal class SpiderGait {
    private data class Foothold(val body: Long, val local: Vector3d, val localNormal: Vector3d, val world: Vector3d, val normal: Vector3d) {
        fun position(level: PhysLevel) = level.getBodyById(body)?.kinematics?.toWorld?.transformPosition(local, Vector3d())
            ?: Vector3d(world)
        fun worldNormal(body: PhysVsBody) = body.kinematics.rotation.transform(localNormal, Vector3d())
    }

    internal data class Support(val slot: SpiderLeg, val foot: Vector3d, val normal: Vector3d, val body: PhysVsBody)
    private class Foot {
        val hip = Vector3d()
        val rest = Vector3d()
        val position = Vector3d()
        var hold: Foothold? = null
        var candidate: Foothold? = null
        var start: Foothold? = null
        var phase = 1.0
        var strideError = 0.0
    }

    private val feet = Array(SpiderLeg.entries.size) { Foot() }
    private var nextTripod = 0
    private var settle = 0.0
    var touchdowns = 0L
        private set
    val supports = ArrayList<Support>(6)
    var wallAhead: RayCastResult? = null
        private set
    fun positions() = feet.map { Vector3d(it.position) }

    fun update(level: PhysLevel, ship: PhysShip, core: BlockPos, facing: Direction, alive: Int, center: Vector3dc,
               up: Vector3dc, forward: Vector3dc, surface: Vector3dc, travel: Vector3dc, turnRate: Double, load: Double,
               plantOnly: Boolean, swimming: Boolean, seekWall: Boolean, scale: Double, dt: Double) {
        val rot = ship.kinematics.rotation
        val reach = SpiderLeg.REACH * scale
        val speed = travel.length() / scale + abs(turnRate)
        val fast = (speed / 14.5).coerceIn(0.0, 1.0)
        val swingTime = 0.19 - 0.092 * fast - 0.025 * load.coerceIn(0.0, 1.0)
        val leadTime = 0.16 - 0.057 * fast
        val maxLead = (0.95 + 0.38 * fast) * scale
        val bias = Vector3d(ship.kinematics.position).sub(center)
        bias.fma(-bias.dot(surface), surface).mul(0.7)
        if (bias.lengthSquared() > 0.65 * scale * (0.65 * scale)) bias.normalize(0.65 * scale)
        val ventral = up.negate(Vector3d())
        wallAhead = if (seekWall && up.y() > 0.45)
            level.rayCast(center, forward, 3.8 * scale + 0.55 * travel.dot(forward).coerceAtLeast(0.0), ship.id)
                ?.takeIf { it.hitNormal.y() in -0.15..0.5 && it.hitNormal.dot(forward) < -0.55 }
        else null
        var landed = false
        supports.clear()
        settle -= dt
        for (slot in SpiderLeg.entries) {
            val foot = feet[slot.ordinal]
            ship.kinematics.toWorld.transformPosition(slot.hip(core, facing), foot.hip)
            val offset = rot.transform(slot.stance(facing)).mul(scale)
            val rest = foot.rest.set(center).add(offset).add(bias)
            val lead = surface.cross(offset, Vector3d()).mul(turnRate).add(travel).mul(leadTime)
            if (lead.lengthSquared() > maxLead * maxLead) lead.normalize(maxLead)
            val point = Vector3d(rest).add(lead)
            val candidate = if (!slot.alive(alive)) null else
                foothold(level, ship, slot, point, up, forward, ventral, seekWall, scale, foot.hip, reach)
                    ?: if (lead.lengthSquared() > 0.05 * scale * scale)
                        probe(level, ship, Vector3d(rest).fma(0.95 * scale, up), ventral, reach + scale, foot.hip, reach)
                    else null
            foot.candidate = candidate
            var hold = foot.hold
            if (hold != null && !swimming && slot.alive(alive)) {
                val body = level.getBodyById(hold.body)
                val anchor = hold.position(level)
                val normal = body?.let { hold.worldNormal(it) }
                if (normal == null || normal.y < -0.15 || foot.hip.distanceSquared(anchor) > reach * reach) {
                    hold = null
                } else if (foot.phase >= 1.0 && (candidate?.body != hold.body || candidate.world.distanceSquared(anchor) > 1e-6)) {
                    hold = probe(level, ship, anchor.fma(0.14 * scale, normal), normal.negate(), 0.32 * scale, foot.hip, reach)
                }
            }
            if (hold == null || swimming || !slot.alive(alive)) {
                foot.phase = 1.0
                foot.start = null
                hold = candidate
            }
            foot.hold = hold
            if (hold == null) {
                foot.position.set(rest).fma(-1.4 * scale, up)
                foot.strideError = 0.0
                continue
            }
            val anchor = hold.position(level)
            foot.strideError = candidate?.world?.distance(anchor) ?: 0.0
            if (foot.phase < 1.0) {
                foot.phase = minOf(1.0, foot.phase + dt / swingTime)
                val t = foot.phase
                val start = foot.start!!.position(level)
                foot.position.set(start).lerp(anchor, t * t * (3.0 - 2.0 * t))
                val rise = abs(Vector3d(anchor).sub(start).dot(up))
                foot.position.fma(4.0 * t * (1.0 - t) * (0.44 * scale + 0.5 * rise), up)
                if (t < 1.0) continue
                foot.start = null
                landed = true
                settle = 0.032 - 0.021 * fast + 0.48 * ((load - 0.45) / 0.55).coerceIn(0.0, 1.0)
            }
            foot.position.set(anchor)
            val body = level.getBodyById(hold.body) ?: continue
            supports.add(Support(slot, foot.position, hold.worldNormal(body), body))
        }
        if (landed) touchdowns++
        if (plantOnly || swimming || settle > 0.0 || feet.any { it.phase < 1.0 }) return
        val group = listOf(nextTripod, 1 - nextTripod).firstOrNull { tripod ->
            SpiderLeg.entries.any { it.tripod == tripod && feet[it.ordinal].strideError > (0.49 + 0.14 * fast) * scale } &&
                SpiderLeg.entries.any { it.tripod != tripod && feet[it.ordinal].hold != null }
        } ?: return
        nextTripod = 1 - group
        for (slot in SpiderLeg.entries) {
            if (slot.tripod != group) continue
            val foot = feet[slot.ordinal]
            val from = foot.hold ?: continue
            val to = foot.candidate ?: continue
            if (foot.strideError < 0.12 * scale) continue
            foot.start = from
            foot.hold = to
            foot.phase = 0.0
            supports.removeIf { it.slot == slot }
        }
    }

    fun paddle(forward: Vector3dc, up: Vector3dc, alive: Int, water: Double, scale: Double, time: Double): Int {
        var paddling = 0
        for (slot in SpiderLeg.entries) {
            if (!slot.alive(alive)) continue
            val foot = feet[slot.ordinal]
            if (foot.hold != null && foot.position.y >= water - 0.35 * scale) continue
            val phase = 5.5 * time + slot.tripod * PI
            foot.position.set(foot.rest).fma(0.54 * scale * sin(phase), forward)
                .fma((-0.70 + 0.24 * cos(phase)) * scale, up)
            paddling = paddling or (1 shl slot.ordinal)
        }
        return paddling
    }

    fun brace(center: Vector3dc, scale: Double, time: Double) {
        for (slot in SpiderLeg.entries) {
            val foot = feet[slot.ordinal]
            val low = center.y() - 0.9 * scale
            foot.position.y = maxOf(foot.candidate?.world?.y ?: low, low) + (0.14 + 0.13 * sin(13.0 * time + slot.tripod * PI)) * scale
        }
    }

    private fun foothold(level: PhysLevel, ship: PhysShip, slot: SpiderLeg, point: Vector3dc, up: Vector3dc,
                         forward: Vector3dc, ventral: Vector3dc, seekWall: Boolean, scale: Double,
                         hip: Vector3dc, reach: Double): Foothold? {
        if (seekWall && up.y() > 0.35 && slot.row >= 0) {
            val start = Vector3d(point).fma(-(1.65 * slot.row + 0.65) * scale, forward)
                .fma((0.12 + slot.row * 1.08) * scale, up)
            val direction = Vector3d(forward).fma(-0.22, up).normalize()
            val wall = probe(level, ship, start, direction, (2.7 + 0.65 * slot.row) * scale, hip, reach)
            if (wall != null && wall.normal.dot(forward) < -0.55) {
                val over = Vector3d(wall.world).fma(-0.55 * scale, wall.normal).add(0.0, 1.35 * scale, 0.0)
                val top = probe(level, ship, over, DOWN, 1.45 * scale, hip, reach)
                return if (top != null && top.normal.y > 0.7) top else wall
            }
        }
        val below = probe(level, ship, Vector3d(point).fma(0.95 * scale, up), ventral, reach + scale, hip, reach)
        if (below != null || up.y() >= 0.7 || slot.row < 0 || forward.y() < 0.25) return below
        val overLip = Vector3d(point).fma(-2.45 * scale, up).add(0.0, 0.9 * scale, 0.0)
        return probe(level, ship, overLip, DOWN, 2.8 * scale, hip, reach)
            ?: probe(level, ship, Vector3d(point).fma(0.4 * scale, up),
                Vector3d(ventral).add(0.0, -0.35, 0.0).normalize(), reach, hip, reach)
    }

    private fun probe(level: PhysLevel, ship: PhysShip, origin: Vector3dc, direction: Vector3dc, length: Double,
                      hip: Vector3dc, reach: Double): Foothold? {
        val hit = level.rayCast(origin, direction, length, ship.id) ?: return null
        val normal = hit.hitNormal
        if (!normal.isFinite || normal.y() < -0.15 || normal.dot(direction) >= -0.01) return null
        val toe = Vector3d(origin).fma(hit.distance, direction).fma(0.025, normal)
        if (hip.distanceSquared(toe) > reach * reach) return null
        val body = hit.hitBody
        return Foothold(body.id, body.kinematics.toModel.transformPosition(toe, Vector3d()),
            body.kinematics.rotation.transformInverse(normal, Vector3d()), toe, Vector3d(normal))
    }

    companion object {
        private val DOWN = Vector3d(0.0, -1.0, 0.0)
    }
}
