package org.valkyrienskies.clockwork.content.adventure.fauna.spider

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import org.joml.Vector3d
import org.joml.Vector3dc
import org.valkyrienskies.core.api.VsBeta
import org.valkyrienskies.core.api.bodies.PhysVsBody
import org.valkyrienskies.core.api.ships.PhysShip
import org.valkyrienskies.core.api.util.PhysTickOnly
import org.valkyrienskies.core.api.world.PhysLevel
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

@OptIn(PhysTickOnly::class, VsBeta::class)
internal class SpiderGait {
    private data class Foothold(val body: Long, val local: Vector3d, val world: Vector3d) {
        fun position(level: PhysLevel) = level.getBodyById(body)?.kinematics?.toWorld?.transformPosition(local, Vector3d())
            ?: Vector3d(world)
    }

    internal data class Support(val hip: Vector3d, val foot: Vector3d, val body: PhysVsBody)
    private class Foot {
        val hip = Vector3d()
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
    private var bracePhase = 0.0
    var touchdowns = 0L
        private set
    val supports = ArrayList<Support>(6)
    fun positions() = feet.map { Vector3d(it.position) }

    fun update(level: PhysLevel, ship: PhysShip, core: BlockPos, facing: Direction, alive: Int, center: Vector3dc,
               travel: Vector3dc, turnRate: Double, load: Double, plantOnly: Boolean, bracing: Boolean, scale: Double, dt: Double) {
        val rot = ship.kinematics.rotation
        val reach = SpiderLeg.REACH * scale
        val speed = hypot(travel.x(), travel.z()) / scale + abs(turnRate)
        val fast = (speed / 14.5).coerceIn(0.0, 1.0)
        val swingTime = 0.19 - 0.092 * fast - 0.025 * load.coerceIn(0.0, 1.0)
        val leadTime = 0.16 - 0.057 * fast
        val maxLead = (0.95 + 0.38 * fast) * scale
        var landed = false
        supports.clear()
        settle -= dt
        if (bracing) bracePhase += dt * 13.0
        for (slot in SpiderLeg.entries) {
            val foot = feet[slot.ordinal]
            ship.kinematics.toWorld.transformPosition(slot.hip(core, facing), foot.hip)
            val offset = rot.transform(slot.stance(facing)).mul(scale)
            val rest = Vector3d(center).add(offset.x, 0.0, offset.z)
            val lead = Vector3d(travel).add(offset.z * turnRate, 0.0, -offset.x * turnRate).mul(leadTime)
            if (lead.lengthSquared() > maxLead * maxLead) lead.normalize(maxLead)
            var candidate = probe(level, ship, rest.add(lead), 0.95 * scale, reach + scale, foot.hip, reach)
            if (candidate == null && lead.lengthSquared() > 0.05 * scale * scale)
                candidate = probe(level, ship, rest.sub(lead), 0.95 * scale, reach + scale, foot.hip, reach)
            if (bracing || !slot.alive(alive)) {
                foot.hold = null
                foot.candidate = null
                foot.start = null
                foot.phase = 1.0
                foot.strideError = 0.0
                if (bracing) {
                    val twitch = sin(bracePhase + slot.tripod * Math.PI) * 0.13 * scale
                    val low = center.y() - 0.9 * scale
                    val height = maxOf(candidate?.world?.y ?: low, low) + 0.14 * scale + twitch
                    foot.position.set(rest.x, height, rest.z)
                } else foot.position.set(candidate?.world ?: rest.add(0.0, -1.4 * scale, 0.0))
                continue
            }
            foot.candidate = candidate
            var hold = foot.hold
            if (hold != null) {
                val anchor = hold.position(level)
                if (foot.hip.distance(anchor) > reach || abs(center.y() - anchor.y) > reach) {
                    hold = null
                } else if (foot.phase >= 1.0 && (candidate?.body != hold.body || candidate.world.distanceSquared(anchor) > 1e-6)) {
                    hold = probe(level, ship, anchor, 0.14 * scale, 0.32 * scale, foot.hip, reach)
                }
            }
            if (hold == null) {
                foot.phase = 1.0
                foot.start = null
                hold = candidate
            }
            foot.hold = hold
            if (hold == null) {
                foot.position.set(rest.x, center.y() - 1.40 * scale, rest.z)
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
                foot.position.y += 4.0 * t * (1.0 - t) * (0.44 * scale + 0.5 * abs(start.y - anchor.y))
                if (t < 1.0) continue
                foot.start = null
                landed = true
                settle = 0.032 - 0.021 * fast + 0.48 * ((load - 0.45) / 0.55).coerceIn(0.0, 1.0)
            }
            foot.position.set(anchor)
            val body = level.getBodyById(hold.body) ?: continue
            supports.add(Support(foot.hip, foot.position, body))
        }
        if (landed) touchdowns++
        if (bracing || plantOnly || settle > 0.0 || feet.any { it.phase < 1.0 }) return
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
            supports.removeIf { it.hip === foot.hip }
        }
    }

    private fun probe(level: PhysLevel, ship: PhysShip, point: Vector3dc, up: Double, length: Double,
                      hip: Vector3dc, reach: Double): Foothold? {
        val origin = Vector3d(point).add(0.0, up, 0.0)
        val hit = level.rayCast(origin, DOWN, length, ship.id) ?: return null
        if (hit.hitNormal.y() < 0.35) return null
        val toe = origin.add(0.0, -hit.distance + 0.025, 0.0)
        if (hip.distanceSquared(toe) > reach * reach || toe.y > hip.y() + 0.55) return null
        return Foothold(hit.hitBody.id, hit.hitBody.kinematics.toModel.transformPosition(toe, Vector3d()), toe)
    }

    companion object {
        private val DOWN = Vector3d(0.0, -1.0, 0.0)
    }
}
