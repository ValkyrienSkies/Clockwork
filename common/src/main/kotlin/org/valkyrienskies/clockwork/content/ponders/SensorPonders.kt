package org.valkyrienskies.clockwork.content.ponders

import net.createmod.catnip.math.Pointing
import net.createmod.ponder.api.PonderPalette
import net.createmod.ponder.api.scene.SceneBuilder
import net.createmod.ponder.api.scene.SceneBuildingUtil
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.NbtUtils
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.phys.Vec3
import org.valkyrienskies.clockwork.ClockworkItems
import org.valkyrienskies.clockwork.content.curiosities.sensor.distance.DistanceSensorBlock
import org.valkyrienskies.clockwork.content.curiosities.sensor.impact.ImpactSensorBlock
import org.valkyrienskies.clockwork.content.curiosities.sensor.rotation.GyroscopicSensorBlock
import org.valkyrienskies.clockwork.content.curiosities.sensor.rotation.LodefocusBlockEntity

object SensorPonders {
    fun peepotron(builder: SceneBuilder, util: SceneBuildingUtil) {
        with(DevicePonder(builder, util, "distance_sensor", "Measuring distance with a Peepotron")) {
            val eye = center.east()
            val wall = center.west(2)
            show(eye, eye.east())
            show(wall)
            power(eye, 2)
            power(eye.east(), 2)
            overlay.showLine(PonderPalette.GREEN, util.vector().blockSurface(eye, Direction.WEST),
                util.vector().blockSurface(wall, Direction.EAST), 235)
            caption(center, "Aim the Peepotron at the wall to measure the gap")
            caption(eye.east(), "With two blocks of space, the back gives a redstone signal of 2", PonderPalette.OUTPUT)
            world.hideSection(select.position(wall), Direction.UP)
            power(eye, 15)
            power(eye.east(), 15)
            scene.effects().indicateRedstone(eye.east())
            caption(eye, "The wider the gap, the stronger the signal. With no wall in sight, you get 15")
            click(eye, ClockworkItems.SCREWDRIVER.asStack())
            world.modifyBlock(eye, { it.setValue(DistanceSensorBlock.MAX_DISTANCE, 2) }, false)
            caption(eye, "Right-click with a Screwdriver to count in steps of 2, 3 or 4 blocks instead")
        }
    }

    fun impactotron(builder: SceneBuilder, util: SceneBuildingUtil) {
        with(DevicePonder(builder, util, "impact_sensor", "Detecting obstacles with an Impactotron")) {
            val sensor = center.east()
            show(sensor, sensor.east())
            val wall = world.showIndependentSection(select.position(center.west(2)), Direction.DOWN)
            scene.idle(15)
            caption(sensor, "Put an Impactotron on the nose of a ship, facing the way it travels")
            world.moveSection(wall, Vec3(2.0, 0.0, 0.0), 35)
            scene.idle(35)
            power(sensor, 15)
            light(sensor.east())
            caption(sensor.east(), "A solid block against the front gives a full redstone signal at the back", PonderPalette.OUTPUT)
            world.moveSection(wall, Vec3(-2.0, 0.0, 0.0), 25)
            power(sensor, 0)
            world.restoreBlocks(select.position(sensor.east()))
            scene.idle(25)
            caption(sensor, "On a moving ship, the Impactotron can warn you before contact")
            click(sensor, ClockworkItems.SCREWDRIVER.asStack())
            world.modifyBlock(sensor, { it.setValue(ImpactSensorBlock.PREDICTIVENESS, 2) }, false)
            caption(sensor, "Right-click with a Screwdriver to cycle through three prediction settings and off")
        }
    }

    fun dizzitron(builder: SceneBuilder, util: SceneBuildingUtil) {
        with(DevicePonder(builder, util, "dizzitron", "Reading ship speed with a Dizzitron")) {
            val dial = center.above()
            val ship = world.showIndependentSection(select.fromTo(center.west(), dial.east()), Direction.DOWN)
            scene.idle(15)
            caption(dial, "The Dizzitron measures ship speed, even when you fly sideways")
            power(dial, 6)
            power(dial.east(), 6)
            world.moveSection(ship, Vec3(-1.0, 0.0, 0.0), 25)
            scene.idle(25)
            caption(dial, "At 6 m/s you get a signal of 6 at the back. It tops out at 15", PonderPalette.OUTPUT)
            val rear = util.vector().blockSurface(dial.west(), Direction.EAST)
            overlay.showControls(rear, Pointing.DOWN, 40).withItem(ClockworkItems.THINKABLE.asStack())
            scene.idle(45)
            caption(rear, "Connect a Thinkable to the back to read the exact speed, even above 15 m/s")
            caption(dial.west(), "Point the dial forward to measure forward speed. You can also read pitch and roll")
        }
    }

    fun lodefocus(builder: SceneBuilder, util: SceneBuildingUtil) {
        with(DevicePonder(builder, util, "lodefocus", "Pointing a Spinotron at a Lodestone")) {
            val target = BlockPos(0, 1, 0)
            val sensor = center.south()
            val lodestone = world.showIndependentSection(select.position(target), Direction.DOWN)
            scene.idle(15)
            click(target, ItemStack(Items.COMPASS))
            caption(target, "Right-click a Lodestone with a Compass to mark where you want to go")
            show(sensor.west(), sensor.east())
            click(sensor, ClockworkItems.SCREWDRIVER.asStack())
            world.modifyBlock(sensor, { it.setValue(GyroscopicSensorBlock.REFERENCE_AXIS, Direction.Axis.Y) }, false)
            caption(sensor, "For left and right turns, use a Screwdriver to set the Spinotron's axis to vertical")
            show(center)
            caption(center, "Place a Lodefocus directly in front of the ship's Spinotron")
            val compass = ItemStack(Items.COMPASS)
            compass.orCreateTag.putBoolean("LodestoneTracked", true)
            compass.orCreateTag.put("LodestonePos", NbtUtils.writeBlockPos(target))
            click(center, compass)
            world.modifyBlockEntity(center, LodefocusBlockEntity::class.java) { it.setItem(0, compass) }
            overlay.showLine(PonderPalette.GREEN, util.vector().topOf(center), util.vector().topOf(target), 140)
            caption(center, "Put the linked Compass in the Lodefocus")
            world.modifyBlock(sensor, { it.setValue(GyroscopicSensorBlock.NEGATIVE, true) }, false)
            power(sensor, 3)
            power(sensor.east(), 3)
            scene.effects().indicateRedstone(sensor.east())
            scene.idle(38)
            world.moveSection(lodestone, Vec3(4.0, 0.0, 0.0), 40)
            scene.idle(20)
            power(sensor, 0)
            power(sensor.east(), 0)
            scene.idle(20)
            world.modifyBlock(sensor, { it.setValue(GyroscopicSensorBlock.NEGATIVE, false) }, false)
            power(sensor, 3)
            power(sensor.west(), 3)
            scene.effects().indicateRedstone(sensor.west())
            overlay.showLine(PonderPalette.GREEN, util.vector().topOf(center), util.vector().topOf(target.east(4)), 125)
            caption(sensor.west(), "When the Lodestone crosses in front of you, the signal switches sides", PonderPalette.OUTPUT)
            click(center)
            power(sensor, 0)
            power(sensor.west(), 0)
            world.modifyBlockEntity(center, LodefocusBlockEntity::class.java) { it.clearContent() }
            caption(center, "Right-click with an empty hand to take the Compass back")
        }
    }
}
