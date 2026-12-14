package org.valkyrienskies.clockwork.content.adventure.fauna.spider

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.phys.Vec3
import org.joml.Matrix3d
import org.joml.Quaterniond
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
    internal data class Command(
        val core: BlockPos,
        val facing: Direction,
        val alive: Int,
        val throttle: Int,
        val steer: Int,
        val tamed: Boolean,
        val sprinting: Boolean,
        val riderOnBack: Boolean,
        val moveTarget: Vec3?,
        val moveFinal: Boolean,
        val moveSpeedScale: Double,
        val climbTarget: Boolean,
        val prey: Vec3?,
        val preyVisible: Boolean,
        val lookAt: Vec3?,
        val jump: Long,
        val bite: Long,
        val waterSurfaceY: Double,
    )
    internal enum class Pounce { IDLE, WINDUP, LAUNCH }
    internal data class Pose(val feet: List<Vector3d>, val strain: Double, val collapsed: Boolean, val pounce: Pounce,
                             val speed: Double, val touchdowns: Long, val bucks: Long, val heaves: Long,
                             val rodeo: Boolean, val swimming: Boolean, val paddling: Int,
                             val planted: Int, val climbing: Boolean)

    private data class Surface(val point: Vector3d, val normal: Vector3d)

    @Volatile internal var command: Command? = null
    @Volatile internal var pose: Pose? = null
        private set

    private val gait = SpiderGait()
    private val heading = Vector3d()
    private var swimming = false
    private val normal = Vector3d(0.0, 1.0, 0.0)
    private val deckVelocity = Vector3d()
    private var deckTurn = 0.0
    private var strain = 0.0
    private var overloadTime = 0.0
    private var recoveryTime = 0.0
    private var collapsed = initiallyCollapsed
    private var lastJump = 0L
    private var lastBite = 0L
    private var jumpBufferTime = 0.0
    private var lungeTime = 0.0
    private var hopCooldown = 0.0
    private var releaseTime = 0.0
    private var landingCushionTime = 0.0
    private var maxFallSpeed = 0.0
    private var cushioning = false
    private var wallDetached = false
    private var wallTransitionTime = 0.0
    private var stuckTime = 0.0
    private var aheadLift = 0.0

    private val impacts = ConcurrentLinkedQueue<SpiderImpact>()
    private var time = 0.0
    private var pounce = Pounce.IDLE
    private var pounceTime = 0.0
    private var pounceCooldown = 0.0
    private val pounceDirection = Vector3d()
    private var rodeoTime = 0.0
    private val rodeoRest = Vector3d()
    private var buckTime = 0.0
    private var buckCooldown = 0.0
    private var bucks = 0L
    private var righting = false
    private var braceTime = 0.0
    private var heaveTime = 0.0
    private var heaveCooldown = 0.0
    private var heaves = 0L
    private val heaveAxis = Vector3d()
    private var failedHeaves = 0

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
        val oldNormal = Vector3d(normal)
        val oldForward = tangentForward(up, facing, normal)
        val count = Integer.bitCount(cmd.alive)
        val capacity = config.maxForcePerLeg
        val load = ship.mass * gravity / (capacity * maxOf(1, count))
        val jumpPressed = cmd.jump != 0L && cmd.jump != lastJump
        val riderInput = jumpPressed || cmd.throttle != 0 || cmd.steer != 0
        if (riderInput || !righting) failedHeaves = 0
        updateCollapse(load, count, riderInput, dt, config.overloadCollapseSeconds)
        val pace = if (collapsed) 0.0 else (1.0 - 1.45 * (maxOf(load, strain) - 0.49).coerceIn(0.0, 0.55)) * count / 6.0
        val turnSpeed = config.turnSpeed * pace
        val moveTarget = cmd.moveTarget
        val prey = cmd.prey
        val aim = moveTarget ?: prey ?: cmd.lookAt
        val toAim = if (aim != null) Vector3d(aim.x, aim.y, aim.z).sub(center) else Vector3d()
        val tangentAim = Vector3d(toAim).fma(-toAim.dot(normal), normal)
        val error = angleAround(oldForward, tangentAim, normal)
        val toPrey = if (prey != null) Vector3d(prey.x, prey.y, prey.z).sub(center) else Vector3d()
        val preyDistance = toPrey.length()
        val tangentPrey = Vector3d(toPrey).fma(-toPrey.dot(normal), normal)
        val preyError = angleAround(oldForward, tangentPrey, normal)
        val turn = when {
            righting || cmd.riderOnBack -> 0.0
            moveTarget != null -> (error * 3.2).coerceIn(-turnSpeed, turnSpeed)
            prey != null -> (preyError * 3.0).coerceIn(-turnSpeed, turnSpeed)
            aim != null && tangentAim.length() > 0.5 * scale -> error.coerceIn(-0.35 * turnSpeed, 0.35 * turnSpeed)
            else -> cmd.steer * turnSpeed
        }
        val throttle = if (moveTarget == null) cmd.throttle.toDouble() else {
            val approachFactor = if (cmd.moveFinal) ((tangentAim.length() - 0.67) / if (prey != null) 0.85 else 1.5).coerceIn(0.0, 1.0) else 1.0
            val align = ((cos(error) + 0.25) / 1.25).coerceIn(0.0, 1.0)
            align * approachFactor * cmd.moveSpeedScale
        }
        val speed = when {
            !cmd.tamed -> config.walkSpeed
            cmd.sprinting -> config.tamedSprintSpeed
            else -> config.tamedWalkSpeed
        }
        val swimSpeed = config.swimSpeed * if (cmd.tamed && cmd.sprinting) 1.25 else 1.0
        val moving = !righting && !cmd.riderOnBack && pounce != Pounce.WINDUP
        val stride = if (moving) throttle * pace else 0.0
        val offset = Vector3d(center).sub(ship.kinematics.position)
        val velocity = Vector3d(ship.angularVelocity).cross(offset).add(ship.velocity)
        val relativeVelocity = Vector3d(velocity).sub(deckVelocity)
        val lead = Vector3d(relativeVelocity)
        lead.fma(-lead.dot(normal), normal).lerp(Vector3d(oldForward).mul(stride * if (swimming) swimSpeed else surfaceSpeed(speed)), 0.55)
        val landing = up.y > 0.65 && velocity.y - deckVelocity.y < -4.0 * scale && !swimming
        if (!moving || landing || cushioning) lead.zero()
        val moveDir = Vector3d(oldForward).mul(if (throttle < 0.0) -1.0 else 1.0)
        releaseTime = maxOf(0.0, releaseTime - dt)
        val seekWall = !wallDetached && !collapsed && moving && !swimming &&
            (abs(cmd.throttle) > 0 || cmd.climbTarget || prey != null && cmd.preyVisible && toPrey.y > scale)
        gait.update(physLevel, ship, cmd, center, up, moveDir, normal, lead, relativeVelocity, turn, load, swimming,
            seekWall, releaseTime > 0.0, wallDetached, config.tamedSprintSpeed * 1.15, scale, dt)
        val supports = gait.supports
        val planted = supports.size
        val terrain = surfaceAt(center, supports, scale)
        val surface = terrain.normal
        val clearance = Vector3d(center).sub(terrain.point).dot(surface)
        val floorY = if (surface.y > 0.5) center.y - clearance / surface.y else terrain.point.y
        val wallFeet = supports.count { it.normal.y < 0.65 }
        val climbing = planted >= 3 && surface.y < 0.65 && up.dot(surface) > 0.60 && wallFeet >= 2
        wallTransitionTime = if (climbing) 0.55 else maxOf(0.0, wallTransitionTime - dt)
        swimming = cmd.waterSurfaceY.isFinite() && !climbing &&
            (planted < 3 || floorY + SpiderLeg.RIDE_HEIGHT * scale < cmd.waterSurfaceY + 0.15 * scale)
        if (swimming || planted >= 3 && wallFeet == 0) wallDetached = false
        val wrapping = up.y > -0.15 && (wallFeet > 0 && up.dot(surface) > 0.3 || wallTransitionTime > 0.0 && planted > 0)
        righting = !climbing && !wrapping && !swimming && releaseTime <= 0.0 && up.y < if (righting) 0.65 else 0.25
        val nearSurface = righting && physLevel.rayCast(center, DOWN, 2.2 * scale, ship.id) != null
        val sinkRate = velocity.y - deckVelocity.y
        val approach = Vector3d(velocity).sub(deckVelocity).dot(surface)
        landingCushionTime = maxOf(0.0, landingCushionTime - dt)
        if (swimming || collapsed || ship.isStatic) {
            maxFallSpeed = 0.0
            landingCushionTime = 0.0
        } else if (planted == 0) {
            maxFallSpeed = minOf(maxFallSpeed, sinkRate)
        } else {
            if (sinkRate < -4.5 * scale && approach < -4.5 * scale || maxFallSpeed < -6.5 * scale) landingCushionTime = 0.35
            maxFallSpeed = 0.0
        }
        cushioning = !collapsed && !righting && !swimming && !climbing && planted > 0 &&
            (landing || landingCushionTime > 0.0 || cushioning && abs(approach) >= 1.5)
        normal.lerp(if (swimming) UP else surface, 1.0 - exp(-9.0 * dt)).normalize()
        if (cushioning) normal.lerp(UP, 1.0 - exp(-14.0 * dt)).normalize()
        val forward = tangentForward(up, facing, normal)
        val footForward = tangentForward(up, facing, surface)
        val polygon = SpiderSupportPolygon(supports, ship.kinematics.position, surface, footForward, scale)
        val balanced = polygon.containsCenterOfMass()
        val walking = Vector3d(forward).mul(stride * if (swimming) swimSpeed else surfaceSpeed(speed))
        if (!swimming) velocity.sub(deckVelocity)
        val tangentVelocity = Vector3d(velocity).fma(-velocity.dot(normal), normal)
        val actualSpeed = tangentVelocity.length()
        val riseAhead = if (!swimming && !righting && planted > 0 && surface.y > 0.65 && abs(stride) > 0.05 &&
            maxOf(actualSpeed, walking.length()) > 0.5)
            groundRiseAhead(physLevel, ship, center, moveDir, floorY, actualSpeed, scale) else 0.0
        val liftChange = (riseAhead - aheadLift) * (1.0 - exp(-12.0 * dt))
        aheadLift += liftChange
        val liftRate = (liftChange / dt).coerceIn(-5.0 * scale, 9.0 * scale)
        val rodeo = !ship.isStatic && cmd.riderOnBack && !cmd.tamed && !collapsed && !swimming && balanced &&
            count >= 3 && planted == count && up.y > 0.8 && normal.y > 0.8
        if (rodeo && rodeoTime == 0.0) rodeoRest.set(center).sub(terrain.point)
        updateRodeo(rodeo, up.y > 0.85, dt)
        updatePounce(!ship.isStatic && !righting && !swimming && surface.y > 0.9 && up.y > 0.85 && !collapsed &&
            balanced && count >= 3 && !cmd.tamed && !cmd.riderOnBack && prey != null && cmd.preyVisible &&
            cmd.moveFinal && !cmd.climbTarget && toPrey.y < 2.0 * scale,
            planted, toPrey.x, toPrey.z, preyDistance, preyError, dt)

        val steep = (1.0 - surface.y.coerceIn(0.0, 1.0))
        var wantedHeight = (SpiderLeg.RIDE_HEIGHT - 0.56 * steep) * scale
        if (prey != null && cmd.preyVisible && preyDistance < 4.0 && surface.y > 0.9)
            wantedHeight = (prey.y - floorY).coerceIn(0.85 * scale, wantedHeight)
        if (pounce == Pounce.WINDUP) {
            wantedHeight -= 0.55 * scale
            walking.zero()
        } else if (pounce == Pounce.IDLE && walking.lengthSquared() < 0.04 && actualSpeed < 0.5 && !rodeo) {
            wantedHeight += sin(time * 1.9) * 0.05 * scale
        }
        val sag = 0.55 * ((load - 0.75) / 0.25).coerceIn(0.0, 1.0) + 0.065 * (6 - count)
        val heightError = wantedHeight + aheadLift * surface.y - sag * scale - clearance
        val grip = 0.45 * gravity * steep
        val demand = hypot(gravity, grip) + if (collapsed) 0.0 else 6.0 * (heightError - 0.30 * scale).coerceAtLeast(0.0)
        val measured = if (planted == 0 || swimming || righting) load else ship.mass * demand / (capacity * planted)
        strain += (minOf(2.0, measured) - strain) * minOf(1.0, dt * 7.0)
        hopCooldown -= dt
        lungeTime -= dt
        jumpBufferTime = if (jumpPressed) 0.15 else maxOf(0.0, jumpBufferTime - dt)
        val jumpReady = jumpBufferTime > 0.0 && !ship.isStatic && !swimming && !collapsed && releaseTime <= 0.0
        val wallJump = jumpReady && (climbing || surface.y < 0.65)
        val groundJump = jumpReady && !wallJump && !righting && planted >= 2 && strain < 0.85 && hopCooldown <= 0.0
        if (wallJump) {
            val impulse = Vector3d(surface).mul(3.6 - minOf(0.0, velocity.dot(surface)))
            impulse.y += maxOf(1.8, 2.0 - velocity.y)
            ship.applyWorldForce(impulse.mul(ship.mass / dt))
            releaseTime = 0.35
            wallDetached = true
            wallTransitionTime = 0.0
            hopCooldown = 0.8
            jumpBufferTime = 0.0
        } else if (groundJump) {
            // One deterministic launch through the centre of mass: the same press always gives the same arc.
            val jumpSpeed = 7.4 * sqrt(scale) * (1.0 - 0.35 * ((strain - 0.45) / 0.40).coerceIn(0.0, 1.0))
            val impulse = Vector3d(UP).mul(maxOf(0.0, jumpSpeed - velocity.y + gravity * dt))
            val ahead = Vector3d(forward.x, 0.0, forward.z)
            if (throttle > 0.05 && ahead.lengthSquared() > 0.01) impulse.add(ahead.normalize(1.8 * throttle))
            impulse.mul(ship.mass).capped(capacity * count * 0.25)
            ship.applyWorldForce(impulse.div(dt))
            releaseTime = 0.16
            hopCooldown = 0.55
            jumpBufferTime = 0.0
            landingCushionTime = 0.0
            cushioning = false
        }
        if (cmd.bite != lastBite && !collapsed && balanced && pounce == Pounce.IDLE) lungeTime = 0.14
        lastJump = cmd.jump
        lastBite = cmd.bite

        val stalled = actualSpeed < 0.35 && (cmd.steer == 0 || abs(throttle) > 0.1 ||
            abs(ship.angularVelocity.dot(surface) - deckTurn) < 0.25)
        val tipped = up.y < 0.55 && !climbing && !wrapping
        val wantsStep = abs(throttle) > 0.1 || cmd.steer != 0 || !balanced
        val stuck = !ship.isStatic && !collapsed && !swimming && releaseTime <= 0.0 && count >= 3 && load < 0.95 &&
            wantsStep && (stalled || tipped) && (planted > 0 || nearSurface ||
            abs(velocity.y) < 2.5 && physLevel.rayCast(center, DOWN, SpiderLeg.RIDE_HEIGHT * scale, ship.id) != null)
        stuckTime = if (stuck) stuckTime + dt else 0.0
        val unsticking = stuckTime >= 0.65
        if (unsticking) {
            val impulse = Vector3d(UP).mul(2.15)
            val nudge = if (abs(throttle) > 0.1) Vector3d(moveDir) else Vector3d(terrain.point).sub(center)
            nudge.y = 0.0
            if (nudge.lengthSquared() < 0.01) nudge.set(facing.x, 0.0, facing.z)
            if (nudge.lengthSquared() > 0.01) impulse.add(nudge.normalize(if (abs(throttle) > 0.1) 1.4 else 0.8))
            ship.applyWorldForce(impulse.mul(ship.mass / dt))
            val axis = up.cross(UP, Vector3d())
            if (up.y < 0.0 && axis.lengthSquared() < 0.01) axis.set(facing)
            ship.applyWorldTorque(torqueFor(ship, axis.mul(1.5 / dt)))
            releaseTime = 0.15
            stuckTime = 0.0
        }
        if (wallJump || groundJump || unsticking) gait.release(up, scale)

        val yawRate = if (swimming) turn else turn + deckTurn
        val yawError = updateHeading(forward, oldNormal, yawRate, dt, (balanced || swimming) && !righting && !collapsed)
        val heaving = releaseTime <= 0.0 && updateRighting(ship, up, facing, nearSurface, gravity, capacity * count, scale, dt)
        val paddling = if (swimming) gait.paddle(facing, up, cmd.alive, cmd.waterSurfaceY, scale, time) else 0
        if (righting && releaseTime <= 0.0 && (planted > 0 || nearSurface ||
                abs(velocity.y) <= 2.5 && actualSpeed <= config.tamedSprintSpeed * 1.15)) gait.brace(scale, time)
        if (!ship.isStatic) {
            if (swimming && count > 0) {
                val target = cmd.waterSurfaceY + 0.12 * scale - sag * scale
                val acceleration = walking.sub(velocity).mul(3.0)
                acceleration.y = (gravity + 25.0 * (target - center.y) - 8.0 * velocity.y).coerceIn(-gravity, gravity + 32.0)
                ship.applyWorldForce(acceleration.mul(ship.mass).capped(capacity * count))
                val angular = up.cross(UP, Vector3d()).mul(22.0).fma(-8.0, ship.angularVelocity)
                angular.y += 18.0 * yawError + 6.0 * turn
                ship.applyWorldTorque(torqueFor(ship, angular.capped(24.0)).capped(capacity * count * scale))
            } else if (!collapsed && !righting && planted > 0 && releaseTime <= 0.0 && cushioning) {
                val underCore = physLevel.rayCast(center, DOWN, SpiderLeg.RIDE_HEIGHT * scale, ship.id)?.distance ?: Double.POSITIVE_INFINITY
                val height = minOf(center.y - floorY, underCore)
                applyLandingCushion(ship, height, wantedHeight - sag * scale, walking, velocity, up,
                    gravity, capacity, count, scale)
            } else if (!collapsed && !righting && planted > 0 && releaseTime <= 0.0) {
                val acceleration = walking.sub(tangentVelocity).mul(5.0)
                if (rodeo) shake(acceleration, center, terrain.point, forward, tangentVelocity, scale)
                acceleration.fma(-acceleration.dot(surface), surface)
                val maxSpring = if (landing) capacity * planted / ship.mass else 46.0 + 3.0 * maxOf(0.0, liftRate)
                val approachSpeed = velocity.dot(surface) - liftRate * surface.y
                var spring = (heightError * 36.0 - approachSpeed * 10.0 - grip).coerceIn(-gravity - 24.0, maxSpring)
                if (lungeTime > 0.0) acceleration.fma(22.0, forward)
                if (pounce == Pounce.LAUNCH) {
                    acceleration.set(pounceDirection).mul((13.0 - velocity.dot(pounceDirection)).coerceIn(0.0, 10.0) * 5.5)
                    if (pounceTime > 0.10) spring = maxOf(spring, 28.0)
                }
                if (rodeo && buckTime > 0.0 && up.y > 0.85) spring += 11.0
                acceleration.fma(spring, surface).add(0.0, gravity, 0.0)
                gait.wallAhead?.let { wall ->
                    val outward = wall.hitNormal
                    val distance = wall.distance * -outward.dot(moveDir)
                    val closingSpeed = maxOf(0.0, distance - 1.65 * scale) * 1.9
                    val brake = 9.0 * (-velocity.dot(outward) - closingSpeed) - acceleration.dot(outward)
                    if (brake > 0.0) acceleration.fma(brake, outward)
                }
                val force = acceleration.mul(ship.mass)
                if (balanced) {
                    val torque = groundTorque(ship, up, forward, cmd.alive, rodeo, yawError, yawRate)
                    polygon.distribute(ship, force, torque, capacity, steep)
                } else {
                    applyLedgeSupport(ship, force, surface, capacity, scale, climbing)
                }
            } else if (!collapsed && (planted == 0 || releaseTime > 0.0) && count > 0 && !heaving) {
                val angular = up.cross(UP, Vector3d()).mul(6.0).fma(-7.0, ship.angularVelocity).capped(24.0)
                ship.applyWorldTorque(torqueFor(ship, angular))
            }
        }
        val recovering = !balanced && count >= 3 && load < 1.0
        if (!collapsed && !righting && !swimming && releaseTime <= 0.0 && !cushioning && (recovering || moving && !landing))
            gait.step(recovering, scale)
        pose = Pose(gait.positions(), strain, collapsed, pounce, actualSpeed, gait.touchdowns, bucks, heaves, rodeo, swimming, paddling, planted, climbing)
    }

    // Hard landings brake straight up through the centre of mass; uneven foot lever arms would turn the shock into a flip.
    private fun applyLandingCushion(ship: PhysShip, height: Double, restHeight: Double, walking: Vector3dc,
                                    velocity: Vector3dc, up: Vector3dc, gravity: Double, capacity: Double,
                                    count: Int, scale: Double) {
        val supports = gait.supports
        val planted = supports.size
        if (planted == 0) return
        val sink = maxOf(0.0, -velocity.y())
        val room = maxOf(0.3 * scale, height - 0.8 * scale)
        val brake = sink * sink / (2.0 * room)
        val suspension = (restHeight - height) * 36.0 - velocity.y() * 10.0
        val budget = capacity * planted
        val acceleration = Vector3d(walking.x() - velocity.x(), 0.0, walking.z() - velocity.z()).mul(4.0)
            .capped(0.35 * budget / ship.mass)
        acceleration.y = (maxOf(brake, suspension) + gravity).coerceIn(0.0, budget / ship.mass)
        val force = acceleration.mul(ship.mass).capped(budget)
        ship.applyWorldForce(force)
        val reaction = Vector3d(force).div(-planted.toDouble())
        for (s in supports) if (!s.body.isStatic) s.body.applyWorldForce(reaction, s.foot)
        val angular = up.cross(UP, Vector3d()).mul(45.0).fma(-12.0, ship.angularVelocity).capped(30.0)
        ship.applyWorldTorque(torqueFor(ship, angular).capped(capacity * maxOf(planted, count) * SpiderLeg.REACH * scale))
    }

    private fun updateHeading(forward: Vector3dc, oldNormal: Vector3dc, yawRate: Double, dt: Double, steering: Boolean): Double {
        var error = 0.0
        if (steering && heading.lengthSquared() > 0.5) {
            Quaterniond().rotationTo(oldNormal, normal).transform(heading)
            error = (angleAround(forward, heading, normal) + yawRate * dt).coerceIn(-0.45, 0.45)
        }
        heading.set(forward).rotateAxis(error, normal.x, normal.y, normal.z)
        return error
    }

    private fun groundTorque(ship: PhysShip, up: Vector3dc, forward: Vector3dc, alive: Int, rodeo: Boolean,
                             yawError: Double, yawRate: Double): Vector3d {
        val attitude = Vector3d(normal)
        val side = normal.cross(forward, Vector3d())
        if (rodeo) {
            val snap = side.mul(0.32 * sin(rodeoTime * 12.0)).fma(0.29 * sin(rodeoTime * 13.0), forward)
            attitude.set(UP).add(snap.capped(tan(Math.toRadians(18.0)))).normalize()
        } else {
            val imbalance = SpiderLeg.entries.sumOf { if (it.alive(alive)) -it.side else 0 }
            attitude.fma(-imbalance * 0.12, side).normalize()
        }
        val angular = up.cross(attitude, Vector3d()).mul(if (rodeo) 56.0 else 45.0)
        angular.fma(-10.0, ship.angularVelocity).fma(28.0 * yawError + 10.0 * yawRate, normal)
        return torqueFor(ship, angular.capped(30.0))
    }

    private fun applyLedgeSupport(ship: PhysShip, force: Vector3d, surface: Vector3dc, capacity: Double, scale: Double, climbing: Boolean) {
        val planted = gait.supports.size
        val lift = force.y
        val share = force.mul(0.45 * minOf(1.0, planted / 3.0))
        if (lift > 0.0 && planted >= 2 && surface.y() > 0.65)
            share.y += (lift - share.y) * (aheadLift / (0.4 * scale)).coerceIn(0.0, 1.0)
        share.capped(capacity * planted)
        if (!climbing && share.y < 0.0) share.y = 0.0
        ship.applyWorldForce(share)
        val reaction = Vector3d(share).div(-planted.toDouble())
        for (s in gait.supports) if (!s.body.isStatic) s.body.applyWorldForce(reaction, s.foot)
        val damping = torqueFor(ship, Vector3d(ship.angularVelocity).mul(-7.0).capped(24.0))
        damping.fma(-damping.dot(surface), surface)
        ship.applyWorldTorque(damping.capped(maxOf(0.0, capacity * planted - share.length()) * scale))
    }

    private fun tangentForward(up: Vector3dc, facing: Vector3dc, surface: Vector3dc) =
        Quaterniond().rotationTo(up, surface).transform(facing, Vector3d())

    private fun angleAround(from: Vector3dc, to: Vector3dc, axis: Vector3dc) =
        atan2(from.cross(to, Vector3d()).dot(axis), from.dot(to))

    private fun surfaceSpeed(speed: Double) = minOf(speed, 4.5 + maxOf(0.0, speed - 4.5) * (normal.y / 0.8).coerceIn(0.0, 1.0))

    private fun shake(acceleration: Vector3d, center: Vector3dc, pivot: Vector3dc, forward: Vector3dc,
                      velocity: Vector3dc, scale: Double) {
        val side = UP.cross(forward, Vector3d()).normalize()
        val sway = 0.40 * scale * sin(rodeoTime * 12.0)
        val surge = 0.36 * scale * sin(rodeoTime * 13.0)
        acceleration.set(pivot).add(rodeoRest).sub(center).fma(sway, side).fma(surge, forward).mul(64.0)
            .fma(-12.0, velocity)
            .fma(12.0 * 4.8 * scale * cos(rodeoTime * 12.0) - 144.0 * sway, side)
            .fma(12.0 * 4.68 * scale * cos(rodeoTime * 13.0) - 169.0 * surge, forward)
            .capped(85.0 * scale)
    }

    private fun updateRodeo(active: Boolean, upright: Boolean, dt: Double) {
        buckTime -= dt
        buckCooldown -= dt
        if (!active) {
            rodeoTime = 0.0
            buckTime = 0.0
            return
        }
        rodeoTime += dt
        if (upright && buckCooldown <= 0.0) {
            buckTime = 0.065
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

    private fun updateRighting(ship: PhysShip, up: Vector3dc, forward: Vector3dc, nearSurface: Boolean,
                               gravity: Double, capacity: Double, scale: Double, dt: Double): Boolean {
        heaveCooldown -= dt
        if (!righting || collapsed || ship.isStatic) {
            braceTime = 0.0
            heaveTime = 0.0
            return false
        }
        if (heaveTime <= 0.0) {
            braceTime = if (nearSurface && abs(ship.velocity.y()) < 2.0 && heaveCooldown <= 0.0) braceTime + dt else 0.0
            if (braceTime < 0.45) return false
            if (failedHeaves >= 3) {
                failedHeaves = 0
                heaveCooldown = 1.1
                braceTime = 0.0
                return false
            }
            failedHeaves++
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
        val lift = if (phase < 0.45) minOf(capacity, ship.mass * (gravity + 29.0) * sin(Math.PI * phase / 0.45)) else 0.0
        val torque = torqueFor(ship, Vector3d(heaveAxis).mul(roll * sin(Math.PI * phase)))
        ship.applyWorldTorque(torque.capped((capacity - lift) * SpiderLeg.REACH * scale))
        if (lift > 0.0) ship.applyWorldForce(Vector3d(0.0, lift, 0.0))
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

    private fun updateCollapse(load: Double, alive: Int, riderInput: Boolean, dt: Double, delay: Double) {
        if (collapsed) {
            val canRecover = alive >= 3 && load < 1.0
            recoveryTime = if (canRecover) recoveryTime + dt else 0.0
            if (canRecover && (riderInput || recoveryTime >= 0.75)) {
                collapsed = false
                recoveryTime = 0.0
                overloadTime = 0.0
            }
        } else {
            overloadTime = if (load > 1.0) overloadTime + dt else 0.0
            if (alive < 3 || overloadTime >= delay) collapsed = true
        }
    }

    private fun groundRiseAhead(level: PhysLevel, ship: PhysShip, center: Vector3dc, moveDir: Vector3dc,
                                floorY: Double, speed: Double, scale: Double): Double {
        val direction = Vector3d(moveDir.x(), 0.0, moveDir.z())
        if (direction.lengthSquared() < 0.01) return 0.0
        direction.normalize()
        var distance = (0.9 + 0.05 * speed).coerceAtMost(1.6) * scale
        val ahead = Vector3d(center).fma(distance, direction).add(0.0, 1.8 * scale, 0.0)
        val depth = ahead.y - floorY
        if (depth <= 0.0) return 0.0
        val hit = level.rayCast(ahead, DOWN, depth + 0.1 * scale, ship.id) ?: return 0.0
        var rise = depth - hit.distance
        if (hit.hitNormal.y() <= 0.65) return 0.0
        if (rise > 1.85 * scale) {
            val midway = Vector3d((center.x() + ahead.x) * 0.5, ahead.y, (center.z() + ahead.z) * 0.5)
            val step = level.rayCast(midway, DOWN, depth, ship.id) ?: return 0.0
            val middleRise = depth - step.distance
            if (step.hitNormal.y() <= 0.65 || middleRise !in 0.1 * scale..1.85 * scale || rise - middleRise > 1.85 * scale)
                return 0.0
        }
        if (speed > 5.0 * scale) {
            val extra = minOf(scale, 0.1 * speed)
            val next = level.rayCast(ahead.fma(extra, direction), DOWN, depth + 0.1 * scale, ship.id)
            if (next != null && next.hitNormal.y() > 0.65 && hit.distance - next.distance in 0.1 * scale..1.1 * scale) {
                rise = depth - next.distance
                distance += extra
            }
        }
        val planeRise = maxOf(0.0, -distance * normal.dot(direction) / normal.y.coerceAtLeast(0.65))
        return (rise - planeRise).coerceIn(0.0, 1.85 * scale)
    }

    private fun surfaceAt(center: Vector3dc, supports: List<SpiderGait.Support>, scale: Double): Surface {
        deckVelocity.zero()
        deckTurn = 0.0
        if (supports.isEmpty()) return Surface(Vector3d(center).fma(-SpiderLeg.RIDE_HEIGHT * scale, UP), Vector3d(UP))
        val point = Vector3d()
        val surface = Vector3d()
        val spin = Vector3d()
        for ((_, foot, normal, body) in supports) {
            point.add(foot)
            surface.add(normal)
            deckVelocity.add(Vector3d(body.angularVelocity).cross(Vector3d(foot).sub(body.kinematics.position)).add(body.velocity))
            spin.add(body.angularVelocity)
        }
        if (surface.lengthSquared() < 1e-6) surface.set(UP) else surface.normalize()
        point.div(supports.size.toDouble())
        val ground = supports.filter { it.normal.y > 0.7 }
        if (ground.size * 2 > supports.size) {
            val fitted = if (ground.size >= 3) fitGround(ground) else null
            if (fitted != null) {
                val weight = ground.size.toDouble() / supports.size
                surface.lerp(fitted.normal, weight).normalize()
                point.lerp(fitted.point, weight)
            } else if (ground.size == supports.size && normal.y > 0.8) surface.set(normal)
        }
        if (surface.y < -0.05) {
            val horizontal = hypot(surface.x, surface.z)
            if (horizontal < 1e-6) surface.set(UP)
            else {
                surface.mul(sqrt(1.0 - 0.05 * 0.05) / horizontal)
                surface.y = -0.05
            }
        }
        deckVelocity.div(supports.size.toDouble())
        deckTurn = spin.dot(surface) / supports.size
        return Surface(point, surface)
    }

    private fun fitGround(ground: List<SpiderGait.Support>): Surface? {
        val mean = Vector3d()
        for (support in ground) mean.add(support.foot)
        mean.div(ground.size.toDouble())
        var xx = 0.0
        var xz = 0.0
        var zz = 0.0
        var xy = 0.0
        var zy = 0.0
        for ((_, foot) in ground) {
            val x = foot.x - mean.x
            val z = foot.z - mean.z
            val y = foot.y - mean.y
            xx += x * x
            xz += x * z
            zz += z * z
            xy += x * y
            zy += z * y
        }
        val det = xx * zz - xz * xz
        if (det <= 1e-6 * (xx + zz) * (xx + zz)) return null
        val gradient = Vector3d((xy * zz - zy * xz) / det, 0.0, (zy * xx - xy * xz) / det)
        gradient.capped(MAX_GROUND_SLOPE).negate()
        gradient.y = 1.0
        return Surface(mean, gradient.normalize())
    }

    private fun Vector3d.capped(limit: Double) = if (lengthSquared() > limit * limit) normalize(limit) else this

    private companion object {
        val UP = Vector3d(0.0, 1.0, 0.0)
        val DOWN = Vector3d(0.0, -1.0, 0.0)
        val MAX_GROUND_SLOPE = tan(Math.toRadians(35.0))
    }
}
