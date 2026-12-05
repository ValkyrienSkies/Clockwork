package org.valkyrienskies.clockwork.content.physicalities.goo

import org.joml.Matrix3d
import org.joml.Vector3d
import org.joml.Vector3dc
import org.valkyrienskies.core.api.VsBeta
import org.valkyrienskies.core.api.bodies.properties.BodyInertia
import org.valkyrienskies.core.api.bodies.properties.BodyKinematics

@OptIn(VsBeta::class)
internal object GooBouncePhysics {
    const val MIN_IMPACT_SPEED = 0.5

    fun pointVelocity(point: Vector3dc, current: BodyKinematics?, sample: BodyKinematics? = current): Vector3d {
        if (current == null || sample == null) return Vector3d()
        val arm = point.sub(current.position, Vector3d())
        if (sample !== current) {
            // Follow the same point on the rotating body back to the start of the step.
            current.rotation.transformInverse(arm)
            sample.rotation.transform(arm)
        }
        return sample.angularVelocity.cross(arm, arm).add(sample.velocity)
    }

    fun inversePointMass(inertia: BodyInertia, motion: BodyKinematics, point: Vector3dc, normal: Vector3dc): Double? {
        val mass = inertia.mass
        val determinant = inertia.inertiaTensor.determinant()
        if (!mass.isFinite() || mass <= 0.0 || !determinant.isFinite() || determinant <= 0.0) return null

        val rotation = Matrix3d().rotation(motion.rotation)
        val modelInverse = Matrix3d(inertia.inertiaTensor).invert()
        val worldInverse = Matrix3d(rotation).mul(modelInverse).mul(rotation.transpose())
        val lever = point.sub(motion.position, Vector3d()).cross(normal)
        val angular = lever.dot(worldInverse.transform(lever, Vector3d()))
        if (!angular.isFinite() || angular < 0.0) return null
        return (1.0 / mass + angular).takeIf { it.isFinite() && it > 0.0 }
    }

    fun correctiveImpulse(closingSpeed: Double, separatingSpeed: Double, inverseMass: Double): Double? {
        if (!closingSpeed.isFinite() || !separatingSpeed.isFinite() || !inverseMass.isFinite() || inverseMass <= 0.0) return null
        if (closingSpeed < MIN_IMPACT_SPEED) return 0.0
        return ((closingSpeed - separatingSpeed).coerceAtLeast(0.0) / inverseMass).takeIf(Double::isFinite)
    }
}
