package org.valkyrienskies.clockwork.content.adventure.fauna.spider

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.phys.Vec3
import org.joml.Matrix3d
import org.joml.Vector3d
import org.joml.Vector3dc
import org.valkyrienskies.clockwork.ClockworkConfig
import org.valkyrienskies.clockwork.content.forces.GravitronController
import org.valkyrienskies.core.api.ships.PhysShip
import org.valkyrienskies.core.api.ships.ShipPhysicsListener
import org.valkyrienskies.core.api.world.PhysLevel
import kotlin.math.*

class WanderliteSpiderController(initiallyCollapsed: Boolean = false) : ShipPhysicsListener {
    internal data class Command(val core: BlockPos, val facing: Direction, val alive: Int, val throttle: Int,
                                val steer: Int, val target: Vec3?, val jump: Long, val bite: Long)
    internal data class Pose(val feet: List<Vector3d>, val strain: Double, val collapsed: Boolean)

    private data class GroundPlane(val height: Double, val up: Vector3d)

    @Volatile internal var command: Command? = null
    @Volatile internal var pose: Pose? = null
        private set

    private val gait = SpiderGait()
    private var heading = Double.NaN
    private val normal = Vector3d(0.0, 1.0, 0.0)
    private val deckVelocity = Vector3d()
    private var deckTurn = 0.0
    private var strain = 0.0
    private var overloadTime = 0.0
    private var recoveryTime = 0.0
    private var collapsed = initiallyCollapsed
    private var lastJump = 0L
    private var lastBite = 0L
    private var hopTime = 0.0
    private var lungeTime = 0.0
    private var hopCooldown = 0.0

    override fun physTick(physShip: PhysShip, physLevel: PhysLevel) {
        val cmd = command ?: return
        val ship = physShip
        if (!ship.mass.isFinite() || ship.mass <= 0.0) return
        val config = ClockworkConfig.SERVER.wanderliteSpider
        val dt = GravitronController.timeStep(physLevel).coerceIn(0.001, 0.1)
        val gravity = abs(physLevel.aerodynamicUtils.getAtmosphereForDimension(physLevel.dimension).third)
        val scale = ship.kinematics.scaling.x()
        val center = ship.kinematics.toWorld.transformPosition(SpiderLeg.center(cmd.core))
        val rotation = ship.kinematics.rotation
        val forward = rotation.transform(Vector3d(cmd.facing.stepX.toDouble(), 0.0, cmd.facing.stepZ.toDouble()))
        forward.y = 0.0
        if (forward.lengthSquared() < 1e-8) forward.set(cmd.facing.stepX.toDouble(), 0.0, cmd.facing.stepZ.toDouble())
        forward.normalize()
        val yaw = atan2(forward.x, forward.z)
        if (!heading.isFinite()) heading = yaw
        val count = Integer.bitCount(cmd.alive)
        val capacity = config.maxForcePerLeg
        val load = ship.mass * gravity / (capacity * maxOf(1, count))
        val pace = if (collapsed) 0.0 else (1.0 - 1.45 * (maxOf(load, strain) - 0.49).coerceIn(0.0, 0.55)) * count / 6.0
        val turnSpeed = config.turnSpeed * pace
        var turn = cmd.steer * turnSpeed
        var throttle = cmd.throttle.toDouble()
        val prey = cmd.target
        if (prey != null) {
            val dx = prey.x - center.x
            val dz = prey.z - center.z
            val error = wrap(atan2(dx, dz) - yaw)
            turn = (error * 3.0).coerceIn(-turnSpeed, turnSpeed)
            throttle = cos(error).coerceAtLeast(0.0) * ((hypot(dx, dz) - 0.67) / 1.7).coerceIn(0.0, 1.0)
        }
        heading = yaw + (wrap(heading - yaw) + (turn + deckTurn) * dt).coerceIn(-0.45, 0.45)
        val walking = Vector3d(forward).mul(throttle * pace * config.walkSpeed)
        val offset = Vector3d(center).sub(ship.kinematics.position)
        val velocity = Vector3d(ship.angularVelocity).cross(offset).add(ship.velocity).sub(deckVelocity)
        val lead = Vector3d(velocity.x, 0.0, velocity.z).lerp(walking, 0.55)
        gait.update(physLevel, ship, cmd.core, cmd.facing, cmd.alive, center, lead, turn, load, collapsed, scale, dt)
        val supports = gait.supports
        val terrain = terrainAt(center, supports)
        val wantedHeight = if (prey != null && hypot(prey.x - center.x, prey.z - center.z) < 4.0)
            (prey.y - terrain.height).coerceIn(0.85 * scale, SpiderLeg.RIDE_HEIGHT * scale) else SpiderLeg.RIDE_HEIGHT * scale
        val sag = 0.55 * ((load - 0.75) / 0.25).coerceIn(0.0, 1.0) + 0.065 * (6 - count)
        val heightError = terrain.height + wantedHeight - sag * scale - center.y
        val demand = gravity + if (collapsed) 0.0 else 6.0 * (heightError - 0.30 * scale).coerceAtLeast(0.0)
        val supportedLoad = ship.mass * demand / (capacity * maxOf(1, supports.size))
        val measured = if (supports.isEmpty()) load else supportedLoad
        strain += (minOf(2.0, measured) - strain) * minOf(1.0, dt * 7.0)
        updateCollapse(measured, count, supports.size, dt, config.overloadCollapseSeconds)

        hopCooldown -= dt
        hopTime -= dt
        lungeTime -= dt
        if (cmd.jump != 0L && cmd.jump != lastJump && !collapsed && supports.size >= 3 && strain < 0.75 && hopCooldown <= 0.0) {
            hopTime = 0.12
            hopCooldown = 0.8
        }
        if (cmd.bite != lastBite && !collapsed && supports.size >= 2) lungeTime = 0.14
        lastJump = cmd.jump
        lastBite = cmd.bite
        if (!collapsed && !ship.isStatic && supports.isNotEmpty()) {
            val acceleration = walking.sub(velocity).mul(5.0)
            acceleration.y = (gravity + heightError * 36.0 - velocity.y * 10.0).coerceAtLeast(0.0)
            if (hopTime > 0.0) acceleration.y = maxOf(acceleration.y, gravity + 38.0)
            if (lungeTime > 0.0) acceleration.fma(22.0, forward)
            if (hopTime > 0.0) acceleration.fma(5.0, forward)
            val force = acceleration.mul(ship.mass)
            val imbalance = SpiderLeg.entries.sumOf { if (it.alive(cmd.alive)) -it.side else 0 }
            val targetUp = terrain.up
                .add(-forward.z * imbalance * 0.12, 0.0, forward.x * imbalance * 0.12).normalize()
            normal.lerp(targetUp, minOf(1.0, dt * 5.0)).normalize()
            val up = rotation.transform(Vector3d(0.0, 1.0, 0.0))
            val angular = up.cross(normal, Vector3d())
            if (up.dot(normal) < -0.95 && angular.lengthSquared() < 0.01) angular.set(forward)
            angular.mul(45.0)
            angular.y += 28.0 * wrap(heading - yaw) + 7.0 * (turn + deckTurn)
            angular.fma(-7.0, ship.angularVelocity)
            val torque = rotation.transform(ship.momentOfInertia.transform(rotation.transformInverse(angular)))
            distribute(ship, supports, force, torque, capacity)
        }
        pose = Pose(gait.positions(), strain, collapsed)
    }

    private fun updateCollapse(load: Double, alive: Int, planted: Int, dt: Double, delay: Double) {
        if (collapsed) {
            recoveryTime = if (alive >= 3 && planted >= 3 && load < 1.0) recoveryTime + dt else 0.0
            if (recoveryTime >= 0.75) {
                collapsed = false
                recoveryTime = 0.0
                overloadTime = 0.0
            }
        } else {
            overloadTime = if (planted > 0 && load > 1.0) overloadTime + dt else 0.0
            if (alive < 3 || overloadTime >= delay) collapsed = true
        }
    }

    // Fit the ground plane at the core, even when only one tripod is planted.
    private fun terrainAt(center: Vector3dc, supports: List<SpiderGait.Support>): GroundPlane {
        deckVelocity.zero()
        deckTurn = 0.0
        if (supports.isEmpty()) return GroundPlane(center.y() - SpiderLeg.RIDE_HEIGHT, Vector3d(0.0, 1.0, 0.0))
        val average = Vector3d()
        for ((_, foot, body) in supports) {
            average.add(foot)
            deckVelocity.add(Vector3d(body.angularVelocity).cross(Vector3d(foot).sub(body.kinematics.position)).add(body.velocity))
            deckTurn += body.angularVelocity.y()
        }
        average.div(supports.size.toDouble())
        deckVelocity.div(supports.size.toDouble())
        deckTurn /= supports.size
        var xx = 0.001
        var zz = 0.001
        var xz = 0.0
        var xy = 0.0
        var zy = 0.0
        for (support in supports) {
            val x = support.foot.x - average.x
            val y = support.foot.y - average.y
            val z = support.foot.z - average.z
            xx += x * x
            zz += z * z
            xz += x * z
            xy += x * y
            zy += z * y
        }
        val determinant = xx * zz - xz * xz
        val slopeX = ((zz * xy - xz * zy) / determinant).coerceIn(-0.55, 0.55)
        val slopeZ = ((xx * zy - xz * xy) / determinant).coerceIn(-0.55, 0.55)
        val height = average.y + slopeX * (center.x() - average.x) + slopeZ * (center.z() - average.z)
        return GroundPlane(height, Vector3d(-slopeX, 1.0, -slopeZ))
    }

    // The force differences around the centroid supply the requested torque without adding net lift.
    private fun distribute(ship: PhysShip, supports: List<SpiderGait.Support>, force: Vector3d, torque: Vector3d, cap: Double) {
        val pivot = Vector3d()
        for (s in supports) pivot.add(s.hip)
        pivot.div(supports.size.toDouble())
        torque.sub(Vector3d(pivot).sub(ship.kinematics.position).cross(force))
        val moment = Matrix3d().scaling(0.015)
        for (s in supports) {
            val r = Vector3d(s.hip).sub(pivot)
            moment.add(Matrix3d(r.y*r.y + r.z*r.z, -r.x*r.y, -r.x*r.z,
                -r.y*r.x, r.x*r.x + r.z*r.z, -r.y*r.z,
                -r.z*r.x, -r.z*r.y, r.x*r.x + r.y*r.y))
        }
        val correction = moment.invert().transform(torque)
        val share = force.div(supports.size.toDouble())
        for ((hip, foot, body) in supports) {
            val push = correction.cross(Vector3d(hip).sub(pivot), Vector3d()).add(share)
            push.y = maxOf(0.0, push.y)
            if (push.lengthSquared() > cap * cap) push.normalize(cap)
            if (!push.isFinite) continue
            ship.applyWorldForce(push, hip)
            if (!body.isStatic) body.applyWorldForce(Vector3d(push).negate(), foot)
        }
    }

    private fun wrap(angle: Double) = atan2(sin(angle), cos(angle))
}
