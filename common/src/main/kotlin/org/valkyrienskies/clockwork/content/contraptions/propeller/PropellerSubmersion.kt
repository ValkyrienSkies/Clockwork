package org.valkyrienskies.clockwork.content.contraptions.propeller

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerChunkCache
import net.minecraft.server.level.ServerLevel
import net.minecraft.tags.FluidTags
import net.minecraft.util.Mth
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.chunk.LevelChunk
import net.minecraft.world.level.material.Fluids
import org.joml.Matrix4dc
import org.joml.Quaterniondc
import org.joml.Vector3d
import org.joml.Vector3dc
import kotlin.math.sqrt

internal class PropellerSubmersion(
    private val level: ServerLevel,
    chunkSource: ServerChunkCache = level.chunkSource
) {
    var submersion = 0.0
        private set
    var waterFlow: Vector3dc? = null
        private set

    private var lastSampleTick = Long.MIN_VALUE
    private val blocks = LoadedChunks(level, chunkSource)
    private val fluidPos = BlockPos.MutableBlockPos()
    private val baseAxis = Vector3d()
    private val hub = Vector3d()
    private val u = Vector3d()
    private val v = Vector3d()
    private val point = Vector3d()
    private val flowSum = Vector3d()

    fun shouldSample(pos: BlockPos): Boolean {
        val tick = level.gameTime
        return lastSampleTick == Long.MIN_VALUE || (lastSampleTick != tick && (tick + pos.asLong()) % 2L == 0L)
    }

    fun sample(pos: BlockPos, facing: Direction, tilt: Quaterniondc?, radius: Double, shipToWorld: Matrix4dc) {
        lastSampleTick = level.gameTime
        baseAxis.set(facing.stepX.toDouble(), facing.stepY.toDouble(), facing.stepZ.toDouble())
        hub.set(pos.x + 0.5, pos.y + 0.5, pos.z + 0.5).add(baseAxis)
        if (tilt != null) hub.add(PropellerTransform.hubDisplacement(baseAxis, tilt, point))

        flowSum.zero()
        var immersion = samplePoint(shipToWorld.transformPosition(hub, point))
        var count = 1
        if (radius > 0.25) {
            if (facing.axis == Direction.Axis.Y) u.set(1.0, 0.0, 0.0) else u.set(0.0, 1.0, 0.0)
            baseAxis.cross(u, v)
            if (tilt != null) {
                tilt.transform(u)
                tilt.transform(v)
            }
            val ringRadius = radius * INV_SQRT_TWO
            for (i in RING_COS.indices) {
                point.set(hub).fma(ringRadius * RING_COS[i], u).fma(ringRadius * RING_SIN[i], v)
                immersion += samplePoint(shipToWorld.transformPosition(point))
            }
            count += RING_COS.size
        }
        blocks.clear()
        submersion = immersion / count
        if (immersion > 0.0 && flowSum.isFinite && flowSum.lengthSquared() > 0.0) {
            flowSum.div(immersion)
            // Physics updates can still be reading the previous sample.
            if (waterFlow != flowSum) waterFlow = Vector3d(flowSum)
        } else {
            waterFlow = null
        }
    }

    private fun samplePoint(world: Vector3d): Double {
        if (!world.isFinite) return 0.0
        val by = Mth.floor(world.y)
        if (by !in level.minBuildHeight until level.maxBuildHeight) return 0.0
        val bx = Mth.floor(world.x)
        val bz = Mth.floor(world.z)
        val chunk = blocks.chunkAt(bx, bz) ?: return 0.0
        val section = chunk.sections[level.getSectionIndex(by)]
        if (section.hasOnlyAir()) return 0.0
        val x = bx and 15
        val z = bz and 15
        val fluid = section.getFluidState(x, by and 15, z)
        if (!fluid.`is`(FluidTags.WATER)) return 0.0

        fluidPos.set(bx, by, bz)
        val aboveY = by + 1
        val aboveSection = if (aboveY < level.maxBuildHeight) chunk.sections[level.getSectionIndex(aboveY)] else null
        val immersion = if (aboveSection != null && !aboveSection.hasOnlyAir() &&
            aboveSection.getFluidState(x, aboveY and 15, z).`is`(FluidTags.WATER)) {
            1.0
        } else {
            val surfaceY = by + fluid.getHeight(blocks, fluidPos).toDouble()
            ((surfaceY - world.y) / 0.25).coerceIn(0.0, 1.0)
        }
        if (immersion > 0.0) {
            val flow = fluid.getFlow(blocks, fluidPos)
            flowSum.add(flow.x * immersion, flow.y * immersion, flow.z * immersion)
            return immersion
        }
        return 0.0
    }

    // Fluid height and flow can also read blocks across a chunk boundary.
    private class LoadedChunks(
        private val level: ServerLevel,
        private val chunkSource: ServerChunkCache
    ) : BlockGetter {
        private var chunkX = Int.MIN_VALUE
        private var chunkZ = 0
        private var chunk: LevelChunk? = null

        fun chunkAt(blockX: Int, blockZ: Int): LevelChunk? {
            val x = blockX shr 4
            val z = blockZ shr 4
            if (x != chunkX || z != chunkZ) {
                chunk = chunkSource.getChunkNow(x, z)
                chunkX = x
                chunkZ = z
            }
            return chunk
        }

        fun clear() {
            chunkX = Int.MIN_VALUE
            chunk = null
        }

        override fun getFluidState(pos: BlockPos) = chunkAt(pos.x, pos.z)?.getFluidState(pos) ?: Fluids.EMPTY.defaultFluidState()
        override fun getBlockState(pos: BlockPos) = chunkAt(pos.x, pos.z)?.getBlockState(pos) ?: Blocks.AIR.defaultBlockState()
        override fun getBlockEntity(pos: BlockPos) = chunkAt(pos.x, pos.z)?.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK)
        override fun getHeight() = level.height
        override fun getMinBuildHeight() = level.minBuildHeight
    }

    private companion object {
        val INV_SQRT_TWO = 1.0 / sqrt(2.0)
        val RING_COS = doubleArrayOf(1.0, INV_SQRT_TWO, 0.0, -INV_SQRT_TWO, -1.0, -INV_SQRT_TWO, 0.0, INV_SQRT_TWO)
        val RING_SIN = doubleArrayOf(0.0, INV_SQRT_TWO, 1.0, INV_SQRT_TWO, 0.0, -INV_SQRT_TWO, -1.0, -INV_SQRT_TWO)
    }
}
