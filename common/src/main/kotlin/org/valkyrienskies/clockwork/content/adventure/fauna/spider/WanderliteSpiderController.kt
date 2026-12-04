package org.valkyrienskies.clockwork.content.adventure.fauna.spider

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.phys.Vec3
import org.joml.Matrix3d
import org.joml.Vector3d
import org.joml.Vector3dc
import org.valkyrienskies.clockwork.ClockworkConfig
import org.valkyrienskies.clockwork.content.forces.GravitronController
import org.valkyrienskies.core.api.VsBeta
import org.valkyrienskies.core.api.ships.PhysShip
import org.valkyrienskies.core.api.ships.ShipPhysicsListener
import org.valkyrienskies.core.api.util.PhysTickOnly
import org.valkyrienskies.core.api.world.PhysLevel
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.*
import kotlin.random.Random

@OptIn(PhysTickOnly::class, VsBeta::class)
class WanderliteSpiderController(initiallyCollapsed: Boolean = false) : ShipPhysicsListener {
    internal data class Command(val core: BlockPos, val facing: Direction, val alive: Int, val throttle: Int, val steer: Int,
                                val tamed: Boolean, val sprinting: Boolean, val riderOnBack: Boolean, val target: Vec3?,
                                val lookAt: Vec3?, val jump: Long, val bite: Long)
    internal enum class Pounce { IDLE, WINDUP, LAUNCH }
    internal data class Pose(val feet: List<Vector3d>, val strain: Double, val collapsed: Boolean, val pounce: Pounce,
                             val speed: Double, val touchdowns: Long, val bucks: Long, val heaves: Long)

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

    private val impacts = ConcurrentLinkedQueue<SpiderImpact>()
    private var time = 0.0
    private var pounce = Pounce.IDLE
    private var pounceTime = 0.0
    private var pounceCooldown = 0.0
    private val pounceDirection = Vector3d()
    private var rodeoTime = 0.0
    private var buckTime = 0.0
    private var buckCooldown = 0.0
    private var bucks = 0L
    private var righting = false
    private var braceTime = 0.0
    private var heaveTime = 0.0
    private var heaveCooldown = 0.0
    private var heaves = 0L
    private val heaveAxis = Vector3d()

    internal fun queueImpact(impact: SpiderImpact) {
        impacts.add(impact)
    }

    override fun physTick(physShip: PhysShip, physLevel: PhysLevel) {
        val cmd = command ?: return
        val ship = physShip
        if (!ship.mass.isFinite() || ship.mass <= 0.0) return
        val config = ClockworkConfig.SERVER.wanderliteSpider
        val dt = GravitronController.timeStep(physLevel).coerceIn(0.001, 0.1)
        time += dt
        applyImpacts(ship, dt)
        val gravity = abs(physLevel.aerodynamicUtils.getAtmosphereForDimension(physLevel.dimension).third)
        val scale = ship.kinematics.scaling.x()
        val center = ship.kinematics.toWorld.transformPosition(SpiderLeg.center(cmd.core))
        val rotation = ship.kinematics.rotation
        val up = rotation.transform(Vector3d(UP))
        val facing = rotation.transform(Vector3d(cmd.facing.stepX.toDouble(), 0.0, cmd.facing.stepZ.toDouble()))
        val forward = Vector3d(facing.x, 0.0, facing.z)
        if (forward.lengthSquared() < 1e-8) forward.set(cmd.facing.stepX.toDouble(), 0.0, cmd.facing.stepZ.toDouble())
        forward.normalize()
        val yaw = atan2(forward.x, forward.z)
        if (!heading.isFinite()) heading = yaw
        righting = if (righting) up.y < 0.65 else up.y < 0.25
        val nearSurface = righting && physLevel.rayCast(center, DOWN, 2.2 * scale, ship.id) != null
        val count = Integer.bitCount(cmd.alive)
        val capacity = config.maxForcePerLeg
        val load = ship.mass * gravity / (capacity * maxOf(1, count))
        val pace = if (collapsed) 0.0 else (1.0 - 1.45 * (maxOf(load, strain) - 0.49).coerceIn(0.0, 0.55)) * count / 6.0
        val turnSpeed = config.turnSpeed * pace
        val prey = cmd.target
        val aim = prey ?: cmd.lookAt
        val dx = (aim?.x ?: center.x) - center.x
        val dz = (aim?.z ?: center.z) - center.z
        val distance = hypot(dx, dz)
        val error = wrap(atan2(dx, dz) - yaw)
        val turn = when {
            righting || cmd.riderOnBack -> 0.0
            prey != null -> (error * 3.0).coerceIn(-turnSpeed, turnSpeed)
            aim != null && distance > 0.5 * scale -> error.coerceIn(-0.35 * turnSpeed, 0.35 * turnSpeed)
            else -> cmd.steer * turnSpeed
        }
        val throttle = if (prey == null) cmd.throttle.toDouble() else
            cos(error).coerceAtLeast(0.0) * ((distance - 0.67) / 1.7).coerceIn(0.0, 1.0)
        val speed = when {
            !cmd.tamed -> config.walkSpeed
            cmd.sprinting -> config.tamedSprintSpeed
            else -> config.tamedWalkSpeed
        }
        val walking = Vector3d(forward).mul(throttle * pace * speed)
        if (righting || cmd.riderOnBack || pounce == Pounce.WINDUP) walking.zero()
        val offset = Vector3d(center).sub(ship.kinematics.position)
        val velocity = Vector3d(ship.angularVelocity).cross(offset).add(ship.velocity)
        val lead = Vector3d(velocity).sub(deckVelocity).mul(1.0, 0.0, 1.0).lerp(walking, 0.55)
        if (righting) lead.zero()
        gait.update(physLevel, ship, cmd.core, cmd.facing, cmd.alive, center, lead, turn, load,
            collapsed || pounce == Pounce.WINDUP, righting, scale, dt)
        val supports = gait.supports
        val planted = supports.size
        val terrain = terrainAt(center, supports)
        velocity.sub(deckVelocity)
        heading = if (planted < 3) yaw else yaw + (wrap(heading - yaw) + (turn + deckTurn) * dt).coerceIn(-0.45, 0.45)
        val actualSpeed = hypot(velocity.x, velocity.z)
        val rodeo = !ship.isStatic && cmd.riderOnBack && !cmd.tamed && !collapsed && count >= 3 && up.y > 0.65 && planted >= 3
        updateRodeo(rodeo, dt)
        updatePounce(!ship.isStatic && !righting && up.y > 0.65 && !collapsed && count >= 3 && !cmd.tamed && !cmd.riderOnBack && prey != null,
            planted, dx, dz, hypot(distance, (prey?.y ?: center.y) - center.y), error, dt)

        var wantedHeight = if (prey != null && distance < 4.0)
            (prey.y - terrain.height).coerceIn(0.85 * scale, SpiderLeg.RIDE_HEIGHT * scale) else SpiderLeg.RIDE_HEIGHT * scale
        if (pounce == Pounce.WINDUP) {
            wantedHeight -= 0.55 * scale
            walking.zero()
        } else if (pounce == Pounce.IDLE && walking.lengthSquared() < 0.04 && actualSpeed < 0.5 && !rodeo) {
            wantedHeight += sin(time * 1.9) * 0.05 * scale
        }
        val sag = 0.55 * ((load - 0.75) / 0.25).coerceIn(0.0, 1.0) + 0.065 * (6 - count)
        val heightError = terrain.height + wantedHeight - sag * scale - center.y
        val demand = gravity + if (collapsed) 0.0 else 6.0 * (heightError - 0.30 * scale).coerceAtLeast(0.0)
        val measured = if (planted == 0) load else ship.mass * demand / (capacity * planted)
        strain += (minOf(2.0, measured) - strain) * minOf(1.0, dt * 7.0)
        updateCollapse(measured, count, planted, nearSurface, dt, config.overloadCollapseSeconds)

        hopCooldown -= dt
        hopTime -= dt
        lungeTime -= dt
        if (cmd.jump != 0L && cmd.jump != lastJump && !collapsed && planted >= 3 && strain < 0.75 && hopCooldown <= 0.0) {
            hopTime = 0.12
            hopCooldown = 0.8
        }
        if (cmd.bite != lastBite && !collapsed && planted >= 3 && pounce == Pounce.IDLE) lungeTime = 0.14
        lastJump = cmd.jump
        lastBite = cmd.bite

        val heaving = updateRighting(ship, up, facing, nearSurface, gravity, dt)
        if (!ship.isStatic && !collapsed && planted > 0) {
            val acceleration = walking.sub(velocity).mul(5.0)
            acceleration.y = (gravity + heightError * 36.0 - velocity.y * 10.0).coerceIn(0.0, gravity + 46.0)
            if (hopTime > 0.0) {
                acceleration.y = maxOf(acceleration.y, gravity + 38.0)
                acceleration.fma(5.0, forward)
            }
            if (lungeTime > 0.0) acceleration.fma(22.0, forward)
            if (pounce == Pounce.LAUNCH) {
                acceleration.set(pounceDirection).mul((13.0 - velocity.dot(pounceDirection)).coerceIn(0.0, 10.0) * 5.5)
                if (pounceTime > 0.10) acceleration.y = gravity + 28.0
            }
            if (rodeo && buckTime > 0.0) acceleration.y = maxOf(acceleration.y, gravity + 34.0)
            val authority = (planted / 3.0).coerceAtMost(1.0)
            val force = acceleration.mul(ship.mass * authority)
            val imbalance = SpiderLeg.entries.sumOf { if (it.alive(cmd.alive)) -it.side else 0 }
            val targetUp = terrain.up.add(-forward.z * imbalance * 0.12, 0.0, forward.x * imbalance * 0.12).normalize()
            normal.lerp(targetUp, minOf(1.0, dt * 5.0)).normalize()
            val attitude = Vector3d(normal)
            var yawError = wrap(heading - yaw)
            if (rodeo) {
                val roll = 0.63 * sin(rodeoTime * 7.5)
                attitude.add(forward.z * roll, 0.0, -forward.x * roll).fma(0.48 * sin(rodeoTime * 9.5), forward).normalize()
                yawError += 0.3 * sin(rodeoTime * 10.0)
            }
            val angular = up.cross(attitude, Vector3d()).mul(if (rodeo) 105.0 else 45.0)
            angular.fma(-7.0, ship.angularVelocity)
            if (planted >= 3) angular.y += 28.0 * yawError + 7.0 * (turn + deckTurn)
            else angular.y = 0.0
            val torque = torqueFor(ship, angular.mul(authority * authority))
            distribute(ship, supports, force, torque, capacity, scale)
        } else if (!ship.isStatic && !collapsed && count > 0 && !heaving) {
            val angular = up.cross(UP, Vector3d()).mul(2.2).fma(-1.8, ship.angularVelocity).capped(6.0)
            ship.applyWorldTorque(torqueFor(ship, angular))
        }
        pose = Pose(gait.positions(), strain, collapsed, pounce, actualSpeed, gait.touchdowns, bucks, heaves)
    }

    private fun updateRodeo(active: Boolean, dt: Double) {
        buckTime -= dt
        buckCooldown -= dt
        if (!active) {
            rodeoTime = 0.0
            return
        }
        rodeoTime += dt
        if (buckCooldown <= 0.0) {
            buckTime = 0.105
            buckCooldown = 0.55
            bucks++
        }
    }

    private fun updatePounce(hunting: Boolean, planted: Int, dx: Double, dz: Double, distance: Double, error: Double, dt: Double) {
        pounceCooldown -= dt
        pounceTime -= dt
        if (!hunting) {
            pounce = Pounce.IDLE
            return
        }
        when (pounce) {
            Pounce.IDLE -> if (pounceCooldown <= 0.0 && distance in 3.5..8.5 && abs(error) < 0.9 && planted >= 4 && strain < 0.7) {
                pounce = Pounce.WINDUP
                pounceTime = 0.45
                pounceCooldown = Random.nextDouble(4.5, 6.5)
            }
            Pounce.WINDUP -> {
                if (planted == 0 || strain >= 0.9) {
                    pounce = Pounce.IDLE
                } else if (pounceTime <= 0.0) {
                    if (planted >= 3 && hypot(dx, dz) > 0.1) {
                        pounceDirection.set(dx, 0.0, dz).normalize()
                        pounce = Pounce.LAUNCH
                        pounceTime = 0.22
                    } else pounce = Pounce.IDLE
                }
            }
            Pounce.LAUNCH -> if (pounceTime <= 0.0) pounce = Pounce.IDLE
        }
    }

    private fun updateRighting(ship: PhysShip, up: Vector3dc, forward: Vector3dc, nearSurface: Boolean, gravity: Double, dt: Double): Boolean {
        heaveCooldown -= dt
        if (!righting || collapsed || ship.isStatic) {
            braceTime = 0.0
            heaveTime = 0.0
            return false
        }
        if (heaveTime <= 0.0) {
            braceTime = if (nearSurface && abs(ship.velocity.y()) < 2.0 && heaveCooldown <= 0.0) braceTime + dt else 0.0
            if (braceTime < 0.45) return false
            val towardUp = up.cross(UP, Vector3d())
            val sign = if (towardUp.dot(forward) < -0.04) -1.0 else 1.0
            val pitch = abs(forward.y())
            heaveAxis.set(forward).mul(sign * (1.0 - pitch)).fma(pitch, towardUp).normalize()
            heaveTime = 0.35
            heaveCooldown = 1.1
            braceTime = 0.0
            heaves++
        }
        val phase = (1.0 - heaveTime / 0.35).coerceIn(0.0, 1.0)
        val roll = ((8.0 - ship.angularVelocity.dot(heaveAxis)) * 12.0).coerceIn(-30.0, 38.0)
        ship.applyWorldTorque(torqueFor(ship, Vector3d(heaveAxis).mul(roll * sin(Math.PI * phase))))
        if (phase < 0.45) ship.applyWorldForce(Vector3d(0.0, ship.mass * (gravity + 29.0) * sin(Math.PI * phase / 0.45), 0.0))
        heaveTime -= dt
        return true
    }

    private fun torqueFor(ship: PhysShip, angularAcceleration: Vector3d): Vector3d {
        val rotation = ship.kinematics.rotation
        return rotation.transform(ship.momentOfInertia.transform(rotation.transformInverse(angularAcceleration)))
    }

    private fun applyImpacts(ship: PhysShip, dt: Double) {
        var impact = impacts.poll() ?: return
        val linear = Vector3d()
        val angular = Vector3d()
        do {
            linear.add(impact.impulse)
            angular.add(Vector3d(impact.point).sub(ship.kinematics.position).cross(impact.impulse))
            impact = impacts.poll() ?: break
        } while (true)
        if (ship.isStatic) return
        ship.applyWorldForce(linear.capped(5.0 * ship.mass).div(dt))
        val rotation = ship.kinematics.rotation
        val deltaOmega = ship.momentOfInertia.invert(Matrix3d()).transform(rotation.transformInverse(angular, Vector3d()))
        if (deltaOmega.isFinite) {
            val fraction = 3.5 / deltaOmega.length().coerceAtLeast(3.5)
            ship.applyWorldTorque(angular.mul(fraction / dt))
        }
    }

    private fun updateCollapse(load: Double, alive: Int, planted: Int, braced: Boolean, dt: Double, delay: Double) {
        if (collapsed) {
            recoveryTime = if (alive >= 3 && (planted >= 3 || braced) && load < 1.0) recoveryTime + dt else 0.0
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
    private fun distribute(ship: PhysShip, supports: List<SpiderGait.Support>, force: Vector3d, torque: Vector3d, cap: Double, scale: Double) {
        val pivot = Vector3d()
        for (s in supports) pivot.add(s.hip)
        pivot.div(supports.size.toDouble())
        torque.sub(Vector3d(pivot).sub(ship.kinematics.position).cross(force))
        val sparse = supports.size < 3
        val regularization = if (sparse) 0.65 else 0.015
        val moment = Matrix3d().scaling(regularization * scale * scale)
        for (s in supports) {
            val r = Vector3d(s.hip).sub(pivot)
            moment.add(Matrix3d(r.y*r.y + r.z*r.z, -r.x*r.y, -r.x*r.z,
                -r.y*r.x, r.x*r.x + r.z*r.z, -r.y*r.z,
                -r.z*r.x, -r.z*r.y, r.x*r.x + r.y*r.y))
        }
        val correction = moment.invert().transform(torque)
        val share = force.div(supports.size.toDouble())
        val tangentialCap = minOf(cap * 0.65, ship.mass * (if (sparse) 3.0 else 22.0) / supports.size)
        for ((hip, foot, body) in supports) {
            val push = correction.cross(Vector3d(hip).sub(pivot), Vector3d()).capped(tangentialCap).add(share)
            push.y = maxOf(0.0, push.y)
            if (push.lengthSquared() > cap * cap) push.normalize(cap)
            if (!push.isFinite) continue
            ship.applyWorldForce(push, hip)
            if (!body.isStatic) body.applyWorldForce(Vector3d(push).negate(), foot)
        }
    }

    private fun Vector3d.capped(limit: Double) = if (lengthSquared() > limit * limit) normalize(limit) else this

    private companion object {
        val UP = Vector3d(0.0, 1.0, 0.0)
        val DOWN = Vector3d(0.0, -1.0, 0.0)
    }

    private fun wrap(angle: Double) = atan2(sin(angle), cos(angle))
}
