package org.valkyrienskies.clockwork.content.curiosities.meteor

import net.minecraft.Util
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.TicketType
import net.minecraft.tags.BlockTags
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.BushBlock
import net.minecraft.world.level.block.LeavesBlock
import net.minecraft.world.level.block.SnowLayerBlock
import net.minecraft.world.level.block.VineBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.chunk.LevelChunk
import net.minecraft.world.level.levelgen.Heightmap
import net.minecraft.world.level.levelgen.SingleThreadedRandomSource
import net.minecraft.world.level.levelgen.synth.PerlinNoise
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import org.joml.Quaterniond
import org.joml.Vector3d
import org.joml.Vector3i
import org.valkyrienskies.clockwork.ClockworkBlocks
import org.valkyrienskies.clockwork.ClockworkConfig
import org.valkyrienskies.clockwork.ClockworkMod
import org.valkyrienskies.clockwork.ClockworkPackets
import org.valkyrienskies.clockwork.ClockworkSounds
import org.valkyrienskies.core.api.VsBeta
import org.valkyrienskies.core.api.attachment.getAttachment
import org.valkyrienskies.core.api.events.CollisionEvent
import org.valkyrienskies.core.api.ships.LoadedServerShip
import org.valkyrienskies.core.api.ships.ServerShip
import org.valkyrienskies.core.api.ships.ShipTeleportData
import org.valkyrienskies.core.api.util.GameTickOnly
import org.valkyrienskies.core.api.util.PhysTickOnly
import org.valkyrienskies.core.api.world.PhysLevel
import org.valkyrienskies.core.internal.ships.VsiServerShip
import org.valkyrienskies.mod.api.dimensionId
import org.valkyrienskies.mod.api.toJOML
import org.valkyrienskies.mod.api.toMinecraft
import org.valkyrienskies.mod.common.assembly.ShipAssembler
import org.valkyrienskies.mod.common.forEach
import org.valkyrienskies.mod.common.shipObjectWorld
import org.valkyrienskies.mod.common.vsCore
import org.valkyrienskies.mod.common.yRange
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

@OptIn(VsBeta::class, GameTickOnly::class, PhysTickOnly::class)
object MeteorStorm {
    private const val SYNC_RANGE = 512
    private const val BUILD_TIMEOUT = 1200L
    private val meteorChunkTicket = TicketType.create("clockwork_meteor", Comparator.naturalOrder<Long>(), 200)
    private val dimensions = ConcurrentHashMap<String, DimensionMeteors>()
    private val config get() = ClockworkConfig.SERVER.meteor

    private class DimensionMeteors {
        val incoming = mutableListOf<IncomingMeteor>()
        val flights = ConcurrentHashMap<Long, Flight>()
        val activeMeteorShipIds = flights.keys
        @Volatile var groundId: Long? = null
        var restored = false
    }

    private class IncomingMeteor(
        val position: Vec3, val velocity: Vec3, val queuedAt: Long, val plan: CompletableFuture<GeneratedMeteor>
    ) {
        var build: MeteorBuild? = null
    }

    private class MeteorBuild(val id: Long, val center: Vector3i, val meteor: GeneratedMeteor) {
        private val chunks = HashMap<Long, LevelChunk>()
        private val pos = BlockPos.MutableBlockPos()
        private val skyFaces = ArrayList<BlockPos>()
        private var cursor = 0

        fun place(level: ServerLevel, budget: Int): Boolean {
            if (level.gameTime % 100L == 0L) {
                for (chunk in chunks.values) level.chunkSource.addRegionTicket(meteorChunkTicket, chunk.pos, 2, id)
            }
            if (cursor == meteor.blocks.size) return true
            val end = minOf(cursor + budget, meteor.blocks.size)
            while (cursor < end) {
                val block = meteor.blocks[cursor++]
                pos.set(center.x + block.x, center.y + block.y, center.z + block.z)
                val chunkX = pos.x shr 4
                val chunkZ = pos.z shr 4
                val chunk = chunks.getOrPut(ChunkPos.asLong(chunkX, chunkZ)) {
                    level.chunkSource.addRegionTicket(meteorChunkTicket, ChunkPos(chunkX, chunkZ), 2, id)
                    level.getChunk(chunkX, chunkZ)
                }
                val state = when (block.material) {
                    MeteorMaterial.NYX -> ClockworkBlocks.NYX.defaultState
                    MeteorMaterial.CHARGED_NYX -> ClockworkBlocks.CHARGED_NYX.defaultState
                    MeteorMaterial.WANDERLITE_NYX_ORE -> ClockworkBlocks.WANDERLITE_NYX_ORE.defaultState
                }
                chunk.setBlockState(pos, state, false)
                chunk.isUnsaved = true
                val changed = pos.immutable()
                level.chunkSource.blockChanged(changed)
                if (block.exposedAbove) skyFaces.add(changed)
            }
            if (cursor < meteor.blocks.size) return false
            skyFaces.forEach { level.chunkSource.lightEngine.checkBlock(it) }
            skyFaces.clear()
            return true
        }
    }

    private data class Impact(val position: Vec3?, val speed: Double)

    private class Flight(var spawnedAtTick: Long, var position: Vec3, initialSpeed: Double) {
        private val speeds = DoubleArray(6) { initialSpeed }
        private var cursor = 0
        @Volatile var peakSpeed = initialSpeed
            private set
        @Volatile var impact: Impact? = null

        fun sample(speed: Double) {
            speeds[cursor] = speed
            cursor = (cursor + 1) % speeds.size
            peakSpeed = speeds.max()
        }
    }

    fun physicsTick(level: PhysLevel) {
        val state = dimensions[level.dimension] ?: return
        for ((id, flight) in state.flights) {
            flight.sample(level.getShipById(id)?.velocity?.length() ?: 0.0)
        }
    }

    fun onCollision(event: CollisionEvent) {
        val state = dimensions[event.dimensionId] ?: return
        val ground = state.groundId ?: return
        val meteorId = when (ground) {
            event.shipIdA -> event.shipIdB
            event.shipIdB -> event.shipIdA
            else -> return
        }
        val flight = state.flights[meteorId] ?: return
        if (flight.impact != null) return
        val contact = event.contactPoints.maxByOrNull { it.velocity.lengthSquared() }
        val speed = maxOf(flight.peakSpeed, contact?.velocity?.length() ?: 0.0,
            event.physLevel.getShipById(meteorId)?.velocity?.length() ?: 0.0)
        if (!speed.isFinite() || speed < config.crashSpeedThreshold) return
        flight.impact = Impact(contact?.position?.takeIf { it.isFinite }?.toMinecraft(), speed)
    }

    fun onShipLoad(ship: LoadedServerShip) {
        val attachment = ship.getAttachment<MeteorShipAttachment>() ?: return
        val state = dimensions.computeIfAbsent(ship.chunkClaimDimension) { DimensionMeteors() }
        state.flights.computeIfAbsent(ship.id) {
            Flight(attachment.spawnedAtTick, ship.transform.positionInWorld.toMinecraft(), ship.velocity.length())
        }
    }

    fun count(level: ServerLevel): Int {
        val state = dimensions[level.dimensionId] ?: return 0
        return state.incoming.size + state.activeMeteorShipIds.size
    }

    fun spawn(level: ServerLevel, position: Vec3, straightDown: Boolean = false): Boolean {
        val velocity = if (straightDown) Vec3(0.0, -maxOf(config.entrySpeedMin, config.entrySpeedMax), 0.0)
            else entryVelocity(level)
        if (!queue(level, position, velocity)) return false
        val pos = BlockPos.containing(position)
        if (!level.hasChunkAt(pos)) {
            level.chunkSource.addRegionTicket(meteorChunkTicket, ChunkPos(pos), 2, pos.asLong())
        }
        return true
    }

    private fun queue(level: ServerLevel, position: Vec3, velocity: Vec3): Boolean {
        if (count(level) >= config.maxActiveMeteors) return false
        val seed = level.random.nextLong()
        val density = ClockworkConfig.SERVER.wanderlite.meteorDensity
        val plan = CompletableFuture.supplyAsync({ MeteorGenerator.plan(seed, density) }, Util.backgroundExecutor())
        dimensions.computeIfAbsent(level.dimensionId) { DimensionMeteors() }.incoming
            .add(IncomingMeteor(position, velocity, level.gameTime, plan))
        return true
    }

    private fun entryVelocity(level: ServerLevel): Vec3 {
        val speed = config.entrySpeedMin + level.random.nextDouble() * (config.entrySpeedMax - config.entrySpeedMin)
        val tilt = Math.toRadians(25.0 + level.random.nextDouble() * 25.0)
        val bearing = level.random.nextDouble() * 2.0 * PI
        return Vec3(speed * sin(tilt) * cos(bearing), -speed * cos(tilt), speed * sin(tilt) * sin(bearing))
    }

    internal fun spawnShowerMeteor(level: ServerLevel) {
        if (count(level) >= config.maxActiveMeteors) return
        val players = level.players().filterNot { it.isSpectator }
        if (players.isEmpty()) return
        val player = players[level.random.nextInt(players.size)]
        val inner = config.minSpawnDistance.toDouble()
        val outer = maxOf(inner, config.maxSpawnDistance.toDouble())
        val gravity = abs(level.shipObjectWorld.aerodynamicUtils.getAtmosphereForDimension(level.dimensionId).third)
        repeat(16) {
            val distance = sqrt(inner * inner + level.random.nextDouble() * (outer * outer - inner * inner))
            val bearing = level.random.nextDouble() * 2.0 * PI
            val x = player.x + distance * cos(bearing)
            val z = player.z + distance * sin(bearing)
            val blockX = floor(x).toInt()
            val blockZ = floor(z).toInt()
            if (!level.hasChunk(blockX shr 4, blockZ shr 4) || !level.worldBorder.isWithinBounds(x, z)) return@repeat
            val surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, blockX, blockZ)
            if (surface <= level.minBuildHeight) return@repeat
            val y = maxOf(220, maxOf(surface, player.blockY) + config.spawnAltitudeAbovePlayer)
                .coerceIn(level.minBuildHeight + 8, level.maxBuildHeight - 8)
            val height = y - surface - 4.0
            if (height < 12.0) return@repeat
            val velocity = entryVelocity(level)
            val seconds = 2.0 * height / (sqrt(velocity.y * velocity.y + 2.0 * gravity * height) - velocity.y)
            val position = Vec3(x - velocity.x * seconds, y.toDouble(), z - velocity.z * seconds)
            if (!level.hasChunkAt(BlockPos.containing(position)) || !level.worldBorder.isWithinBounds(position.x, position.z)) return@repeat
            queue(level, position, velocity)
            return
        }
    }

    fun tick(level: ServerLevel) {
        val state = dimensions.computeIfAbsent(level.dimensionId) { DimensionMeteors() }
        val data = MeteorShowerData.get(level)
        state.groundId = level.shipObjectWorld.dimensionToGroundBodyIdImmutable[level.dimensionId]
        if (!state.restored) {
            for ((id, tick) in data.shipSpawnTicks.toMap()) {
                val ship = level.shipObjectWorld.allShips.getById(id)
                if (ship == null || ship.chunkClaimDimension != level.dimensionId) {
                    data.forgetShip(id)
                } else if (tick < 0 && ship.isStatic && id !in state.activeMeteorShipIds) {
                    deleteMeteor(level, ship)
                    data.forgetShip(id)
                } else {
                    state.flights.putIfAbsent(id, Flight(tick, ship.transform.positionInWorld.toMinecraft(), ship.velocity.length()))
                }
            }
            state.restored = true
        }
        if (level.gameTime % 20L == 0L) {
            for (ship in level.shipObjectWorld.loadedShips) {
                if (ship.chunkClaimDimension == level.dimensionId && ship.id !in state.activeMeteorShipIds) onShipLoad(ship)
            }
        }
        tickFlights(level, state, data)
        tickBuilds(level, state, data)
        data.tick(level)
        if (level.gameTime % 100L == 0L) level.players().forEach(data::sync)
    }

    private fun tickBuilds(level: ServerLevel, state: DimensionMeteors, data: MeteorShowerData) {
        val iterator = state.incoming.iterator()
        while (iterator.hasNext()) {
            val request = iterator.next()
            try {
                if (level.gameTime - request.queuedAt >= BUILD_TIMEOUT) {
                    ClockworkMod.LOGGER.warn("Timed out assembling a meteor at {}", request.position)
                } else {
                    if (!request.plan.isDone) continue
                    val build = request.build ?: beginBuild(level, request, data)
                    if (!build.place(level, config.blocksPerTick.coerceAtLeast(1))) continue
                    val ship = level.shipObjectWorld.loadedShips.getById(build.id) ?: continue
                    if (ship.inertiaData.mass <= 0.0) continue
                    setEntryKinematics(level, ship, request)
                    ship.setAttachment(MeteorShipAttachment(spawnedAtTick = level.gameTime, radius = build.meteor.approxRadius))
                    state.flights[ship.id] = Flight(level.gameTime, request.position, request.velocity.length())
                    data.rememberShip(ship.id, level.gameTime)
                    ship.isStatic = false
                    syncState(level, ship.id, request.position, true)
                    iterator.remove()
                    continue
                }
            } catch (e: Exception) {
                ClockworkMod.LOGGER.error("Failed to assemble a meteor at {}", request.position, e)
            }
            request.plan.cancel(false)
            request.build?.let { build ->
                level.shipObjectWorld.allShips.getById(build.id)?.let { deleteMeteor(level, it) }
                state.flights.remove(build.id)
                data.forgetShip(build.id)
            }
            iterator.remove()
        }
    }

    private fun beginBuild(level: ServerLevel, request: IncomingMeteor, data: MeteorShowerData): MeteorBuild {
        val meteor = request.plan.join()
        val at = BlockPos.containing(request.position)
        val ship = level.shipObjectWorld.createNewShipAtBlock(Vector3i(at.x, at.y, at.z), false, 1.0, level.dimensionId)
        ship.isStatic = true
        val center = ship.chunkClaim.getCenterBlockCoordinates(level.yRange, Vector3i())
        val build = MeteorBuild(ship.id, center, meteor)
        request.build = build
        data.rememberShip(ship.id, -1L)
        center.y = center.y.coerceIn(level.minBuildHeight - meteor.min.y, level.maxBuildHeight - 1 - meteor.max.y)
        ship.unsafeSetTransform(vsCore.newBodyTransform(request.position.toJOML(), Quaterniond(),
            Vector3d(1.0), Vector3d(center).add(0.5, 0.5, 0.5)))
        return build
    }

    private fun setEntryKinematics(level: ServerLevel, ship: LoadedServerShip, request: IncomingMeteor) {
        val position = request.position.toJOML()
        val velocity = request.velocity.toJOML()
        val rotation = Quaterniond()
        val tumble = Vector3d(level.random.nextDouble() - 0.5, level.random.nextDouble() - 0.5, level.random.nextDouble() - 0.5)
        val center = Vector3d(ship.inertiaData.centerOfMass)
        val transform = vsCore.newBodyTransform(position, rotation, Vector3d(1.0), center)
        (ship as VsiServerShip).unsafeSetKinematics(vsCore.newBodyKinematics(velocity, tumble, transform))
        // Advance the teleport ID so an older physics frame cannot put the meteor back at rest.
        val entry = vsCore.newShipTeleportData(position, rotation, velocity, tumble, newPosInShip = center)
        level.shipObjectWorld.teleportShip(ship, object : ShipTeleportData by entry {
            override val shouldTeleportJointedShips = false
        })
    }

    private fun tickFlights(level: ServerLevel, state: DimensionMeteors, data: MeteorShowerData) {
        for ((id, flight) in state.flights) {
            if (tickFlight(level, id, flight, data)) continue
            syncState(level, id, flight.position, false)
            state.flights.remove(id)
            data.forgetShip(id)
        }
    }

    private fun tickFlight(level: ServerLevel, id: Long, flight: Flight, data: MeteorShowerData): Boolean {
        val loaded = level.shipObjectWorld.loadedShips.getById(id)
        val ship = loaded ?: level.shipObjectWorld.allShips.getById(id) ?: return false
        if (ship.chunkClaimDimension != level.dimensionId) return false
        flight.position = ship.transform.positionInWorld.toMinecraft()
        val attachment = loaded?.getAttachment<MeteorShipAttachment>()
        if (loaded != null && attachment == null) return false
        if (flight.spawnedAtTick < 0) {
            flight.spawnedAtTick = data.shipSpawnTicks[id]?.takeIf { it >= 0 } ?: level.gameTime
        }
        if (attachment != null && attachment.spawnedAtTick < 0) attachment.spawnedAtTick = flight.spawnedAtTick
        if (data.shipSpawnTicks[id] != flight.spawnedAtTick) data.rememberShip(id, flight.spawnedAtTick)
        val impact = flight.impact
        if (loaded != null && attachment != null && (impact != null || attachment.touchedGround)) {
            finishImpact(level, loaded, attachment, impact)
            return false
        }
        if (flight.position.y < level.minBuildHeight - 64 || level.gameTime - flight.spawnedAtTick >= config.meteorLifetimeTicks) {
            deleteMeteor(level, ship)
            return false
        }
        if (loaded != null && level.gameTime % 20L == 0L) syncState(level, id, flight.position, true)
        return true
    }

    private fun syncState(level: ServerLevel, id: Long, position: Vec3, active: Boolean) {
        ClockworkPackets.sendToNear(level, BlockPos.containing(position), SYNC_RANGE, MeteorShipSyncPacket(id, active))
    }

    private fun deleteMeteor(level: ServerLevel, ship: ServerShip) {
        val target = level.shipObjectWorld.loadedShips.getById(ship.id) ?: ship
        ShipAssembler.deleteShip(level, target, deleteBlocks = target.shipAABB != null, dropBlocks = false)
    }

    fun clear() {
        for (state in dimensions.values) {
            state.incoming.forEach { it.plan.cancel(false) }
        }
        dimensions.clear()
    }

    private fun finishImpact(level: ServerLevel, ship: LoadedServerShip, attachment: MeteorShipAttachment, impact: Impact?) {
        val bounds = ship.worldAABB
        val center = impact?.position ?: Vec3((bounds.minX() + bounds.maxX()) * 0.5, bounds.minY(),
            (bounds.minZ() + bounds.maxZ()) * 0.5)
        val radius = attachment.radius.takeIf { it > 0.0 } ?:
            (maxOf(bounds.maxX() - bounds.minX(), bounds.maxZ() - bounds.minZ()) * 0.5).coerceAtLeast(1.0)
        val craterRadius = (radius * config.craterRadiusMultiplier).coerceIn(3.5, 13.0)
        val freshImpact = impact?.takeUnless { attachment.touchedGround }
        attachment.touchedGround = true
        try {
            if (freshImpact != null) {
                if (config.enableCraters) carveCrater(level, center, craterRadius)
                damageNearby(level, center, craterRadius * 1.4)
                ClockworkSounds.METEOR_IMPACT.play(level, null, center.x, center.y, center.z, 4f, 0.85f + level.random.nextFloat() * 0.2f)
                ClockworkPackets.sendToNear(level, BlockPos.containing(center), SYNC_RANGE,
                    MeteorImpactPacket(center.x, center.y, center.z, radius.toFloat(), freshImpact.speed.toFloat()))
            }
            disassembleMeteor(level, ship, center)
        } catch (e: Exception) {
            ClockworkMod.LOGGER.error("Failed to settle meteor ship {} at {}", ship.id, center, e)
        } finally {
            deleteMeteor(level, ship)
        }
        if (freshImpact != null && config.enableCraters) scatterImpactBlocks(level, center, craterRadius)
    }

    private fun isProtected(level: ServerLevel, pos: BlockPos, state: BlockState): Boolean =
        state.getDestroySpeed(level, pos) < 0f || state.block.explosionResistance >= 600f ||
            state.hasBlockEntity() || level.getBlockEntity(pos) != null

    private fun inWorld(level: ServerLevel, pos: BlockPos): Boolean =
        !level.isOutsideBuildHeight(pos) && level.worldBorder.isWithinBounds(pos)

    private fun surfaceNear(level: ServerLevel, x: Int, z: Int, nearY: Int, pos: BlockPos.MutableBlockPos,
                            useHeightmapFallback: Boolean = false, ignoreLogs: Boolean = false): Int? {
        if (!level.worldBorder.isWithinBounds(pos.set(x, nearY, z))) return null
        val chunk = level.getChunk(x shr 4, z shr 4)
        val top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x and 15, z and 15)
        fun isGround(y: Int): Boolean {
            val state = chunk.getBlockState(pos.set(x, y, z))
            return state.blocksMotion() && !state.`is`(BlockTags.LEAVES) && state.block !is SnowLayerBlock &&
                !(ignoreLogs && state.`is`(BlockTags.LOGS))
        }
        val low = maxOf(nearY - 10, level.minBuildHeight)
        val high = minOf(top, nearY + 5, level.maxBuildHeight - 1)
        var nearest: Int? = null
        var aboveSolid = isGround(high + 1)
        for (y in high downTo low) {
            val solid = isGround(y)
            if (solid && !aboveSolid && (nearest == null || abs(y - nearY) < abs(nearest - nearY))) {
                nearest = y
                if (y <= nearY) break
            }
            aboveSolid = solid
        }
        if (nearest != null || !useHeightmapFallback) return nearest
        return (top downTo level.minBuildHeight).firstOrNull(::isGround)
    }

    private data class CraterColumn(val surface: BlockPos, val depth: Int, val falloff: Double)

    private fun carveCrater(level: ServerLevel, center: Vec3, radius: Double) {
        val pos = BlockPos.MutableBlockPos()
        val impactY = floor(center.y - 0.01).toInt()
        val centerX = floor(center.x).toInt()
        val centerZ = floor(center.z).toInt()
        val treeY = surfaceNear(level, centerX, centerZ, impactY, pos, useHeightmapFallback = true, ignoreLogs = true)
            ?.takeIf { it in impactY - 26..impactY + 5 } ?: impactY
        val maxDepth = config.craterMaxDepth.coerceIn(1, 5)
        val noise = PerlinNoise.create(SingleThreadedRandomSource(level.random.nextLong()), -1, 1.0, 0.7)
        val columns = ArrayList<CraterColumn>()
        val logSeeds = mutableSetOf<BlockPos>()
        val foliage = mutableSetOf<BlockPos>()
        for (x in floor(center.x - radius).toInt()..ceil(center.x + radius).toInt()) {
            for (z in floor(center.z - radius).toInt()..ceil(center.z + radius).toInt()) {
                val dx = x + 0.5 - center.x
                val dz = z + 0.5 - center.z
                val rim = radius * (0.96 + 0.08 * noise.getValue(dx * 0.43, 0.0, dz * 0.43).coerceIn(-0.5, 0.5))
                val falloff = 1.0 - (dx * dx + dz * dz) / (rim * rim)
                if (falloff <= 0.0) continue
                val depth = ceil(maxDepth * falloff).toInt().coerceIn(0, maxDepth)
                val surface = surfaceNear(level, x, z, impactY, pos)
                    ?: surfaceNear(level, x, z, treeY, pos, ignoreLogs = true) ?: continue
                columns.add(CraterColumn(BlockPos(x, surface, z), depth, falloff))
                for (y in maxOf(surface - depth + 1, level.minBuildHeight)..minOf(surface + 18, level.maxBuildHeight - 1)) {
                    val state = level.getBlockState(pos.set(x, y, z))
                    if (state.`is`(BlockTags.LOGS)) logSeeds.add(pos.immutable())
                    else if (y > surface && isImpactFoliage(state)) foliage.add(pos.immutable())
                }
            }
        }
        clearImpactVegetation(level, center, radius, treeY, logSeeds, foliage)
        val nearY = surfaceNear(level, centerX, centerZ, impactY, pos) ?: treeY
        for ((originalSurface, depth, falloff) in columns) {
            val x = originalSurface.x
            val z = originalSurface.z
            val surface = surfaceNear(level, x, z, nearY, pos) ?: continue
            if (surface != originalSurface.y) {
                for (y in surface + 1..minOf(surface + 18, level.maxBuildHeight - 1)) {
                    clearFoliage(level, pos.set(x, y, z))
                }
            }
            var y = surface
            while (y > surface - depth && y >= level.minBuildHeight) {
                pos.set(x, y, z)
                val state = level.getBlockState(pos)
                if (state.isAir || isProtected(level, pos, state)) break
                if (!level.setBlock(pos.immutable(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL)) break
                y--
            }
            if (y < surface && y >= level.minBuildHeight && level.random.nextDouble() < 0.15 + 0.55 * falloff) {
                decorateSurface(level, pos.set(x, y, z))
            }
        }
    }

    private fun isNaturalLeaf(state: BlockState): Boolean = state.`is`(BlockTags.LEAVES) &&
        (!state.hasProperty(LeavesBlock.PERSISTENT) || !state.getValue(LeavesBlock.PERSISTENT))

    private fun isImpactFoliage(state: BlockState): Boolean {
        if (state.`is`(BlockTags.LEAVES)) return isNaturalLeaf(state)
        if (state.block is VineBlock) return true
        return !state.isAir && state.fluidState.isEmpty && (state.canBeReplaced() || state.`is`(BlockTags.FLOWERS) ||
            state.`is`(BlockTags.REPLACEABLE_BY_TREES) || state.block is BushBlock ||
            state.block is SnowLayerBlock)
    }

    private fun clearFoliage(level: ServerLevel, pos: BlockPos) {
        val state = level.getBlockState(pos)
        if (isImpactFoliage(state) && !isProtected(level, pos, state)) {
            level.setBlock(pos.immutable(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL)
        }
    }

    private fun clearImpactVegetation(level: ServerLevel, center: Vec3, radius: Double, nearY: Int,
                                      logSeeds: Set<BlockPos>, foliage: MutableSet<BlockPos>) {
        val checkedLogs = HashSet<BlockPos>()
        val naturalLogs = mutableSetOf<BlockPos>()
        val directions = Direction.values()
        for (seed in logSeeds) {
            if (seed in checkedLogs) continue
            val logs = collectTreeBlocks(level, listOf(seed), center, radius + 6, nearY - 4..nearY + 24, 160, logs = true)
            val alreadyChecked = logs.any(checkedLogs::contains)
            checkedLogs.addAll(logs)
            if (alreadyChecked) continue
            val adjacent = mutableSetOf<BlockPos>()
            for (log in logs) for (direction in directions) adjacent.add(log.relative(direction))
            if (adjacent.none { inWorld(level, it) && isNaturalLeaf(level.getBlockState(it)) }) continue
            naturalLogs.addAll(logs)
            foliage.addAll(collectTreeBlocks(level, adjacent, center, radius + 7, nearY - 2..nearY + 26, 320, logs = false))
        }
        for (pos in foliage) clearFoliage(level, pos)
        for (pos in naturalLogs) {
            val state = level.getBlockState(pos)
            if (state.`is`(BlockTags.LOGS) && !isProtected(level, pos, state)) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL)
            }
        }
    }

    private fun collectTreeBlocks(level: ServerLevel, seeds: Collection<BlockPos>, center: Vec3, radius: Double,
                                  heights: IntRange, limit: Int, logs: Boolean): Set<BlockPos> {
        val found = mutableSetOf<BlockPos>()
        val queue = ArrayDeque<BlockPos>()
        fun enqueue(pos: BlockPos) {
            if (found.size >= limit || pos.y !in heights || pos in found) return
            val dx = pos.x + 0.5 - center.x
            val dz = pos.z + 0.5 - center.z
            if (dx * dx + dz * dz > radius * radius || !inWorld(level, pos)) return
            val state = level.getBlockState(pos)
            val matches = if (logs) state.`is`(BlockTags.LOGS) else isNaturalLeaf(state) || state.block is VineBlock
            if (!matches || isProtected(level, pos, state)) return
            val block = pos.immutable()
            found.add(block)
            queue.addLast(block)
        }
        seeds.forEach(::enqueue)
        val directions = Direction.values()
        while (queue.isNotEmpty() && found.size < limit) {
            val block = queue.removeFirst()
            if (logs) {
                for (neighbor in BlockPos.betweenClosed(block.offset(-1, -1, -1), block.offset(1, 1, 1))) enqueue(neighbor)
            } else {
                for (direction in directions) enqueue(block.relative(direction))
            }
        }
        return found
    }

    private fun decorateSurface(level: ServerLevel, pos: BlockPos) {
        val floor = level.getBlockState(pos)
        if (!floor.isSolidRender(level, pos) || floor.`is`(BlockTags.LOGS) || isProtected(level, pos, floor)) return
        clearFoliage(level, pos.above())
        val state = if (level.random.nextFloat() < 0.22f) ClockworkBlocks.CHARGED_NYX.defaultState
            else ClockworkBlocks.COBBLED_NYX.defaultState
        level.setBlock(pos.immutable(), state, Block.UPDATE_ALL)
    }

    private fun scatterImpactBlocks(level: ServerLevel, center: Vec3, radius: Double) {
        val nearY = floor(center.y - 0.01).toInt()
        val pos = BlockPos.MutableBlockPos()
        repeat(ceil(radius * 3.0).toInt()) {
            val angle = level.random.nextDouble() * 2.0 * PI
            val distance = radius * (0.96 + level.random.nextDouble() * 0.36)
            val x = floor(center.x + cos(angle) * distance).toInt()
            val z = floor(center.z + sin(angle) * distance).toInt()
            val y = surfaceNear(level, x, z, nearY, pos) ?: return@repeat
            decorateSurface(level, pos.set(x, y, z))
        }
    }

    private fun damageNearby(level: ServerLevel, center: Vec3, radius: Double) {
        val area = AABB(center, center).inflate(radius)
        val damage = level.damageSources().explosion(null, null)
        for (entity in level.getEntitiesOfClass(LivingEntity::class.java, area)) {
            if (entity.isSpectator) continue
            val offset = entity.boundingBox.center.subtract(center)
            val falloff = 1.0 - offset.length() / radius
            if (falloff <= 0.0) continue
            entity.hurt(damage, (6.0 * falloff).toFloat())
            val push = offset.normalize().scale(0.8 * falloff)
            entity.push(push.x, push.y.coerceAtLeast(0.0) + 0.18 * falloff, push.z)
            entity.hurtMarked = true
        }
    }

    private fun disassembleMeteor(level: ServerLevel, ship: LoadedServerShip, center: Vec3) {
        val blocks = mutableMapOf<BlockPos, BlockState>()
        val pos = BlockPos.MutableBlockPos()
        ship.shipAABB?.forEach { x, y, z ->
            val state = level.getBlockState(pos.set(x, y, z))
            if (!state.isAir) blocks[pos.immutable()] = state
        }
        if (blocks.isEmpty()) return
        val (min, max) = ShipAssembler.findMinAndMax(blocks.keys)
        val offset = landingCorner(level, blocks.keys, min, max, center).subtract(min)
        for ((source, state) in blocks) {
            val target = source.offset(offset)
            if (inWorld(level, target) && !isProtected(level, target, level.getBlockState(target))) {
                level.setBlock(target, state, Block.UPDATE_ALL)
            }
        }
    }

    private fun landingCorner(level: ServerLevel, blocks: Set<BlockPos>, min: BlockPos, max: BlockPos, impact: Vec3): BlockPos {
        val width = max.x - min.x + 1
        val height = max.y - min.y + 1
        val depth = max.z - min.z + 1
        val centerX = floor(impact.x).toInt()
        val centerZ = floor(impact.z).toInt()
        val cornerX = centerX - width / 2
        val cornerZ = centerZ - depth / 2
        val pos = BlockPos.MutableBlockPos()
        val nearY = floor(impact.y - 0.01).toInt()
        val surfaces = ArrayList<Int>(25)
        for (x in maxOf(cornerX, centerX - 2)..minOf(cornerX + width - 1, centerX + 2)) {
            for (z in maxOf(cornerZ, centerZ - 2)..minOf(cornerZ + depth - 1, centerZ + 2)) {
                val surface = surfaceNear(level, x, z, nearY, pos, useHeightmapFallback = true) ?: continue
                surfaces.add(surface)
            }
        }
        val minBottom = level.minBuildHeight
        val maxBottom = level.maxBuildHeight - height
        surfaces.sort()
        val floorY = if (surfaces.isEmpty()) nearY.coerceIn(minBottom, level.maxBuildHeight - 1)
            else surfaces[(surfaces.size - 1) / 4]
        val embed = if (config.enableCraters) (height / 5).coerceIn(1, 2) else 0
        val targetBase = (floorY - embed).coerceIn(minBottom, maxBottom)
        var bestBase = targetBase
        var fewestOverlaps = Int.MAX_VALUE
        for (base in targetBase..minOf(floorY + 1, maxBottom)) {
            val overlaps = blocks.count { block ->
                pos.setWithOffset(block, cornerX - min.x, base - min.y, cornerZ - min.z)
                inWorld(level, pos) && isProtected(level, pos, level.getBlockState(pos))
            }
            if (overlaps < fewestOverlaps) {
                bestBase = base
                fewestOverlaps = overlaps
                if (overlaps == 0) break
            }
        }
        return BlockPos(cornerX, bestBase, cornerZ)
    }
}
