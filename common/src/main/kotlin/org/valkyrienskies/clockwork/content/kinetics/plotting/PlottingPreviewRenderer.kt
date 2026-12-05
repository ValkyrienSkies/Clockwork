package org.valkyrienskies.clockwork.content.kinetics.plotting

import com.mojang.blaze3d.platform.GlStateManager
import com.mojang.blaze3d.platform.Lighting
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.BufferBuilder
import com.mojang.blaze3d.vertex.BufferUploader
import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.Tesselator
import com.mojang.blaze3d.vertex.VertexFormat
import com.mojang.math.Axis
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.renderer.GameRenderer
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.lwjgl.opengl.GL11
import org.valkyrienskies.clockwork.ClockworkBlocks
import org.valkyrienskies.clockwork.content.kinetics.combobulator.CombobulatorBlock
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

internal class PlottingScene(val nodes: List<PlottingNode>, val mode: PlottingExportMode) {
    val cells = nodes.associateBy { it.worldPos }
    val states: Map<BlockPos, BlockState>
    val wires: List<PlottingWire>
    val bounds = if (nodes.isEmpty()) AABB(BlockPos.ZERO) else AABB(
        nodes.minOf { it.x }.toDouble(), nodes.minOf { it.layer }.toDouble(), nodes.minOf { it.y }.toDouble(),
        nodes.maxOf { it.x } + 1.0, nodes.maxOf { it.layer } + 1.0, nodes.maxOf { it.y } + 1.0)

    init {
        val blocks = cells.mapNotNull { (pos, node) -> state(node)?.let { pos to it } }.toMap()
        states = blocks.mapValues { (pos, state) ->
            if (!CombobulatorBlock.connects(state)) state
            else CombobulatorBlock.CONNECTIONS.entries.fold(state) { connected, (side, property) ->
                connected.setValue(property, blocks[pos.relative(side)]?.let(CombobulatorBlock::connects) == true)
            }
        }
        val byId = nodes.associateBy { it.id }
        wires = buildList {
            for (sink in nodes) for (port in 0 until sink.inputCount) {
                val source = byId[sink.input(port).source] ?: continue
                add(PlottingWire(source, sink, port))
            }
        }
    }

    private fun state(n: PlottingNode): BlockState? = when (n.kind) {
        PlottingKind.FUNCTION -> ClockworkBlocks.COMBOBULATOR.defaultState
            .setValue(BlockStateProperties.HORIZONTAL_FACING, n.facing)
            .setValue(CombobulatorBlock.FUNCTION_GROUP, n.operation.function.group)
        PlottingKind.RELAY -> relay(n.worldDirection(0))
        PlottingKind.CONSTANT -> null
        PlottingKind.INPUT, PlottingKind.OUTPUT -> when (mode) {
            PlottingExportMode.CIRCUIT_ONLY -> null
            PlottingExportMode.STUB_IO_RELAYS -> relay(if (n.kind == PlottingKind.INPUT) n.worldDirection(-1).opposite else n.worldDirection(0))
            PlottingExportMode.INCLUDE_DEVICES -> ResourceLocation.tryParse(n.device)?.let {
                BuiltInRegistries.BLOCK.getOptional(it).orElse(null)?.defaultBlockState()?.takeUnless { state -> state.isAir }?.rotate(n.blockRotation)
            }
        }
    }

    private fun relay(side: Direction) = ClockworkBlocks.THINKABLE_RELAY.defaultState.setValue(BlockStateProperties.FACING, side)
}

internal class PlottingWire(val source: PlottingNode, val sink: PlottingNode, val port: Int) {
    val type = sink.input(port).connection
    val seed = sink.id * 3 + port
    val outDir = if (type == PlottingConnection.LINK) source.worldDirection(-1) else source.cableOutputDirection(sink, port)
    val inDir = sink.worldDirection(port)
    val valid = when (type) {
        PlottingConnection.ADJACENT -> sink.touches(source, port)
        PlottingConnection.THINKABLE -> source.kind == PlottingKind.CONSTANT || cableInRange(source, sink, port)
        PlottingConnection.LINK -> true
    }
    val start = source.faceCenter(outDir)
    val end = sink.faceCenter(inDir)
    val points by lazy {
        val distance = start.distanceTo(end)
        val reach = (distance * .4).coerceIn(.5, 3.0)
        val wireless = type == PlottingConnection.LINK
        val a = if (wireless) start.add(0.0, reach, 0.0) else start.relative(outDir, reach)
        val b = if (wireless) end.add(0.0, reach, 0.0) else end.relative(inDir, reach)
        val steps = (distance * 6).toInt().coerceIn(12, 128)
        List(steps + 1) { i ->
            val t = i.toDouble() / steps
            val u = 1 - t
            start.scale(u*u*u).add(a.scale(3*u*u*t)).add(b.scale(3*u*t*t)).add(end.scale(t*t*t))
        }
    }
    val lengths by lazy {
        DoubleArray(points.size).also { lengths ->
            for (i in 1..points.lastIndex) lengths[i] = lengths[i - 1] + points[i].distanceTo(points[i - 1])
        }
    }
    val rings by lazy {
        var side = if (outDir.axis == Direction.Axis.Y) Vec3(1.0, 0.0, 0.0) else Vec3(0.0, 1.0, 0.0)
        points.mapIndexed { i, point ->
            val tangent = points[minOf(i + 1, points.lastIndex)].subtract(points[max(0, i - 1)]).normalize()
            val projected = side.subtract(tangent.scale(side.dot(tangent)))
            side = if (projected.lengthSqr() > 1e-8) projected.normalize() else tangent.cross(
                if (abs(tangent.y) < .9) Vec3(0.0, 1.0, 0.0) else Vec3(1.0, 0.0, 0.0)).normalize()
            val across = side.scale(.13)
            val up = tangent.cross(side).scale(.13)
            arrayOf(point.subtract(across).subtract(up), point.add(across).subtract(up),
                point.add(across).add(up), point.subtract(across).add(up))
        }
    }
}

internal class PlottingPreviewRenderer {
    private var yaw = -35f
    private var pitch = 28f
    private var zoom = 1.0
    private var panX = 0.0
    private var panY = 0.0

    fun reset() {
        yaw = -35f; pitch = 28f; zoom = 1.0; panX = 0.0; panY = 0.0
    }

    fun drag(button: Int, dx: Double, dy: Double) {
        if (button == 0) {
            yaw = (yaw + dx.toFloat() * .7f) % 360f
            pitch = (pitch + dy.toFloat() * .7f).coerceIn(-85f, 85f)
        } else {
            panX += dx; panY += dy
        }
    }

    fun scroll(delta: Double) { zoom = (zoom * 1.15.pow(delta)).coerceIn(.15, 8.0) }

    fun draw(g: GuiGraphics, scene: PlottingScene, left: Int, top: Int, right: Int, bottom: Int,
             layer: Int, selected: Int?, time: Double, layerLabel: Component) {
        val pose = g.pose()
        val bounds = scene.bounds
        val center = bounds.center
        val diameter = sqrt(bounds.xsize.pow(2) + bounds.ysize.pow(2) + bounds.zsize.pow(2))
        val extent = max(1, minOf(right - left, bottom - top) - 16)
        val scale = (minOf(80.0, extent / (diameter + 1.5)) * zoom).toFloat()
        val depthRadius = diameter / 2 + abs(layer - center.y) + 5
        val depthRatio = minOf(1.0, 260 / (depthRadius * scale)).toFloat()
        val rotation = Axis.XP.rotationDegrees(pitch).mul(Axis.YP.rotationDegrees(yaw))
        g.flush()
        try {
            RenderSystem.depthMask(true)
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX)
            RenderSystem.enableDepthTest()
            RenderSystem.depthFunc(GL11.GL_LEQUAL)
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f)
            Lighting.setupFor3DItems()
            pose.pushPose()
            try {
                pose.translate((left + right) / 2.0 + panX, (top + bottom) / 2.0 + panY, 100.0)
                pose.scale(scale, scale, scale)
                pose.mulPoseMatrix(Matrix4f().scaling(1f, -1f, depthRatio))
                pose.mulPose(rotation)
                pose.translate(-center.x, -center.y, -center.z)
                drawBlocks(g, scene)
                RenderSystem.enableDepthTest()
                RenderSystem.enableBlend()
                RenderSystem.defaultBlendFunc()
                RenderSystem.disableCull()
                drawCables(g, scene, time)
                drawAdjacentBars(g, scene, rotation)
                RenderSystem.depthMask(false)
                lines(g) { drawGrid(bounds, layer); drawMarkers(scene, layer, selected); drawConnections(scene) }
            } finally { pose.popPose() }
            RenderSystem.disableDepthTest()
            gizmo(g, left + 21, top + 22, rotation, layerLabel)
            g.flush()
        } finally {
            RenderSystem.depthMask(true)
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX)
            Lighting.setupForFlatItems()
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f)
            RenderSystem.defaultBlendFunc()
            RenderSystem.enableCull()
            RenderSystem.disableDepthTest()
        }
    }

    private fun drawBlocks(g: GuiGraphics, scene: PlottingScene) {
        val renderer = Minecraft.getInstance().blockRenderer
        val pose = g.pose()
        for ((pos, state) in scene.states) {
            pose.pushPose()
            try {
                pose.translate(pos.x.toDouble(), pos.y.toDouble(), pos.z.toDouble())
                renderer.renderSingleBlock(state, pose, g.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY)
            } finally { pose.popPose() }
        }
        g.bufferSource().endBatch()
    }

    private fun drawCables(g: GuiGraphics, scene: PlottingScene, time: Double) {
        val cables = scene.wires.filter { it.type == PlottingConnection.THINKABLE }
        if (cables.isEmpty()) return
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader)
        RenderSystem.setShaderTexture(0, PlottingWireRenderer.SIDE)
        RenderSystem.bindTexture(RenderSystem.getShaderTexture(0))
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT)
        val builder = Tesselator.getInstance().builder
        val matrix = g.pose().last().pose()
        fun mesh(glow: Boolean) {
            builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR)
            for (cable in cables) {
                val color = if (cable.valid) 0xffffff else PlottingWireRenderer.WARNING_RED
                val pulse = if (glow) PlottingWireRenderer.pulse(time, cable.seed) else -1.0
                if (glow && pulse !in 0.0..1.0) continue
                val lengths = cable.lengths
                fun alpha(i: Int) = if (!glow) 255 else
                    ((1 - abs(lengths[i] - pulse * lengths.last()) / .9).coerceIn(0.0, 1.0) * 255).toInt()
                fun vertex(i: Int, corner: Int, u: Float, alpha: Int) {
                    val p = cable.rings[i][corner]
                    builder.vertex(matrix, p.x.toFloat(), p.y.toFloat(), p.z.toFloat())
                        .uv(u, (lengths[i] / .625).toFloat())
                        .color(color shr 16 and 255, color shr 8 and 255, color and 255, alpha).endVertex()
                }
                for (i in 0 until lengths.lastIndex) {
                    val a = alpha(i)
                    val b = alpha(i + 1)
                    if (a == 0 && b == 0) continue
                    for (face in 0..3) {
                        val next = (face + 1) % 4
                        vertex(i, face, 0f, a); vertex(i, next, 1f, a)
                        vertex(i + 1, next, 1f, b); vertex(i + 1, face, 0f, b)
                    }
                }
            }
            BufferUploader.drawWithShader(builder.end())
        }
        mesh(false)
        if (time >= 0) {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE)
            RenderSystem.depthMask(false)
            mesh(true)
            RenderSystem.depthMask(true)
            RenderSystem.defaultBlendFunc()
        }
    }

    private class Lines(val buffer: BufferBuilder, val matrix: Matrix4f) {
        fun line(x1: Double, y1: Double, z1: Double, x2: Double, y2: Double, z2: Double, color: Int) {
            fun vertex(x: Double, y: Double, z: Double) {
                buffer.vertex(matrix, x.toFloat(), y.toFloat(), z.toFloat())
                    .color(color shr 16 and 255, color shr 8 and 255, color and 255, color ushr 24).endVertex()
            }
            vertex(x1, y1, z1); vertex(x2, y2, z2)
        }

        fun line(a: Vec3, b: Vec3, color: Int) = line(a.x, a.y, a.z, b.x, b.y, b.z, color)

        fun box(b: AABB, color: Int) {
            val xs = doubleArrayOf(b.minX, b.maxX)
            val ys = doubleArrayOf(b.minY, b.maxY)
            val zs = doubleArrayOf(b.minZ, b.maxZ)
            for (x in xs) for (y in ys) line(x, y, b.minZ, x, y, b.maxZ, color)
            for (x in xs) for (z in zs) line(x, b.minY, z, x, b.maxY, z, color)
            for (y in ys) for (z in zs) line(b.minX, y, z, b.maxX, y, z, color)
        }
    }

    private fun lines(g: GuiGraphics, draw: Lines.() -> Unit) {
        RenderSystem.setShader(GameRenderer::getPositionColorShader)
        val buffer = Tesselator.getInstance().builder
        buffer.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR)
        Lines(buffer, g.pose().last().pose()).draw()
        BufferUploader.drawWithShader(buffer.end())
    }

    private fun drawAdjacentBars(g: GuiGraphics, scene: PlottingScene, rotation: Quaternionf) {
        val bars = scene.wires.filter { it.type == PlottingConnection.ADJACENT && it.start.distanceToSqr(it.end) >= 1e-8 }
        if (bars.isEmpty()) return
        val camera = rotation.transformInverse(Vector3f(0f, 0f, 1f))
        val normal = Vec3(camera.x.toDouble(), camera.y.toDouble(), camera.z.toDouble())
        RenderSystem.setShader(GameRenderer::getPositionColorShader)
        val buffer = Tesselator.getInstance().builder
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR)
        for (bar in bars) {
            val across = bar.end.subtract(bar.start).cross(normal).normalize().scale(.055)
            val color = if (bar.valid) 0xe6bd6b else PlottingWireRenderer.WARNING_RED
            for (p in listOf(bar.start.subtract(across), bar.start.add(across), bar.end.add(across), bar.end.subtract(across))) {
                buffer.vertex(g.pose().last().pose(), p.x.toFloat(), p.y.toFloat(), p.z.toFloat())
                    .color(color shr 16 and 255, color shr 8 and 255, color and 255, 255).endVertex()
            }
        }
        BufferUploader.drawWithShader(buffer.end())
    }

    private fun Lines.drawGrid(b: AABB, layer: Int) {
        val y = layer.toDouble() - .006
        val minX = b.minX - 1
        val maxX = b.maxX + 1
        val minZ = b.minZ - 1
        val maxZ = b.maxZ + 1
        for (x in minX.toInt()..maxX.toInt()) line(x.toDouble(), y, minZ, x.toDouble(), y, maxZ, 0x76658b92)
        for (z in minZ.toInt()..maxZ.toInt()) line(minX, y, z.toDouble(), maxX, y, z.toDouble(), 0x76658b92)
    }

    private fun Lines.drawMarkers(scene: PlottingScene, layer: Int, selected: Int?) {
        for (node in scene.nodes) {
            val pos = node.worldPos
            val b = AABB(pos)
            when {
                node.kind == PlottingKind.CONSTANT -> {
                    val paper = AABB.ofSize(b.center, .64, .06, .54)
                    box(paper, 0xcae5dac1.toInt())
                    for (t in listOf(-.06, .06)) {
                        val x = b.center.x + t
                        val z = b.center.z + t
                        line(x, paper.maxY, paper.minZ + .08, x, paper.maxY, paper.maxZ - .08, 0xcfe5dac1.toInt())
                        line(paper.minX + .1, paper.maxY, z, paper.maxX - .1, paper.maxY, z, 0xcfe5dac1.toInt())
                    }
                }
                pos !in scene.states -> box(b.deflate(.06), 0xa387bfcb.toInt())
                scene.mode == PlottingExportMode.STUB_IO_RELAYS && (node.kind == PlottingKind.INPUT || node.kind == PlottingKind.OUTPUT) ->
                    box(b.inflate(.008), 0xc58ccfdb.toInt())
            }
            if (node.layer == layer) box(AABB(b.minX - .01, b.minY + .02, b.minZ - .01,
                b.maxX + .01, b.minY + .02, b.maxZ + .01), 0xaf7ac1bb.toInt())
            if (node.id == selected) box(b.inflate(.025), 0xffe6bd6b.toInt())
        }
    }

    private fun Lines.drawConnections(scene: PlottingScene) {
        for (wire in scene.wires) when (wire.type) {
            PlottingConnection.THINKABLE -> Unit
            PlottingConnection.LINK -> {
                val path = wire.points
                for (i in 0 until path.lastIndex step 2) line(path[i], path[i + 1], 0xff86d6ec.toInt())
            }
            PlottingConnection.ADJACENT -> {
                val color = if (wire.valid) 0xffe6bd6b.toInt() else 0xffe05555.toInt()
                if (wire.start.distanceToSqr(wire.end) < 1e-8) {
                    val axis = wire.inDir.axis
                    box(AABB.ofSize(wire.end, if (axis == Direction.Axis.X) .10 else 1.025,
                        if (axis == Direction.Axis.Y) .10 else 1.025, if (axis == Direction.Axis.Z) .10 else 1.025), color)
                }
            }
        }
    }

    private fun gizmo(g: GuiGraphics, x: Int, y: Int, rotation: Quaternionf, label: Component) {
        val font = Minecraft.getInstance().font
        val axes = listOf(Vector3f(1f, 0f, 0f), Vector3f(0f, 1f, 0f), Vector3f(0f, 0f, 1f)).map(rotation::transform)
        val colors = intArrayOf(0xffec8880.toInt(), 0xff97d39a.toInt(), 0xff8cbbee.toInt())
        lines(g) {
            axes.forEachIndexed { i, v ->
                line(x.toDouble(), y.toDouble(), 0.0, x + 11.0 * v.x, y - 11.0 * v.y, 0.0, colors[i])
            }
        }
        axes.forEachIndexed { i, v ->
            g.drawString(font, "${'X' + i}", (x + 16 * v.x).toInt() - 2, (y - 16 * v.y).toInt() - 4, colors[i], true)
        }
        g.drawString(font, label, x + 24, y - 5, 0xffe1d8be.toInt(), true)
    }
}
