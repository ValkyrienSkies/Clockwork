package org.valkyrienskies.clockwork.content.contraptions.propeller.data

import org.joml.Vector3dc
import org.joml.Vector3ic
import org.valkyrienskies.clockwork.content.contraptions.propeller.PropellerBearingBlockEntity
import org.valkyrienskies.clockwork.content.contraptions.propeller.blades.BladeData
import org.valkyrienskies.clockwork.content.forces.data.ForceApplierCreateData

data class PropCreateData @JvmOverloads constructor(
    override val position: Vector3ic,
    val bearingAxis: Vector3dc,
    val bearingAngle: Double,
    val bearingSpeed: Double,
    val sailPositions: List<Vector3ic>,
    val inverted: Boolean,
    val active: Boolean,
    val brass: Boolean,
    val blades: List<BladeData> = listOf(),
    val submersion: Double = 0.0,
    val waterFlow: Vector3dc? = null
) : ForceApplierCreateData<PropData> {
    override fun fromCreateData(): PropData {
        return PropData(
            position,
            bearingAxis,
            bearingAngle,
            bearingSpeed,
            sailPositions,
            inverted,
            active,
            brass,
            blades,
            submersion,
            waterFlow
        )
    }

    companion object {
        fun fromBlockEntity(be: PropellerBearingBlockEntity): PropCreateData? {
            return be.newCreateData()
        }
    }
}
