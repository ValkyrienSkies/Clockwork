package org.valkyrienskies.clockwork.content.ponders

import com.simibubi.create.foundation.ponder.CreateSceneBuilder
import net.createmod.catnip.math.Pointing
import net.createmod.ponder.api.PonderPalette
import net.createmod.ponder.api.scene.SceneBuilder
import net.createmod.ponder.api.scene.SceneBuildingUtil
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.Vec3
import net.minecraft.world.level.block.state.properties.BlockStateProperties

internal class DevicePonder(builder: SceneBuilder, val util: SceneBuildingUtil, id: String, title: String) {
    val scene = CreateSceneBuilder(builder)
    val world = scene.world()
    val overlay = scene.overlay()
    val select = util.select()
    val center = BlockPos(2, 1, 2)

    init {
        scene.title(id, title)
        scene.configureBasePlate(0, 0, 5)
        scene.showBasePlate()
        scene.idle(10)
    }

    fun show(from: BlockPos, to: BlockPos = from) {
        world.showSection(select.fromTo(from, to), Direction.DOWN)
        scene.idle(15)
    }

    fun caption(pos: BlockPos, text: String, color: PonderPalette = PonderPalette.WHITE) {
        caption(util.vector().topOf(pos), text, color)
    }

    fun caption(anchor: Vec3, text: String, color: PonderPalette = PonderPalette.WHITE) {
        val duration = (46 + 6 * text.count { it == ' ' }).coerceAtLeast(90)
        overlay.showText(duration).text(text).pointAt(anchor)
            .placeNearTarget().colored(color).attachKeyFrame()
        scene.idle(duration + 12)
    }

    fun click(pos: BlockPos, stack: ItemStack = ItemStack.EMPTY) {
        val controls = overlay.showControls(util.vector().topOf(pos), Pointing.DOWN, 35).rightClick()
        if (!stack.isEmpty) controls.withItem(stack)
        scene.idle(40)
    }

    fun power(pos: BlockPos, value: Int) {
        world.modifyBlock(pos, { it.setValue(BlockStateProperties.POWER, value) }, false)
    }

    fun light(pos: BlockPos) {
        world.modifyBlock(pos, { it.setValue(BlockStateProperties.LIT, true) }, false)
        scene.effects().indicateRedstone(pos)
    }
}
