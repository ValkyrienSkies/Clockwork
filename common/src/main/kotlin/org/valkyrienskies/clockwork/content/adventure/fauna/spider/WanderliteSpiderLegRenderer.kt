package org.valkyrienskies.clockwork.content.adventure.fauna.spider

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.model.geom.ModelPart
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.entity.EntityRenderer
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.core.Direction
import org.joml.Quaternionf
import org.joml.Vector3d
import org.valkyrienskies.clockwork.ClockworkMod
import org.valkyrienskies.core.api.util.GameTickOnly
import org.valkyrienskies.mod.common.getLoadedShipManagingPos
import java.util.EnumSet
import kotlin.math.sin

internal fun spiderBox(u: Int, v: Int, x: Number, y: Number, z: Number, width: Number, height: Number, depth: Number) =
    ModelPart.Cube(u, v, x.toFloat(), y.toFloat(), z.toFloat(), width.toFloat(), height.toFloat(), depth.toFloat(),
        0f, 0f, 0f, false, 32f, 32f, EnumSet.allOf(Direction::class.java))

@OptIn(GameTickOnly::class)
class WanderliteSpiderLegRenderer(context: EntityRendererProvider.Context) : EntityRenderer<WanderliteSpiderLegEntity>(context) {
    private val texture = ClockworkMod.asResource("textures/entity/wanderlite_spider_leg.png")
    private val femur = listOf(spiderBox(0, 0, -2, 0, -2, 4, 7, 4), spiderBox(0, 4, -1.5, 7, -1.5, 3, 9, 3))
    private val tibia = listOf(spiderBox(16, 0, -1.5, 0, -1.5, 3, 6, 3), spiderBox(16, 7, -1, 6, -1, 2, 8, 2),
        spiderBox(25, 8, -0.5, 14, -0.5, 1, 2, 1))
    private val socket = spiderBox(0, 17, -2.5, -2.5, -2.5, 5, 5, 5)
    private val crystal = spiderBox(20, 20, -1.5, -1.5, -1.5, 3, 3, 3)
    private val kneePin = spiderBox(0, 27, -2.75, -1, -1, 5.5, 2, 2)

    override fun getTextureLocation(entity: WanderliteSpiderLegEntity) = texture

    override fun render(entity: WanderliteSpiderLegEntity, yaw: Float, partialTick: Float, ms: PoseStack,
                        buffers: MultiBufferSource, light: Int) {
        val slot = entity.slot ?: return
        if (entity.segment != 0 || entity.growth <= 0f) return
        val ship = (entity.level() as ClientLevel).getLoadedShipManagingPos(entity.corePos) ?: return
        if (ship.id != entity.shipId) return
        val transform = ship.renderTransform
        val scale = transform.shipToWorldScaling.x()
        val hip = transform.shipToWorld.transformPosition(slot.hip(entity.corePos, entity.facing))
        val outward = transform.shipToWorldRotation.transform(slot.stance(entity.facing)).normalize()
        val toe = entity.renderFoot(partialTick)
        SpiderLeg.clampReach(hip, toe, SpiderLeg.REACH * scale * 0.995)
        val up = transform.shipToWorldRotation.transform(Vector3d(0.0, 1.0, 0.0))
        val strain = ((entity.strain - 0.75) / 0.5).coerceIn(0.0, 1.0)
        val clock = (entity.level().gameTime % 10000 + partialTick + slot.ordinal * 1.3) * 2.43
        outward.rotateAxis(strain * sin(clock) * 0.12, up.x, up.y, up.z)
        val knee = SpiderLeg.knee(hip, toe, outward, up, scale)
        val growth = entity.growth.toDouble()
        hip.lerp(knee, growth, knee)
        hip.lerp(toe, growth, toe)
        val origin = entity.getPosition(partialTick)
        val width = (scale * (0.25 + 0.75 * growth)).toFloat()
        val overlay = OverlayTexture.pack(0, OverlayTexture.v(entity.hurtTicks > 0))
        val vertices = buffers.getBuffer(RenderType.entityCutoutNoCull(texture))
        ms.pushPose()
        ms.translate(hip.x - origin.x, hip.y - origin.y, hip.z - origin.z)
        val kneeLocal = knee.sub(hip)
        val toeLocal = toe.sub(hip)
        segment(ms, vertices, femur, kneeLocal, SpiderLeg.FEMUR * scale * growth, width, light, overlay)
        joint(ms, vertices, width, light, overlay)
        ms.translate(kneeLocal.x, kneeLocal.y, kneeLocal.z)
        segment(ms, vertices, tibia, toeLocal.sub(kneeLocal), SpiderLeg.TIBIA * scale * growth, width, light, overlay)
        joint(ms, vertices, width, light, overlay)
        ms.popPose()
    }

    private fun segment(ms: PoseStack, vertices: VertexConsumer, shell: List<ModelPart.Cube>, delta: Vector3d,
                        maxLength: Double, width: Float, light: Int, overlay: Int) {
        val length = delta.length()
        if (length < 1e-5) return
        val axis = delta.div(length, Vector3d())
        ms.pushPose()
        ms.mulPose(Quaternionf().rotationTo(0f, 1f, 0f, axis.x.toFloat(), axis.y.toFloat(), axis.z.toFloat()))
        ms.scale(width, minOf(length, maxLength).toFloat(), width)
        for (part in shell) part.compile(ms.last(), vertices, light, overlay, 1f, 1f, 1f, 1f)
        ms.popPose()
    }

    private fun joint(ms: PoseStack, vertices: VertexConsumer, width: Float, light: Int, overlay: Int) {
        ms.pushPose()
        ms.scale(width, width, width)
        socket.compile(ms.last(), vertices, light, overlay, 1f, 1f, 1f, 1f)
        kneePin.compile(ms.last(), vertices, LightTexture.FULL_BRIGHT, overlay, 1f, 1f, 1f, 1f)
        ms.translate(0.0, 0.12, 0.0)
        ms.mulPose(Quaternionf().rotationY(0.78f))
        crystal.compile(ms.last(), vertices, LightTexture.FULL_BRIGHT, overlay, 1f, 1f, 1f, 1f)
        ms.popPose()
    }
}
