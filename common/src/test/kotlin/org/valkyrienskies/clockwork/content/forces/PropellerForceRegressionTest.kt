package org.valkyrienskies.clockwork.content.forces

import com.fasterxml.jackson.databind.ObjectMapper
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import net.minecraft.SharedConstants
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.Bootstrap
import net.minecraft.server.level.ServerChunkCache
import net.minecraft.server.level.ServerLevel
import net.minecraft.tags.FluidTags
import net.minecraft.world.level.chunk.LevelChunk
import net.minecraft.world.level.chunk.LevelChunkSection
import net.minecraft.world.level.material.FluidState
import net.minecraft.world.phys.Vec3
import org.joml.Matrix3d
import org.joml.Matrix4d
import org.joml.Quaterniond
import org.joml.Vector3d
import org.joml.Vector3dc
import org.joml.Vector3i
import org.joml.Vector3ic
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.valkyrienskies.clockwork.ClockworkConfig
import org.valkyrienskies.clockwork.content.contraptions.propeller.PropellerSubmersion
import org.valkyrienskies.clockwork.content.contraptions.propeller.blades.BladeData
import org.valkyrienskies.clockwork.content.contraptions.propeller.data.PropCreateData
import org.valkyrienskies.clockwork.content.contraptions.propeller.data.PropData
import org.valkyrienskies.clockwork.content.contraptions.propeller.data.PropUpdateData
import org.valkyrienskies.core.api.ships.properties.ShipTransform
import org.valkyrienskies.core.api.world.PhysLevel
import org.valkyrienskies.core.internal.ships.VsiPhysShip
import kotlin.math.PI
import kotlin.math.abs

class PropellerForceRegressionTest {
    private val controller = PropellerController()
    private val rho = 1.225
    private val level = mockk<PhysLevel> {
        every { aerodynamicUtils.getAirDensityForY(any(), any()) } returns rho
        every { aerodynamicUtils.getAirTemperatureForY(any(), any()) } returns 288.15
    }
    private var savedMultiplier = 0.0
    private var savedSailMultiplier = 0.0
    private var savedUnderwaterMultiplier = 0.0
    private var savedMaxForce = 0.0
    private var savedMaxTorque = 0.0
    private var savedSpinTorqueEnabled = true

    @BeforeEach
    fun configureForces() {
        savedMultiplier = ClockworkConfig.SERVER.propeller.forceMulPerSailInPropeller
        savedSailMultiplier = ClockworkConfig.SERVER.propeller.sailPropellerForceMultiplier
        savedUnderwaterMultiplier = ClockworkConfig.SERVER.propeller.underwaterForceMultiplier
        savedMaxForce = ClockworkConfig.SERVER.propeller.propellerMaxForce
        savedMaxTorque = ClockworkConfig.SERVER.propeller.propellerMaxTorque
        savedSpinTorqueEnabled = ClockworkConfig.SERVER.propeller.propellerSpinTorqueEnabled
        ClockworkConfig.SERVER.propeller.forceMulPerSailInPropeller = 12.0
        ClockworkConfig.SERVER.propeller.sailPropellerForceMultiplier = 1.0
        ClockworkConfig.SERVER.propeller.underwaterForceMultiplier = ClockworkConfig.Propeller().underwaterForceMultiplier
        ClockworkConfig.SERVER.propeller.propellerSpinTorqueEnabled = true
        // Check the equations below the limits; coupled force/moment limiting is tested separately.
        ClockworkConfig.SERVER.propeller.propellerMaxForce = 1e12
        ClockworkConfig.SERVER.propeller.propellerMaxTorque = 1e12
    }

    @AfterEach
    fun restoreConfig() {
        ClockworkConfig.SERVER.propeller.forceMulPerSailInPropeller = savedMultiplier
        ClockworkConfig.SERVER.propeller.sailPropellerForceMultiplier = savedSailMultiplier
        ClockworkConfig.SERVER.propeller.underwaterForceMultiplier = savedUnderwaterMultiplier
        ClockworkConfig.SERVER.propeller.propellerMaxForce = savedMaxForce
        ClockworkConfig.SERVER.propeller.propellerMaxTorque = savedMaxTorque
        ClockworkConfig.SERVER.propeller.propellerSpinTorqueEnabled = savedSpinTorqueEnabled
    }

    @Test
    fun `bearing speed conversion preserves sign and uses seconds`() {
        assertEquals(2.0 * PI, controller.bearingSpeedToRadiansPerSecond(18.0), 1e-12)
        assertEquals(-256.0 * 2.0 * PI / 60.0, controller.bearingSpeedToRadiansPerSecond(-76.8), 1e-12)
        assertEquals(0.0, controller.bearingSpeedToRadiansPerSecond(0.0), 0.0)
    }

    @Test
    fun `both rotor models blend local air density with sea-level water density`() {
        val physicsShip = ship()
        val multiplier = ClockworkConfig.SERVER.propeller.underwaterForceMultiplier
        assertEquals(6.0, multiplier)
        for (sails in listOf(false, true)) {
            every { level.aerodynamicUtils.getAirDensityForY(any(), any()) } returns rho
            val (airForce, airTorque) = forces(propeller(sails), physicsShip)
            assertTrue(airForce.length() > 0.0 && airTorque.length() > 0.0)

            for (airDensity in listOf(rho, 0.5, 0.0)) {
                every { level.aerodynamicUtils.getAirDensityForY(any(), any()) } returns airDensity
                for (submersion in listOf(0.0, 0.5, 1.0)) {
                    val scale = (1.0 - submersion) * airDensity / rho + submersion * multiplier
                    val (force, torque) = forces(propeller(sails, submersion = submersion), physicsShip)
                    assertVectorEquals(Vector3d(airForce).mul(scale), force)
                    assertVectorEquals(Vector3d(airTorque).mul(scale), torque)
                }
            }
        }
    }

    @Test
    fun `wind and current blend by submersion and preserve relative motion`() {
        ClockworkConfig.SERVER.propeller.underwaterForceMultiplier = 1.0
        val wind = Vector3d(4.0, -2.0, 1.0)
        val current = Vector3d(-1.0, 2.0, 0.5)
        val velocity = Vector3d(0.25, -1.0, 3.0)
        val drift = Vector3d(2.0, -3.0, 4.0)
        val physicsShip = ship(velocity, wind)
        val driftingShip = ship(Vector3d(velocity).add(drift), Vector3d(wind).add(drift))
        for (sails in listOf(false, true)) for (submersion in listOf(0.5, 1.0)) {
            val ambient = Vector3d(wind).lerp(current, submersion)
            val expected = forces(propeller(sails), ship(velocity, ambient))
            val actual = forces(propeller(sails, submersion = submersion, waterFlow = current), physicsShip)
            val drifting = forces(propeller(sails, submersion = submersion, waterFlow = Vector3d(current).add(drift)), driftingShip)
            assertVectorEquals(expected.first, actual.first)
            assertVectorEquals(expected.second, actual.second)
            assertVectorEquals(actual.first, drifting.first)
            assertVectorEquals(actual.second, drifting.second)
        }
        assertEquals(Vector3d(4.0, -2.0, 1.0), wind)
        assertEquals(Vector3d(-1.0, 2.0, 0.5), current)
    }

    @Test
    fun `stopped rotors exert passive drag proportional to water density`() {
        val velocity = Vector3d(0.0, 0.0, 8.0)
        val physicsShip = ship(velocity = velocity)
        for (sails in listOf(false, true)) {
            val air = forces(propeller(sails, rpm = 0.0), physicsShip)
            val water = forces(propeller(sails, rpm = 0.0, submersion = 1.0), physicsShip)
            assertTrue(water.first.dot(velocity) < 0.0)
            assertVectorEquals(Vector3d(air.first).mul(6.0), water.first)
            assertVectorEquals(Vector3d(air.second).mul(6.0), water.second)
        }
    }

    @Test
    fun `fully submerged rotors ignore invalid air readings and treat nonfinite current as still water`() {
        val velocity = Vector3d(0.0, 0.0, 8.0)
        val expected = forces(propeller(false, submersion = 1.0), ship(velocity))
        every { level.aerodynamicUtils.getAirDensityForY(any(), any()) } returns Double.NaN
        val actual = forces(propeller(false, submersion = 1.0, waterFlow = Vector3d(Double.NaN)),
            ship(velocity, wind = Vector3d(Double.NaN)))
        assertTrue(expected.first.length() > 0.0)
        assertEquals(expected, actual)
    }

    @Test
    fun `disabled or invalid water density preserves exact dry loads and the remaining air contribution`() {
        val wind = Vector3d(0.25, 1.0, -0.5)
        val physicsShip = ship(velocity = Vector3d(-0.5, 0.25, 1.0), wind = wind)
        val air = PropellerAerodynamics.Flow(physicsShip.transform.shipToWorld, physicsShip.centerOfMass,
            physicsShip.velocity, physicsShip.angularVelocity, wind) { rho }
        for (sails in listOf(false, true)) {
            val expected = PropellerAerodynamics.prepare(propeller(sails), air, 0.0, 12.0, 1e12, 1e12)
            for (gain in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
                ClockworkConfig.SERVER.propeller.underwaterForceMultiplier = gain
                val dry = forces(propeller(sails, submersion = 0.0, waterFlow = Vector3d(9.0)), physicsShip)
                assertEquals(expected.force, dry.first)
                assertEquals(expected.torque, dry.second)
                val half = forces(propeller(sails, submersion = 0.5, waterFlow = wind), physicsShip)
                assertVectorEquals(Vector3d(expected.force).mul(0.5), half.first)
                assertVectorEquals(Vector3d(expected.torque).mul(0.5), half.second)
                val submerged = forces(propeller(sails, submersion = 1.0), physicsShip)
                assertVectorEquals(Vector3d(), submerged.first)
                assertVectorEquals(Vector3d(), submerged.second)
            }
        }
    }

    @Test
    fun `saved rotors default to air and queued updates replace both water fields`() {
        val saved = ObjectMapper().readValue("""{"bearingSpeed":18.0}""", PropData::class.java)
        assertEquals(0.0, saved.submersion)
        assertNull(saved.waterFlow)

        val current = Vector3d(0.0, 0.0, -1.0)
        val id = controller.createApplier(PropCreateData(Vector3i(), Vector3d(0.0, 1.0, 0.0), 0.0, 18.0,
            emptyList(), false, true, false, submersion = 2.0, waterFlow = current))
        controller.pollChanges()
        val data = controller.appliers.getValue(id)
        assertEquals(1.0, data.submersion)
        assertEquals(current, data.waterFlow)
        val update = PropUpdateData(18.0, 0.0, false, true, emptyList(), submersion = 0.25)
        controller.updateApplier(id, update)
        controller.pollChanges()
        assertEquals(0.25, data.submersion)
        assertNull(data.waterFlow)
        for (invalid in listOf(-1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            data.updateData(update.copy(submersion = invalid))
            assertEquals(0.0, data.submersion)
        }
    }

    @Test
    fun `tilted disc samples partial surface immersion and weights only the submerged currents`() {
        SharedConstants.tryDetectVersion()
        Bootstrap.bootStrap()
        val water = mockk<FluidState> {
            every { `is`(FluidTags.WATER) } returns true
            every { getHeight(any(), any()) } returns 0.75f
            every { getFlow(any(), any()) } answers {
                if (secondArg<BlockPos>().y == 15) Vec3(0.0, 0.0, 1.0) else Vec3(1.0, 0.0, 0.0)
            }
        }
        val wet = mockk<LevelChunkSection> {
            every { hasOnlyAir() } returns false
            every { getFluidState(any(), any(), any()) } returns water
        }
        val dry = mockk<LevelChunkSection> { every { hasOnlyAir() } returns true }
        val chunk = mockk<LevelChunk> { every { sections } returns arrayOf(wet, dry) }
        val chunks = mockk<ServerChunkCache> { every { getChunkNow(0, 0) } returns chunk }
        var time = 1L
        val world = mockk<ServerLevel> {
            every { gameTime } answers { time }
            every { minBuildHeight } returns 0
            every { maxBuildHeight } returns 32
            every { getSectionIndex(any()) } answers { firstArg<Int>() shr 4 }
        }
        val sampler = PropellerSubmersion(world, chunks)
        val pos = BlockPos(100, 0, 100)
        val tilt = Quaterniond().rotateX(PI / 2.0)
        // The copter pivot puts the hub at y = 15.625, halfway through the surface band.
        val shipToWorld = Matrix4d().translation(-92.0, 15.0875, -93.0)
        assertTrue(sampler.shouldSample(pos))
        sampler.sample(pos, Direction.UP, tilt, 4.0, shipToWorld)
        assertFalse(sampler.shouldSample(pos))
        assertEquals(0.5, sampler.submersion, 1e-12)
        val firstCurrent = sampler.waterFlow!!
        assertVectorEquals(Vector3d(2.0 / 3.0, 0.0, 1.0 / 3.0), firstCurrent)
        verify(exactly = 1) { chunks.getChunkNow(0, 0) }
        verify(exactly = 3) { water.getHeight(any(), any()) }
        verify(exactly = 6) { water.getFlow(any(), any()) }

        time = 2L
        assertTrue(sampler.shouldSample(pos))
        every { water.getFlow(any(), any()) } returns Vec3.ZERO
        sampler.sample(pos, Direction.UP, tilt, 0.25, shipToWorld)
        assertEquals(0.5, sampler.submersion, 1e-12)
        assertNull(sampler.waterFlow)
        assertVectorEquals(Vector3d(2.0 / 3.0, 0.0, 1.0 / 3.0), firstCurrent)
        verify(exactly = 4) { water.getHeight(any(), any()) }
        time = 3L
        assertFalse(sampler.shouldSample(pos))
        time = 4L
        assertTrue(sampler.shouldSample(pos))
        every { chunks.getChunkNow(0, 0) } returns null
        sampler.sample(pos, Direction.UP, tilt, 4.0, shipToWorld)
        assertEquals(0.0, sampler.submersion)
        assertNull(sampler.waterFlow)
    }

    @Test
    fun `default tuning rewards higher RPM beyond the old force ceiling`() {
        val defaults = ClockworkConfig.Propeller()
        ClockworkConfig.SERVER.propeller.forceMulPerSailInPropeller = defaults.forceMulPerSailInPropeller
        ClockworkConfig.SERVER.propeller.sailPropellerForceMultiplier = defaults.sailPropellerForceMultiplier
        ClockworkConfig.SERVER.propeller.propellerMaxForce = defaults.propellerMaxForce
        ClockworkConfig.SERVER.propeller.propellerMaxTorque = defaults.propellerMaxTorque
        for (sails in listOf(false, true)) {
            fun at(rpm: Double) = forces(PropData(
                Vector3i(), Vector3d(0.0, 0.0, 1.0), 0.0, rpm * 0.3,
                (1..2).flatMap { r -> listOf(Vector3i(r, 0, 0), Vector3i(-r, 0, 0), Vector3i(0, r, 0), Vector3i(0, -r, 0)) },
                false, true, sails, List(4) { BladeData(false, -12.0, 4.0) }
            ).apply { currentBladePitch = Math.toRadians(4.0) }, ship())
            val low = at(64.0)
            val medium = at(128.0)
            val high = at(256.0)
            assertTrue(low.first.z() > 20000.0, "A modest rotor should produce useful low-RPM thrust")
            assertTrue(high.first.z() > 200000.0, "High RPM must not flatten at the old global cap")
            assertVectorEquals(Vector3d(low.first).mul(4.0), medium.first)
            assertVectorEquals(Vector3d(medium.first).mul(4.0), high.first)
            assertVectorEquals(Vector3d(low.second).mul(16.0), high.second)
        }
    }

    @Test
    fun `propeller boost scales force and moment in moving air without changing blades or collective`() {
        val physicsShip = ship(velocity = Vector3d(0.04, -0.03, 0.06),
            wind = Vector3d(-0.01, 0.015, 0.02), omega = Vector3d(0.003, -0.008, 0.002))
        for (sails in listOf(true, false)) for (rpm in listOf(-64.0, 64.0, 128.0)) {
            val baseProp = propeller(sails, rpm, position = Vector3i(3, -2, 1))
            val boostedProp = propeller(sails, rpm, position = Vector3i(3, -2, 1))
            ClockworkConfig.SERVER.propeller.sailPropellerForceMultiplier = 1.0
            val base = forces(baseProp, physicsShip)
            ClockworkConfig.SERVER.propeller.sailPropellerForceMultiplier = 4.0
            val boosted = forces(boostedProp, physicsShip)
            val gain = 4.0
            assertTrue(base.first.z() * rpm > 0.0 && base.second.length() > 0.0,
                "Expected propulsive flow for sails=$sails RPM=$rpm, got $base")
            assertVectorEquals(Vector3d(base.first).mul(gain), boosted.first)
            assertVectorEquals(Vector3d(base.second).mul(gain), boosted.second)
            assertEquals(baseProp.currentBladePitch, boostedProp.currentBladePitch, 0.0)
        }
    }

    @Test
    fun `default radius three sail cross matches previous full RPM thrust at half RPM`() {
        val defaults = ClockworkConfig.Propeller()
        ClockworkConfig.SERVER.propeller.forceMulPerSailInPropeller = defaults.forceMulPerSailInPropeller
        fun cross(rpm: Double) = PropData(
            Vector3i(), Vector3d(0.0, 0.0, 1.0), 0.0, rpm * 0.3,
            (1..3).flatMap { r -> listOf(Vector3i(r, 0, 0), Vector3i(-r, 0, 0), Vector3i(0, r, 0), Vector3i(0, -r, 0)) },
            false, true, true, emptyList()
        ).apply { currentBladePitch = Math.toRadians(4.0) }
        val previous = forces(cross(256.0), ship())
        ClockworkConfig.SERVER.propeller.sailPropellerForceMultiplier = defaults.sailPropellerForceMultiplier
        val boosted = forces(cross(128.0), ship())
        assertTrue(previous.first.z() > 0.0)
        assertVectorEquals(previous.first, boosted.first)
        assertVectorEquals(previous.second, boosted.second)
    }

    @Test
    fun `disabled or invalid boost gives finite zero forces for every propeller`() {
        val physicsShip = ship()
        for (sails in listOf(true, false)) {
            ClockworkConfig.SERVER.propeller.sailPropellerForceMultiplier = 1.0
            val base = forces(propeller(sails), physicsShip)
            assertTrue(base.first.length() > 0.0)
            for (gain in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
                ClockworkConfig.SERVER.propeller.sailPropellerForceMultiplier = gain
                val boosted = forces(propeller(sails), physicsShip)
                assertVectorEquals(Vector3d(), boosted.first)
                assertVectorEquals(Vector3d(), boosted.second)
            }
        }
    }

    @Test
    fun `sail boost remains subject to the coupled force and torque limits`() {
        ClockworkConfig.SERVER.propeller.sailPropellerForceMultiplier = 4.0
        val physicsShip = ship()
        val raw = forces(propeller(true), physicsShip)
        ClockworkConfig.SERVER.propeller.propellerMaxForce = raw.first.length() / 2.0
        ClockworkConfig.SERVER.propeller.propellerMaxTorque = raw.second.length() / 4.0
        val limited = forces(propeller(true), physicsShip)
        assertVectorEquals(Vector3d(raw.first).mul(0.25), limited.first)
        assertVectorEquals(Vector3d(raw.second).mul(0.25), limited.second)
    }

    @Test
    fun `sail static thrust uses one revolution per second at sixty RPM`() {
        val prop = propeller(sails = true, rpm = 60.0)
        val speedBefore = prop.bearingSpeed
        val force = forces(prop, ship()).first
        // Unit-radius sail: U = 2*pi m/s, q = rho*U^2/2, CL = 2*pi*4 degrees.
        val liftCoefficient = 2.0 * PI * prop.currentBladePitch
        val expected = 0.5 * rho * (2.0 * PI) * (2.0 * PI) * liftCoefficient * 12.0
        assertEquals(expected, force.z(), 1e-8)
        assertEquals(speedBefore, prop.bearingSpeed, 0.0, "Animation speed must remain degrees per tick")
    }

    @Test
    fun `blade static thrust uses SI tip speed`() {
        val prop = propeller(sails = false, rpm = 60.0, pitch = -4.0)
        val force = forces(prop, ship()).first
        // Integrating q(r) along a unit-radius, constant-chord blade gives one third of q(tip).
        val tipPressure = 0.5 * rho * 4.0 * PI * PI
        val liftCoefficient = 2.0 * PI * Math.toRadians(4.0)
        assertEquals(tipPressure / 3.0 * 0.25 * liftCoefficient * 12.0, force.z(), 1e-8)
    }

    @Test
    fun `both propeller models reverse static thrust with rotation`() {
        for (sails in listOf(true, false)) {
            for (rpm in listOf(20.0, 60.0, 256.0)) {
                val forward = forces(propeller(sails, rpm), ship()).first
                val reverse = forces(propeller(sails, -rpm), ship()).first
                assertTrue(forward.z() > 0.0)
                assertVectorEquals(Vector3d(forward).negate(), reverse)
            }
        }
    }

    @Test
    fun `blade pitch reverses thrust in either rotation direction`() {
        for (rpm in listOf(-60.0, 60.0)) {
            val positivePitch = forces(propeller(false, rpm, pitch = -15.0), ship()).first
            val negativePitch = forces(propeller(false, rpm, pitch = 15.0), ship()).first
            assertTrue(positivePitch.length() > 0.0)
            assertEquals(-positivePitch.z(), negativePitch.z(), 1e-8)
            // Profile drag opposes the same rotation for either pitch.
            assertEquals(positivePitch.x(), negativePitch.x(), 1e-8)
            assertEquals(positivePitch.y(), negativePitch.y(), 1e-8)
        }
    }

    @Test
    fun `zero pitch resists axial motion for both rotation directions`() {
        for (speed in listOf(-100.0, -20.0, 20.0, 100.0)) {
            for (rpm in listOf(20.0, 256.0)) {
                val movingShip = ship(velocity = Vector3d(0.0, 0.0, speed))
                val forward = forces(propeller(false, rpm, pitch = 0.0), movingShip).first
                val reverse = forces(propeller(false, -rpm, pitch = 0.0), movingShip).first
                assertTrue(forward.z() * speed < 0.0, "Zero-pitch force must oppose motion")
                assertEquals(forward.z(), reverse.z(), 1e-8)
            }
        }
    }

    @Test
    fun `co-moving air and ship give the same forces as still air`() {
        val drift = Vector3d(4.0, -3.0, 10.0)
        for (sails in listOf(true, false)) {
            for (rpm in listOf(-60.0, 60.0)) {
                val still = forces(propeller(sails, rpm), ship())
                val drifting = forces(propeller(sails, rpm), ship(velocity = drift, wind = drift))
                assertVectorEquals(still.first, drifting.first)
                assertVectorEquals(still.second, drifting.second)
            }
        }
        assertVectorEquals(Vector3d(4.0, -3.0, 10.0), drift)
    }

    @Test
    fun `adding the same velocity to ship and wind preserves forces in nonzero airflow`() {
        val velocity = Vector3d(1.0, -2.0, 3.0)
        val wind = Vector3d(-4.0, 2.0, -1.0)
        val boost = Vector3d(7.0, 9.0, 11.0)
        val omega = Vector3d(0.2, -0.5, 0.3)
        for (sails in listOf(true, false)) {
            for (rpm in listOf(-60.0, 60.0)) {
                val base = forces(propeller(sails, rpm), ship(velocity = velocity, wind = wind, omega = omega))
                val boosted = forces(propeller(sails, rpm), ship(
                    velocity = Vector3d(velocity).add(boost), wind = Vector3d(wind).add(boost), omega = omega
                ))
                assertVectorEquals(base.first, boosted.first)
                assertVectorEquals(base.second, boosted.second)
            }
        }
    }

    @Test
    fun `blade force rotates with the entire world frame`() {
        val rotations = listOf(Quaterniond().rotateY(PI / 2.0), Quaterniond().rotateXYZ(0.4, -0.7, 1.1))
        val velocity = Vector3d(1.0, -2.0, 3.0)
        val wind = Vector3d(-0.5, 1.0, -2.0)
        val omega = Vector3d(0.3, -0.8, 0.2)
        for (scale in listOf(1.0, 2.0)) {
            for (rotation in rotations) {
                val base = forces(propeller(false, position = Vector3i(3, -2, 1)), ship(
                    velocity = velocity, wind = wind, omega = omega, scale = scale
                )).first
                val rotated = forces(propeller(false, position = Vector3i(3, -2, 1)), ship(
                    velocity = rotation.transform(velocity, Vector3d()),
                    wind = rotation.transform(wind, Vector3d()),
                    omega = rotation.transform(omega, Vector3d()), rotation = rotation, scale = scale
                )).first
                assertVectorEquals(rotation.transform(base, Vector3d()), rotated)
            }
        }
    }

    @Test
    fun `uniform scaling applies to area speed and moment arm`() {
        for (sails in listOf(true, false)) {
            val base = forces(propeller(sails), ship())
            val scaled = forces(propeller(sails), ship(scale = 2.0))
            assertVectorEquals(Vector3d(base.first).mul(16.0), scaled.first)
            assertVectorEquals(Vector3d(base.second).mul(32.0), scaled.second)
        }
    }

    @Test
    fun `blade force is independent of shipyard origin`() {
        val omega = Vector3d(0.0, 0.5, 0.0)
        val base = forces(propeller(false, position = Vector3i(2, 0, 0)), ship(omega = omega)).first
        val translated = forces(propeller(false, position = Vector3i(10002, 20000, 30000)), ship(
            omega = omega, com = Vector3d(10000.5, 20000.5, 30000.5)
        )).first
        assertVectorEquals(base, translated)
    }

    @Test
    fun `sail torque is the moment of the fully scaled force in both directions`() {
        val rotation = Quaterniond().rotateXYZ(0.4, -0.7, 1.1)
        val rotorAngle = 37.0
        val leverArm = rotation.transform(Vector3d(1.0, 0.0, 0.0).rotateZ(Math.toRadians(rotorAngle)).add(0.0, 0.0, 1.0))
        for (multiplier in listOf(0.0, 1.0, 12.0)) {
            ClockworkConfig.SERVER.propeller.forceMulPerSailInPropeller = multiplier
            for (rpm in listOf(-60.0, 60.0)) {
                val prop = propeller(true, rpm).apply { bearingAngle = rotorAngle }
                val (force, torque) = forces(prop, ship(rotation = rotation))
                assertVectorEquals(leverArm.cross(force, Vector3d()), torque)
                if (multiplier == 0.0) {
                    assertVectorEquals(Vector3d(), force)
                    assertVectorEquals(Vector3d(), torque)
                } else {
                    assertTrue(force.length() > 0.0)
                    assertTrue(torque.length() > 0.0)
                }
            }
        }
    }

    @Test
    fun `stopped rotors produce finite zero force and torque`() {
        for (sails in listOf(true, false)) {
            val (force, torque) = forces(propeller(sails, rpm = 0.0), ship())
            assertTrue(force.isFinite && torque.isFinite)
            assertVectorEquals(Vector3d(), force)
            assertVectorEquals(Vector3d(), torque)
        }
    }

    @Test
    fun `controller combines multiple rotors and rotates inertia before braking the ship`() {
        ClockworkConfig.SERVER.propeller.forceMulPerSailInPropeller = 240.0
        ClockworkConfig.SERVER.propeller.sailPropellerForceMultiplier = 4.0
        ClockworkConfig.SERVER.propeller.propellerMaxForce = 0.0
        ClockworkConfig.SERVER.propeller.propellerMaxTorque = 0.0
        val inertia = Matrix3d().scaling(20000.0, 40000.0, 80000.0)
        fun tick(rotation: Quaterniond): Pair<Vector3dc, Vector3dc> {
            val velocity = rotation.transform(Vector3d(10.0, -20.0, 100.0))
            val omega = rotation.transform(Vector3d(1.0, 2.0, -3.0))
            val physicsShip = ship(velocity = velocity, omega = omega, rotation = rotation)
            every { physicsShip.momentOfInertia } returns inertia
            val force = Vector3d()
            val torque = Vector3d()
            every { physicsShip.applyWorldForceToBodyPos(any(), any()) } answers { force.set(firstArg<Vector3dc>()); Unit }
            every { physicsShip.applyWorldTorque(any()) } answers { torque.set(firstArg<Vector3dc>()); Unit }
            val tickingController = PropellerController()
            for (index in 0..1) tickingController.appliers[index] = PropData(
                Vector3i(index * 6 - 3, 0, 0), Vector3d(0.0, 0.0, 1.0), 0.0, 0.0,
                (1..3).flatMap { r -> listOf(Vector3i(r, 0, 0), Vector3i(-r, 0, 0), Vector3i(0, r, 0), Vector3i(0, -r, 0)) },
                false, true, true, emptyList()
            )
            tickingController.physTick(physicsShip, level)
            verify(exactly = 1) { physicsShip.applyWorldForceToBodyPos(any(), match { it.lengthSquared() == 0.0 }) }
            verify(exactly = 1) { physicsShip.applyWorldTorque(any()) }
            assertTrue(force.length() > 0.0)
            val r = Matrix3d().rotation(rotation)
            val worldInertia = Matrix3d(r).mul(inertia).mul(r.transpose(Matrix3d()))
            val nextV = Vector3d(velocity).add(Vector3d(force).mul(1.0 / 60 / physicsShip.mass))
            val nextW = Vector3d(omega).add(Matrix3d(worldInertia).invert().transform(torque, Vector3d()).mul(1.0 / 60))
            fun energy(v: Vector3dc, w: Vector3dc) = physicsShip.mass * v.lengthSquared() + w.dot(worldInertia.transform(w, Vector3d()))
            assertTrue(energy(nextV, nextW) < energy(velocity, omega))
            return force to torque
        }
        val rotation = Quaterniond().rotateXYZ(.7, -.5, .3)
        val base = tick(Quaterniond())
        val rotated = tick(rotation)
        assertVectorEquals(rotation.transform(base.first, Vector3d()), rotated.first)
        assertVectorEquals(rotation.transform(base.second, Vector3d()), rotated.second)
    }

    @Test
    fun `physics tick applies the solved force and moment at the center of mass`() {
        for (sails in listOf(true, false)) for (submersion in listOf(0.0, 1.0)) {
            val physicsShip = ship()
            val flow = PropellerAerodynamics.Flow(physicsShip.transform.shipToWorld, physicsShip.centerOfMass,
                physicsShip.velocity, physicsShip.angularVelocity, Vector3d()) { if (submersion == 1.0) rho * 6.0 else rho }
            val prepared = PropellerAerodynamics.prepare(propeller(sails), flow, 0.0, 12.0, 1e12, 1e12)
            val expected = PropellerImpulseSolver.solve(listOf(prepared), physicsShip.mass, physicsShip.momentOfInertia)
            val tickingController = PropellerController()
            tickingController.appliers[0] = propeller(sails, submersion = submersion)
            tickingController.physTick(physicsShip, level)
            verify(exactly = 1) { physicsShip.applyWorldForceToBodyPos(
                match { it.distance(expected.first) < 1e-8 }, match { it.lengthSquared() == 0.0 }
            ) }
            verify(exactly = 1) { physicsShip.applyWorldTorque(match { it.distance(expected.second) < 1e-8 }) }
            verify(exactly = 0) { physicsShip.applyWorldForceToModelPos(any(), any()) }
        }
    }

    @Test
    fun `spin torque toggle removes driven shaft moment from raw loads only`() {
        for (sails in listOf(false, true)) {
            val physicsShip = ship()
            ClockworkConfig.SERVER.propeller.propellerSpinTorqueEnabled = true
            val enabled = forces(propeller(sails), physicsShip)
            assertTrue(abs(enabled.second.z()) > 1e-6, "A spinning rotor should produce shaft reaction")
            assertTrue(Vector3d(enabled.second.x(), enabled.second.y(), 0.0).length() > 1e-6,
                "An unbalanced rotor should produce off-axis torque")

            ClockworkConfig.SERVER.propeller.propellerSpinTorqueEnabled = false
            val disabled = forces(propeller(sails), physicsShip)
            assertVectorEquals(enabled.first, disabled.first)
            assertVectorEquals(Vector3d(enabled.second.x(), enabled.second.y(), 0.0), disabled.second)
        }
    }

    @Test
    fun `spin setting enters the coupled solve without projecting other rotors moments`() {
        // Nonparallel axes catch both crossed-axis torque loss and order-dependent projections.
        for (sails in listOf(false, true)) for (enabled in listOf(false, true))
            for (tilt in listOf(PI / 2.0, 0.73)) {
            ClockworkConfig.SERVER.propeller.propellerSpinTorqueEnabled = enabled
            ClockworkConfig.SERVER.propeller.propellerMaxForce = 0.0
            ClockworkConfig.SERVER.propeller.propellerMaxTorque = 0.0
            val rotation = Quaterniond().rotateXYZ(.4, -.2, .3)
            val physicsShip = ship(rotation = rotation, velocity = Vector3d(3.0, -2.0, 5.0),
                omega = Vector3d(.4, -.3, .2))
            val inertia = Matrix3d().scaling(20000.0, 40000.0, 80000.0)
            every { physicsShip.momentOfInertia } returns inertia
            fun props() = listOf(
                propeller(sails, rpm = 128.0, position = Vector3i(-2, 3, 0)),
                propeller(sails, rpm = -64.0, position = Vector3i(3, -2, 1)).apply {
                    bearingTiltQuat = Quaterniond().rotateY(tilt)
                }
            )
            val flow = PropellerAerodynamics.Flow(physicsShip.transform.shipToWorld, physicsShip.centerOfMass,
                physicsShip.velocity, physicsShip.angularVelocity, Vector3d()) { rho }
            val prepared = props().map {
                PropellerAerodynamics.prepare(it, flow, 0.0, 12.0, 0.0, 0.0, spinTorqueEnabled = enabled)
            }
            val r = Matrix3d().rotation(rotation)
            val worldInertia = Matrix3d(r).mul(inertia).mul(r.transpose(Matrix3d()))
            val expected = PropellerImpulseSolver.solve(prepared, physicsShip.mass, worldInertia)
            assertTrue(abs(expected.second.dot(prepared[0].axis)) > 1e-4,
                "Fixture must retain torque along the first shaft, including other rotors' moments")
            assertTrue(abs(expected.second.dot(prepared[1].axis)) > 1e-4)
            for (reverse in listOf(false, true)) {
                val appliedForce = Vector3d()
                val appliedTorque = Vector3d()
                every { physicsShip.applyWorldForceToBodyPos(any(), any()) } answers {
                    appliedForce.set(firstArg<Vector3dc>()); Unit
                }
                every { physicsShip.applyWorldTorque(any()) } answers {
                    appliedTorque.set(firstArg<Vector3dc>()); Unit
                }
                val tickingController = PropellerController()
                val ordered = props().let { if (reverse) it.reversed() else it }
                ordered.forEachIndexed { index, prop -> tickingController.appliers[index] = prop }
                tickingController.physTick(physicsShip, level)
                assertVectorEquals(expected.first, appliedForce)
                assertVectorEquals(expected.second, appliedTorque)
            }
        }
    }

    private fun propeller(
        sails: Boolean, rpm: Double = 60.0, pitch: Double = -15.0, position: Vector3ic = Vector3i(),
        submersion: Double = 0.0, waterFlow: Vector3dc? = null
    ) = PropData(
        position, Vector3d(0.0, 0.0, 1.0), 0.0, rpm * 0.3,
        listOf(Vector3i(1, 0, 0)), false, true, sails, listOf(BladeData(false, pitch, 1.0)), submersion, waterFlow
    ).apply {
        // Start collective pitch at its static target to isolate each force invariant.
        currentBladePitch = Math.toRadians(4.0).toFloat().toDouble()
    }

    private fun ship(
        velocity: Vector3dc = Vector3d(), wind: Vector3dc = Vector3d(), omega: Vector3dc = Vector3d(),
        rotation: Quaterniond = Quaterniond(), scale: Double = 1.0,
        com: Vector3dc = Vector3d(0.5, 0.5, 0.5)
    ): VsiPhysShip {
        val worldCom = Vector3d(20.0, 64.0, -10.0)
        val matrix = Matrix4d().translation(worldCom).rotate(rotation).scale(scale)
            .translate(Vector3d(com).negate())
        val transform = mockk<ShipTransform> {
            every { shipToWorld } returns matrix
            every { shipToWorldRotation } returns rotation
            every { positionInWorld } returns worldCom
            every { positionInShip } returns com
        }
        return mockk(relaxed = true) {
            every { this@mockk.transform } returns transform
            every { this@mockk.velocity } returns velocity
            every { angularVelocity } returns omega
            every { this@mockk.omega } returns omega
            every { centerOfMass } returns com
            every { mass } returns 10000.0
            every { momentOfInertia } returns Matrix3d().scale(40000.0)
            every { dragController!!.getWindVector() } returns wind
        }
    }

    private fun forces(prop: PropData, ship: VsiPhysShip): Pair<Vector3dc, Vector3dc> =
        if (prop.brass) controller.computeForce(ship.transform, prop, ship.velocity, ship.omega, ship, level)
        else controller.computeBladeForce(ship, prop, level)

    private fun assertVectorEquals(expected: Vector3dc, actual: Vector3dc) {
        val tolerance = 1e-8 * maxOf(1.0, expected.length())
        assertTrue(expected.distance(actual) <= tolerance, "Expected $expected, got $actual")
    }
}
