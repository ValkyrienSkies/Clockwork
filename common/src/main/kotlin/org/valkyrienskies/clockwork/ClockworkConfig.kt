package org.valkyrienskies.clockwork

import org.valkyrienskies.clockwork.util.gui.DuctUnits
import org.valkyrienskies.clockwork.util.kelvin.KelvinSolverType
import org.valkyrienskies.core.internal.config.ConfigCategory
import org.valkyrienskies.core.internal.config.ConfigEntry

object ClockworkConfig {
    @JvmField
    val CLIENT = Client()

    @JvmField
    val SERVER = Server()

    @JvmField
    val KELVIN = Kelvin()

    class Client {
        @ConfigCategory(title = "Debug")
        val debug = ClientDebug()

        @ConfigCategory(title = "Ducts")
        val ducts = ClientDucts()

        @ConfigCategory(title = "Gravitron")
        val gravitron = ClientGravitron()
    }

    class Server {
        @ConfigCategory(title = "General")
        val general = General()

        @ConfigCategory(title = "Air Compressor")
        val airCompressor = AirCompressor()

        @ConfigCategory(title = "balloons")
        val balloons = Balloons()

        @ConfigCategory(title = "Clampotron")
        val clampotron = Clampotron()

        @ConfigCategory(title = "Collision Sounds")
        val collisionSounds = CollisionSounds()

        @ConfigCategory(title = "Ducts")
        val ducts = Ducts()

        @ConfigCategory(title = "Encased Fan")
        val encasedFan = EncasedFan()

        @ConfigCategory(title = "Extendon")
        val extendon = Extendon()

        @ConfigCategory(title = "Flap Bearing")
        val flapBearing = FlapBearing()

        @ConfigCategory(title = "Gas Engine")
        val gasEngine = GasEngine()

        @ConfigCategory(title = "Gas Exhaust")
        val gasExhaust = GasExhaust()

        @ConfigCategory(title = "Gas Heater")
        val gasHeater = GasHeater()

        @ConfigCategory(title = "Gas Thruster")
        val gasThruster = GasThruster()

        @ConfigCategory(title = "Gimbal Bearing")
        val gimbal = Gimbal()

        @ConfigCategory(title = "Gravitron")
        val gravitron = Gravitron()

        @ConfigCategory(title = "Harpoon")
        val harpoon = Harpoon()

        @ConfigCategory(title = "Siphon Harpoon")
        val siphonHarpoon = SiphonHarpoon()

        @ConfigCategory(title = "Heat Exchanger")
        val heatExchanger = HeatExchanger()

        @ConfigCategory(title = "Kelvin")
        val kelvin = Kelvin()

        @ConfigCategory(title = "Magnet")
        val magnet = Magnet()

        @ConfigCategory(title = "Meteor")
        val meteor = Meteor()

        @ConfigCategory(title = "Physics Bearing")
        val physicsBearing = PhysicsBearing()

        @ConfigCategory(title = "Propeller")
        val propeller = Propeller()

        @ConfigCategory(title = "Radiator")
        val radiator = Radiator()

        @ConfigCategory(title = "Reaction Wheel")
        val reactionWheel = ReactionWheel()

        @ConfigCategory(title = "Sugar Rocket")
        val sugarRocket = SugarRocket()

        @ConfigCategory(title = "Universal Joint")
        val universalJoint = UniversalJoint()

        @ConfigCategory(title = "Wanderlite")
        val wanderlite = Wanderlite()

        @ConfigCategory(title = "Wanderlite Spider")
        val wanderliteSpider = WanderliteSpider()

        @ConfigCategory(title = "Wheel")
        val wheel = Wheel()

        // Blacklist of blocks that don't get added for ship building
        // @ConfigEntry(description = "Blacklist of blocks that don't get assembled")
        // todo: VS config system does not support collections!
        var blockBlacklist = setOf(
            "minecraft:bedrock",
            "minecraft:end_portal_frame",
            "minecraft:end_portal",
            "minecraft:end_gateway",
            "minecraft:portal",
            "minecraft:air",
            "minecraft:water",
            "minecraft:flowing_water",
            "minecraft:lava",
            "minecraft:flowing_lava",
            "vs_clockwork:physics_infuser"
        )
    }

    class ClientDebug {
        @ConfigEntry(description = "Enable debug rendering")
        var debugRender = false
    }

    class ClientDucts {
        @ConfigEntry(description = "Enable rendering particles for DuctBlock")
        var renderDuctParticles = true

        @ConfigEntry(description = "Use metric prefixes for units (15000 Pa = 15 kPa)")
        var simplifyDisplayUnits = true

        @ConfigEntry(description = "Gas mass display unit")
        var massDisplayUnit = DuctUnits.MassUnit.KILOGRAM

        @ConfigEntry(description = "Duct volume display unit")
        var volumeDisplayUnit = DuctUnits.VolumeUnit.CUBIC_METER

        @ConfigEntry(description = "Temperature display unit")
        var tempDisplayUnit = DuctUnits.TemperatureUnit.KELVIN

        @ConfigEntry(description = "Pressure display unit")
        var pressureDisplayUnit = DuctUnits.PressureUnit.PASCAL

        @ConfigEntry(description = "Gas energy display unit")
        var energyDisplayUnit = DuctUnits.EnergyUnit.JOULE

        @ConfigEntry(description = "Threshold for high temperature warning. 0.9 = 90% of maximum", min = 0.0, max = 1.0)
        var maxTemperatureWarning = 0.9

        @ConfigEntry(description = "Threshold for high pressure warning. 0.9 = 90% of maximum", min = 0.0, max = 1.0)
        var maxPressureWarning = 0.9
    }

    class ClientGravitron {
        @ConfigEntry(description = "Show the original rectangular Gravitron ship contours instead of block surface effects")
        var gravitronLegacyShipContours = false
    }

    class General {
        @ConfigEntry(description = "Enable verbose debug logging")
        var debugMode = false
    }

    class AirCompressor {
        @ConfigEntry(description = "The amount of air (in kg) that the air compressor produces per tick at sea level and 1 rpm")
        var airCompressorSpeed = 0.0001

        @ConfigEntry(description = "The max amount of pressure that the air compressor will generate air for. In Pa")
        var airCompressorMaxPressure = 1000000.0

        @ConfigEntry(description = "Air density at which the air compressor will start generating aether. Setting it to 0 or a negative number will disable helium generation")
        var airCompressorHeliumAirDensity = 0.3
    }

    class Balloons {
        @ConfigEntry(description = "Sets the gas retention efficiency of the balloon material; lower values simulate airtight rubber/synthetic, while higher values represent porous fabrics. Default 0.001.", min = 0.0, max = 1.0)
        var permeabilityConstant = 0.01

        @ConfigEntry(description = "Passive outward gas permeation constant for intact sealed blimp envelopes. Much smaller than permeabilityConstant so blimps slowly lose lifting gas over time.", min = 0.0, max = 1.0)
        var blimpPermeabilityConstant = 1e-6

        @ConfigEntry(description = "Controls how fast air pocket temperature equalizes with the ambient temperature; lower values simulate thick insulation, while higher values cause rapid cooling or heating. Default 0.001", min = 0.0, max = 1.0)
        var heatTransferCoefficient = 0.01

        @ConfigEntry(description = "Extra multiplier on how much faster a balloon's temperature equalizes with the outside air while it's actively leaking gas. 0 disables the extra cooling from leaking.", min = 0.0)
        var leakHeatTransferMultiplier = 5.0

        @ConfigEntry(description = "Force multiplier for balloons. Realism is 1.0, default is 3000.0. Range: > 0.0", min = 0.0)
        var balloonForceMult: Double = 3000.0

        @ConfigEntry(description = "The length of the raycast made by the Gas Nozzle when attempting to find a valid balloon ceiling.", min = 1.0)
        var hotAirBalloonMaxRaycastDistance = 64.0

        @ConfigEntry(description = "The maximum volume (in blocks) that the hot air balloon floodfill will scan when trying to determine the balloon's interior.", min = 1.0)
        var hotAirBalloonMaxScanVolume = 100000.0

        @ConfigEntry(description = "The maximum surface area (in blocks) that the hot air balloon floodfill will scan when trying to determine the balloon's exterior.", min = 1.0)
        var hotAirBalloonMaxScanSurface = 100000.0

        @ConfigEntry(description = "Speed multiplier for the gas nozzle pointer, default is 0.5. Range: > 0.0", min = 0.0)
        var gasNozzleSensitivity = 0.05

        @ConfigEntry(description = "Maximum target temperature the gas nozzle can aim for", min = 0.0)
        var gasNozzleMaxTemp = 1500

        @ConfigEntry(description = "Multiplier that balloons apply on dampening rotational movement", min = 0.0)
        var balloonAngularDamping = 1.2

        @ConfigEntry(description = "Multiplier on balloon vertical angular alignment torque", min = 0.0)
        var balloonAlignmentKp = 10.0

        @ConfigEntry(description = "Vertical linear drag. Helps prevent balloons bobbing up and down endlessly", min = 0.0)
        var balloonVerticalDragCoefficient = 100.0

        @ConfigEntry(description = "Horizontal linear drag. Helps prevent balloons drifting endlessly", min = 0.0)
        var balloonHorizontalDragCoefficient = 80.0
    }

    class Clampotron {
        @ConfigEntry(description = "Clampotron held mass in kg per additional stress impact (SU per RPM)", min = 1.0)
        var clampotronMassPerStress = 64000.0

        @ConfigEntry(description = "Clampotron maximum holding force in newtons per RPM", min = 1.0)
        var clampotronForcePerRpm = 160000.0
    }

    class CollisionSounds {
        @ConfigEntry(description = "Enable collision sound effects")
        var collisionSoundEffects = false

        @ConfigEntry(description = "Max collision events per tick. Dumps collision event queue if amount is bigger. Default is 100", min = 1.0)
        var collisionSoundEffectMax = 100
    }

    class Ducts {
        @ConfigEntry(description = "Duct-like volume. The volume used for ducts, valves, exhausts, etc.")
        var ductVolme = 0.4
    }

    class EncasedFan {
        @ConfigEntry(min = 0.0)
        var encasedFanForceMul = 40.0
    }

    class Extendon {
        @ConfigEntry(min = 0.0, description = "Damping used by extendon distance joints. Default matches legacy extendon behavior.")
        var extendonDistanceJointDamping = 1000.0
    }

    class FlapBearing {
        @ConfigEntry(description = "Maximum amount of blocks a flap bearing can assemble", min = 0.0, max = Int.MAX_VALUE.toDouble())
        var flapBearingMaxSize = 16

        @ConfigEntry(description = "Maximum amount of blocks a smart flap bearing can assemble", min = 0.0, max = Int.MAX_VALUE.toDouble())
        var smartFlapBearingMaxSize = 24

        @ConfigEntry(description = "Whether the (smart) flap bearing peripheral can use setAngle without rotational power")
        var cheatFlapBearingPeripheral = false
    }

    class GasEngine {
        @ConfigEntry(description = "Gas Engine flow rate increment, in kg/s. Through-flow is rounded down to this step before efficiency is calculated. Set to 0 to disable flow stepping.", min = 0.0)
        var gasEngineFlowRateIncrement = 0.25

        @ConfigEntry(description = "Gas Engine temperature increment, in K. Temperature efficiency gains one bar per increment above 290K.", min = 1.0)
        var gasEngineTemperatureIncrement = 60.0

        @ConfigEntry(description = "Maximum heat energy consumed per tick by a loaded Gas Engine at full efficiency.", min = 0.0)
        var gasEngineMaxHeatLoss = 5000.0

        @ConfigEntry(description = "Sterling Engine temperature increment, in K. Temperature efficiency gains one bar per increment above 290K.", min = 1.0)
        var sterlingEngineTemperatureIncrement = 60.0

        @ConfigEntry(description = "Maximum heat energy consumed per tick by a Sterling Engine at full efficiency.", min = 0.0)
        var sterlingEngineMaxHeatLoss = 5000.0

        @ConfigEntry(description = "Base stress capacity provided by a Sterling Engine at full efficiency.", min = 0.0)
        var sterlingEngineStressCapacity = 16384.0

        @ConfigEntry(description = "How quickly Sterling Engine efficiency approaches changes in temperature. 0 is instant, 1 is one tick.", min = 0.0, max = 1.0)
        var sterlingEngineEfficiencySmoothing = 0.2
    }

    class GasExhaust {
        @ConfigEntry(description = "Temperature for gas exhaust to trigger bulk smoking. Default is 500K (baking oven)")
        var bulkSmokingTemp = 500

        @ConfigEntry(description = "Temperature for gas exhaust to trigger bulk blasting. Default is 1000K (ceramic firing)")
        var bulkBlastingTemp = 1000
    }

    class GasHeater {
        @ConfigEntry(description = "Temperature for the gas heater to act like a passive heat source (campfires, dormant blaze burners). Default is 500K (baking oven)")
        var heaterSmoulderingTemp = 500

        @ConfigEntry(description = "Temperature for the gas heater to act like a heated blaze burner. Default is 800K (almost ceramic firing). Default allows a coal burner to reach kindled temps, skipping blaze progression.")
        var heaterKindledTemp = 800

        @ConfigEntry(description = "Temperature for the gas heater to act like a superheated blaze burner. Default is 1500K (real metallurgy)")
        var heaterSeethingTemp = 1300
    }

    class GasThruster {
        @ConfigEntry(min = 0.0)
        var gasThrusterForceMul = 2000.0
    }

    class Gimbal {
        @ConfigEntry(min = 0.0, description = "Proportional gain for the Gimbal Bearing force controller (Locked / Gyroscopic modes). Interpreted as target acceleration per block of center-of-mass position error.")
        var gimbalPositionErrorMultiplier = 400.0

        @ConfigEntry(min = 0.0, description = "Derivative gain for the Gimbal Bearing force controller. Damps relative point velocity between the shiptraption and the target pose.")
        var gimbalVelocityErrorMultiplier = 30.0

        @ConfigEntry(min = 0.0, description = "Maximum force the Gimbal Bearing may apply, scaled per RPM per kilogram. Set 0 to disable clamping.")
        var gimbalMaxForcePerRpmPerKg = 10.5

        @ConfigEntry(min = 0.0, description = "Direct force the Gimbal Bearing applies in Unlocked mode, scaled by redstone strength per RPM per kilogram.")
        var gimbalUnlockedForcePerRpmPerKg = 1.5
    }

    class Gravitron {
        @ConfigEntry(description = "Max Gravitron mass in 1000 kg")
        var maxGravitronMass = 256

        @ConfigEntry(description = "Multiplier applied to ship mass when yeeting (left-clicking) with t he survival gravitron", min = 0.0, max = 10000.0)
        var survivalGravitronYeetForce = 1000.0

        @ConfigEntry(description = "Maximum range (in blocks) the survival gravitron will interact with ships", min = 1.0, max = 1000.0)
        var survivalGravitronMaxRange = 20.0
    }

    class SiphonHarpoon {
        @ConfigEntry(description = "Multiplier for gas yields from siphoning recipes", min = 0.0)
        var yieldMultiplier = 1.0

        @ConfigEntry(description = "Maximum RPM for siphoning a creature without hurting it", min = 0.0)
        var safeRpm = 64.0

        @ConfigEntry(description = "Damage accumulated per tick for each RPM above the safe speed", min = 0.0)
        var damagePerExcessRpm = 0.01

        @ConfigEntry(description = "Ticks above the safe speed between damage hits on the attached creature", min = 1.0)
        var damageIntervalTicks = 20

        @ConfigEntry(description = "Pressure added toward the launcher per RPM when pumping from a node, in Pa", min = 0.0)
        var pumpPressurePerRpm = 4000.0

        @ConfigEntry(description = "Temperature of gas taken from a creature, in K", min = 1.0)
        var gasTemperature = 293.15
    }

    class Harpoon {
        @ConfigEntry(description = "Harpoon projectile collision radius in blocks", min = 0.01)
        var harpoonRadius = 0.125

        @ConfigEntry(description = "Maximum harpoon flight distance and rope length in blocks", min = 1.0)
        var harpoonMaxRange = 256.0

        @ConfigEntry(description = "Maximum time a harpoon can remain in flight, in game ticks", min = 1.0)
        var harpoonLifetimeTicks = 1000

        @ConfigEntry(description = "Harpoon launch speed before the charge bonus, in metres per second", min = 0.0)
        var harpoonBaseLaunchSpeed = 10.0

        @ConfigEntry(description = "Additional harpoon launch speed at full charge, in metres per second", min = 0.0)
        var harpoonChargeLaunchSpeed = 50.0
    }

    class HeatExchanger {
        @ConfigEntry(description = "Heat Exchanger heat transfer coefficient in W/K per touching parallel pair. Transfers heat without mixing gases; 0 disables heat exchange.", min = 0.0)
        var heatExchangerHeatTransferCoefficient = 10.0
    }

    class Kelvin {
        @ConfigEntry(description = "The gas physics solver used by Kelvin.")
        var kelvinSolver: KelvinSolverType = KelvinSolverType.JACOBI_SEIDEL

        @ConfigEntry(description = "Kelvin sub steps (per Tick)")
        var kelvinSubSteps = 10

        @ConfigEntry(description = "Passive gas conduction multiplier for metal duct connections. Higher values make neighboring ducts equalize temperature faster; 0 disables the gas contribution.", min = 0.0)
        var ductThermalConductivityMultiplier = 1000.0

        @ConfigEntry(description = "Heat conductance through metal duct walls in W/K per connection, including empty ducts. Independent of gas flow and the gas conduction multiplier; 0 disables wall conduction.", min = 0.0)
        var ductWallThermalConductance = 10.0

        @ConfigEntry(description = "The lazytick rate for Kelvin node block entity updates")
        var kelvinNodeBlockEntityLazyTickRate = 10

        @ConfigEntry(description = "Whether the generic kelvin peripheral can move gas/heat through only a peripheral connection")
        var cheatKelvinPeripheral = false
    }

    class Magnet {
        @ConfigEntry(description = "Force multiplier for permanent magnets and electromagnets")
        var magnetForceMultiplier = 1.0

        @ConfigEntry(description = "Iron redirects magnetic fields and can magnetize nearby iron; disable to use simple attraction")
        var magneticIronCores = true
    }

    class Meteor {
        @ConfigEntry(description = "Comma-separated dimension IDs where meteor showers can start naturally")
        var allowedDimensions = "minecraft:overworld"

        @ConfigEntry(description = "Chance of a meteor shower on an eligible night with players present", min = 0.0, max = 1.0)
        var nightlyChance = 0.08

        @ConfigEntry(description = "Minimum Minecraft days after a shower ends before another can start naturally", min = 0.0, max = 365.0)
        var cooldownDays = 5

        @ConfigEntry(description = "Default duration of a meteor shower in ticks", min = 1.0, max = 1728000.0)
        var showerDurationTicks = 2400

        @ConfigEntry(description = "Minimum ticks between meteors during a shower", min = 1.0, max = 24000.0)
        var spawnIntervalMinTicks = 120

        @ConfigEntry(description = "Maximum ticks between meteors during a shower", min = 1.0, max = 24000.0)
        var spawnIntervalMaxTicks = 300

        @ConfigEntry(description = "Maximum meteors being generated, assembled or flying in one dimension", min = 1.0, max = 32.0)
        var maxActiveMeteors = 4

        @ConfigEntry(description = "Minimum horizontal distance in blocks from a player to a shower meteor's landing target", min = 0.0, max = 1024.0)
        var minSpawnDistance = 40

        @ConfigEntry(description = "Maximum horizontal distance in blocks from a player to a shower meteor's landing target", min = 0.0, max = 1024.0)
        var maxSpawnDistance = 140

        @ConfigEntry(description = "Height in blocks above the player or terrain where a shower meteor enters", min = 16.0, max = 512.0)
        var spawnAltitudeAbovePlayer = 120

        @ConfigEntry(description = "Minimum meteor entry speed in meters per second", min = 1.0, max = 200.0)
        var entrySpeedMin = 36.0

        @ConfigEntry(description = "Maximum meteor entry speed in meters per second", min = 1.0, max = 200.0)
        var entrySpeedMax = 54.0

        @ConfigEntry(description = "Maximum blocks placed per tick for each meteor under construction", min = 16.0, max = 2048.0)
        var blocksPerTick = 256

        @ConfigEntry(description = "Maximum ticks a meteor ship can fly or remain caught before it is removed", min = 20.0, max = 1728000.0)
        var meteorLifetimeTicks = 6000

        @ConfigEntry(description = "Minimum impact speed in meters per second for a meteor to crash into terrain", min = 0.0, max = 200.0)
        var crashSpeedThreshold = 14.0

        @ConfigEntry(description = "Carve a shallow crater and scatter Nyx around its rim when a meteor crashes")
        var enableCraters = true

        @ConfigEntry(description = "Crater radius as a multiple of the meteor radius", min = 0.1, max = 5.0)
        var craterRadiusMultiplier = 1.6

        @ConfigEntry(description = "Maximum number of surface blocks carved vertically in each crater column", min = 1.0, max = 5.0)
        var craterMaxDepth = 3
    }

    class PhysicsBearing {
        @ConfigEntry(description = "Force multiplier when no rpm is given")
        var unlockedModeRotationResistanceMultiplier = 1.0

        @ConfigEntry()
        var unlockedModeOmegaErrorMultiplier = 50.0

        @ConfigEntry(min = 0.0, description = "Maximum torque magnitude applied by unlocked PhysBearing controller. Set 0 to disable clamping.")
        var unlockedModeMaxTorque = 100000.0

        @ConfigEntry(min = 0.0, description = "Minimum angular acceleration target for unlocked PhysBearing mode. Used to raise torque cap for heavy shiptraptions.")
        var unlockedModeMinAngularAcceleration = 50.0

        @ConfigEntry(min = 0.0, description = "Proportional gain for follow-angle PhysBearing mode.")
        var angleFollowingAngleErrorMultiplier = 60.0

        @ConfigEntry(min = 0.0, description = "Derivative gain for follow-angle PhysBearing mode.")
        var angleFollowingOmegaErrorMultiplier = 16.0

        @ConfigEntry(min = 0.0, description = "Maximum torque magnitude applied by follow-angle PhysBearing controller. Set 0 to disable clamping.")
        var angleFollowingMaxTorque = 0

        @ConfigEntry(min = 0.0, description = "Maximum change in follow-angle PhysBearing torque per physics tick. Lower values reduce violent impulses.")
        var angleFollowingMaxTorqueStep = 0

        @ConfigEntry(min = 0.0, description = "Follow-angle deadband in degrees. Within this error band, the angle term is ignored to avoid oscillation.")
        var angleFollowingAngleDeadbandDeg = 0.75

        @ConfigEntry()
        var allowWrenchingActivatedPhysBearing = false
    }

    class Propeller {
        @ConfigEntry(description = "Whether or not blade controllers consume the durability of the blades inside while rotating at high speeds.")
        var bladeControllerUsesDurability = false

        @ConfigEntry(description = "The max size that a propeller blade can reach. Sizes higher than this will refuse to craft.")
        var maxBladeSize = 8.0

        @ConfigEntry(min = 0.0, description = "Gameplay strength of sail and item-blade propellers. Scales aerodynamic force and torque together without changing the RPM, pitch, stall or altitude curves.")
        var forceMulPerSailInPropeller = 240.0

        @ConfigEntry(min = 0.0, description = "Additional gameplay strength for all propellers, multiplied by forceMulPerSailInPropeller. Scales aerodynamic force and torque together without changing Create stress cost. 1 restores the unboosted strength; applies to sail and blade-controller propellers alike.")
        var sailPropellerForceMultiplier = 4.0

        @ConfigEntry(min = 0.0, description = "Multiplies sea-level air density (1.225 kg/m^3) for submerged propellers to overcome water drag. 1.0 uses sea-level air density and 0.0 disables underwater force.")
        var underwaterForceMultiplier = 6.0

        @ConfigEntry(description = "Whether a powered propeller applies its shaft reaction torque to the ship. Disable to remove axial reaction from rotor spin and airflow while keeping thrust, hub-offset and non-axial moments, and damping of ship rotation. Stopped rotors retain their full aerodynamic response.")
        var propellerSpinTorqueEnabled = false

        @ConfigEntry(min = 0.0, description = "Optional per-rotor force limit in N. 0 disables this limit (default); a fixed cap makes larger or faster rotors stop gaining thrust. Force and torque are reduced together when either limit is reached.")
        var propellerMaxForce = 0.0

        @ConfigEntry(min = 0.0, description = "Optional per-rotor torque limit about the ship COM in N*m, including off-center thrust. 0 disables this limit (default). Force and torque are reduced together when either limit is reached.")
        var propellerMaxTorque = 0.0
    }

    class Radiator {
        @ConfigEntry(description = "Radiator heat transfer coefficient in W/K per block. Cools toward VS ambient temperature; 0 disables cooling.", min = 0.0)
        var radiatorHeatTransferCoefficient = 5.0
    }

    class ReactionWheel {
        @ConfigEntry(description = "Effectiveness scalar for reaction wheels. Higher value means a single reaction wheel can better control an entire ship, regardless of its mass. Default value is 0.1.", min = 0.001, max = 1.0)
        var reactionWheelEffectiveness = 1.0
    }

    class SugarRocket {
        @ConfigEntry(min = 0.0)
        var sugarRocketBlockThrust = 10000.0
    }

    class UniversalJoint {
        @ConfigEntry(description = "The maximum distance (in blocks) allowed between two Universal Joints while connected.", min = 1.0)
        var maxUniversalJointDistance = 10.0
    }

    class WanderliteSpider {
        @ConfigEntry(min = 1.0, description = "Maximum force in newtons a planted leg can exert. Six legs at 38000 N support 22.8 tonnes at 10 m/s².")
        var maxForcePerLeg = 38000.0

        @ConfigEntry(min = 0.1, description = "Seconds of sustained overload before the legs buckle.")
        var overloadCollapseSeconds = 2.0

        @ConfigEntry(min = 1.0, description = "Health points of each fully grown leg.")
        var legMaxHealth = 16.0

        @ConfigEntry(min = 0.1, description = "Seconds from a leg shattering until it can bear weight again.")
        var legRegenSeconds = 20.0

        @ConfigEntry(min = 0.0, description = "Damage dealt by a wild spider's bite, in health points.")
        var biteDamage = 6.0

        @ConfigEntry(min = 0.0, description = "Unladen forward walking speed in blocks per second.")
        var walkSpeed = 7.5

        @ConfigEntry(min = 0.0, description = "Unladen swimming speed in blocks per second.")
        var swimSpeed = 3.6

        @ConfigEntry(min = 0.0, description = "Unladen walking speed with a rider in blocks per second.")
        var tamedWalkSpeed = 11.5

        @ConfigEntry(min = 0.0, description = "Unladen sprinting speed with a rider in blocks per second.")
        var tamedSprintSpeed = 14.5

        @ConfigEntry(min = 0.0, description = "Unladen turning speed in radians per second.")
        var turnSpeed = 2.6

        @ConfigEntry(min = 0.0, description = "Distance in blocks at which a wild spider starts hunting players.")
        var aggroRange = 18.0
    }

    class Wanderlite {
        @ConfigEntry(min = 0.0, description = "Wanderlite blocks exert enough force to lift their own weight, times this multiplier.")
        var wanderOreForceMultiplier = 2.0

        @ConfigEntry(description = "Fraction of meteor blocks made of wanderlite ore, placed in core pockets and capped at 18 percent", min = 0.0, max = 1.0)
        var meteorDensity = 0.0125
    }

    class Wheel {
        @ConfigEntry(description = "Enable wheel step assistance, including rounded ledge contact")
        var wheelStepAssist = true

        @ConfigEntry(description = "Comma-separated tire types that use rounded ledge contact. Use a tire type ID, e.g. gummy or addon:trail. Leave empty to disable rounding.")
        var roundedContactTireTypes = "gummy"

        private var parsedTireTypes = "" to emptySet<String>()

        fun usesRoundedContact(type: String): Boolean {
            val configured = roundedContactTireTypes
            if (parsedTireTypes.first != configured) {
                parsedTireTypes = configured to configured.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
                    .map { if (':' in it) it else "${ClockworkMod.MOD_ID}:$it" }.toSet()
            }
            return (if (':' in type) type else "${ClockworkMod.MOD_ID}:$type") in parsedTireTypes.second
        }

        @ConfigEntry(description = "Extra wheel step-assist lift reserve as a fraction of the supported load", min = 0.0, max = 1.0)
        var wheelStepAssistStrength = 0.35

        @ConfigEntry(description = "Maximum raycast-assisted step height in blocks, also limited by tire radius", min = 0.0, max = 2.0)
        var wheelStepAssistHeight = 1.05

        @ConfigEntry(description = "Maximum combined step-assist support and traction force per wheel in newtons", min = 0.0, max = 1000000.0)
        var wheelStepAssistMaxForce = 200000.0
    }
}
