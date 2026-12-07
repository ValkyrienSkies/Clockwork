package org.valkyrienskies.clockwork.content.logistics.gas.redstone

import net.minecraft.core.Direction
import net.minecraft.world.level.block.Block
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape
import kotlin.math.abs
import kotlin.math.sqrt

internal class RedstoneDuctOrientation(facing: Direction, pipe: Direction.Axis) {
    val yaw = when {
        facing.axis.isVertical -> if (pipe == Direction.Axis.X) 90 else 0
        pipe == Direction.Axis.Y -> (facing.get2DDataValue() + 2) % 4 * 90
        else -> (facing.get2DDataValue() + 1) % 4 * 90
    }
    val pitch = when {
        facing == Direction.DOWN -> 180
        pipe == Direction.Axis.Y -> 90
        else -> 0
    }
    val side = facing.axis.isHorizontal && pipe.isHorizontal

    fun point(x: Double, y: Double, z: Double): Vec3 {
        val p = when {
            side -> Vec3(y, 16 - x, z)
            pitch == 180 -> Vec3(x, 16 - y, 16 - z)
            pitch == 90 -> Vec3(x, z, 16 - y)
            else -> Vec3(x, y, z)
        }
        return when (yaw) {
            90 -> Vec3(16 - p.z, p.y, p.x)
            180 -> Vec3(16 - p.x, p.y, 16 - p.z)
            270 -> Vec3(p.z, p.y, 16 - p.x)
            else -> p
        }
    }

    private fun box(x1: Double, y1: Double, z1: Double, x2: Double, y2: Double, z2: Double): VoxelShape {
        val a = point(x1, y1, z1)
        val b = point(x2, y2, z2)
        return Block.box(minOf(a.x, b.x), minOf(a.y, b.y), minOf(a.z, b.z),
            maxOf(a.x, b.x), maxOf(a.y, b.y), maxOf(a.z, b.z))
    }

    val shape: VoxelShape = run {
        var housing = Shapes.or(box(3.0, 3.0, 0.0, 13.0, 13.0, 16.0),
            box(4.0, 2.0, 4.45736, 12.0, 14.0, 11.45736),
            box(4.0, 14.0, 5.0, 12.0, 15.0, 11.0))
        // Slice each 45-degree housing cheek into half-pixel strips.
        val radius = 2.5 * sqrt(2.0)
        val centerZ = 8.7 - 1.0 / sqrt(2.0)
        for (centerX in listOf(6.82843 - 4 / sqrt(2.0), 9.17157 + 4 / sqrt(2.0))) {
            for (i in 0 until 14) {
                val low = (i / 7.0 - 1) * radius
                val high = ((i + 1) / 7.0 - 1) * radius
                val width = radius - abs((low + high) / 2)
                housing = Shapes.or(housing, box(centerX + low, 2.05, centerZ - width,
                    centerX + high, 13.95, centerZ + width))
            }
        }
        housing.optimize()
    }
}
