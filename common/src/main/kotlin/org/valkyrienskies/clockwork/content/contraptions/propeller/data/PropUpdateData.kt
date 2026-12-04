package org.valkyrienskies.clockwork.content.contraptions.propeller.data

import org.joml.Quaterniondc
import org.joml.Vector3dc
import org.valkyrienskies.clockwork.content.contraptions.propeller.blades.BladeData
import org.valkyrienskies.clockwork.content.forces.data.ForceApplierUpdateData

data class PropUpdateData @JvmOverloads constructor(
    val rotationSpeed: Double,
    val rotationAngle: Double,
    val inverted: Boolean,
    val active: Boolean,
    val blades: List<BladeData>,
    val bearingAxisRot: Vector3dc? = null,
    val bearingTiltQuat: Quaterniondc? = null,
    val lastStressApplied: Float = 0f,
    val submersion: Double = 0.0,
    val waterFlow: Vector3dc? = null
) : ForceApplierUpdateData
