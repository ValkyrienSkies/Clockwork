package org.valkyrienskies.clockwork.content.curiosities.meteor

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import net.minecraft.client.Camera
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.block.model.BakedQuad
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.client.resources.model.BakedModel
import net.minecraft.client.resources.model.ModelResourceLocation
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.BlockParticleOption
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.Mth
import net.minecraft.util.RandomSource
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.RenderShape
import net.minecraft.world.level.block.state.BlockState
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3d
import org.joml.Vector3f
import org.joml.primitives.AABBi
import org.joml.primitives.AABBic
import org.valkyrienskies.clockwork.ClockworkBlocks
import org.valkyrienskies.clockwork.ClockworkMod
import org.valkyrienskies.clockwork.ClockworkRenderTypes
import org.valkyrienskies.clockwork.ClockworkShaders
import org.valkyrienskies.clockwork.util.render.ShaderPackCompat
import org.valkyrienskies.core.api.bodies.properties.BodyTransform
import org.valkyrienskies.core.api.ships.ClientShip
import org.valkyrienskies.core.api.util.GameTickOnly
import org.valkyrienskies.mod.mixinducks.client.world.ClientChunkCacheDuck
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@OptIn(GameTickOnly::class)
object MeteorRenderer {
    private const val RENDER_DISTANCE_SQUARED = 512.0 * 512.0
    private const val WAKE_DISTANCE_SQUARED = 384.0 * 384.0
    private const val IMPACT_TICKS = 24
    private const val RING_SEGMENTS = 48
    private const val TRAIL_SIDES = 8
    private const val STAR_SEGMENTS = 9

    private val heatShieldModelLocation = ModelResourceLocation(ResourceLocation(ClockworkMod.MOD_ID, "misc/heat_shield"), "")
    private val directions = Direction.values()
    private val allFaces = (1 shl directions.size) - 1
    private val quadRandom = RandomSource.create(42L)
    private var shieldModel: BakedModel? = null
    private val shieldQuads = ArrayList<SurfaceQuad>()
    private val activeMeteorIds = LongOpenHashSet()
    private val meteors = Long2ObjectOpenHashMap<MeteorVfxState>()
    private val impacts = ArrayList<ImpactShockwave>()
    private val shootingStars = ArrayList<ShootingStar>()
    private var trackedLevel: ClientLevel? = null
    private var showerActive = false
    private var nextShootingStar = 0L

    private val tickCenter = Vector3d()
    private val velocity = Vector3d()
    private val renderCenter = Vector3d()
    private val renderDirection = Vector3d()
    private val localDirection = Vector3d()
    private val rotation = Quaternionf()
    private val vertexScratch = Vector3f()
    private val normalScratch = Vector3f()
    private val ringX = FloatArray(RING_SEGMENTS + 1) { cos(it * (2.0 * PI / RING_SEGMENTS)).toFloat() }
    private val ringZ = FloatArray(RING_SEGMENTS + 1) { sin(it * (2.0 * PI / RING_SEGMENTS)).toFloat() }
    private val trailX = FloatArray(TRAIL_SIDES) { cos(it * (2.0 * PI / TRAIL_SIDES)).toFloat() }
    private val trailZ = FloatArray(TRAIL_SIDES) { sin(it * (2.0 * PI / TRAIL_SIDES)).toFloat() }
    private val trailSideWidth = 2f * sin(PI / TRAIL_SIDES).toFloat()
    private val trailColors = arrayOf(
        Vector3f(0.39f, 0.06f, 0.93f), Vector3f(0.84f, 0.08f, 0.72f),
        Vector3f(1f, 0.29f, 0.04f), Vector3f(1f, 0.60f, 0.13f), Vector3f(1f, 0.95f, 0.74f)
    )
    private val starTailColor = Vector3f(0.72f, 0.13f, 0.98f)
    private val starAmber = Vector3f(1f, 0.50f, 0.11f)
    private val starHeadColor = Vector3f(1f, 0.96f, 0.82f)
    private val starColors = Array(STAR_SEGMENTS + 1) {
        val t = 2f * it / STAR_SEGMENTS
        if (t < 1f) Vector3f(starTailColor).lerp(starAmber, t) else Vector3f(starAmber).lerp(starHeadColor, t - 1f)
    }
    private val starPoints = Array(STAR_SEGMENTS + 1) { Vector3f() }
    private val starSides = Array(STAR_SEGMENTS + 1) { Vector3f() }
    private val starTangent = Vector3f()

    private class MeteorVfxState {
        val bounds = AABBi()
        val localCenter = Vector3d()
        val halfExtents = Vector3d()
        val scaledExtents = Vector3d()
        val quads = ArrayList<SurfaceQuad>()
        var retryAt = 0L
        var lastSeen = 0L
        val lastPosition = Vector3d()
        val direction = Vector3d()
        val previousDirection = Vector3d()
        var hasLastPosition = false
        var speed = 0.0
        var intensity = 0f
        var prevIntensity = 0f
        var radius = 0.5
    }

    private class SurfaceQuad(quad: BakedQuad, x: Float, y: Float, z: Float, outset: Float) {
        val face = quad.direction
        val vertices = FloatArray(4 * 5)
        val phase: Float

        init {
            val data = quad.vertices
            val stride = data.size / 4
            var phaseSum = 0f
            for (i in 0 until 4) {
                val src = i * stride
                val dst = i * 5
                val px = x + Float.fromBits(data[src]) + face.stepX * outset
                val py = y + Float.fromBits(data[src + 1]) + face.stepY * outset
                val pz = z + Float.fromBits(data[src + 2]) + face.stepZ * outset
                vertices[dst] = px
                vertices[dst + 1] = py
                vertices[dst + 2] = pz
                vertices[dst + 3] = Float.fromBits(data[src + 4])
                vertices[dst + 4] = Float.fromBits(data[src + 5])
                phaseSum += px * 0.73f + py * 1.17f + pz * 1.91f
            }
            phase = phaseSum * 0.25f
        }
    }

    private class ImpactShockwave(val x: Double, val y: Double, val z: Double, val radius: Float, val strength: Float, val born: Long)

    private class ShootingStar(val start: Vector3f, val tangent: Vector3f, val travel: Float, val born: Long, val duration: Int)

    fun resetForLevel(level: ClientLevel?) {
        if (trackedLevel === level) return
        trackedLevel = level
        activeMeteorIds.clear()
        meteors.clear()
        impacts.clear()
        shootingStars.clear()
        showerActive = false
        nextShootingStar = 0L
    }

    fun setMeteorState(shipId: Long, active: Boolean) {
        val level = Minecraft.getInstance().level ?: return
        resetForLevel(level)
        if (active) {
            activeMeteorIds.add(shipId)
        } else {
            activeMeteorIds.remove(shipId)
            meteors.remove(shipId)
        }
    }

    fun setShowerActive(active: Boolean) {
        val level = Minecraft.getInstance().level ?: return
        resetForLevel(level)
        if (active && !showerActive) nextShootingStar = level.gameTime + 8 + level.random.nextInt(11)
        if (!active) shootingStars.removeIf { it.born > level.gameTime }
        showerActive = active
    }

    fun clientTick(level: ClientLevel, ships: Iterable<ClientShip>) {
        resetForLevel(level)
        val mc = Minecraft.getInstance()
        if (mc.isPaused) return
        val now = level.gameTime
        if (impacts.isNotEmpty()) impacts.removeIf { now - it.born >= IMPACT_TICKS }
        if (shootingStars.isNotEmpty()) shootingStars.removeIf { now - it.born >= it.duration }
        if (showerActive && now >= nextShootingStar) {
            spawnShootingStar(level)
            nextShootingStar = now + 18 + level.random.nextInt(25)
        }
        if (activeMeteorIds.isEmpty()) return

        updateModels(mc)
        val camera = mc.gameRenderer.mainCamera.position
        for (ship in ships) {
            if (ship.id !in activeMeteorIds) continue
            val bounds = ship.shipAABB ?: continue
            val state = meteors.get(ship.id) ?: MeteorVfxState().also { meteors.put(ship.id, it) }
            state.lastSeen = now
            if (!sameBounds(state.bounds, bounds)) {
                state.bounds.set(bounds)
                bounds.center(state.localCenter)
                bounds.extent(state.halfExtents)
                state.hasLastPosition = false
                state.quads.clear()
                state.retryAt = now
            }
            if (state.quads.isEmpty() && now >= state.retryAt) {
                cacheMeteorSurface(level, ship, state)
                state.retryAt = now + 10
            }
            updateMotion(ship, state)
            if (state.intensity > 0.1f && state.lastPosition.distanceSquared(camera.x, camera.y, camera.z) <= WAKE_DISTANCE_SQUARED) {
                spawnWake(level, state)
            }
        }
        meteors.values.removeIf { it.lastSeen != now }
    }

    private fun sameBounds(a: AABBic, b: AABBic) =
        a.minX() == b.minX() && a.minY() == b.minY() && a.minZ() == b.minZ() &&
            a.maxX() == b.maxX() && a.maxY() == b.maxY() && a.maxZ() == b.maxZ()

    private fun updateModels(mc: Minecraft) {
        val model = mc.modelManager.getModel(heatShieldModelLocation)
        if (shieldModel === model) return
        shieldModel = model
        shieldQuads.clear()
        cacheQuads(shieldQuads, model, null, 42L, allFaces, -0.5f, 0f, -0.5f)
        for (state in meteors.values) {
            state.quads.clear()
            state.retryAt = 0L
        }
    }

    private fun cacheMeteorSurface(level: ClientLevel, ship: ClientShip, state: MeteorVfxState) {
        val bounds = state.bounds
        // VS can return an empty placeholder before a ship chunk's block data arrives.
        val shipChunks = (level.chunkSource as ClientChunkCacheDuck).`vs$getShipChunks`()
        for (cx in (bounds.minX shr 4)..((bounds.maxX - 1) shr 4)) {
            for (cz in (bounds.minZ shr 4)..((bounds.maxZ - 1) shr 4)) {
                if (ship.activeChunksSet.contains(cx, cz) && !shipChunks.containsKey(ChunkPos.asLong(cx, cz))) return
            }
        }

        val renderer = Minecraft.getInstance().blockRenderer
        val pos = BlockPos.MutableBlockPos()
        val neighbor = BlockPos.MutableBlockPos()
        for (x in bounds.minX until bounds.maxX) for (y in bounds.minY until bounds.maxY) for (z in bounds.minZ until bounds.maxZ) {
            pos.set(x, y, z)
            val block = level.getBlockState(pos)
            if (!isMeteorMaterial(block) || block.renderShape != RenderShape.MODEL) continue
            var exposed = 0
            for (face in directions) {
                if (Block.shouldRenderFace(block, level, pos, face, neighbor.setWithOffset(pos, face))) {
                    exposed = exposed or (1 shl face.ordinal)
                }
            }
            if (exposed == 0) continue
            val model = renderer.getBlockModel(block)
            if (!model.isCustomRenderer) {
                cacheQuads(state.quads, model, block, block.getSeed(pos), exposed,
                    (x - state.localCenter.x).toFloat(), (y - state.localCenter.y).toFloat(), (z - state.localCenter.z).toFloat())
            }
        }
    }

    private fun isMeteorMaterial(state: BlockState) = when (state.block) {
        ClockworkBlocks.NYX.get(), ClockworkBlocks.CHARGED_NYX.get(),
        ClockworkBlocks.COBBLED_NYX.get(), ClockworkBlocks.WANDERLITE_NYX_ORE.get() -> true
        else -> false
    }

    private fun cacheQuads(output: MutableList<SurfaceQuad>, model: BakedModel, block: BlockState?, seed: Long,
                           exposed: Int, x: Float, y: Float, z: Float) {
        val outset = if (block == null) 0f else 0.006f
        for (i in 0..directions.size) {
            val face = directions.getOrNull(i)
            if (face != null && (exposed and (1 shl face.ordinal)) == 0) continue
            quadRandom.setSeed(seed)
            for (quad in model.getQuads(block, face, quadRandom)) {
                if (face == null && (exposed and (1 shl quad.direction.ordinal)) == 0) continue
                output.add(SurfaceQuad(quad, x, y, z, outset))
            }
        }
    }

    private fun updateMotion(ship: ClientShip, state: MeteorVfxState) {
        ship.transform.toWorld.transformPosition(state.localCenter, tickCenter)
        velocity.set(ship.velocity)
        if (!velocity.isFinite || velocity.lengthSquared() < 1e-8) {
            if (state.hasLastPosition) tickCenter.sub(state.lastPosition, velocity).mul(20.0)
            else velocity.zero()
        }
        val speed = velocity.length()
        state.previousDirection.set(state.direction)
        if (speed > 1e-4) {
            velocity.div(speed)
            if (state.intensity < 0.02f || state.direction.lengthSquared() == 0.0) {
                state.direction.set(velocity)
                state.previousDirection.set(velocity)
            } else {
                state.direction.lerp(velocity, 0.6).normalize()
            }
        }
        state.speed += (speed - state.speed) * 0.45
        val heat = ((state.speed - 4.0) / (22.0 - 4.0)).coerceIn(0.0, 1.0)
        val target = (heat * heat * (3.0 - 2.0 * heat)).toFloat()
        state.prevIntensity = state.intensity
        state.intensity += (target - state.intensity) * 0.4f
        if (target == 0f && state.intensity < 0.001f) state.intensity = 0f
        state.lastPosition.set(tickCenter)
        state.hasLastPosition = true
        val extents = state.halfExtents.mul(ship.transform.scaling, state.scaledExtents).absolute()
        state.radius = ((extents.x + extents.y + extents.z) / 3.0).coerceAtLeast(0.5)
    }

    fun onShipRender(ship: ClientShip, ms: PoseStack, camera: Camera, bufferSource: MultiBufferSource.BufferSource, pt: Float) {
        renderMeteor(ship, ms, camera, bufferSource, pt)
    }

    fun renderMeteor(ship: ClientShip, ms: PoseStack, camera: Camera, bufferSource: MultiBufferSource.BufferSource, pt: Float) {
        val state = meteors.get(ship.id) ?: return
        val intensity = state.prevIntensity + (state.intensity - state.prevIntensity) * pt
        if (intensity < 0.02f || ShaderPackCompat.shadowPass()) return
        val level = Minecraft.getInstance().level ?: return
        if (level !== trackedLevel) return
        val transform = ship.transformProvider?.provideNextRenderTransform(ship.prevTickTransform, ship.transform, pt.toDouble())
            ?: ship.renderTransform
        transform.toWorld.transformPosition(state.localCenter, renderCenter)
        val cam = camera.position
        if (renderCenter.distanceSquared(cam.x, cam.y, cam.z) > RENDER_DISTANCE_SQUARED) return

        state.previousDirection.lerp(state.direction, pt.toDouble(), renderDirection)
        if (renderDirection.lengthSquared() < 1e-8) renderDirection.set(state.direction)
        renderDirection.normalize()
        val time = level.gameTime.toDouble() + pt
        val shaderPack = ShaderPackCompat.enabled()
        ms.pushPose()
        ms.translate(renderCenter.x - cam.x, renderCenter.y - cam.y, renderCenter.z - cam.z)
        renderMeteorOverlay(ms, bufferSource, state, transform, time, intensity, shaderPack)

        transform.rotation.transformInverse(renderDirection, localDirection)
        val nose = localDirection.mul(state.scaledExtents).length().coerceAtLeast(0.5)
        ms.mulPose(rotation.rotationTo(0f, -1f, 0f, renderDirection.x.toFloat(), renderDirection.y.toFloat(), renderDirection.z.toFloat()))
        renderMeteorTrail(ms.last().pose(), bufferSource, ship.id, state.radius.toFloat(), time, intensity, shaderPack)
        renderHeatShield(ms, bufferSource, state.radius, nose, time, intensity, shaderPack)
        ms.popPose()
    }

    private fun renderMeteorOverlay(ms: PoseStack, buffers: MultiBufferSource.BufferSource, state: MeteorVfxState,
                                    transform: BodyTransform, time: Double, intensity: Float, shaderPack: Boolean) {
        if (state.quads.isEmpty()) return
        val type = ClockworkRenderTypes.meteorGlowType(shaderPack)
        val consumer = buffers.getBuffer(type)
        val compatible = type !== ClockworkRenderTypes.METEOR_GLOW
        val alpha = if (compatible) intensity * 0.32f else intensity
        val red = if (compatible) 0.9f else 1f
        val green = if (compatible) 0.46f else 1f
        ms.pushPose()
        ms.mulPose(rotation.set(transform.rotation))
        ms.scale(transform.scaling.x().toFloat(), transform.scaling.y().toFloat(), transform.scaling.z().toFloat())
        val pose = ms.last()
        for (i in state.quads.indices) {
            val quad = state.quads[i]
            val pulse = 0.80f + 0.20f * sin(time * 0.17 + quad.phase).toFloat()
            drawQuad(consumer, pose, quad, alpha * pulse, red, green, 1f)
        }
        ms.popPose()
        buffers.endBatch(type)
    }

    private fun renderMeteorTrail(pose: Matrix4f, buffers: MultiBufferSource.BufferSource, shipId: Long, radius: Float,
                                  time: Double, intensity: Float, shaderPack: Boolean) {
        val fallback = shaderPack || ClockworkShaders.thrusterPlume == null || ClockworkShaders.thrusterPlumeGlow == null
        val shipSeed = (shipId xor (shipId ushr 32)).toInt() and 255
        val phase = time * 0.29 + shipSeed * 2.4
        val width = radius * (0.86f + 0.30f * intensity)
        val length = radius * (2.8f + 6.4f * intensity)

        fun sleeves(consumer: VertexConsumer, passAlpha: Float) {
            for (layer in trailColors.indices) {
                val color = trailColors[layer]
                val base = width * (1f - 0.165f * layer)
                val reach = 0.44f + 0.14f * layer
                val sleeveLength = length * reach
                val start = radius * (-0.15f + 0.10f * layer)
                val end = start + sleeveLength * (1f + 0.045f * sin(phase * 1.67 + layer).toFloat())
                val baseRadius = base * (1f + 0.025f * sin(phase + 0.75 * layer).toFloat())
                val tipRadius = baseRadius * (1f - 0.95f * reach)
                val alpha = intensity * (0.23f + 0.08f * layer) * passAlpha
                val cellsAcross = (base * trailSideWidth * 4.5f).coerceIn(6f, 32f)
                val cellsAlong = (sleeveLength * 3.5f).coerceIn(16f, 96f)
                val uv2x = (cellsAcross * 16f).toInt()
                val uv2y = (cellsAlong * 16f).toInt()

                for (i in 0 until TRAIL_SIDES) {
                    val next = (i + 1) % TRAIL_SIDES
                    val seedBlock = (shipSeed + i * 7) * 5 + layer
                    val face = seedBlock * 4 + i % 4
                    fun point(corner: Int, r: Float, y: Float, u: Float, v: Float) {
                        val opacity = if (fallback) alpha * (1f - v) else alpha
                        val vertex = consumer.vertex(pose, trailX[corner] * r, y, trailZ[corner] * r)
                            .color(color.x, color.y, color.z, opacity)
                        if (fallback) vertex.uv(0.5f, 0.5f).endVertex()
                        else vertex.uv(2f * face + u, v).uv2(uv2x, uv2y).endVertex()
                    }
                    point(i, baseRadius, start, 0f, 0f)
                    point(i, tipRadius, end, 0f, 1f)
                    point(next, tipRadius, end, 1f, 1f)
                    point(next, baseRadius, start, 1f, 0f)
                }
            }
        }

        if (fallback) {
            sleeves(ClockworkRenderTypes.softEnergyBuffer(buffers), 1f)
            buffers.endBatch(ClockworkRenderTypes.softEnergyType())
        } else {
            sleeves(buffers.getBuffer(ClockworkRenderTypes.THRUSTER_PLUME), 1f)
            buffers.endBatch(ClockworkRenderTypes.THRUSTER_PLUME)
            sleeves(buffers.getBuffer(ClockworkRenderTypes.THRUSTER_PLUME_GLOW), 0.60f)
            buffers.endBatch(ClockworkRenderTypes.THRUSTER_PLUME_GLOW)
        }
    }

    private fun renderHeatShield(ms: PoseStack, buffers: MultiBufferSource.BufferSource, radius: Double, nose: Double,
                                 time: Double, intensity: Float, shaderPack: Boolean) {
        val type = ClockworkRenderTypes.meteorHeatShieldType(shaderPack)
        val consumer = buffers.getBuffer(type)
        val scale = 2.0 / (44.43892 / 16.0) * (0.84 + 0.23 * intensity)
        ms.pushPose()
        ms.translate(0.0, -nose - 0.03, 0.0)
        ms.mulPose(rotation.rotationY(((time * 0.018) % (2.0 * PI)).toFloat()))
        ms.scale((radius * scale).toFloat(), (nose * scale).toFloat(), (radius * scale).toFloat())
        for (i in shieldQuads.indices) drawQuad(consumer, ms.last(), shieldQuads[i], intensity)
        ms.popPose()
        buffers.endBatch(type)
    }

    private fun drawQuad(consumer: VertexConsumer, pose: PoseStack.Pose, quad: SurfaceQuad, alpha: Float,
                         r: Float = 1f, g: Float = 1f, b: Float = 1f) {
        val face = quad.face
        val normal = pose.normal().transform(face.stepX.toFloat(), face.stepY.toFloat(), face.stepZ.toFloat(), normalScratch).normalize()
        val data = quad.vertices
        for (i in 0 until 4) {
            val offset = i * 5
            val vertex = pose.pose().transformPosition(data[offset], data[offset + 1], data[offset + 2], vertexScratch)
            consumer.vertex(vertex.x, vertex.y, vertex.z, r, g, b, alpha, data[offset + 3], data[offset + 4],
                OverlayTexture.NO_OVERLAY, LightTexture.FULL_BRIGHT, normal.x, normal.y, normal.z)
        }
    }

    private fun spawnWake(level: ClientLevel, state: MeteorVfxState) {
        val random = level.random
        if (random.nextFloat() > 0.25f + 0.75f * state.intensity) return
        val dir = state.direction
        val behind = state.radius * (0.85 + random.nextDouble() * 0.7)
        val spread = state.radius * 0.55
        val center = state.lastPosition
        val x = center.x - dir.x * behind + (random.nextDouble() - 0.5) * spread
        val y = center.y - dir.y * behind + (random.nextDouble() - 0.5) * spread
        val z = center.z - dir.z * behind + (random.nextDouble() - 0.5) * spread
        val drift = 0.12 + 0.30 * state.intensity
        val vx = -dir.x * drift
        val vy = -dir.y * drift
        val vz = -dir.z * drift
        val smoke = if (random.nextInt(6) == 0) ParticleTypes.CAMPFIRE_COSY_SMOKE else ParticleTypes.LARGE_SMOKE
        level.addAlwaysVisibleParticle(smoke, true, x, y, z, vx, vy + 0.05, vz)
        if (random.nextFloat() < 0.5f * state.intensity) {
            level.addAlwaysVisibleParticle(ParticleTypes.FLAME, true, x, y, z, vx * 1.4, vy * 1.4, vz * 1.4)
        }
        if (random.nextFloat() < 0.33f * state.intensity) {
            level.addAlwaysVisibleParticle(ParticleTypes.DRAGON_BREATH, true, x, y, z, vx * 1.8, vy * 1.8, vz * 1.8)
        }
    }

    private fun spawnShootingStar(level: ClientLevel) {
        val random = level.random
        val favorView = random.nextFloat() < 0.70f
        val yaw = if (favorView) {
            Minecraft.getInstance().gameRenderer.mainCamera.yRot + random.nextFloat() * 150f - 75f
        } else random.nextFloat() * 360f
        val maxElevation = if (favorView) 72f else 78f
        val elevation = 18f + random.nextFloat() * (maxElevation - 18f)
        val lateral = if (random.nextBoolean()) 1f else -1f

        fun spawn(yawDegrees: Float, elevationDegrees: Float, born: Long) {
            val azimuth = -yawDegrees * Mth.DEG_TO_RAD
            val height = elevationDegrees * Mth.DEG_TO_RAD
            val sinHeight = sin(height)
            val cosHeight = cos(height)
            val slope = minOf(elevationDegrees - 2f, 22f + random.nextFloat() * 22f) * Mth.DEG_TO_RAD
            val descent = sin(slope)
            val start = Vector3f(0f, sinHeight, cosHeight).rotateY(azimuth)
            val tangent = Vector3f(lateral * cos(slope), -cosHeight * descent, sinHeight * descent).rotateY(azimuth)
            val travel = (18f + random.nextFloat() * 18f) * Mth.DEG_TO_RAD
            shootingStars.add(ShootingStar(start, tangent, travel, born, 16 + random.nextInt(15)))
        }

        spawn(yaw, elevation, level.gameTime)
        if (random.nextInt(4) == 0) {
            val offset = (4f + random.nextFloat() * 8f) * if (random.nextBoolean()) 1f else -1f
            val nearbyElevation = (elevation + random.nextFloat() * 10f - 5f).coerceIn(18f, maxElevation)
            spawn(yaw + offset, nearbyElevation, level.gameTime + 3 + random.nextInt(6))
        }
    }

    fun onMeteorImpact(x: Double, y: Double, z: Double, radius: Float, speed: Float) {
        val level = Minecraft.getInstance().level ?: return
        resetForLevel(level)
        val size = radius.coerceAtLeast(1f)
        val strength = (speed / 50f).coerceIn(0f, 1f)
        impacts.add(ImpactShockwave(x, y, z, size, strength, level.gameTime))

        val random = level.random
        val cobbled = BlockParticleOption(ParticleTypes.BLOCK, ClockworkBlocks.COBBLED_NYX.defaultState)
        val charged = BlockParticleOption(ParticleTypes.BLOCK, ClockworkBlocks.CHARGED_NYX.defaultState)
        val count = (24 + size * 2f + strength * 12f).toInt().coerceAtMost(72)
        for (i in 0 until count) {
            val angle = (i + random.nextDouble() * 0.65) * (2.0 * PI / count)
            val dx = cos(angle)
            val dz = sin(angle)
            val rim = size * (0.85 + random.nextDouble() * 0.3)
            val px = x + dx * rim
            val py = y + 0.25 + random.nextDouble() * 0.5
            val pz = z + dz * rim
            val outward = 0.3 + strength * 0.65 + random.nextDouble() * 0.35
            val vx = dx * outward
            val vz = dz * outward
            level.addAlwaysVisibleParticle(ParticleTypes.LARGE_SMOKE, true, px, py, pz, vx, 0.1 + random.nextDouble() * 0.2, vz)
            if (i % 3 == 0) level.addAlwaysVisibleParticle(ParticleTypes.FLAME, true, px, py, pz, vx, 0.25, vz)
            if (i % 2 == 0) {
                val debris = if (i % 8 == 0) charged else cobbled
                level.addAlwaysVisibleParticle(debris, true, px, py, pz, vx, 0.25 + random.nextDouble() * 0.65, vz)
            }
        }

        repeat(18 + (strength * 18f).toInt()) { i ->
            val height = random.nextDouble() * size * (1.2 + strength)
            val spread = size * 0.55 + height * 0.25
            val dx = random.nextDouble() - 0.5
            val dz = random.nextDouble() - 0.5
            val px = x + dx * spread
            val py = y + height
            val pz = z + dz * spread
            val rise = 0.35 + strength * 0.5 + random.nextDouble() * 0.45
            level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, px, py, pz, dx * 0.12, rise, dz * 0.12)
            if (i % 2 == 0) level.addAlwaysVisibleParticle(ParticleTypes.FLAME, true, px, py, pz, dx * 0.3, rise, dz * 0.3)
            val spark = if (i % 3 == 0) ParticleTypes.END_ROD else ParticleTypes.DRAGON_BREATH
            level.addAlwaysVisibleParticle(spark, true, px, py, pz, dx * 2.5, rise * 1.2, dz * 2.5)
        }
    }

    fun renderWorldEffects(ms: PoseStack, camera: Camera, bufferSource: MultiBufferSource.BufferSource, partialTicks: Float) {
        val mc = Minecraft.getInstance()
        val level = mc.level ?: return
        resetForLevel(level)
        if ((impacts.isEmpty() && shootingStars.isEmpty()) || ShaderPackCompat.shadowPass()) return
        if (shootingStars.isNotEmpty()) {
            val type = ClockworkRenderTypes.energyType()
            val consumer = ClockworkRenderTypes.energyBuffer(bufferSource)
            val additive = type === ClockworkRenderTypes.GRAVITRON_ENERGY
            val dome = mc.gameRenderer.depthFar * 0.72f
            val skyRadius = if (additive) dome else dome.coerceAtMost(180f)
            val pose = ms.last().pose()
            for (i in shootingStars.indices) {
                val star = shootingStars[i]
                val age = (level.gameTime - star.born).toFloat() + partialTicks
                if (age > 0f && age < star.duration) {
                    renderShootingStar(pose, consumer, star, skyRadius, age, additive)
                }
            }
            bufferSource.endBatch(type)
        }
        if (impacts.isNotEmpty()) {
            val type = ClockworkRenderTypes.softEnergyType()
            val consumer = ClockworkRenderTypes.softEnergyBuffer(bufferSource)
            val cam = camera.position
            for (i in impacts.indices) {
                val impact = impacts[i]
                val age = (level.gameTime - impact.born).toFloat() + partialTicks
                if (age >= IMPACT_TICKS || cam.distanceToSqr(impact.x, impact.y, impact.z) > RENDER_DISTANCE_SQUARED) continue
                ms.pushPose()
                ms.translate(impact.x - cam.x, impact.y - cam.y + 0.18, impact.z - cam.z)
                renderShockwave(ms.last().pose(), consumer, impact, age)
                ms.popPose()
            }
            bufferSource.endBatch(type)
        }
    }

    private fun renderShootingStar(pose: Matrix4f, consumer: VertexConsumer, star: ShootingStar, skyRadius: Float,
                                   age: Float, additive: Boolean) {
        val progress = age / star.duration
        val fade = minOf(1f, progress / 0.14f, (1f - progress) / 0.28f)
        val alpha = fade * fade * (3f - 2f * fade)
        val tail = (progress - 0.42f).coerceAtLeast(0f)
        val bend = 0.16f
        for (i in starPoints.indices) {
            val t = Mth.lerp(i.toFloat() / STAR_SEGMENTS, tail, progress)
            val angle = star.travel * t
            val c = cos(angle)
            val s = sin(angle)
            val point = starPoints[i].set(star.start).mul(c).fma(s, star.tangent)
            point.y += bend * star.travel * t * (1f - t)
            starTangent.set(star.tangent).mul(c).fma(-s, star.start)
            starTangent.y += bend * (1f - 2f * t)
            point.cross(starTangent, starSides[i]).normalize()
            point.normalize(skyRadius)
        }

        fun edge(i: Int, offset: Float, opacity: Float) {
            val t = i.toFloat() / STAR_SEGMENTS
            val width = skyRadius * 0.0019f * t * offset
            val p = starPoints[i]
            val side = starSides[i]
            starVertex(pose, consumer, p.x + side.x * width, p.y + side.y * width, p.z + side.z * width, starColors[i],
                alpha * t * opacity, additive)
        }
        fun strip(i: Int, left: Float, right: Float, leftAlpha: Float, rightAlpha: Float) {
            edge(i, left, leftAlpha)
            edge(i, right, rightAlpha)
            edge(i + 1, right, rightAlpha)
            edge(i + 1, left, leftAlpha)
        }
        for (i in 0 until STAR_SEGMENTS) {
            strip(i, -3.5f, 0f, 0f, 0.30f)
            strip(i, 0f, 3.5f, 0.30f, 0f)
            strip(i, -1f, 1f, 1f, 1f)
        }

        val head = starPoints[STAR_SEGMENTS]
        val headSide = starSides[STAR_SEGMENTS]
        headSide.cross(head, starTangent).normalize()
        val shimmer = 0.92f + 0.08f * sin(age * 0.9f + star.travel * 12f)
        val size = skyRadius * 0.012f * shimmer
        fun flarePoint(side: Float, forward: Float, opacity: Float) {
            val x = head.x + size * (headSide.x * side + starTangent.x * forward)
            val y = head.y + size * (headSide.y * side + starTangent.y * forward)
            val z = head.z + size * (headSide.z * side + starTangent.z * forward)
            starVertex(pose, consumer, x, y, z, starHeadColor, alpha * shimmer * opacity, additive)
        }
        fun arm(x: Float, y: Float, reach: Float) {
            flarePoint(0f, 0f, 1f)
            flarePoint((x + y) * 0.16f, (y - x) * 0.16f, 0.90f)
            flarePoint(x * reach, y * reach, 0.04f)
            flarePoint((x - y) * 0.16f, (y + x) * 0.16f, 0.90f)
        }
        arm(1f, 0f, 0.82f)
        arm(0f, 1f, 1f)
        arm(-1f, 0f, 0.82f)
        arm(0f, -1f, 1f)
    }

    private fun starVertex(pose: Matrix4f, consumer: VertexConsumer, x: Float, y: Float, z: Float,
                           color: Vector3f, alpha: Float, additive: Boolean) {
        val p = pose.transformPosition(x, y, z, vertexScratch)
        val vertex = consumer.vertex(p.x.toDouble(), p.y.toDouble(), p.z.toDouble())
        if (additive) vertex.color(color.x * alpha, color.y * alpha, color.z * alpha, 1f)
        else vertex.color(color.x, color.y, color.z, alpha)
        vertex.uv(0.5f, 0.5f).endVertex()
    }

    private fun renderShockwave(pose: Matrix4f, consumer: VertexConsumer, impact: ImpactShockwave, age: Float) {
        val fade = 1f - age / IMPACT_TICKS
        val radius = impact.radius * (0.8f + (2.5f + impact.strength) * (1f - fade * fade))
        val width = 0.25f + impact.radius * (0.10f + 0.20f * fade)
        val crest = 0.1f + width * 0.18f
        drawBand(pose, consumer, radius - width, 0f, 0f, radius, crest, fade * 0.85f, 0.83f, 0.25f, 1f)
        drawBand(pose, consumer, radius, crest, fade, radius + width * 0.6f, 0f, 0f, 1f, 0.66f, 0.25f)

        if (age >= 7f) return
        val progress = age / 7f
        val flash = 0.48f * (1f - progress) * (1f - progress)
        val dome = impact.radius * (0.9f + 1.5f * progress)
        var lowerRadius = dome
        var lowerY = 0f
        for (band in 1..5) {
            val angle = band * (PI / 10.0)
            val upperRadius = dome * cos(angle).toFloat()
            val upperY = dome * 0.8f * sin(angle).toFloat()
            drawBand(pose, consumer, lowerRadius, lowerY, flash, upperRadius, upperY, flash, 1f, 0.78f, 0.94f)
            lowerRadius = upperRadius
            lowerY = upperY
        }
    }

    private fun drawBand(pose: Matrix4f, consumer: VertexConsumer, radius0: Float, y0: Float, alpha0: Float,
                         radius1: Float, y1: Float, alpha1: Float, r: Float, g: Float, b: Float) {
        fun point(i: Int, radius: Float, y: Float, alpha: Float) {
            val vertex = pose.transformPosition(ringX[i] * radius, y, ringZ[i] * radius, vertexScratch)
            consumer.vertex(vertex.x.toDouble(), vertex.y.toDouble(), vertex.z.toDouble()).color(r, g, b, alpha).uv(0.5f, 0.5f).endVertex()
        }
        for (i in 0 until RING_SEGMENTS) {
            point(i, radius0, y0, alpha0)
            point(i, radius1, y1, alpha1)
            point(i + 1, radius1, y1, alpha1)
            point(i + 1, radius0, y0, alpha0)
        }
    }
}
