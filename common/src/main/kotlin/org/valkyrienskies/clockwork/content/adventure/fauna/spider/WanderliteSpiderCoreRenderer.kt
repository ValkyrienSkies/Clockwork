package org.valkyrienskies.clockwork.content.adventure.fauna.spider

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import net.minecraft.client.renderer.LevelRenderer
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider
import net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING
import org.valkyrienskies.clockwork.ClockworkMod
import kotlin.math.sin

class WanderliteSpiderCoreRenderer(context: BlockEntityRendererProvider.Context) : BlockEntityRenderer<WanderliteSpiderCoreBlockEntity> {
    private val texture = ClockworkMod.asResource("textures/entity/wanderlite_spider_details.png")
    private val eye = spiderBox(24, 24, -1.5, 0, -0.3, 3, 1.25, 0.6)
    private val smallEye = spiderBox(24, 24, -0.5, 2, -0.3, 1, 1, 0.6)
    private val mandible = spiderBox(0, 0, -1.25, -1, -4, 2.5, 2.5, 5)
    private val fang = spiderBox(16, 0, -0.7, -1.8, -3, 1.4, 2, 3.5)
    private val saddle = listOf(
        spiderBox(0, 10, -4.5, 8, -3.5, 9, 1.5, 7),
        spiderBox(0, 22, -4, 9.45, -4, 8, 1.3, 2),
        spiderBox(0, 22, -4, 9.45, 2, 8, 2, 2)
    )
    private val strap = spiderBox(20, 8, -0.5, -3, -1, 1, 11, 2)
    private val buckle = spiderBox(16, 25, -0.65, 1.5, -1.5, 1.3, 2.5, 3)

    override fun render(core: WanderliteSpiderCoreBlockEntity, partial: Float, ms: PoseStack, buffers: MultiBufferSource,
                        light: Int, overlay: Int) {
        val state = core.blockState
        val facing = state.getValue(FACING)
        val level = core.level
        val frontLight = if (level != null) LevelRenderer.getLightColor(level, core.blockPos.relative(facing)) else light
        val topLight = if (level != null) LevelRenderer.getLightColor(level, core.blockPos.above()) else light
        val calm = state.getValue(WanderliteSpiderCoreBlock.TAMED)
        val vertices = buffers.getBuffer(RenderType.entityCutoutNoCull(texture))
        val t = (1.0 - (core.biteTicks - partial) / 8.0).coerceIn(0.0, 1.0)
        val chomp = when {
            core.windup -> 1.0
            t < 0.32 -> t / 0.32
            t < 0.56 -> 1.0 - 1.55 * (t - 0.32) / 0.24
            else -> -0.55 * (1.0 - t) / 0.44
        }
        val idle = sin(((level?.gameTime ?: 0) % 10000 + partial + (core.blockPos.asLong() and 63)) * 0.15)
        ms.pushPose()
        ms.translate(0.5, 0.5, 0.5)
        ms.mulPose(Axis.YP.rotationDegrees(180f - facing.toYRot()))
        for (side in listOf(-1, 1)) {
            ms.pushPose()
            ms.translate(side * 3.5 / 16, 2.0 / 16, -0.504)
            ms.mulPose(Axis.ZP.rotationDegrees(side * 12f))
            val red = if (calm) 0.32f else 1f
            val green = if (calm) 0.98f else 0.15f
            val blue = if (calm) 1f else 0.30f
            eye.compile(ms.last(), vertices, LightTexture.FULL_BRIGHT, overlay, red, green, blue, 1f)
            smallEye.compile(ms.last(), vertices, LightTexture.FULL_BRIGHT, overlay, red, green, blue, 1f)
            ms.popPose()
            ms.pushPose()
            ms.translate(side * 3.5 / 16, -2.5 / 16, -0.485)
            ms.mulPose(Axis.YP.rotationDegrees((-side * (10.0 + 37.0 * chomp + idle * 3.0)).toFloat()))
            mandible.compile(ms.last(), vertices, frontLight, overlay, 1f, 1f, 1f, 1f)
            ms.translate(0.0, 0.0, -3.6 / 16)
            ms.mulPose(Axis.YP.rotationDegrees(side * 44f))
            fang.compile(ms.last(), vertices, frontLight, overlay, 1f, 1f, 1f, 1f)
            ms.popPose()
        }
        if (state.getValue(WanderliteSpiderCoreBlock.SADDLED)) {
            for (part in saddle) part.compile(ms.last(), vertices, topLight, overlay, 1f, 1f, 1f, 1f)
            for (side in listOf(-1, 1)) {
                val sideDir = if (side < 0) facing.clockWise else facing.counterClockWise
                val sideLight = if (level != null) LevelRenderer.getLightColor(level, core.blockPos.relative(sideDir)) else topLight
                ms.pushPose()
                ms.translate(side * 0.506, 0.0, 0.0)
                strap.compile(ms.last(), vertices, sideLight, overlay, 1f, 1f, 1f, 1f)
                buckle.compile(ms.last(), vertices, sideLight, overlay, 1f, 1f, 1f, 1f)
                ms.popPose()
            }
        }
        ms.popPose()
    }
}
