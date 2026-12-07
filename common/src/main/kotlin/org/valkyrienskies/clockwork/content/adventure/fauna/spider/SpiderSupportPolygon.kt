package org.valkyrienskies.clockwork.content.adventure.fauna.spider

import org.joml.Vector3d
import org.joml.Vector3dc
import org.valkyrienskies.core.api.VsBeta
import org.valkyrienskies.core.api.ships.PhysShip
import org.valkyrienskies.core.api.util.PhysTickOnly
import kotlin.math.abs
import kotlin.math.sqrt

@OptIn(PhysTickOnly::class, VsBeta::class)
internal class SpiderSupportPolygon(private val supports: List<SpiderGait.Support>, centerOfMass: Vector3dc,
                                    private val normal: Vector3dc, private val forward: Vector3dc, scale: Double) {
    private val side = normal.cross(forward, Vector3d())
    private val arms = supports.map {
        val arm = Vector3d(it.foot).sub(centerOfMass)
        arm.fma(-arm.dot(normal), normal)
    }
    private val x = DoubleArray(arms.size) { arms[it].dot(side) }
    private val z = DoubleArray(arms.size) { arms[it].dot(forward) }
    private val epsilon = 0.0001 * scale * scale

    fun containsCenterOfMass(): Boolean {
        for (i in arms.indices) for (j in 0 until i) for (k in 0 until j) {
            val a = x[i] * z[j] - x[j] * z[i]
            val b = x[j] * z[k] - x[k] * z[j]
            val c = x[k] * z[i] - x[i] * z[k]
            if (abs(a + b + c) <= epsilon) continue
            if (minOf(a, b, c) >= -epsilon || maxOf(a, b, c) <= epsilon) return true
        }
        return false
    }

    fun distribute(ship: PhysShip, force: Vector3d, torque: Vector3d, cap: Double, grip: Double) {
        val count = supports.size
        if (force.length() > cap * count) force.normalize(cap * count)
        val lift = force.dot(normal)
        val traction = Vector3d(force).fma(-lift, normal)
        val pivot = Vector3d()
        for (arm in arms) pivot.add(arm)
        pivot.div(count.toDouble())
        val yaw = torque.dot(normal) - pivot.cross(traction, Vector3d()).dot(normal)
        val yawGain = yaw / arms.sumOf { it.distanceSquared(pivot) }.coerceAtLeast(epsilon)
        val share = traction.div(count.toDouble())
        val maxTraction = sqrt(maxOf(0.0, cap * cap - lift * lift / (count * count)))
        val tangents = arms.map { arm ->
            val tangent = normal.cross(Vector3d(arm).sub(pivot), Vector3d()).mul(yawGain).add(share)
            if (tangent.lengthSquared() > maxTraction * maxTraction) tangent.normalize(maxTraction)
            tangent
        }
        val limits = DoubleArray(count) { sqrt(maxOf(0.0, cap * cap - tangents[it].lengthSquared())) }
        val loads = normalLoads(lift, torque.dot(forward), -torque.dot(side), limits, grip)
        for ((i, support) in supports.withIndex()) {
            val push = Vector3d(normal).mul(loads[i])
            ship.applyWorldForce(push, support.foot)
            ship.applyWorldForce(tangents[i], Vector3d(ship.kinematics.position).add(arms[i]))
            if (!support.body.isStatic) support.body.applyWorldForce(Vector3d(push).add(tangents[i]).negate(), support.foot)
        }
    }

    // Solve for lift and the two tipping moments. A leg at its limit hands the remaining load to the other feet.
    private fun normalLoads(lift: Double, momentX: Double, momentZ: Double, limits: DoubleArray, grip: Double): DoubleArray {
        val loads = DoubleArray(arms.size)
        val fixed = BooleanArray(arms.size)
        var remaining = lift
        var mx = momentX
        var mz = momentZ
        for (free in arms.size downTo 1) {
            var cx = 0.0
            var cz = 0.0
            var available = 0.0
            for (i in arms.indices) if (!fixed[i]) {
                cx += x[i]
                cz += z[i]
                available += limits[i]
            }
            if (remaining >= available || remaining <= -grip * available) {
                for (i in arms.indices) if (!fixed[i]) loads[i] = if (remaining >= available) limits[i] else -grip * limits[i]
                break
            }
            cx /= free
            cz /= free
            var xx = epsilon
            var zz = epsilon
            var xz = 0.0
            for (i in arms.indices) if (!fixed[i]) {
                val dx = x[i] - cx
                val dz = z[i] - cz
                xx += dx * dx
                zz += dz * dz
                xz += dx * dz
            }
            val det = xx * zz - xz * xz
            val dx = ((mx - cx * remaining) * zz - (mz - cz * remaining) * xz) / det
            val dz = ((mz - cz * remaining) * xx - (mx - cx * remaining) * xz) / det
            var worst = -1
            var excess = 0.0
            for (i in arms.indices) if (!fixed[i]) {
                val wanted = remaining / free + dx * (x[i] - cx) + dz * (z[i] - cz)
                loads[i] = wanted.coerceIn(-grip * limits[i], limits[i])
                if (abs(wanted - loads[i]) > excess) {
                    excess = abs(wanted - loads[i])
                    worst = i
                }
            }
            if (worst < 0) break
            fixed[worst] = true
            remaining -= loads[worst]
            mx -= x[worst] * loads[worst]
            mz -= z[worst] * loads[worst]
        }
        return loads
    }
}
