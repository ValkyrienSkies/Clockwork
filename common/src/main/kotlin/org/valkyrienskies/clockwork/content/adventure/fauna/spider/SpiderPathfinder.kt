package org.valkyrienskies.clockwork.content.adventure.fauna.spider

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerLevel
import net.minecraft.tags.FluidTags
import net.minecraft.util.Mth
import net.minecraft.world.entity.EntityDimensions
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.PathfinderMob
import net.minecraft.world.entity.Pose
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.entity.ai.control.MoveControl
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation
import net.minecraft.world.entity.ai.navigation.PathNavigation
import net.minecraft.world.entity.ai.util.LandRandomPos
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.Level
import net.minecraft.world.level.PathNavigationRegion
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.pathfinder.BlockPathTypes
import net.minecraft.world.level.pathfinder.Path
import net.minecraft.world.level.pathfinder.PathFinder
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator
import net.minecraft.world.phys.Vec3
import org.joml.Vector3dc
import org.valkyrienskies.core.api.VsBeta
import org.valkyrienskies.core.api.ships.LoadedServerShip
import org.valkyrienskies.core.api.util.GameTickOnly
import org.valkyrienskies.mod.common.pathfinding.PathPerFrameRegistry
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot

/**
 * Bridges a ship-based Wanderlite Spider into Minecraft's standard Mob pathfinding pipeline
 * (PathfinderMob + GroundPathNavigation/WallClimber fallback + WalkNodeEvaluator + PathFinder + LandRandomPos),
 * while filtering the spider's own ship out of VS2's nearby-ship pathfinding snapshot so it never self-occludes.
 */
@OptIn(GameTickOnly::class, VsBeta::class)
internal class SpiderPathfinder(private val world: ServerLevel, private val shipId: Long) {
    internal data class Order(
        val waypoint: Vec3,
        val finalNode: Boolean,
        val speedScale: Double,
        val climbTarget: Boolean,
    )

    private val mob = SpiderProxyMob(world, shipId)
    private val nav: SpiderNavigation get() = mob.spiderNavigation
    private var nextRepathTick = 0L
    private var lastTargetPos: Vec3? = null
    private var lastTargetId: Int = -1
    private var lastTargetPlayer: Player? = null
    private var lastSeenPreyPos: Vec3? = null
    private var searchUntilTick = 0L
    private var searchPathSet = false
    private var nextWanderTick = 0L
    private var wandering = false
    private var climbingPursuit = false

    fun reset() {
        nav.stop()
        mob.spiderMoveControl.clear()
        lastTargetPos = null
        lastTargetId = -1
        lastTargetPlayer = null
        lastSeenPreyPos = null
        searchUntilTick = 0L
        searchPathSet = false
        wandering = false
        climbingPursuit = false
    }

    fun tick(
        ship: LoadedServerShip,
        corePos: BlockPos,
        center: Vector3dc,
        forward: Vector3dc,
        pose: WanderliteSpiderController.Pose?,
        waterSurfaceY: Double,
        aggroRange: Double,
        prey: Player?,
        preyPos: Vec3?,
        canMove: Boolean,
        allowWander: Boolean,
    ): Order? {
        if (!canMove) {
            reset()
            return null
        }

        val scale = ship.kinematics.scaling.x().coerceIn(0.25, 4.0)
        syncMob(ship, corePos, center, forward, pose, waterSurfaceY, aggroRange, scale)

        val now = world.gameTime
        val activelyClimbing = pose?.climbing == true

        if (prey != null && preyPos != null) {
            if (wandering) {
                // Immediately cancel any in-progress idle stroll so the old wander path cannot leak into a chase.
                wandering = false
                nav.stop()
                mob.spiderMoveControl.clear()
                lastTargetId = -1
            }
            // Keep pushing the wander cooldown out throughout a chase so wandering never fires right after aggro drops.
            nextWanderTick = now + POST_CHASE_WANDER_MIN + world.random.nextInt(POST_CHASE_WANDER_RANGE)
            lastTargetPlayer = prey
            lastSeenPreyPos = preyPos
            searchUntilTick = now + LAST_SEEN_MEMORY_TICKS
            searchPathSet = false
            return tickHunt(now, center, prey, preyPos, activelyClimbing, scale)
        }

        climbingPursuit = false
        lastTargetPos = null
        lastTargetId = -1

        // Only investigate last-known position if the player is still a valid survival target (escaped out of leash range).
        val prevPlayer = lastTargetPlayer
        if (prevPlayer != null && (!prevPlayer.isAlive || prevPlayer.isCreative || prevPlayer.isSpectator || prevPlayer.level() !== world)) {
            lastTargetPlayer = null
            lastSeenPreyPos = null
            searchUntilTick = 0L
            searchPathSet = false
            if (!wandering) nav.stop()
        }

        val lastSeen = lastSeenPreyPos
        if (lastSeen != null && now < searchUntilTick) {
            nextWanderTick = maxOf(nextWanderTick, now + POST_CHASE_WANDER_MIN + world.random.nextInt(POST_CHASE_WANDER_RANGE))
            return tickInvestigate(now, center, lastSeen, scale)
        }
        if (lastSeen != null) {
            lastTargetPlayer = null
            lastSeenPreyPos = null
            searchUntilTick = 0L
            searchPathSet = false
            if (!wandering) nav.stop()
        }

        if (!allowWander) {
            if (wandering || !nav.isDone) reset()
            return null
        }

        return tickWander(now, center, scale)
    }

    private fun tickHunt(
        now: Long,
        center: Vector3dc,
        prey: Player,
        preyPos: Vec3,
        activelyClimbing: Boolean,
        scale: Double,
    ): Order? {
        val targetChanged = prey.id != lastTargetId
        val targetMoved = lastTargetPos?.distanceToSqr(preyPos)?.let { it > 4.0 } ?: true
        val needRepath = targetChanged || nav.isStuck || (now >= nextRepathTick && (targetMoved || nav.isDone))

        if (needRepath && !activelyClimbing && nav.canUpdatePath()) {
            lastTargetId = prey.id
            lastTargetPos = preyPos
            val dist = hypot(preyPos.x - center.x(), preyPos.z - center.z())
            val interval = when {
                dist < 6.0 -> 8L
                dist < 14.0 -> 14L
                else -> 20L
            }
            nextRepathTick = now + interval

            val path = nav.createPath(prey, 0)
            if (path != null && path.nodeCount > 0) {
                nav.moveTo(path, 1.0)
                advancePath(path, scale)
                climbingPursuit = !path.canReach() && shouldClimbTo(preyPos, scale)
            } else {
                // Keep following an existing unfinished chase path rather than wiping it on a transient repath miss.
                if (targetChanged || nav.isDone || nav.isStuck) nav.stop()
                climbingPursuit = shouldClimbTo(preyPos, scale)
            }
        }

        // While actively scaling a vertical wall toward an elevated target, steer straight toward the prey.
        if (activelyClimbing && preyPos.y > mob.y + 0.6 * scale) {
            return Order(preyPos, finalNode = true, speedScale = 1.0, climbTarget = true)
        }

        mob.spiderMoveControl.clear()
        nav.tick()

        val path = nav.path
        if (path != null && !path.isDone) {
            advancePath(path, scale)
            if (!path.isDone) {
                val endNode = path.getEntityPosAtNode(mob, path.nodeCount - 1)
                if (!path.canReach() && climbingPursuit &&
                    hypot(endNode.x - center.x(), endNode.z - center.z()) < 2.0 * scale
                ) {
                    return Order(preyPos, finalNode = true, speedScale = 1.0, climbTarget = true)
                }
                val directGoal = if (path.canReach()) Vec3(preyPos.x, prey.y, preyPos.z) else null
                val (steer, finalNode) = steerPoint(path, directGoal, scale)
                val waypoint = Vec3(steer.x, steer.y + SpiderLeg.RIDE_HEIGHT * scale * 0.5, steer.z)
                return Order(waypoint, finalNode = finalNode, speedScale = 1.0, climbTarget = false)
            }
        }

        // Ground path finished or unreachable: climb if elevated, or close in directly if right next to prey and hazard-free.
        if (climbingPursuit || shouldClimbTo(preyPos, scale)) {
            return Order(preyPos, finalNode = true, speedScale = 1.0, climbTarget = true)
        }
        val horizDist = hypot(preyPos.x - center.x(), preyPos.z - center.z())
        if (horizDist < 2.8 * scale && abs(preyPos.y - center.y()) < 2.2 * scale && !hasLavaAhead(preyPos)) {
            return Order(preyPos, finalNode = true, speedScale = 1.0, climbTarget = false)
        }
        // Unreachable at same elevation (e.g. across a lava moat or sealed wall): hold position safely while facing prey.
        return null
    }

    private fun tickInvestigate(now: Long, center: Vector3dc, lastSeen: Vec3, scale: Double): Order? {
        if (hypot(lastSeen.x - center.x(), lastSeen.z - center.z()) < 1.8 * scale) {
            lastSeenPreyPos = null
            searchUntilTick = 0L
            searchPathSet = false
            nav.stop()
            return null
        }

        if (!searchPathSet && nav.canUpdatePath()) {
            searchPathSet = true
            if (nav.isDone || nav.isStuck) {
                val path = nav.createPath(BlockPos.containing(lastSeen), 0)
                if (path != null && path.nodeCount > 0) {
                    nav.moveTo(path, 0.85)
                    advancePath(path, scale)
                } else {
                    nav.stop()
                }
            }
        }

        mob.spiderMoveControl.clear()
        nav.tick()

        val path = nav.path
        if (path != null && !path.isDone && !nav.isStuck) {
            advancePath(path, scale)
            if (!path.isDone) {
                val (steer, finalNode) = steerPoint(path, null, scale)
                val waypoint = Vec3(steer.x, steer.y + SpiderLeg.RIDE_HEIGHT * scale * 0.5, steer.z)
                return Order(waypoint, finalNode = finalNode, speedScale = 0.85, climbTarget = false)
            }
        }

        // Reached the end of the search path or got stuck; stop searching and let the post-chase cooldown run.
        if (now >= searchUntilTick || nav.isStuck || searchPathSet) {
            lastSeenPreyPos = null
            searchUntilTick = 0L
            searchPathSet = false
            nav.stop()
        }
        return null
    }

    private fun tickWander(now: Long, center: Vector3dc, scale: Double): Order? {
        if (wandering) {
            mob.spiderMoveControl.clear()
            nav.tick()
            val path = nav.path
            if (path == null || path.isDone || nav.isStuck) {
                wandering = false
                nav.stop()
                nextWanderTick = now + IDLE_WANDER_MIN + world.random.nextInt(IDLE_WANDER_RANGE)
                return null
            }
            advancePath(path, scale)
            if (path.isDone) {
                wandering = false
                nav.stop()
                nextWanderTick = now + IDLE_WANDER_MIN + world.random.nextInt(IDLE_WANDER_RANGE)
                return null
            }
            val end = path.getEntityPosAtNode(mob, path.nodeCount - 1)
            if (hypot(end.x - center.x(), end.z - center.z()) < 1.25 * scale) {
                wandering = false
                nav.stop()
                nextWanderTick = now + IDLE_WANDER_MIN + world.random.nextInt(IDLE_WANDER_RANGE)
                return null
            }
            val (steer, finalNode) = steerPoint(path, null, scale)
            val waypoint = Vec3(steer.x, steer.y + SpiderLeg.RIDE_HEIGHT * scale * 0.5, steer.z)
            return Order(waypoint, finalNode = finalNode, speedScale = WANDER_SPEED_SCALE, climbTarget = false)
        }

        if (nextWanderTick == 0L) {
            nextWanderTick = now + INITIAL_WANDER_MIN + world.random.nextInt(INITIAL_WANDER_RANGE)
            return null
        }
        if (now < nextWanderTick) return null
        if (!mob.onGround() && !mob.isInWater) {
            nextWanderTick = now + 30L
            return null
        }

        val destination = LandRandomPos.getPos(mob, 6, 3)
        if (destination != null) {
            val destPos = BlockPos.containing(destination)
            val path = nav.createPath(destPos, 0)
            if (path != null && path.nodeCount > 1 && path.canReach()) {
                nav.moveTo(path, WANDER_SPEED_SCALE)
                advancePath(path, scale)
                wandering = true
                val (steer, finalNode) = steerPoint(path, null, scale)
                return Order(
                    Vec3(steer.x, steer.y + SpiderLeg.RIDE_HEIGHT * scale * 0.5, steer.z),
                    finalNode = finalNode,
                    speedScale = WANDER_SPEED_SCALE,
                    climbTarget = false,
                )
            }
        }
        nextWanderTick = now + IDLE_WANDER_MIN + world.random.nextInt(IDLE_WANDER_RANGE)
        return null
    }

    private fun shouldClimbTo(targetPos: Vec3, scale: Double): Boolean {
        val dy = targetPos.y - mob.y
        if (dy < 1.1 * scale) return false
        return !hasLavaAhead(targetPos)
    }

    private fun hasLavaAhead(targetPos: Vec3): Boolean {
        val dirX = targetPos.x - mob.x
        val dirZ = targetPos.z - mob.z
        val horiz = hypot(dirX, dirZ)
        if (horiz <= 0.2) return false
        val nx = dirX / horiz
        val nz = dirZ / horiz
        val baseY = floor(mob.y).toInt()
        val probe = BlockPos.MutableBlockPos()
        for (step in 1..2) {
            val checkX = floor(mob.x + nx * step).toInt()
            val checkZ = floor(mob.z + nz * step).toInt()
            for (y in baseY downTo (baseY - 3).coerceAtLeast(world.minBuildHeight)) {
                probe.set(checkX, y, checkZ)
                if (world.getFluidState(probe).`is`(FluidTags.LAVA)) return true
            }
        }
        return false
    }

    private fun advancePath(path: Path, scale: Double) {
        if (path.isDone) return
        // Always skip node 0 (the snapped start grid cell) so repathing never twitches sideways.
        if (path.nextNodeIndex == 0 && path.nodeCount > 1) path.advance()
        val radius = maxOf(nav.maxDistanceToWaypoint.toDouble(), 1.35 * scale)
        while (!path.isDone && path.nextNodeIndex < path.nodeCount - 1) {
            val cur = path.getNextEntityPos(mob)
            val dx = cur.x - mob.x
            val dz = cur.z - mob.z
            val dy = abs(cur.y - mob.y)
            val dist = hypot(dx, dz)
            if (dist <= radius && dy <= 1.8 * scale) {
                path.advance()
                continue
            }
            // Also advance if the spider has already moved past cur along the segment cur -> next.
            val next = path.getEntityPosAtNode(mob, path.nextNodeIndex + 1)
            val segX = next.x - cur.x
            val segZ = next.z - cur.z
            val segLenSq = segX * segX + segZ * segZ
            if (segLenSq > 0.01 && dy <= 1.8 * scale) {
                val dot = (-dx) * segX + (-dz) * segZ
                val nextDist = hypot(next.x - mob.x, next.z - mob.z)
                if (dot > 0.0 && nextDist < dist && dist < 2.8 * scale) {
                    path.advance()
                    continue
                }
            }
            break
        }
    }

    /**
     * Pulls the A* grid staircase taut: steers straight at the furthest node (or directly at the goal)
     * that has an unobstructed, hazard-free straight corridor from the spider's current position.
     */
    private fun steerPoint(path: Path, directGoal: Vec3?, scale: Double): Pair<Vec3, Boolean> {
        val startIdx = path.nextNodeIndex.coerceIn(0, path.nodeCount - 1)
        if (directGoal != null && path.canReach()) {
            val directDist = hypot(directGoal.x - mob.x, directGoal.z - mob.z)
            if (directDist <= 16.0 * scale && isWalkableCorridor(mob.x, mob.y, mob.z, directGoal.x, directGoal.y, directGoal.z, scale)) {
                return directGoal to true
            }
        }
        var bestIdx = startIdx
        val maxIdx = minOf(path.nodeCount - 1, startIdx + 12)
        for (k in (startIdx + 1)..maxIdx) {
            val candidate = path.getEntityPosAtNode(mob, k)
            if (hypot(candidate.x - mob.x, candidate.z - mob.z) > 10.5 * scale) break
            if (isWalkableCorridor(mob.x, mob.y, mob.z, candidate.x, candidate.y, candidate.z, scale)) {
                bestIdx = k
            } else {
                break
            }
        }
        val target = path.getEntityPosAtNode(mob, bestIdx)
        return target to (bestIdx >= path.nodeCount - 1)
    }

    private fun isWalkableCorridor(
        x0: Double, y0: Double, z0: Double,
        x1: Double, y1: Double, z1: Double,
        scale: Double,
    ): Boolean {
        val dx = x1 - x0
        val dz = z1 - z0
        val horiz = hypot(dx, dz)
        if (horiz < 0.25) return abs(y1 - y0) <= 1.5 * scale
        val nx = dx / horiz
        val nz = dz / horiz
        val px = -nz
        val pz = nx
        val halfWidth = (mob.bbWidth * 0.45).coerceIn(0.55, 1.25)
        val bodyHeight = mob.bbHeight.toDouble().coerceIn(1.5, 5.0)
        val steps = ceil(horiz / 0.65).toInt().coerceIn(1, 28)
        val probe = BlockPos.MutableBlockPos()
        var floorY = y0

        for (i in 1..steps) {
            val t = i.toDouble() / steps
            val sx = x0 + dx * t
            val sz = z0 + dz * t

            // Sample center floor level within step-up (+1.25) and safe step-down (-2.2) of current floor.
            val groundY = sampleCorridorFloor(sx, floorY, sz, probe) ?: return false
            if (groundY - floorY > 1.25 * scale) return false

            // Check hazards and solid body clearance across center + left/right wings so corners & lava edges aren't clipped.
            for (side in -1..1) {
                val wx = sx + px * halfWidth * side
                val wz = sz + pz * halfWidth * side
                val wingFloorY = if (side == 0) groundY else (sampleCorridorFloor(wx, groundY, wz, probe) ?: return false)
                if (wingFloorY - floorY > 1.25 * scale) return false
                if (isHazardColumn(wx, wingFloorY, wz, probe)) return false
                // Check body clearance above this column's floor (from above step height up to superstructure top).
                var h = 0.45 * scale
                while (h < bodyHeight - 0.1) {
                    probe.set(floor(wx).toInt(), floor(wingFloorY + h).toInt(), floor(wz).toInt())
                    val state = world.getBlockState(probe)
                    if (!state.getCollisionShape(world, probe).isEmpty) return false
                    if (isHazardBlock(state)) return false
                    h += 0.85
                }
            }
            floorY = groundY
        }
        return abs(floorY - y1) <= 2.2 * scale
    }

    private fun sampleCorridorFloor(x: Double, refY: Double, z: Double, probe: BlockPos.MutableBlockPos): Double? {
        val bx = floor(x).toInt()
        val bz = floor(z).toInt()
        val top = floor(refY + 1.25).toInt().coerceAtMost(world.maxBuildHeight - 1)
        val bottom = floor(refY - 2.4).toInt().coerceAtLeast(world.minBuildHeight)
        for (y in top downTo bottom) {
            probe.set(bx, y, bz)
            val fluid = world.getFluidState(probe)
            if (fluid.`is`(FluidTags.LAVA)) return null
            if (fluid.`is`(FluidTags.WATER)) return y + fluid.getHeight(world, probe).toDouble()
            val state = world.getBlockState(probe)
            if (isHazardBlock(state)) return null
            val shape = state.getCollisionShape(world, probe)
            if (!shape.isEmpty) {
                return y + shape.max(Direction.Axis.Y)
            }
        }
        return null
    }

    private fun isHazardColumn(x: Double, floorY: Double, z: Double, probe: BlockPos.MutableBlockPos): Boolean {
        val bx = floor(x).toInt()
        val bz = floor(z).toInt()
        val top = floor(floorY + 1.0).toInt().coerceAtMost(world.maxBuildHeight - 1)
        val bottom = floor(floorY - 1.5).toInt().coerceAtLeast(world.minBuildHeight)
        for (y in top downTo bottom) {
            probe.set(bx, y, bz)
            if (world.getFluidState(probe).`is`(FluidTags.LAVA)) return true
            if (isHazardBlock(world.getBlockState(probe))) return true
        }
        return false
    }

    private fun isHazardBlock(state: net.minecraft.world.level.block.state.BlockState): Boolean =
        state.`is`(Blocks.FIRE) || state.`is`(Blocks.SOUL_FIRE) || state.`is`(Blocks.MAGMA_BLOCK) ||
            state.`is`(Blocks.CACTUS) || state.`is`(Blocks.CAMPFIRE) || state.`is`(Blocks.SOUL_CAMPFIRE) ||
            state.`is`(Blocks.SWEET_BERRY_BUSH) || state.`is`(Blocks.WITHER_ROSE)

    private fun syncMob(
        ship: LoadedServerShip,
        corePos: BlockPos,
        center: Vector3dc,
        forward: Vector3dc,
        pose: WanderliteSpiderController.Pose?,
        waterSurfaceY: Double,
        aggroRange: Double,
        scale: Double,
    ) {
        val aabb = ship.shipAABB
        val spanXZ = if (aabb != null) {
            maxOf(aabb.maxX() - aabb.minX(), aabb.maxZ() - aabb.minZ()).toDouble() * scale
        } else {
            scale
        }
        val topAboveCore = if (aabb != null) {
            (aabb.maxY() - (corePos.y + 0.5)).coerceAtLeast(0.5) * scale
        } else {
            0.5 * scale
        }
        val width = maxOf(1.4 * scale, spanXZ).coerceIn(0.9, 4.0).toFloat()
        val height = maxOf(2.6 * scale, SpiderLeg.RIDE_HEIGHT * scale + topAboveCore).coerceIn(1.5, 6.0).toFloat()
        mob.updateSize(width, height)

        val swimming = pose?.swimming == true && waterSurfaceY.isFinite()
        val footY = when {
            swimming -> waterSurfaceY - 0.35 * scale
            else -> sampleFloorY(center, pose, scale)
        }
        mob.setPosRaw(center.x(), footY, center.z())
        mob.boundingBox = mob.makeSyncedBox(center.x(), footY, center.z())
        mob.yRot = (atan2(-forward.x(), forward.z()) * Mth.RAD_TO_DEG).toFloat()
        mob.yBodyRot = mob.yRot
        mob.yHeadRot = mob.yRot

        val grounded = pose == null || (!pose.collapsed && (pose.planted >= 2 || swimming))
        mob.setOnGround(grounded)
        mob.syncWaterState(swimming)

        val followRange = maxOf(aggroRange * 1.4 + 8.0, 28.0)
        mob.getAttribute(Attributes.FOLLOW_RANGE)?.baseValue = followRange
    }

    private fun sampleFloorY(center: Vector3dc, pose: WanderliteSpiderController.Pose?, scale: Double): Double {
        val x = floor(center.x()).toInt()
        val z = floor(center.z()).toInt()
        val topY = floor(center.y() + 0.25).toInt().coerceAtMost(world.maxBuildHeight - 1)
        val minY = floor(center.y() - SpiderLeg.RIDE_HEIGHT * scale - 1.5).toInt().coerceAtLeast(world.minBuildHeight)
        val cursor = BlockPos.MutableBlockPos()
        for (y in topY downTo minY) {
            cursor.set(x, y, z)
            val state = world.getBlockState(cursor)
            val shape = state.getCollisionShape(world, cursor)
            if (!shape.isEmpty) {
                return y + shape.max(net.minecraft.core.Direction.Axis.Y)
            }
            val fluid = world.getFluidState(cursor)
            if (fluid.`is`(FluidTags.WATER)) {
                return y + fluid.getHeight(world, cursor).toDouble()
            }
        }
        val feet = pose?.feet
        if (!feet.isNullOrEmpty()) {
            return feet.sumOf { it.y } / feet.size
        }
        return center.y() - SpiderLeg.RIDE_HEIGHT * scale
    }

    private class SpiderMoveControl(mob: PathfinderMob) : MoveControl(mob) {
        var wanted: Vec3? = null
            private set

        fun clear() {
            wanted = null
            operation = Operation.WAIT
        }

        override fun setWantedPosition(x: Double, y: Double, z: Double, speed: Double) {
            super.setWantedPosition(x, y, z, speed)
            wanted = Vec3(x, y, z)
        }
    }

    private class SpiderNavigation(
        mob: PathfinderMob,
        level: Level,
        private val ownShipId: Long,
    ) : GroundPathNavigation(mob, level) {
        init {
            setCanFloat(true)
            setCanPassDoors(false)
            setCanOpenDoors(false)
        }

        override fun createPathFinder(maxVisitedNodes: Int): PathFinder {
            nodeEvaluator = WalkNodeEvaluator().apply {
                setCanPassDoors(false)
                setCanOpenDoors(false)
                setCanFloat(true)
            }
            // PathNavigation calls createPathFinder before FOLLOW_RANGE is raised; give A* enough budget to detour around L-walls/buildings.
            return SelfExcludingPathFinder(nodeEvaluator, maxOf(maxVisitedNodes, 1024), ownShipId)
        }

        public override fun canUpdatePath(): Boolean = mob.onGround() || mob.isInWater
    }

    private class SelfExcludingPathFinder(
        evaluator: net.minecraft.world.level.pathfinder.NodeEvaluator,
        maxVisitedNodes: Int,
        private val ownShipId: Long,
    ) : PathFinder(evaluator, maxVisitedNodes) {
        override fun findPath(
            region: PathNavigationRegion,
            mob: net.minecraft.world.entity.Mob,
            targets: Set<BlockPos>,
            maxRange: Float,
            accuracy: Int,
            searchDepthMultiplier: Float,
        ): Path? {
            // VS2's MixinPathNavigation populates PathPerFrameRegistry with every nearby ship,
            // including this spider's own ship. Filter ourselves out so our core/deck never blocks our own start node.
            val previous = PathPerFrameRegistry.getNearbyShips()
            var swapped = false
            if (previous.isNotEmpty() && previous.any { it.ship.id == ownShipId }) {
                val filtered = previous.filter { it.ship.id != ownShipId }.toTypedArray()
                PathPerFrameRegistry.setNearbyShips(filtered)
                swapped = true
            }
            return try {
                super.findPath(region, mob, targets, maxRange, accuracy, searchDepthMultiplier)
            } finally {
                if (swapped) PathPerFrameRegistry.setNearbyShips(previous)
            }
        }
    }

    private class SpiderProxyMob(level: ServerLevel, shipId: Long) : PathfinderMob(EntityType.SPIDER, level) {
        val spiderMoveControl: SpiderMoveControl
        val spiderNavigation: SpiderNavigation
        private var syncedDims = EntityDimensions.scalable(1.4f, 2.6f)
        private var syncedInWater = false

        init {
            noPhysics = true
            setNoAi(true)
            setMaxUpStep(1.25f)
            getAttribute(Attributes.FOLLOW_RANGE)?.baseValue = 40.0
            spiderMoveControl = SpiderMoveControl(this)
            moveControl = spiderMoveControl
            spiderNavigation = SpiderNavigation(this, level, shipId)
            spiderNavigation.setMaxVisitedNodesMultiplier(1.5f)
            navigation = spiderNavigation
            setPathfindingMalus(BlockPathTypes.LAVA, -1.0f)
            setPathfindingMalus(BlockPathTypes.DAMAGE_FIRE, -1.0f)
            setPathfindingMalus(BlockPathTypes.DANGER_FIRE, 4.0f)
            setPathfindingMalus(BlockPathTypes.WATER, 4.0f)
            setPathfindingMalus(BlockPathTypes.WATER_BORDER, 2.0f)
            setPathfindingMalus(BlockPathTypes.DAMAGE_OTHER, 8.0f)
            setPathfindingMalus(BlockPathTypes.DANGER_OTHER, 4.0f)
        }

        override fun createNavigation(level: Level): PathNavigation = GroundPathNavigation(this, level)

        override fun getDimensions(pose: Pose): EntityDimensions = syncedDims

        override fun getMaxFallDistance(): Int = 12

        override fun isInWater(): Boolean = syncedInWater

        fun syncWaterState(inWater: Boolean) {
            syncedInWater = inWater
            wasTouchingWater = inWater
        }

        fun updateSize(width: Float, height: Float) {
            if (kotlin.math.abs(syncedDims.width - width) > 0.08f || kotlin.math.abs(syncedDims.height - height) > 0.08f) {
                syncedDims = EntityDimensions.scalable(width, height)
                refreshDimensions()
            }
        }

        fun makeSyncedBox(x: Double, y: Double, z: Double) = syncedDims.makeBoundingBox(x, y, z)
    }

    private companion object {
        const val WANDER_SPEED_SCALE = 0.30
        const val INITIAL_WANDER_MIN = 120L
        const val INITIAL_WANDER_RANGE = 120
        const val IDLE_WANDER_MIN = 160L
        const val IDLE_WANDER_RANGE = 180
        const val POST_CHASE_WANDER_MIN = 200L
        const val POST_CHASE_WANDER_RANGE = 160
        const val LAST_SEEN_MEMORY_TICKS = 90L
    }
}
