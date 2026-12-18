package org.valkyrienskies.clockwork.content.ponders

import net.createmod.catnip.animation.LerpedFloat
import net.createmod.catnip.math.Pointing
import net.createmod.ponder.api.PonderPalette
import net.createmod.ponder.api.scene.SceneBuilder
import net.createmod.ponder.api.scene.SceneBuildingUtil
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.world.phys.Vec3
import org.valkyrienskies.clockwork.ClockworkBlocks
import org.valkyrienskies.clockwork.ClockworkGasses
import org.valkyrienskies.clockwork.ClockworkModClient
import org.valkyrienskies.clockwork.content.logistics.gas.generation.creative_generator.CreativeGeneratorBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.redstone.RedstoneDuctBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.redstone.RedstoneDuctConditional
import org.valkyrienskies.clockwork.content.logistics.gas.pockets.nozzle.GasNozzleBlockEntity
import org.valkyrienskies.kelvin.api.GasType
import org.valkyrienskies.kelvin.impl.registry.GasTypeRegistry

object GasDevicePonders {
    private fun DevicePonder.skipGasSimulation() {
        // These scenes animate the flow themselves. The pressure alarm needs the real solver.
        scene.addInstruction { ClockworkModClient.getKelvin(it.world).disabled = true }
    }

    private fun DevicePonder.gas(pos: BlockPos, gas: GasType) {
        overlay.showControls(util.vector().topOf(pos), Pointing.RIGHT, 90).withGas(gas)
    }

    fun combustor(builder: SceneBuilder, util: SceneBuildingUtil) {
        with(DevicePonder(builder, util, "gas_combustor", "Burning gas in a Gas Combustor")) {
            skipGasSimulation()
            val inlet = center.east()
            val lever = center.south()
            show(center)
            show(inlet, inlet.east())
            gas(inlet.east(), ClockworkGasses.METHANE)
            caption(inlet, "Feed fuel into the back of the Gas Combustor. Here we're using Bog gas")
            show(inlet.north())
            gas(inlet.north(), GasTypeRegistry.getGasType("kelvin", "air")!!)
            caption(inlet.north(), "Mix in Air through the same Duct so the fuel can burn")
            show(center.west(2), center.west())
            caption(center.west(), "Run a Duct from the front to carry the hot exhaust away", PonderPalette.OUTPUT)
            show(lever)
            world.toggleRedstonePower(select.position(lever))
            scene.effects().indicateRedstone(lever)
            val sparks = scene.effects().simpleParticleEmitter(ParticleTypes.ELECTRIC_SPARK, Vec3.ZERO)
            scene.effects().emitParticles(util.vector().topOf(center), sparks, 1f, 8)
            light(center)
            caption(lever, "Power the Combustor to start it. A stronger signal lets in more of the mixture")
            val smoke = scene.effects().simpleParticleEmitter(ParticleTypes.SMOKE, Vec3(-.1, .03, 0.0))
            scene.effects().emitParticles(util.vector().blockSurface(center.west(2), Direction.WEST), smoke, .4f, 135)
            click(center)
            scene.effects().emitParticles(util.vector().topOf(center), sparks, 1f, 8)
            caption(center, "The igniter sparks automatically. Right-click with an empty hand to spark it yourself")
        }
    }

    fun thruster(builder: SceneBuilder, util: SceneBuildingUtil) {
        with(DevicePonder(builder, util, "gas_thruster", "Moving a ship with a Gas Thruster")) {
            skipGasSimulation()
            val nozzle = center.west()
            val ship = world.showIndependentSection(select.fromTo(nozzle, center.east()), Direction.DOWN)
            scene.idle(15)
            caption(nozzle, "Point the nozzle backwards and leave room for the exhaust")
            caption(center, "Supply pressurized gas through a Duct at the other end")
            val jet = scene.effects().simpleParticleEmitter(ParticleTypes.CLOUD, Vec3(-0.18, 0.0, 0.0))
            val mouth = util.vector().blockSurface(nozzle, Direction.WEST)
            world.moveSection(ship, Vec3(1.0, 0.0, 0.0), 30)
            repeat(10) { step ->
                scene.effects().emitParticles(mouth.add(step / 10.0, 0.0, 0.0), jet, .6f, 3)
                scene.idle(3)
            }
            scene.effects().emitParticles(util.vector().blockSurface(center, Direction.WEST), jet, .6f, 35)
            caption(center, "Gas shoots out behind the ship and pushes it forward", PonderPalette.OUTPUT)
            overlay.showControls(util.vector().topOf(center), Pointing.DOWN, 35).withItem(ClockworkBlocks.STEERING_WHEEL.asStack())
            scene.idle(40)
            caption(center, "Link a Steering Wheel to tilt the nozzle as you fly")
        }
    }

    fun intake(builder: SceneBuilder, util: SceneBuildingUtil) {
        with(DevicePonder(builder, util, "air_intake", "Collecting Air in flight")) {
            skipGasSimulation()
            val ship = world.showIndependentSection(select.fromTo(center, center.east(2)), Direction.DOWN)
            scene.idle(15)
            caption(center, "Point the grille in the direction of travel and leave the space in front clear")
            caption(center.east(), "Connect the back to a Gas Tank with a Duct")
            val air = scene.effects().simpleParticleEmitter(ParticleTypes.POOF, Vec3(.08, 0.0, 0.0))
            scene.effects().emitParticles(util.vector().centerOf(center.west(2)), air, .3f, 35)
            world.moveSection(ship, Vec3(-1.0, 0.0, 0.0), 40)
            scene.idle(40)
            caption(center.west(), "The Intake scoops up Air as the ship moves forward. At a standstill it collects nothing")
            gas(center.east(), GasTypeRegistry.getGasType("kelvin", "air")!!)
            caption(center.east(), "Flying faster lets the Intake fill the tank to a higher pressure", PonderPalette.OUTPUT)
        }
    }

    fun redstoneDuct(builder: SceneBuilder, util: SceneBuildingUtil) {
        with(DevicePonder(builder, util, "redstone_duct", "Building a pressure alarm")) {
            show(center.west(2), center.east(2))
            caption(center, "Place a Redstone Duct in the line you want to monitor")
            show(center.south())
            click(center)
            caption(center, "Right-click with an empty hand and choose Pressure")
            caption(center, "In Threshold mode, set the alarm to go off above 200 kPa")
            world.modifyBlockEntity(center, RedstoneDuctBlockEntity::class.java) {
                it.conditional = RedstoneDuctConditional(RedstoneDuctConditional.ConditionalType.PRESSURE, true, 200_000.0)
            }
            world.modifyBlockEntity(center.east(2), CreativeGeneratorBlockEntity::class.java) {
                it.gasValues[GasTypeRegistry.getGasType("kelvin", "air")!!] = 4000
                it.temperature = 300.0
            }
            scene.idle(40)
            light(center.south())
            caption(center.south(), "Once the pressure passes 200 kPa, the Duct gives a full signal", PonderPalette.OUTPUT)
            caption(center, "For a gradual signal, switch to Analog and pick the pressures for 0 and 15")
        }
    }

    private fun DevicePonder.balloonCutaway(bottom: Int) {
        scene.scaleSceneView(if (bottom == 4) .7f else .8f)
        show(center.above())
        show(BlockPos(1, bottom, 1), BlockPos(3, bottom + 2, 2))
    }

    private fun DevicePonder.turnShaft(speed: Float) {
        val device = center.above()
        world.setKineticSpeed(select.fromTo(device.west(), device), speed)
        scene.effects().rotationDirectionIndicator(device.west())
    }

    fun burner(builder: SceneBuilder, util: SceneBuildingUtil) {
        with(DevicePonder(builder, util, "gas_nozzle", "Heating a hot air balloon")) {
            skipGasSimulation()
            val burner = center.above()
            balloonCutaway(4)
            caption(burner, "Mount the Balloon Burner under the opening at the bottom of your ship's balloon")
            show(BlockPos(1, 4, 3), BlockPos(3, 6, 3))
            click(burner)
            caption(burner, "Right-click with an empty hand to scan the space above the Burner")
            show(center, center.east())
            caption(center, "Pipe hot gas into the Burner from below")
            show(burner.west())
            turnShaft(32f)
            world.modifyBlockEntity(burner, GasNozzleBlockEntity::class.java) { it.pointer.chase(1.0, .05, LerpedFloat.Chaser.LINEAR) }
            scene.effects().emitParticles(util.vector().topOf(burner), scene.effects().simpleParticleEmitter(ParticleTypes.FLAME, Vec3(0.0, .08, 0.0)), .4f, 80)
            caption(burner.west(), "Turn the shaft to open the Burner. The warmer the air inside, the more lift you get")
            turnShaft(-32f)
            world.modifyBlockEntity(burner, GasNozzleBlockEntity::class.java) { it.pointer.chase(0.0, .05, LerpedFloat.Chaser.LINEAR) }
            caption(burner, "Reverse the shaft to close the Burner and let the balloon cool")
        }
    }

    fun blimpPort(builder: SceneBuilder, util: SceneBuildingUtil) {
        with(DevicePonder(builder, util, "blimp_port", "Filling a blimp with lifting gas")) {
            skipGasSimulation()
            val port = center.above()
            balloonCutaway(3)
            caption(port, "Build the Blimp Port into the wall of a hollow balloon on your ship")
            caption(port.above(), "Leave the inside face of the Port clear")
            show(BlockPos(1, 3, 3), BlockPos(3, 5, 3))
            caption(port.above(2).south(), "Seal every gap so the gas stays inside")
            click(port)
            caption(port, "Right-click the Port with an empty hand to check the seal")
            show(center, center.east())
            gas(center.east(), ClockworkGasses.HELIUM)
            caption(center, "Connect a Duct on the outside to supply a light gas like Aether")
            show(port.west())
            turnShaft(32f)
            caption(port.west(), "Turn the shaft to open the valve and let gas in")
            turnShaft(-32f)
            caption(port, "Reverse the shaft to close the valve before disconnecting the supply")
        }
    }
}
