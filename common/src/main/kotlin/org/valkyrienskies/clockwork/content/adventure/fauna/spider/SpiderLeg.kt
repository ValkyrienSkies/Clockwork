package org.valkyrienskies.clockwork.content.adventure.fauna.spider

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import org.joml.Vector3d
import org.joml.Vector3dc
import kotlin.math.abs
import kotlin.math.sqrt

internal enum class SpiderLeg(val side: Int, val row: Int, val tripod: Int) {
    FRONT_LEFT(-1, 1, 0), MID_LEFT(-1, 0, 1), REAR_LEFT(-1, -1, 0),
    FRONT_RIGHT(1, 1, 1), MID_RIGHT(1, 0, 0), REAR_RIGHT(1, -1, 1);

    fun hip(core: BlockPos, facing: Direction) = center(core).add(offset(facing, 0.46, row * 0.37)).add(0.0, 0.08, 0.0)
    fun stance(facing: Direction) = offset(facing, if (row == 0) 2.28 else 1.77, row * 1.65)
    fun alive(mask: Int) = mask and (1 shl ordinal) != 0

    private fun offset(facing: Direction, lateral: Double, forward: Double) = Vector3d(
        facing.stepX * forward - facing.stepZ * side * lateral, 0.0,
        facing.stepZ * forward + facing.stepX * side * lateral
    )

    companion object {
        const val SEGMENTS = 4
        const val RIDE_HEIGHT = 2.20
        const val FEMUR = 1.30
        const val TIBIA = 2.40
        const val REACH = FEMUR + TIBIA

        fun center(pos: BlockPos) = Vector3d(pos.x + 0.5, pos.y + 0.5, pos.z + 0.5)

        fun clampReach(hip: Vector3dc, toe: Vector3d, limit: Double) {
            if (hip.distanceSquared(toe) > limit * limit) toe.sub(hip).normalize(limit).add(hip)
        }

        fun segmentCenter(index: Int, hip: Vector3dc, knee: Vector3dc, toe: Vector3dc): Vector3dc = when (index) {
            0 -> knee
            1 -> hip.lerp(knee, 0.38, Vector3d())
            2 -> knee.lerp(toe, 0.4, Vector3d())
            3 -> knee.lerp(toe, 0.8, Vector3d())
            else -> error("Unknown leg segment $index")
        }

        fun knee(hip: Vector3dc, toe: Vector3dc, outward: Vector3dc, up: Vector3dc, scale: Double): Vector3d {
            val axis = Vector3d(toe).sub(hip)
            val length = axis.length()
            if (length < 1e-6) return Vector3d(hip)
            axis.div(length)
            val pole = Vector3d(up).fma(0.65, outward)
            val tipped = ((0.25 - up.y()) / 0.5).coerceIn(0.0, 1.0)
            if (tipped > 0.0) pole.lerp(Vector3d(outward).mul(1.15).add(0.0, 0.55, 0.0), tipped)
            pole.fma(-pole.dot(axis), axis)
            if (pole.lengthSquared() < 1e-8) {
                pole.set(if (abs(axis.x) < 0.8) 1.0 else 0.0, 0.0, if (abs(axis.x) < 0.8) 0.0 else 1.0)
                pole.fma(-pole.dot(axis), axis)
            }
            val a = FEMUR * scale
            val b = TIBIA * scale
            val d = length.coerceIn(b - a, b + a)
            val along = (a * a - b * b + d * d) / (2.0 * d)
            val bend = Vector3d(axis).mul(along).fma(sqrt(maxOf(0.0, a * a - along * along)), pole.normalize())
            if (tipped > 0.0 && length < b) {
                val lift = (1.4 - (toe.y() - hip.y()) / scale).coerceIn(0.2, 1.4)
                val folded = Vector3d(outward).add(0.0, lift, 0.0).normalize(a)
                // A fully extended tibia would drive the knee under the core on the return stroke.
                if (folded.dot(axis) > along) bend.lerp(folded, tipped * ((b - length) / (0.65 * scale)).coerceIn(0.0, 1.0))
            }
            return bend.add(hip)
        }
    }
}
