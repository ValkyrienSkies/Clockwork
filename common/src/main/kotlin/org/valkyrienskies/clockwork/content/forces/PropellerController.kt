package org.valkyrienskies.clockwork.content.forces

import com.fasterxml.jackson.annotation.JsonAutoDetect
import net.minecraft.util.Mth
import org.joml.Matrix3d
import org.joml.Vector3d
import org.joml.Vector3dc
import org.valkyrienskies.clockwork.ClockworkConfig
import org.valkyrienskies.clockwork.content.curiosities.aeronaut.AeronautForceTelemetry
import org.valkyrienskies.clockwork.content.curiosities.aeronaut.AeronautPropellerReadout
import org.valkyrienskies.clockwork.content.contraptions.propeller.data.PropCreateData
import org.valkyrienskies.clockwork.content.contraptions.propeller.data.PropData
import org.valkyrienskies.clockwork.content.contraptions.propeller.data.PropUpdateData
import org.valkyrienskies.core.api.ships.*
import org.valkyrienskies.core.api.ships.properties.ShipTransform
import org.valkyrienskies.core.api.world.PhysLevel
import org.valkyrienskies.core.api.world.properties.DimensionId
import org.valkyrienskies.core.internal.ships.VsiPhysShip
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.collections.HashMap
import kotlin.math.*

private const val SEA_LEVEL_AIR_DENSITY = 1.225

private fun effectiveDensity(airDensity: Double, submersion: Double, underwaterForceMultiplier: Double): Double {
    if (submersion <= 0.0) return airDensity
    val scaledDensity = SEA_LEVEL_AIR_DENSITY * underwaterForceMultiplier
    val waterDensity = if (scaledDensity.isFinite() && scaledDensity >= 0.0) scaledDensity else 0.0
    if (submersion == 1.0) return waterDensity
    return airDensity * (1.0 - submersion) + waterDensity * submersion
}

@JsonAutoDetect(fieldVisibility = JsonAutoDetect.Visibility.ANY)
class PropellerController(
    override val appliers: HashMap<Int, PropData> = HashMap(),
    override val applierUpdateData: ConcurrentLinkedQueue<Pair<Int, PropUpdateData>> = ConcurrentLinkedQueue(),
    override val createdAppliers: ConcurrentLinkedQueue<Pair<Int, PropCreateData>> = ConcurrentLinkedQueue(),
    override val removedAppliers: ConcurrentLinkedQueue<Int> = ConcurrentLinkedQueue(),
    override var nextApplierID: Int = 0
) : MultiInstanceForceApplier<PropUpdateData, PropData, PropCreateData> {

    var dimensionId: DimensionId = "minecraft:dimension:minecraft:overworld"

    var ticksSinceLastUpdate = 0

    override fun physTick(physShip: PhysShip, physLevel: PhysLevel) {
        if (applierUpdateData.isNotEmpty()) ticksSinceLastUpdate = 0
        super.physTick(physShip, physLevel)

        val readout = AeronautForceTelemetry.begin(physShip.id, "propellers")
        val activeProps = appliers.values.filter { it.active }
        val rotors = activeProps.map {
            prepareAerodynamics(physShip.transform, it, physShip.velocity, physShip.angularVelocity, physShip, physLevel)
        }
        if (rotors.isNotEmpty()) {
            // The API inertia tensor already includes ship scale, but is in model axes.
            val rotation = Matrix3d().rotation(physShip.transform.shipToWorldRotation)
            val inertiaWorld = Matrix3d(rotation).mul(physShip.momentOfInertia).mul(rotation.transpose(Matrix3d()))
            val (force, torque) = PropellerImpulseSolver.solve(rotors, physShip.mass, inertiaWorld,
                ClockworkConfig.SERVER.propeller.propellerMaxForce, ClockworkConfig.SERVER.propeller.propellerMaxTorque,
                if (readout == null) null else { index, applied ->
                    readout.add(AeronautPropellerReadout.hub(activeProps[index]),
                        physShip.transform.shipToWorldRotation.transformInverse(applied, Vector3d()))
                })
            // One coupled impulse, with its complete world-space moment about the COM.
            physShip.applyWorldForceToBodyPos(force)
            physShip.applyWorldTorque(torque)
        }
        AeronautForceTelemetry.publish(physShip.id, "propellers", readout)

        // Propeller Pushing
        ticksSinceLastUpdate++
    }

    internal fun computeForce(
        physTransform: ShipTransform,
        physProp: PropData,
        vel: Vector3dc,
        omega: Vector3dc,
        physShip: PhysShip,
        physLevel: PhysLevel
    ): Pair<Vector3dc, Vector3dc> = prepareAerodynamics(physTransform, physProp, vel, omega, physShip, physLevel)
        .let { it.force to it.torque }

    internal fun computeBladeForce(
        physShip: PhysShip, physProp: PropData, physLevel: PhysLevel
    ): Pair<Vector3dc, Vector3dc> = prepareAerodynamics(
        physShip.transform, physProp, physShip.velocity, physShip.angularVelocity, physShip, physLevel
    ).let { it.force to it.torque }

    private fun prepareAerodynamics(
        transform: ShipTransform, prop: PropData, velocity: Vector3dc, angularVelocity: Vector3dc,
        ship: PhysShip, level: PhysLevel
    ): PropellerAerodynamics.PreparedRotor {
        val submersion = if (prop.submersion.isFinite()) prop.submersion.coerceIn(0.0, 1.0) else 0.0
        val airWind = (ship as VsiPhysShip).dragController?.getWindVector() ?: Vector3d()
        val waterFlow = prop.waterFlow?.takeIf { it.isFinite }
        val ambientVelocity = when (submersion) {
            0.0 -> airWind
            1.0 -> waterFlow ?: Vector3d()
            else -> {
                val blended = airWind.mul(1.0 - submersion, Vector3d())
                if (waterFlow != null) blended.fma(submersion, waterFlow) else blended
            }
        }
        val config = ClockworkConfig.SERVER.propeller
        val flow = PropellerAerodynamics.Flow(
            transform.shipToWorld, ship.centerOfMass, velocity, angularVelocity, ambientVelocity
        ) { y ->
            effectiveDensity(level.aerodynamicUtils.getAirDensityForY(y, dimensionId), submersion, config.underwaterForceMultiplier)
        }
        val estimatedAngle = (prop.bearingAngle + prop.bearingSpeed / 3.0 * ticksSinceLastUpdate) % 360.0
        // `brass` selects sail aerodynamics; item blades on a brass bearing still use the blade model.
        // The gameplay boost applies to both sail and blade-controller rotors.
        val forceMultiplier = config.forceMulPerSailInPropeller * config.sailPropellerForceMultiplier
        return PropellerAerodynamics.prepare(
            prop, flow, estimatedAngle, forceMultiplier,
            config.propellerMaxForce, config.propellerMaxTorque, spinTorqueEnabled = config.propellerSpinTorqueEnabled
        )
    }

    // Create's bearing speed is degrees per 20 Hz game tick; physics velocities are SI units.
    internal fun bearingSpeedToRadiansPerSecond(degreesPerTick: Double): Double =
        PropellerAerodynamics.bearingSpeedToRadiansPerSecond(degreesPerTick)

    private fun setDimension(dimID: DimensionId) {
        dimensionId = dimID
    }

    companion object {
        fun getOrCreate(ship: LoadedServerShip): PropellerController? {
            if (ship.getAttachment(PropellerController::class.java) == null) {
                val controller = PropellerController()
                controller.setDimension(ship.chunkClaimDimension)
                ship.setAttachment(controller)
            }
            return ship.getAttachment(PropellerController::class.java)
        }

        fun calculateBladePower(velocityTowardsPropellerDir: Double,
                                bladeRotationalSpeed: Double, bladeLength: Double, bladeAngle: Double, bladeWidth: Double): Double {
            // Magic balancing constants
            val b = 1.0
            val c = 4.0

            // Transform blade angle to usable range for powerCoefficient
            val a = ln(Mth.clamp(abs(bladeAngle), 0.0, 90.0) + 1)/2.3
            if (a == 0.0) return 0.0

            // TODO: Calculate speed of sound
            val airspeed = Mth.clamp(velocityTowardsPropellerDir, 0.0, 331.0)
            val advanceRatio = airspeed / (bladeRotationalSpeed * bladeLength)
            val powerCoefficient =  b * (a - 1 - advanceRatio/(a.pow(3.0) * c.pow(2.0)))
            val machPowerMultiplier = 1 - 1.0/(1+ exp((331 - airspeed) / 30.0))
            val power = powerCoefficient *
                    bladeRotationalSpeed.pow(3) *
                    (2 * bladeLength).pow(5) *
                    bladeWidth * 4 *
                    machPowerMultiplier

            return max(power, 0.0)
        }
    }
}
