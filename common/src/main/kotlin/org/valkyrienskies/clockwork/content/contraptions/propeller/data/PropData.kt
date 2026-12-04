package org.valkyrienskies.clockwork.content.contraptions.propeller.data

import com.fasterxml.jackson.annotation.JsonAutoDetect
import org.joml.Quaterniondc
import org.joml.Vector3dc
import org.joml.Vector3ic
import org.valkyrienskies.clockwork.content.contraptions.propeller.blades.BladeData
import org.valkyrienskies.clockwork.content.forces.data.ForceApplierData

@JsonAutoDetect(fieldVisibility = JsonAutoDetect.Visibility.ANY)
class PropData: ForceApplierData<PropUpdateData> {
    override val position: Vector3ic?
    val bearingAxis: Vector3dc?
    val sailPositions: List<Vector3ic>?
    var bearingAngle = 0.0
    /** Signed degrees per game tick, shared with animation. Convert to rad/s for force calculations. */
    var bearingSpeed = 0.0
    var inverted = false
    var prevAngularMomentum: Vector3dc? = null
    var active: Boolean = false
    var brass: Boolean = false
    var blades: List<BladeData> = listOf()
    var bearingAxisRot: Vector3dc? = null
    var bearingTiltQuat: Quaterniondc? = null
    var submersion: Double = 0.0
        set(value) {
            field = if (value.isFinite()) value.coerceIn(0.0, 1.0) else 0.0
        }
    var waterFlow: Vector3dc? = null

    /** Sail collective in normal-setting handedness; the solver mirrors it when inverted. */
    var currentBladePitch = Math.toRadians(4.0)

    override fun updateData(data: PropUpdateData) {
        bearingAngle = data.rotationAngle
        bearingSpeed = data.rotationSpeed
        inverted = data.inverted
        active = data.active
        blades = data.blades
        bearingAxisRot = data.bearingAxisRot
        bearingTiltQuat = data.bearingTiltQuat
        submersion = data.submersion
        waterFlow = data.waterFlow
    }

    // Default constructor for Jackson, should never be invoked manually
    @Deprecated("")
    constructor() {
        position = null
        bearingAxis = null
        sailPositions = null
        bearingAxisRot = null
        bearingTiltQuat = null
    }

    @JvmOverloads
    constructor(
        position: Vector3ic?,
        bearingAxis: Vector3dc?,
        bearingAngle: Double,
        bearingSpeed: Double,
        sailPositions: List<Vector3ic>?,
        inverted: Boolean,
        active: Boolean,
        brass: Boolean,
        blades: List<BladeData>,
        submersion: Double = 0.0,
        waterFlow: Vector3dc? = null
    ) {
        this.position = position
        this.bearingAxis = bearingAxis
        this.bearingAngle = bearingAngle
        this.bearingSpeed = bearingSpeed
        this.sailPositions = sailPositions
        this.inverted = inverted
        this.active = active
        this.brass = brass
        this.blades = blades
        this.submersion = submersion
        this.waterFlow = waterFlow
    }
}
