package org.valkyrienskies.clockwork.content.curiosities.meteor

import net.minecraft.world.level.levelgen.SingleThreadedRandomSource
import net.minecraft.world.level.levelgen.synth.PerlinNoise
import org.joml.Vector3i
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class MeteorMaterial { NYX, CHARGED_NYX, WANDERLITE_NYX_ORE }

data class GeneratedBlock(val x: Int, val y: Int, val z: Int, val material: MeteorMaterial, val exposedAbove: Boolean)

data class GeneratedMeteor(val blocks: List<GeneratedBlock>, val min: Vector3i, val max: Vector3i, val approxRadius: Double)

object MeteorGenerator {
    private data class Metaball(val x: Double, val y: Double, val z: Double, val weight: Double)

    fun plan(seed: Long, meteorDensity: Double): GeneratedMeteor {
        val random = SingleThreadedRandomSource(seed)
        val balls = Array(3 + random.nextInt(3)) { index ->
            val weight = 3.8 + random.nextDouble() * 2.3
            if (index == 0) Metaball(0.0, 0.0, 0.0, weight) else {
                val distance = 1.8 + random.nextDouble() * 2.4
                val y = random.nextDouble() * 2.0 - 1.0
                val angle = random.nextDouble() * 2.0 * PI
                val horizontal = distance * sqrt(1.0 - y * y)
                Metaball(horizontal * cos(angle), distance * y, horizontal * sin(angle), weight)
            }
        }
        val surface = PerlinNoise.create(random, -2, 1.0, 1.0, 0.8)
        val veins = PerlinNoise.create(random, -2, 1.0, 0.85, 0.6)
        val minThreshold = 0.65
        val padding = ceil(sqrt(balls.sumOf { it.weight } / minThreshold)).toInt() + 1
        val minX = floor(balls.minOf { it.x }).toInt() - padding
        val minY = floor(balls.minOf { it.y }).toInt() - padding
        val minZ = floor(balls.minOf { it.z }).toInt() - padding
        val maxX = ceil(balls.maxOf { it.x }).toInt() + padding
        val maxY = ceil(balls.maxOf { it.y }).toInt() + padding
        val maxZ = ceil(balls.maxOf { it.z }).toInt() + padding
        val strideY = maxZ - minZ + 1
        val strideX = (maxY - minY + 1) * strideY
        val voxels = ByteArray((maxX - minX + 1) * strideX)

        for (x in minX..maxX) for (y in minY..maxY) for (z in minZ..maxZ) {
            var field = 0.0
            for (ball in balls) {
                val dx = x - ball.x
                val dy = y - ball.y
                val dz = z - ball.z
                field += ball.weight / (0.5 + dx * dx + dy * dy + dz * dz)
            }
            if (field <= minThreshold) continue
            val threshold = (1.0 + 0.7 * surface.getValue(x * 0.85, y * 0.85, z * 0.85)).coerceAtLeast(minThreshold)
            if (field > threshold) voxels[(x - minX) * strideX + (y - minY) * strideY + z - minZ] = 1
        }

        val neighbors = intArrayOf(-strideX, strideX, -strideY, strideY, -1, 1)
        val connected = IntArray(voxels.size)
        connected[0] = -minX * strideX - minY * strideY - minZ
        voxels[connected[0]] = 2
        var count = 1
        var cursor = 0
        while (cursor < count) {
            val index = connected[cursor++]
            for (step in neighbors) {
                val neighbor = index + step
                if (voxels[neighbor].toInt() != 1) continue
                voxels[neighbor] = 2
                connected[count++] = neighbor
            }
        }

        val blocks = ArrayList<GeneratedBlock>(count)
        val min = Vector3i()
        val max = Vector3i()
        val core = ArrayList<Int>()
        val oreNoise = DoubleArray(count)
        for (i in 0 until count) {
            val index = connected[i]
            val x = minX + index / strideX
            val y = minY + index % strideX / strideY
            val z = minZ + index % strideY
            min.set(minOf(min.x, x), minOf(min.y, y), minOf(min.z, z))
            max.set(maxOf(max.x, x), maxOf(max.y, y), maxOf(max.z, z))
            val vein = veins.getValue(x * 0.75, y * 0.42, z * 0.67)
            val exposed = neighbors.any { voxels[index + it].toInt() != 2 }
            val material = if (exposed && abs(vein) < 0.055) MeteorMaterial.CHARGED_NYX else MeteorMaterial.NYX
            blocks.add(GeneratedBlock(x, y, z, material, voxels[index + strideY].toInt() != 2))
            if (!exposed) {
                core.add(i)
                oreNoise[i] = vein
            }
        }

        val oreCount = minOf((count * meteorDensity.coerceIn(0.0, 0.18)).roundToInt(), count * 18 / 100, core.size)
        if (oreCount > 0) {
            core.sortByDescending { oreNoise[it] }
            for (i in 0 until oreCount) {
                val index = core[i]
                blocks[index] = blocks[index].copy(material = MeteorMaterial.WANDERLITE_NYX_ORE)
            }
        }
        val diameter = maxOf(max.x - min.x, max.y - min.y, max.z - min.z) + 1
        return GeneratedMeteor(blocks, min, max, diameter * 0.5)
    }
}
