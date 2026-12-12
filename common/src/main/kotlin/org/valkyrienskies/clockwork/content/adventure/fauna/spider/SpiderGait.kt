package org.valkyrienskies.clockwork.content.adventure.fauna.spider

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
import kotlin.math.hypot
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
        val outward = Vector3d()
        val rest = Vector3d()
        val position = Vector3d()
        var hold: Foothold? = null
        var candidate: Foothold? = null
        var start: Foothold? = null
        var phase = 1.0
        var strideError = 0.0
        var landing = false
        var quickStep = false

        fun tuck(up: Vector3dc, scale: Double) {
            hold = null
            start = null
            candidate = null
            phase = 1.0
            strideError = 0.0
            position.set(hip).fma(0.85 * scale, outward).fma(-1.35 * scale, up)
            SpiderLeg.clampReach(hip, position, SpiderLeg.REACH * scale * 0.92)
        }
    }

    private val feet = Array(SpiderLeg.entries.size) { Foot() }
    private var nextTripod = 0
    private var settle = 0.0
    private var stepThreshold = 0.0
    var touchdowns = 0L
        private set
    val supports = ArrayList<Support>(6)
    var wallAhead: RayCastResult? = null
        private set
    fun positions() = feet.map { Vector3d(it.position) }

    fun update(level: PhysLevel, ship: PhysShip, cmd: WanderliteSpiderController.Command, center: Vector3dc,
               up: Vector3dc, moveDir: Vector3dc, surface: Vector3dc, travel: Vector3dc, velocity: Vector3dc,
               turnRate: Double, load: Double, swimming: Boolean, seekWall: Boolean, released: Boolean, floorOnly: Boolean,
               flightSpeed: Double, scale: Double, dt: Double) {
        val rot = ship.kinematics.rotation
        val reach = SpiderLeg.REACH * scale
        val speed = travel.length() / scale + abs(turnRate)
        val fast = (speed / 14.5).coerceIn(0.0, 1.0)
        stepThreshold = (0.49 + 0.14 * fast) * scale
        val swingTime = 0.19 - 0.092 * fast - 0.025 * load.coerceIn(0.0, 1.0)
        val leadTime = 0.16 - 0.057 * fast
        val maxLead = (0.95 + 0.38 * fast) * scale
        val bias = Vector3d(ship.kinematics.position).sub(center)
        bias.fma(-bias.dot(surface), surface).mul(0.7)
        if (bias.lengthSquared() > 0.65 * scale * (0.65 * scale)) bias.normalize(0.65 * scale)
        val ventral = up.negate(Vector3d())
        for (slot in SpiderLeg.entries) ship.kinematics.toWorld.transformPosition(slot.hip(cmd.core, cmd.facing), feet[slot.ordinal].hip)
        val overspeed = hypot(velocity.x(), velocity.z()) > flightSpeed
        val quick = overspeed || abs(velocity.y()) > 2.5
        // An upright fall reaches for the floor early, so the legs catch it before the core hits uneven ground.
        val falling = !overspeed && velocity.y() < -2.5 && up.y() > 0.55 && !released && !swimming
        val rapid = quick && !falling
        val floorProbe = floorOnly || falling
        val planted = if (!quick) supports.size else supports.count {
            val foot = feet[it.slot.ordinal]
            val anchor = foot.hold?.position(level)
            anchor != null && foot.hip.distanceSquared(anchor) <= reach * reach
        }
        val unsupported = planted == 0 || overspeed && planted < 3
        val canPlant = !released && (swimming || falling || !unsupported || !rapid &&
            level.rayCast(center, if (!floorOnly && up.y() in -0.15..0.7) ventral else DOWN, reach * 0.9, ship.id) != null)
        wallAhead = if (canPlant && !falling && seekWall && up.y() > 0.45)
            level.rayCast(center, moveDir, 3.8 * scale + 0.55 * travel.dot(moveDir).coerceAtLeast(0.0), ship.id)
                ?.takeIf { it.hitNormal.y() in -0.15..0.5 && it.hitNormal.dot(moveDir) < -0.55 &&
                    isTallWall(level, ship, Vector3d(center).fma(it.distance, moveDir), it) }
        else null
        val descending = canPlant && !floorProbe && !swimming && (up.y() < 0.72 || surface.y() < 0.72) && moveDir.y() < 0.15
        val floorAhead = descending && level.rayCast(Vector3d(center).fma(0.65 * scale, moveDir).add(0.0, 0.5 * scale, 0.0),
            DOWN, 3.1 * scale, ship.id)?.hitNormal?.y()?.let { it > 0.65 } == true
        var landed = false
        supports.clear()
        settle -= dt
        for (slot in SpiderLeg.entries) {
            val foot = feet[slot.ordinal]
            val offset = rot.transform(slot.stance(cmd.facing)).mul(scale)
            foot.outward.set(offset).normalize()
            val rest = foot.rest.set(center).add(offset).add(bias)
            if (!canPlant || !slot.alive(cmd.alive)) {
                foot.tuck(up, scale)
                continue
            }
            val lead = surface.cross(offset, Vector3d()).mul(turnRate).add(travel).mul(leadTime)
            if (lead.lengthSquared() > maxLead * maxLead) lead.normalize(maxLead)
            val point = Vector3d(rest).add(lead)
            val row = if (cmd.throttle < 0 && cmd.moveTarget == null) -slot.row else slot.row
            val floor = if (descending && (row > 0 || row == 0 && floorAhead))
                landingFloor(level, ship, point, center, up, moveDir, foot.hip, floorAhead, reach, scale) else null
            val candidate = if (floorProbe) probe(level, ship, Vector3d(point.x, center.y() + 0.5 * scale, point.z),
                DOWN, reach + scale, foot.hip, reach, floorOnly = true)
            else floor ?: foothold(level, ship, row, point, up, moveDir, ventral, seekWall, scale, foot.hip, reach)
                ?: if (lead.lengthSquared() > 0.05 * scale * scale)
                    probe(level, ship, Vector3d(rest).fma(0.95 * scale, up), ventral, reach + scale, foot.hip, reach)
                else null
            foot.candidate = candidate
            var hold = foot.hold
            foot.landing = false
            if (hold != null && !swimming) {
                val body = level.getBodyById(hold.body)
                val anchor = hold.position(level)
                val normal = body?.let { hold.worldNormal(it) }
                if (rapid && normal != null && (overspeed || velocity.dot(normal) > 2.5)) {
                    val arm = Vector3d(foot.hip).sub(anchor)
                    if (arm.dot(velocity) > 0.0 && arm.fma(0.16, velocity).lengthSquared() > reach * reach) {
                        foot.tuck(up, scale)
                        continue
                    }
                }
                foot.landing = floor != null && normal != null && normal.y < 0.65
                if (normal == null || normal.y < -0.15 || foot.hip.distanceSquared(anchor) > reach * reach) {
                    hold = null
                } else if (foot.phase >= 1.0 && (candidate?.body != hold.body || candidate.world.distanceSquared(anchor) > 1e-6)) {
                    hold = probe(level, ship, anchor.fma(0.14 * scale, normal), normal.negate(), 0.32 * scale, foot.hip, reach)
                }
            }
            if (hold == null || swimming) {
                foot.phase = 1.0
                foot.start = null
                hold = candidate
            }
            foot.hold = hold
            if (hold == null) {
                foot.tuck(up, scale)
                continue
            }
            val anchor = hold.position(level)
            foot.strideError = candidate?.world?.distance(anchor) ?: 0.0
            if (foot.phase < 1.0) {
                foot.phase = minOf(1.0, foot.phase + dt / if (foot.quickStep) minOf(0.09, swingTime) else swingTime)
                val t = foot.phase
                val start = foot.start!!.position(level)
                foot.position.set(start).lerp(anchor, t * t * (3.0 - 2.0 * t))
                val rise = abs(Vector3d(anchor).sub(start).dot(up))
                foot.position.fma(4.0 * t * (1.0 - t) * (0.44 * scale + 0.5 * rise), up)
                SpiderLeg.clampReach(foot.hip, foot.position, reach)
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
    }

    fun step(recovering: Boolean, scale: Double) {
        val swinging = feet.any { it.phase < 1.0 }
        val urgent = supports.filter { feet[it.slot.ordinal].landing }.maxByOrNull { feet[it.slot.ordinal].strideError }
        if (urgent != null && (!swinging || supports.size > 3)) {
            beginStep(urgent.slot, true)
            return
        }
        if (swinging) return
        if (recovering) {
            val worst = supports.maxByOrNull { feet[it.slot.ordinal].strideError } ?: return
            if (feet[worst.slot.ordinal].strideError > 0.10 * scale) beginStep(worst.slot, true)
            return
        }
        if (settle > 0.0) return
        val group = listOf(nextTripod, 1 - nextTripod).firstOrNull { tripod ->
            SpiderLeg.entries.any { it.tripod == tripod && feet[it.ordinal].strideError > stepThreshold } &&
                SpiderLeg.entries.any { it.tripod != tripod && feet[it.ordinal].hold != null }
        } ?: return
        nextTripod = 1 - group
        for (slot in SpiderLeg.entries) {
            if (slot.tripod == group && feet[slot.ordinal].strideError >= 0.12 * scale) beginStep(slot, false)
        }
    }

    private fun beginStep(slot: SpiderLeg, quick: Boolean) {
        val foot = feet[slot.ordinal]
        val to = foot.candidate ?: return
        foot.start = foot.hold ?: return
        foot.hold = to
        foot.phase = 0.0
        foot.quickStep = quick
        supports.removeIf { it.slot == slot }
    }

    fun release(up: Vector3dc, scale: Double) {
        for (foot in feet) foot.tuck(up, scale)
        supports.clear()
        wallAhead = null
        settle = 0.0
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

    fun brace(scale: Double, time: Double) {
        for (slot in SpiderLeg.entries) {
            val foot = feet[slot.ordinal]
            val kick = sin(11.0 * time + slot.tripod * PI + slot.row * 0.35)
            foot.position.set(foot.hip).fma((1.10 + 0.15 * kick) * scale, foot.outward)
                .add(0.0, (0.65 - 0.30 * kick) * scale, 0.0)
            SpiderLeg.clampReach(foot.hip, foot.position, SpiderLeg.REACH * scale * 0.85)
        }
    }

    private fun landingFloor(level: PhysLevel, ship: PhysShip, point: Vector3dc, center: Vector3dc, up: Vector3dc,
                             moveDir: Vector3dc, hip: Vector3dc, floorAhead: Boolean, reach: Double, scale: Double): Foothold? {
        val origin = Vector3d(point).fma(0.65 * scale, up)
        origin.y = maxOf(origin.y, hip.y() + 0.25 * scale)
        val direction = Vector3d(moveDir).fma(-0.16, up).fma(0.30, DOWN).normalize()
        val floor = probe(level, ship, origin, direction, reach, hip, reach, floorOnly = true)
        if (floor != null || !floorAhead) return floor
        origin.fma(0.45 * scale, moveDir)
        origin.y = center.y() + 0.55 * scale
        return probe(level, ship, origin, DOWN, reach + scale, hip, reach, floorOnly = true)
    }

    private fun foothold(level: PhysLevel, ship: PhysShip, row: Int, point: Vector3dc, up: Vector3dc,
                         moveDir: Vector3dc, ventral: Vector3dc, seekWall: Boolean, scale: Double,
                         hip: Vector3dc, reach: Double): Foothold? {
        if (seekWall && up.y() > 0.35 && row >= 0) {
            val start = Vector3d(point).fma(-(1.65 * row + 0.65) * scale, moveDir)
                .fma((0.12 + row * 1.08) * scale, up)
            val direction = Vector3d(moveDir).fma(-0.22, up).normalize()
            val wall = probe(level, ship, start, direction, (2.7 + 0.65 * row) * scale, hip, reach)
            if (wall != null && wall.normal.y > 0.65) return wall
            if (wall != null && wall.normal.dot(moveDir) < -0.55) {
                val over = Vector3d(wall.world).fma(-0.55 * scale, wall.normal).add(0.0, 1.35 * scale, 0.0)
                return probe(level, ship, over, DOWN, 1.45 * scale, hip, reach, floorOnly = true) ?: wall
            }
        }
        val below = probe(level, ship, Vector3d(point).fma(0.95 * scale, up), ventral, reach + scale, hip, reach)
        if (below != null || up.y() >= 0.7 || row < 0 || moveDir.y() < 0.25) return below
        val overLip = Vector3d(point).fma(-2.45 * scale, up).add(0.0, 0.9 * scale, 0.0)
        return probe(level, ship, overLip, DOWN, 2.8 * scale, hip, reach)
            ?: probe(level, ship, Vector3d(point).fma(0.4 * scale, up),
                Vector3d(ventral).add(0.0, -0.35, 0.0).normalize(), reach, hip, reach)
    }

    private fun probe(level: PhysLevel, ship: PhysShip, origin: Vector3dc, direction: Vector3dc, length: Double,
                      hip: Vector3dc, reach: Double, floorOnly: Boolean = false): Foothold? {
        val hit = level.rayCast(origin, direction, length, ship.id) ?: return null
        val normal = hit.hitNormal
        if (!normal.isFinite || normal.y() < -0.15 || normal.dot(direction) >= -0.01) return null
        val toe = Vector3d(origin).fma(hit.distance, direction).fma(0.025, normal)
        if (normal.y() <= 0.65) {
            if (floorOnly) return null
            if (!isTallWall(level, ship, toe, hit)) {
                val above = Vector3d(toe).fma(-0.30, normal).add(0.0, 1.9, 0.0)
                return probe(level, ship, above, DOWN, 2.0, hip, reach, floorOnly = true)
            }
        }
        if (hip.distanceSquared(toe) > reach * reach) return null
        val body = hit.hitBody
        return Foothold(body.id, body.kinematics.toModel.transformPosition(toe, Vector3d()),
            body.kinematics.rotation.transformInverse(normal, Vector3d()), toe, Vector3d(normal))
    }

    private fun isTallWall(level: PhysLevel, ship: PhysShip, point: Vector3dc, hit: RayCastResult): Boolean {
        val normal = hit.hitNormal
        val horizontal = hypot(normal.x(), normal.z())
        val inward = Vector3d(-normal.x(), 0.0, -normal.z()).div(horizontal)
        val outside = Vector3d(point).fma(-0.22, inward).add(0.0, 0.10, 0.0)
        val floor = level.rayCast(outside, DOWN, 2.05, ship.id)
        fun faceAt(height: Double): Boolean {
            val start = Vector3d(outside.x, height, outside.z).fma((height - point.y()) * normal.y() / horizontal, inward)
            val face = level.rayCast(start, inward, 0.55, ship.id) ?: return false
            return face.hitBody.id == hit.hitBody.id && face.hitNormal.dot(hit.hitNormal) > 0.85
        }
        if (floor != null && floor.hitNormal.y() > 0.65) return faceAt(outside.y - floor.distance + 1.9)
        return faceAt(point.y() - 1.9) || faceAt(point.y() + 1.9)
    }

    companion object {
        private val DOWN = Vector3d(0.0, -1.0, 0.0)
    }
}
