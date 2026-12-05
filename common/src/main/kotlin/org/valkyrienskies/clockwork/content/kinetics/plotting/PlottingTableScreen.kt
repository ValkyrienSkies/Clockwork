package org.valkyrienskies.clockwork.content.kinetics.plotting

import com.simibubi.create.AllBlocks
import com.simibubi.create.CreateClient
import com.simibubi.create.foundation.gui.AllIcons
import com.simibubi.create.foundation.gui.widget.IconButton
import net.createmod.catnip.gui.AbstractSimiScreen
import net.createmod.catnip.gui.element.GuiGameElement
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.Minecraft
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.screens.ConfirmScreen
import net.minecraft.Util
import net.minecraft.network.chat.Component
import net.minecraft.nbt.CompoundTag
import net.minecraft.util.FormattedCharSequence
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.Items
import org.lwjgl.glfw.GLFW
import org.valkyrienskies.clockwork.content.schematics.VdexSketchSound
import org.valkyrienskies.clockwork.content.kinetics.combobulator.CombobulatorComparison
import org.valkyrienskies.clockwork.content.kinetics.combobulator.CombobulatorFace
import org.valkyrienskies.clockwork.content.kinetics.combobulator.CombobulatorFunction
import java.util.Locale
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow

class PlottingTableScreen(private val be: PlottingTableBlockEntity) : AbstractSimiScreen(tr("title")) {
    private val schematicsDir = Minecraft.getInstance().gameDirectory.toPath().resolve("schematics")
    private val files = PlottingPlanFiles(schematicsDir.resolve("plotting"))
    private var fileMessage: Component? = null
    private val documents = loadDocuments()
    private var activePlan = 0
    private var plan: PlottingPlan
        get() = documents[activePlan].plan
        set(value) { documents[activePlan] = documents[activePlan].copy(plan = value) }
    private val simulation = PlottingSimulation().apply { reset(plan) }
    private val wireRenderer = PlottingWireRenderer()
    private val previewRenderer = PlottingPreviewRenderer()
    private var scene: PlottingScene? = null
    private var currentLayer = plan.nodes.minOfOrNull { it.layer } ?: 0
    private var onionSkin = true
    private var preview3D = false
    private var exportMode = PlottingExportMode.STUB_IO_RELAYS
    private var compiledNodes: List<PlottingNode>? = null
    private var compiledMode: PlottingExportMode? = null
    private lateinit var compiled: CompiledSchematic
    private var orbitButton: Int? = null
    private val devices by lazy { minecraft?.level?.let(PlottingDevices::discover) ?: emptyList() }
    private var dropdown: PlottingDropdown? = null
    private var contextMenu: PlottingContextMenu? = null
    private var rightClick: Pair<Double, Double>? = null
    private val undo = ArrayDeque<PlottingPlan>()
    private val redo = ArrayDeque<PlottingPlan>()
    private var selected: Int? = null
    private var placing: PlottingKind? = null
    private var wire: Int? = null
    private var dragging: Int? = null
    private var panning = false
    private var panX = 16.0
    private var panY = 16.0
    private var zoom = 1.0
    private var playing = false
    private var speed = 1
    private var clock = 0
    private var ioTab = false
    private var selectedInput = 0
    private var rebuildPending = false
    private var closing = false
    private var inspectorScroll = 0
    private var inspectorContentBottom = 0
    private var buildingInspector = false
    private var sketchSound: VdexSketchSound? = null
    private data class Label(val x: Int, val y: Int, val text: FormattedCharSequence, val color: Int)
    private val labels = mutableListOf<Label>()
    private val invalid = mutableSetOf<String>()
    private var save: IconButton? = null
    private var saveWithoutClosing: IconButton? = null
    private val left get() = guiLeft + 32
    private val top get() = guiTop + 51
    private val right get() = guiLeft + windowWidth - 166
    private val bottom get() = guiTop + windowHeight - 25
    private val inspector get() = windowWidth - 158
    private val cell get() = 64.0 * zoom
    private val node get() = plan.nodes.firstOrNull { it.id == selected }

    override fun init() {
        contextMenu = null
        rightClick = null
        dragging = null
        panning = false
        orbitButton = null
        setWindowSize((width - 12).coerceAtMost(1000), (height - 12).coerceAtMost(650))
        super.init()
        rebuild()
    }

    private fun rebuild() {
        dropdown = null
        clearWidgets()
        setFocused(null)
        labels.clear()
        invalid.clear()
        inspectorContentBottom = 0
        button(inspector, 55, 40, "plans", Component.literal("${activePlan + 1}/${documents.size}")) {
            activePlan = (activePlan + 1) % documents.size
            changePlan()
        }
        button(inspector + 44, 55, 26, "new", Component.literal("+")) {
            if (documents.size < PlottingPlanFiles.MAX_DOCUMENTS) {
                documents.add(PlottingDocument(PlottingPlan("Plan ${documents.size + 1}"))); activePlan = documents.lastIndex; changePlan()
            }
        }
        button(inspector + 74, 55, 32, "copy", Component.literal("++")) {
            if (documents.size < PlottingPlanFiles.MAX_DOCUMENTS) {
                documents.add(PlottingDocument(plan.copy(name = (plan.name + " copy").take(40)))); activePlan = documents.lastIndex; changePlan()
            }
        }
        val delete = addRenderableWidget(IconButton(guiLeft + inspector + 132, guiTop + 55, AllIcons.I_TRASH)
            .withCallback<IconButton> { deletePlan() })
        delete.setToolTip(tr("delete_plan"))
        textBox(112, 4, windowWidth - 142, plan.name) { plan = plan.copy(name = it) }
        save = addRenderableWidget(IconButton(guiLeft + windowWidth - 23, guiTop + windowHeight - 21, AllIcons.I_CONFIRM)
            .withCallback { savePlans(true) })
        save?.setToolTip(tr("save"))
        saveWithoutClosing = addRenderableWidget(IconButton(guiLeft + windowWidth - 45, guiTop + windowHeight - 21, AllIcons.I_CONFIG_SAVE)
            .withCallback { savePlans(false) })
        saveWithoutClosing?.setToolTip(tr("save_files"))
        toolbarButton(6, 44, if (playing) "pause" else "play") { playing = !playing; rebuildPending = true }
        toolbarButton(52, 40, "step") { playing = false; simulation.tick(plan); rebuildPending = true }
        toolbarButton(94, 42, "reset") { reset(); rebuildPending = true }
        toolbarButton(138, 34, "speed", Component.literal("${20 / speed}t/s")) {
            speed = when (speed) { 1 -> 4; 4 -> 20; else -> 1 }; rebuildPending = true
        }
        toolbarButton(174, 28, "home", Component.literal("⌂")) {
            if (preview3D) previewRenderer.reset() else { panX = 16.0; panY = 16.0; zoom = 1.0 }
        }
        toolbarButton(204, 25, "undo", Component.literal("<")) { history(undo, redo) }
        toolbarButton(231, 25, "redo", Component.literal(">")) { history(redo, undo) }
        val layers = plan.nodes.map { it.layer }.distinct().sorted()
        toolbarButton(260, 24, "layer_down", Component.literal("▼")) { stepLayer(-1) }.active = currentLayer > -PlottingPlan.LAYER_LIMIT
        toolbarButton(286, 42, "layer", tr("layer", currentLayer), tr("layer_jump", layers.joinToString().ifEmpty { "—" })) {
            setLayer(layers.firstOrNull { it > currentLayer } ?: layers.firstOrNull() ?: 0)
        }
        toolbarButton(330, 24, "layer_up", Component.literal("▲")) { stepLayer(1) }.active = currentLayer < PlottingPlan.LAYER_LIMIT
        toolbarButton(356, 28, "onion_skin", Component.literal(if (onionSkin) "◎" else "○")) {
            onionSkin = !onionSkin; rebuildPending = true
        }.active = !preview3D
        toolbarButton(386, 32, if (preview3D) "view_2d" else "view_3d", Component.literal(if (preview3D) "2D" else "3D")) {
            preview3D = !preview3D
            dragging = null; rightClick = null; panning = false; orbitButton = null
            wire = null; placing = null; rebuildPending = true
        }
        PlottingKind.entries.forEachIndexed { i, kind ->
            button(6, 55 + i * 22, 22, "kind.${kind.name.lowercase()}", Component.literal(kindSymbol(kind))) {
                placing = kind; wire = null; playing = false; fileMessage = null; rebuildPending = true
            }.active = !preview3D
        }
        val folder = IconButton(guiLeft + windowWidth - 25, guiTop + 4, AllIcons.I_OPEN_FOLDER)
        folder.withCallback<IconButton> {
            fileAction {
                Files.createDirectories(files.directory)
                Util.getPlatform().openFile(files.directory.toFile())
            }
        }
        folder.setToolTip(tr("folder"))
        addRenderableWidget(folder)
        button(6, 55 + PlottingKind.entries.size * 22, 22, "reload", Component.literal("R")) {
            playing = false
            if (documents.any { it.dirty }) minecraft?.setScreen(ConfirmScreen({ reload ->
                if (reload) reloadDocuments()
                minecraft?.setScreen(this)
            }, tr("reload"), tr("reload_confirm"))) else reloadDocuments()
        }
        buildingInspector = true
        inspector()
        buildingInspector = false
        if (inspectorScroll > maxInspectorScroll()) {
            inspectorScroll = maxInspectorScroll()
            rebuild()
        }
    }

    private fun inspector() {
        val n = node
        if (n == null) {
            overview()
            return
        }
        label(inspector, 53, Component.literal("#${n.id} ").append(tr("kind.${n.kind.name.lowercase()}"))
            .append(" (").append(tr("layer", n.layer)).append(")"))
        textBox(inspector, 67, 150, n.name) { update(n.id, reset = false) { old -> old.copy(name = it) } }
        val hasPortSettings = n.inputCount > 0 || n.kind == PlottingKind.FUNCTION || (n.kind == PlottingKind.INPUT && n.device.isEmpty())
        button(inspector, 89, 72, "settings") { ioTab = false; rebuildPending = true }.active = n.kind != PlottingKind.RELAY
        button(inspector + 76, 89, 74, "io") { ioTab = true; rebuildPending = true }.active = hasPortSettings
        var y = 239
        if ((ioTab && hasPortSettings) || n.kind == PlottingKind.RELAY) {
            y = portInspector(n)
        } else if (n.kind == PlottingKind.FUNCTION) {
            button(inspector, 113, 150, "function", functionName(n)) {
                val f = CombobulatorFunction.entries[(n.operation.function.ordinal + 1) % CombobulatorFunction.entries.size]
                update(n.id) { old ->
                    var next = old.copy(operation = old.operation.copy(function = f))
                    for (port in old.inputCount until next.inputCount) {
                        if ((-1 until port).any { next.face(it) == next.face(port) })
                            next = next.withPortFace(port, next.availableFaces(port).first())
                    }
                    next
                }
                rebuildPending = true
            }
            when {
                n.operation.function == CombobulatorFunction.COMPARE -> {
                    button(inspector, 137, 150, "comparison", Component.translatable("gui.vs_clockwork.combobulator.compare.${n.operation.comparison.name.lowercase()}")) {
                        val comparison = CombobulatorComparison.entries[(n.operation.comparison.ordinal + 1) % CombobulatorComparison.entries.size]
                        update(n.id) { it.copy(operation = it.operation.copy(comparison = comparison)) }; rebuildPending = true
                    }
                    label(inspector, 161, tr("tolerance"))
                    numeric(inspector, 172, "tolerance", n.operation.tolerance, 0.0) { v -> update(n.id) { it.copy(operation = it.operation.copy(tolerance = v)) } }
                }
                n.operation.function.timed -> {
                    label(inspector, 140, tr("duration"))
                    numeric(inspector, 153, "ticks", n.operation.ticks.toDouble(), 1.0, 1200.0, true) { v ->
                        update(n.id) { it.copy(operation = it.operation.copy(ticks = v.toInt())) }
                    }
                }
            }
            if (n.operation.function.booleanOutput) {
                label(inspector, 198, tr("false_true"))
                numeric(inspector, 210, "low", n.operation.low, fieldWidth = 72) { v -> update(n.id) { it.copy(operation = it.operation.copy(low = v)) } }
                numeric(inspector + 78, 210, "high", n.operation.high, fieldWidth = 72) { v -> update(n.id) { it.copy(operation = it.operation.copy(high = v)) } }
            }
        } else {
            val device = devices.firstOrNull { it.id == n.device }
            if (n.kind != PlottingKind.CONSTANT) {
                val choices = listOf<PlottingDevice?>(null) + devices.filter { it.ports(n.kind).isNotEmpty() }
                dropdownButton(113, "device", deviceName(n), choices.map { PlottingChoice(it?.name ?: tr("device.generic"), it?.id ?: "") },
                    choices.indexOf(device).coerceAtLeast(0)) { index ->
                    val next = choices[index]
                    val port = next?.ports(n.kind)?.firstOrNull()
                    update(n.id) { it.copy(device = next?.id ?: "", deviceSide = port?.side ?: Direction.NORTH, reading = port?.reading ?: "") }
                    rebuildPending = true
                }
                val ports = device?.ports(n.kind).orEmpty()
                if (ports.isNotEmpty()) {
                    val selectedPort = ports.firstOrNull { it.side == n.deviceSide && it.reading == n.reading } ?: ports.first()
                    dropdownButton(137, "reading", selectedPort.label(), ports.map { PlottingChoice(it.label(), it.reading) },
                        ports.indexOf(selectedPort)) { index ->
                        val next = ports[index]
                        update(n.id) { it.copy(deviceSide = next.side, reading = next.reading) }
                        rebuildPending = true
                    }
                }
            }
            val offset = if (n.kind != PlottingKind.CONSTANT && device != null) 24 else 0
            if (n.hasOutput) {
                label(inspector, 140 + offset, tr(if (n.kind == PlottingKind.INPUT) "initial_value" else "value"))
                numeric(inspector, 153 + offset, "value", n.value) { v -> update(n.id, reset = false) { it.copy(value = v) } }
            }
            if (n.kind == PlottingKind.INPUT) {
                label(inspector, 179 + offset, tr("test_value"))
                numeric(inspector, 190 + offset, "test_value", simulation.inputValue(n)) { simulation.setInput(n.id, it) }
            }
        }
        button(inspector, y, 72, "rotate") { update(n.id) { it.copy(rotation = (it.rotation + 1) % 4) }; rebuildPending = true }
        button(inspector + 76, y, 74, "delete") { removeSelected() }
        button(inspector, y + 23, 72, "context.move_down", Component.literal("Y−")) { moveLayer(n, -1) }.active = freeCell(n.x, n.y, n.layer - 1)
        button(inspector + 76, y + 23, 74, "context.move_up", Component.literal("Y+")) { moveLayer(n, 1) }.active = freeCell(n.x, n.y, n.layer + 1)
    }

    private fun portInspector(n: PlottingNode): Int {
        var y = 113
        if (n.inputCount > 0) {
            selectedInput = selectedInput.coerceIn(0, n.inputCount - 1)
            val port = selectedInput
            repeat(n.inputCount) { index ->
                button(inspector + index * 50, y, 47, "input", Component.literal("${'A' + index}")) {
                    selectedInput = index; rebuildPending = true
                }.active = port != index
            }
            val binding = n.input(port)
            label(inspector, 137, binding.source?.let { tr("from", it) } ?: tr("constant"))
            numeric(inspector, 151, "binding", binding.constant) { value ->
                update(n.id) { it.copy(inputs = it.inputs.mapIndexed { i, input -> if (i == port) input.copy(constant = value) else input }) }
            }
            button(inspector, 176, 150, "connection.${binding.connection.name.lowercase()}") {
                val next = PlottingConnection.entries[(binding.connection.ordinal + 1) % PlottingConnection.entries.size]
                update(n.id) { it.copy(inputs = it.inputs.mapIndexed { i, input -> if (i == port) input.copy(connection = next) else input }) }
                rebuildPending = true
            }
            button(inspector, 199, 150, "disconnect") { bind(n.id, port, null) }.active = binding.source != null
            faceButton(n, port, 222)
            y = 245
        }
        if (n.kind == PlottingKind.FUNCTION || (n.kind == PlottingKind.INPUT && n.device.isEmpty())) {
            faceButton(n, -1, y)
            y += 23
        }
        return y
    }

    private fun faceButton(n: PlottingNode, port: Int, y: Int) {
        val key = if (port < 0) "output_face" else "face"
        val title = tr(key, faceName(n, port))
        if (n.kind == PlottingKind.OUTPUT && n.device.isNotEmpty()) {
            val ports = devices.firstOrNull { it.id == n.device }?.inputs.orEmpty()
            button(inspector, y, 150, key, title, title) {
                val next = ports[(ports.indexOfFirst { it.side == n.deviceSide } + 1) % ports.size]
                update(n.id) { it.copy(deviceSide = next.side, reading = next.reading) }
                rebuildPending = true
            }.active = ports.size > 1
        } else {
            button(inspector, y, 150, key, title, title) {
                val next = CombobulatorFace.entries[(n.face(port).ordinal + 1) % CombobulatorFace.entries.size]
                update(n.id) { it.withPortFace(port, next) }
                rebuildPending = true
            }
        }
    }

    private fun faceName(n: PlottingNode, port: Int) =
        if (n.device.isNotEmpty() && (n.kind == PlottingKind.INPUT || n.kind == PlottingKind.OUTPUT))
            tr("side.${n.worldDirection(port).serializedName}") else tr("face.${n.face(port).name.lowercase()}")

    private fun compileSchematic(): CompiledSchematic {
        if (compiledNodes !== plan.nodes || compiledMode != exportMode) {
            compiled = PlottingSchematicExporter.compile(plan, exportMode)
            compiledNodes = plan.nodes
            compiledMode = exportMode
        }
        return compiled
    }

    private fun overview() {
        var y = 79
        if (be.plans.isNotEmpty()) {
            button(inspector, y, 150, "import_table") {
                val imported = be.plans.filter { old -> documents.none { it.plan.write() == old.write() } }
                    .take(PlottingPlanFiles.MAX_DOCUMENTS - documents.size)
                documents.addAll(imported.map { PlottingDocument(it) })
                if (imported.isNotEmpty()) { activePlan = documents.size - imported.size; changePlan() }
                fileMessage = tr("imported", imported.size)
            }
            y += 23
        }
        val filename = documents[activePlan].file?.fileName?.toString()
        y = wrappedLabel(y, filename?.let(Component::literal) ?: tr("unsaved_file"))
        val validation = compileSchematic().validation
        val bounds = validation.bounds
        y = wrappedLabel(y + 3, tr("export_summary", bounds.x, bounds.y, bounds.z, validation.blockCount, validation.cableCount))
        y = wrappedLabel(y, tr("export_issues", validation.errors.size, validation.warnings.size)) + 3
        button(inspector, y, 150, "export_mode.${exportMode.name.lowercase()}") {
            exportMode = PlottingExportMode.entries[(exportMode.ordinal + 1) % PlottingExportMode.entries.size]
            fileMessage = null; rebuildPending = true
        }
        val firstError = validation.errors.firstOrNull()?.let(::issueText)
        button(inspector, y + 22, 150, "export", tooltip = firstError ?: tr("export")) { exportSchematic() }.active = firstError == null
        y += 46
        for (issue in (validation.errors + validation.warnings).take(3)) {
            val color = if (issue in validation.errors) 0xffff8880.toInt() else 0xffffcf83.toInt()
            y = wrappedLabel(y, issueText(issue), color) + 3
        }
    }

    private fun issueText(issue: ExportIssue): Component {
        val prefix = issue.nodeId?.let { "#$it " }.orEmpty()
        val port = issue.port?.let { if (it < 0) "> · " else "${'A' + it} · " }.orEmpty()
        return Component.literal(prefix + port + issue.message)
    }

    private fun exportSchematic() {
        val result = compileSchematic()
        val data = result.data ?: run {
            fileMessage = result.validation.errors.firstOrNull()?.let(::issueText)
            return
        }
        val name = plan.name
        val warnings = result.validation.warnings.size
        try {
            val filename = PlottingSchematicExporter.schematicPath(schematicsDir, name)
            if (Files.exists(filename)) confirmOverwrite(name, filename.fileName.toString(), data, warnings)
            else writeExport(name, data, warnings, false)
        } catch (e: Exception) {
            fileMessage = tr("export_failed", e.message ?: e.javaClass.simpleName)
        }
    }

    private fun confirmOverwrite(name: String, filename: String, data: CompoundTag, warnings: Int) {
        minecraft?.setScreen(ConfirmScreen({ confirm ->
            minecraft?.setScreen(this)
            if (confirm) writeExport(name, data, warnings, true)
        }, tr("export_overwrite"), tr("export_overwrite_confirm", filename)))
    }

    private fun writeExport(name: String, data: CompoundTag, warnings: Int, overwrite: Boolean) {
        try {
            val file = PlottingSchematicExporter.writeSchematic(schematicsDir, name, data, overwrite)
            CreateClient.SCHEMATIC_SENDER.refresh()
            editSound(true)
            fileMessage = if (warnings == 0) tr("export_success", file.fileName.toString())
                else tr("export_success_warnings", file.fileName.toString(), warnings)
        } catch (e: FileAlreadyExistsException) {
            if (overwrite) fileMessage = tr("export_failed", e.message ?: name)
            else confirmOverwrite(name, PlottingSchematicExporter.schematicPath(schematicsDir, name).fileName.toString(), data, warnings)
        } catch (e: Exception) {
            fileMessage = tr("export_failed", e.message ?: e.javaClass.simpleName)
        }
    }

    private fun textBox(x: Int, y: Int, w: Int, initial: String, change: (String) -> Unit) {
        val field = EditBox(font, guiLeft + x, guiTop + shifted(y), w, 18, tr("value"))
        field.visible = visible(y)
        field.setMaxLength(40)
        field.value = initial
        field.setResponder(change)
        addRenderableWidget(field)
    }

    private fun numeric(x: Int, y: Int, key: String, value: Double, minimum: Double = -Double.MAX_VALUE,
                        maximum: Double = Double.MAX_VALUE, integer: Boolean = false, fieldWidth: Int = 150, change: (Double) -> Unit) {
        val field = EditBox(font, guiLeft + x, guiTop + shifted(y), fieldWidth, 18, tr(key))
        field.visible = visible(y)
        field.setMaxLength(24)
        field.value = format(value)
        field.setResponder { text ->
            val number = text.toDoubleOrNull()?.takeIf { it.isFinite() && it in minimum..maximum && (!integer || it == floor(it)) }
            if (number == null) { invalid.add(key); field.setTextColor(0xff7777) }
            else { invalid.remove(key); field.setTextColor(0xe0e0e0); change(number) }
        }
        addRenderableWidget(field)
    }

    private fun dropdownButton(y: Int, key: String, title: Component, options: List<PlottingChoice>, selected: Int, change: (Int) -> Unit) {
        val anchorY = guiTop + shifted(y) + 20
        button(inspector, y, 150, key, Component.literal(fit(title.string, 130) + " ▾")) {
            setFocused(null)
            val rows = minOf(7, max(1, (windowHeight - 80) / 20))
            val popupY = minOf(anchorY, bottom - 27 - rows * 20).coerceAtLeast(guiTop + 27)
            dropdown = PlottingDropdown(font, guiLeft + windowWidth - 218, popupY, 210, rows, options, selected,
                change, { dropdown = null })
        }
    }

    private fun toolbarButton(x: Int, w: Int, key: String, title: Component = tr(key), tooltip: Component = tr(key), action: () -> Unit): Button {
        val scale = minOf(1.0, (windowWidth - 12) / (418.0 - 6))
        val start = ((x - 6) * scale).toInt()
        val end = ((x + w - 6) * scale).toInt()
        return button(6 + start, 29, end - start, key, title, tooltip, action)
    }

    private fun button(x: Int, y: Int, w: Int, key: String, title: Component = tr(key), tooltip: Component = tr(key), action: () -> Unit): Button {
        val hint = if (key == "function" && node?.kind == PlottingKind.FUNCTION)
            Component.translatable("gui.vs_clockwork.combobulator.function_hint.${node!!.operation.function.name.lowercase()}") else tooltip
        return addRenderableWidget(Button.builder(title) { action() }.bounds(guiLeft + x, guiTop + shifted(y), w, 18)
            .tooltip(Tooltip.create(hint)).build()).also { it.visible = visible(y) }
    }

    private fun shifted(y: Int) = y + if (buildingInspector) (if (node != null) 26 else 0) - inspectorScroll else 0
    private fun maxInspectorScroll() = max(0, inspectorContentBottom - (windowHeight - 28))
    private fun visible(y: Int, height: Int = 18): Boolean {
        if (!buildingInspector) return true
        val top = shifted(y)
        inspectorContentBottom = max(inspectorContentBottom, top + inspectorScroll + height)
        return top >= 78 && top + height <= windowHeight - 25
    }
    private fun label(x: Int, y: Int, text: Component) {
        if (visible(y, font.lineHeight))
            labels.add(Label(x, shifted(y), Component.literal(fit(text.string, 150)).visualOrderText, LABEL_COLOR))
    }
    private fun wrappedLabel(startY: Int, text: Component, color: Int = LABEL_COLOR): Int {
        var y = startY
        for (line in font.split(text, 150)) {
            if (visible(y, font.lineHeight)) labels.add(Label(inspector, shifted(y), line, color))
            y += font.lineHeight + 1
        }
        return y
    }
    private fun checkpoint() { undo.addLast(plan); while (undo.size > 50) undo.removeFirst(); redo.clear() }
    private fun update(id: Int, reset: Boolean = true, transform: (PlottingNode) -> PlottingNode) {
        checkpoint()
        plan = plan.copy(nodes = plan.nodes.map { if (it.id == id) transform(it) else it })
        if (reset) reset()
    }
    private fun reset() { playing = false; clock = 0; simulation.reset(plan) }
    private fun changePlan() {
        contextMenu = null; rightClick = null
        selected = null; wire = null; placing = null; dragging = null; panning = false; orbitButton = null
        undo.clear(); redo.clear(); panX = 16.0; panY = 16.0; zoom = 1.0
        currentLayer = plan.nodes.minOfOrNull { it.layer } ?: 0
        previewRenderer.reset()
        inspectorScroll = 0
        reset(); rebuildPending = true
    }
    private fun history(from: ArrayDeque<PlottingPlan>, to: ArrayDeque<PlottingPlan>) {
        if (from.isEmpty()) return
        contextMenu = null; rightClick = null
        val selectedId = selected
        to.addLast(plan); plan = from.removeLast()
        select(plan.nodes.firstOrNull { it.id == selectedId })
        wire = null; dragging = null; reset(); rebuildPending = true
    }
    private fun bind(id: Int, port: Int, source: Int?) {
        if (plan.nodes.firstOrNull { it.id == id }?.inputs?.getOrNull(port)?.source == source) {
            wire = null
            return
        }
        update(id) { it.copy(inputs = it.inputs.mapIndexed { i, input -> if (i == port) input.copy(source = source) else input }) }
        editSound(source != null)
        wire = null; rebuildPending = true
    }
    private fun removeSelected() {
        val id = selected ?: return
        checkpoint()
        plan = plan.copy(nodes = plan.nodes.filter { it.id != id }.map { n ->
            n.copy(inputs = n.inputs.map { if (it.source == id) it.copy(source = null) else it })
        })
        editSound(false)
        selected = null; wire = null; reset(); rebuildPending = true
    }

    private fun select(n: PlottingNode?) {
        selected = n?.id
        if (n != null) currentLayer = n.layer
        inspectorScroll = 0
        rebuildPending = true
    }

    private fun setLayer(layer: Int) {
        val next = layer.coerceIn(-PlottingPlan.LAYER_LIMIT, PlottingPlan.LAYER_LIMIT)
        if (currentLayer == next) return
        currentLayer = next
        dragging = null; rightClick = null
        if (selected != null && node?.layer != currentLayer) select(null)
        rebuildPending = true
    }

    private fun stepLayer(delta: Int) = setLayer(currentLayer + delta)

    private fun freeCell(x: Int, y: Int, layer: Int, except: Int? = null) =
        layer in -PlottingPlan.LAYER_LIMIT..PlottingPlan.LAYER_LIMIT &&
            x in -PlottingPlan.GRID_LIMIT..PlottingPlan.GRID_LIMIT && y in -PlottingPlan.GRID_LIMIT..PlottingPlan.GRID_LIMIT &&
            plan.nodes.none { it.id != except && it.x == x && it.y == y && it.layer == layer }

    private fun moveLayer(n: PlottingNode, delta: Int) {
        val target = n.layer + delta
        if (!freeCell(n.x, n.y, target)) return
        update(n.id) { it.copy(layer = target) }
        currentLayer = target
        editSound(true); rebuildPending = true
    }

    private fun addNode(x: Int, y: Int, kind: PlottingKind, copy: PlottingNode? = null) {
        if (plan.nodes.size >= PlottingPlan.MAX_NODES || !freeCell(x, y, currentLayer)) return
        val id = (1..PlottingPlan.MAX_NODES).first { candidate -> plan.nodes.none { it.id == candidate } }
        val added = copy?.copy(id = id, x = x, y = y, layer = currentLayer, inputs = copy.inputs.map { it.copy(source = null) })
            ?: PlottingNode(id, x, y, kind, layer = currentLayer)
        checkpoint()
        plan = plan.copy(nodes = plan.nodes + added)
        editSound(true)
        select(added); placing = null; wire = null; reset()
    }

    private fun duplicateNode(n: PlottingNode) {
        if (plan.nodes.size >= PlottingPlan.MAX_NODES) return
        for (radius in 1..128) {
            for ((dx, dy) in listOf(radius to 0, 0 to radius, -radius to 0, 0 to -radius)) {
                if (freeCell(n.x + dx, n.y + dy, n.layer)) { addNode(n.x + dx, n.y + dy, n.kind, n); return }
            }
            for (dx in -radius..radius) for (dy in intArrayOf(-radius, radius)) {
                if (freeCell(n.x + dx, n.y + dy, n.layer)) { addNode(n.x + dx, n.y + dy, n.kind, n); return }
            }
            for (dy in -radius + 1 until radius) for (dx in intArrayOf(radius, -radius)) {
                if (freeCell(n.x + dx, n.y + dy, n.layer)) { addNode(n.x + dx, n.y + dy, n.kind, n); return }
            }
        }
    }

    private fun disconnectNode(id: Int) {
        checkpoint()
        plan = plan.copy(nodes = plan.nodes.map { n -> n.copy(inputs = n.inputs.map {
            if (n.id == id || it.source == id) it.copy(source = null) else it
        }) })
        editSound(false)
        wire = null; reset(); rebuildPending = true
    }

    private fun openContextMenu(mouseX: Double, mouseY: Double) {
        val hit = portAt(mouseX, mouseY, true)
        val (x, y) = grid(mouseX, mouseY)
        val n = hit?.first ?: nodeAt(x, y)
        wire = null; placing = null; dragging = null; panning = false
        select(n)
        val actions = mutableListOf<PlottingMenuAction>()
        if (n == null) {
            for (kind in PlottingKind.entries) actions.add(PlottingMenuAction(tr("context.add", tr("kind.${kind.name.lowercase()}")),
                plan.nodes.size < PlottingPlan.MAX_NODES && freeCell(x, y, currentLayer)) { addNode(x, y, kind) })
        } else {
            actions.add(PlottingMenuAction(tr("context.configure")) { ioTab = false; rebuildPending = true })
            actions.add(PlottingMenuAction(tr("context.duplicate"), plan.nodes.size < PlottingPlan.MAX_NODES) { duplicateNode(n) })
            actions.add(PlottingMenuAction(tr("rotate")) {
                update(n.id) { it.copy(rotation = (it.rotation + 1) % 4) }; editSound(true); rebuildPending = true
            })
            actions.add(PlottingMenuAction(tr("context.move_up"), freeCell(n.x, n.y, n.layer + 1)) { moveLayer(n, 1) })
            actions.add(PlottingMenuAction(tr("context.move_down"), freeCell(n.x, n.y, n.layer - 1)) { moveLayer(n, -1) })
            if (hit != null && hit.second >= 0) actions.add(PlottingMenuAction(tr("context.disconnect_input", "${'A' + hit.second}"),
                n.inputs[hit.second].source != null) { bind(n.id, hit.second, null) })
            val connected = n.inputs.any { it.source != null } || plan.nodes.any { sink -> sink.inputs.any { it.source == n.id } }
            actions.add(PlottingMenuAction(tr("context.disconnect_all"), connected) { disconnectNode(n.id) })
            actions.add(PlottingMenuAction(tr("delete"), destructive = true) { removeSelected() })
        }
        actions.add(PlottingMenuAction(tr("undo"), undo.isNotEmpty()) { history(undo, redo) })
        actions.add(PlottingMenuAction(tr("redo"), redo.isNotEmpty()) { history(redo, undo) })
        contextMenu = PlottingContextMenu(mouseX.toInt(), mouseY.toInt(), actions.maxOf { font.width(it.name) } + 16,
            width, height, actions) { contextMenu = null }
    }

    override fun tick() {
        super.tick()
        dropdown?.tick()
        if (playing && invalid.isEmpty() && ++clock >= speed) { clock = 0; simulation.tick(plan) }
        if (rebuildPending) { rebuildPending = false; rebuild() }
        save?.active = invalid.isEmpty()
        saveWithoutClosing?.active = invalid.isEmpty()
    }

    private fun position(n: PlottingNode) = (left + panX + n.x * cell) to (top + panY + n.y * cell)
    private fun nodeAt(x: Int, y: Int) = plan.nodes.firstOrNull { it.x == x && it.y == y && it.layer == currentLayer }
    private fun port(n: PlottingNode, side: Direction): Pair<Double, Double> {
        val (x, y) = position(n)
        return when (side) {
            Direction.UP -> x + 18 * zoom to y + 18 * zoom
            Direction.DOWN -> x + 46 * zoom to y + 18 * zoom
            else -> x + (32 + side.stepX * 32) * zoom to y + (32 + side.stepZ * 32) * zoom
        }
    }
    private fun canvas(x: Double, y: Double) = x >= left && x < right && y >= top && y < bottom
    private fun grid(x: Double, y: Double) = floor((x - left - panX) / cell).toInt() to floor((y - top - panY) / cell).toInt()
    private fun showPorts(n: PlottingNode, mouseX: Double, mouseY: Double): Boolean {
        if (dropdown != null || contextMenu != null) return false
        if (wire != null) return true
        if (!canvas(mouseX, mouseY)) return false
        val (x, y) = position(n)
        val margin = max(1.5, 5 * zoom)
        return mouseX in x - margin..x + cell + margin && mouseY in y - margin..y + cell + margin
    }
    private fun portAt(x: Double, y: Double, preferInput: Boolean = wire != null): Pair<PlottingNode, Int>? {
        val hits = mutableListOf<Pair<PlottingNode, Int>>()
        for (n in plan.nodes.asReversed()) {
            if (n.layer != currentLayer || !showPorts(n, x, y)) continue
            for (index in (if (n.hasOutput) -1 else 0) until n.inputCount) {
                val side = n.worldDirection(index)
                val (px, py) = port(n, side)
                val radius = max(1.5, 5 * zoom)
                val halfWidth = if (side.axis == Direction.Axis.Y) max(radius, 8 * zoom) else radius
                if (abs(x - px) <= halfWidth && abs(y - py) <= radius) hits.add(n to index)
            }
        }
        return hits.firstOrNull { (it.second >= 0) == preferInput } ?: hits.firstOrNull()
    }

    override fun renderWindow(g: GuiGraphics, mouseX: Int, mouseY: Int, partialTicks: Float) {
        renderBackgroundTexture(g)
        g.drawString(font, fit(title.string, 100), guiLeft + 7, guiTop + 9, 0xffe1d8be.toInt(), false)
        g.fill(left, top, right, bottom, 0xff1c292b.toInt())
        val mode = if (preview3D) exportMode else PlottingExportMode.INCLUDE_DEVICES
        val scene = scene?.takeIf { it.nodes === plan.nodes && it.mode == mode }
            ?: PlottingScene(plan.nodes, mode).also { this.scene = it }
        val time = if (playing) simulation.ticks + (clock + partialTicks) / speed.toDouble() else -1.0
        g.enableScissor(left, top, right, bottom)
        try {
            if (preview3D) previewRenderer.draw(g, scene, left, top, right, bottom, currentLayer, selected, time, tr("layer", currentLayer))
            else renderEditor(g, scene, mouseX, mouseY, time)
        } finally {
            g.disableScissor()
        }
        labels.forEach { g.drawString(font, it.text, guiLeft + it.x, guiTop + it.y, it.color, false) }
        val status = when {
            invalid.isNotEmpty() -> tr("invalid")
            wire != null -> tr("wiring", wire!!)
            placing != null -> tr("place")
            fileMessage != null -> fileMessage!!
            else -> tr("status", simulation.ticks, if (playing) tr("play").string else tr("pause").string)
        }
        g.drawString(font, fit(status.string, windowWidth - 57), guiLeft + 6, guiTop + windowHeight - 16, 0xff404040.toInt(), false)
        if (!preview3D && dropdown == null && contextMenu == null && canvas(mouseX.toDouble(), mouseY.toDouble())) {
            portAt(mouseX.toDouble(), mouseY.toDouble())?.let { (hover, index) ->
                val name = if (index == -1) tr("output_port", hover.id) else tr("input_port", hover.id, "${'A' + index}")
                val tip = tr("port", name, faceName(hover, index)).copy()
                if (scene.wires.any { it.type == PlottingConnection.THINKABLE && !it.valid &&
                        (if (index == -1) it.source == hover else it.sink == hover && it.port == index) })
                    tip.append("\n").append(tr("out_of_range"))
                g.renderTooltip(font, font.split(tip, 210), mouseX, mouseY)
            }
        }
    }

    private fun renderEditor(g: GuiGraphics, scene: PlottingScene, mouseX: Int, mouseY: Int, time: Double) {
        PlottingGridRenderer.draw(g, left, top, right, bottom, panX, panY, cell)
        val hovered = if (dropdown == null && contextMenu == null && canvas(mouseX.toDouble(), mouseY.toDouble())) {
            val (gx, gy) = grid(mouseX.toDouble(), mouseY.toDouble())
            nodeAt(gx, gy) ?: portAt(mouseX.toDouble(), mouseY.toDouble())?.first
        } else null
        if (onionSkin) drawGhostLayer(g, currentLayer - 1)
        val wires = scene.wires.filter { it.source.layer == currentLayer || it.sink.layer == currentLayer }
        val wireSource = plan.nodes.firstOrNull { it.id == wire }
        drawSliceWires(g, wires, wireSource, mouseX, mouseY, time)
        for (n in plan.nodes) {
            if (n.layer != currentLayer) continue
            val (x, y) = position(n)
            if (x + cell < left || x > right || y + cell < top || y > bottom) continue
            val state = scene.states[n.worldPos]
            if (state != null) {
                GuiGameElement.of(state).rotateBlock(90.0, 0.0, 0.0)
                    .at<GuiGameElement.GuiRenderBuilder>(x.toFloat(), (y + cell).toFloat(), 0f)
                    .scale(cell).render(g)
            } else if (n.kind == PlottingKind.CONSTANT) {
                renderConstant(g, x, y)
            } else {
                g.pose().pushPose()
                g.pose().translate(x, y, 0.0)
                g.pose().scale((4 * zoom).toFloat(), (4 * zoom).toFloat(), 1f)
                g.renderItem(Items.COMPARATOR.defaultInstance, 0, 0)
                g.pose().popPose()
            }
            g.pose().pushPose()
            g.pose().translate(0.0, 0.0, 220.0)
            val value = if (n.kind == PlottingKind.INPUT || n.kind == PlottingKind.CONSTANT) simulation.inputValue(n) else simulation.values[n.id] ?: 0.0
            if (selected == n.id) g.renderOutline(x.toInt(), y.toInt(), cell.toInt(), cell.toInt(), 0xffe6bd6b.toInt())
            if (onionSkin && n.worldPos.below() in scene.cells) {
                g.pose().pushPose()
                g.pose().translate(x + 3 * zoom, y + 2 * zoom, 0.0)
                g.pose().scale(zoom.toFloat(), zoom.toFloat(), 1f)
                g.drawString(font, "-1", 0, 0, BELOW_COLOR, true)
                g.pose().popPose()
            }
            if (zoom >= 0.6) {
                g.fill((x + 7 * zoom).toInt(), (y + 57 * zoom - 10).toInt(), (x + 57 * zoom).toInt(), (y + 57 * zoom).toInt(), 0xc0202828.toInt())
                g.drawString(font, fit(format(value), (48 * zoom).toInt()), (x + 8 * zoom).toInt(), (y + 57 * zoom - 9).toInt(), if (value.isFinite()) 0xfff0e4bd.toInt() else 0xffff7777.toInt(), false)
            }
            for (index in -1 until n.inputCount) {
                if (index == -1 && !n.hasOutput) continue
                val side = n.worldDirection(index)
                if (side.axis != Direction.Axis.Y && !showPorts(n, mouseX.toDouble(), mouseY.toDouble())) continue
                val (px, py) = port(n, side)
                if (side.axis == Direction.Axis.Y) {
                    verticalSocket(g, px, py, side, index)
                    continue
                }
                PlottingWireRenderer.socket(g, px to py, zoom)
                val wireless = if (index >= 0) n.inputs[index].connection == PlottingConnection.LINK && n.inputs[index].source != null
                    else plan.nodes.any { sink -> sink.inputs.take(sink.inputCount).any { it.source == n.id && it.connection == PlottingConnection.LINK } }
                if (wireless) {
                    g.pose().pushPose()
                    g.pose().translate(px - 8 * zoom, py - 8 * zoom, 0.0)
                    g.pose().scale(zoom.toFloat(), zoom.toFloat(), 1f)
                    g.renderItem(AllBlocks.REDSTONE_LINK.asStack(), 0, 0)
                    g.pose().popPose()
                }
                if (zoom >= 0.6 && (selected == n.id || hovered?.id == n.id || wire != null)) {
                    val (dx, dy) = n.direction(index)
                    g.drawString(font, if (index == -1) ">" else "${'A' + index}", (px - dx * 10 * zoom - 2).toInt(), (py - dy * 10 * zoom - 4).toInt(), 0xfff3e3bb.toInt(), true)
                }
            }
            g.pose().popPose()
        }
        if (onionSkin) drawGhostLayer(g, currentLayer + 1)
        drawWireMarkers(g, wires)
        hovered?.let { n ->
            val (x, y) = position(n)
            val name = n.name.ifBlank {
                if (n.kind == PlottingKind.FUNCTION) functionName(n).string
                else if (n.device.isNotEmpty()) deviceName(n).string else tr("kind.${n.kind.name.lowercase()}").string
            }
            val label = fit(name, right - left - 8)
            val labelX = (x + (cell - font.width(label)) / 2).toInt().coerceIn(left + 4, max(left + 4, right - font.width(label) - 4))
            g.pose().pushPose()
            g.pose().translate(0.0, 0.0, 230.0)
            g.drawString(font, label, labelX, max(top, y.toInt() - 11), 0xfff3e3bb.toInt(), true)
            g.pose().popPose()
        }
        if ((placing != null || dragging != null) && canvas(mouseX.toDouble(), mouseY.toDouble())) {
            val (cx, cy) = grid(mouseX.toDouble(), mouseY.toDouble())
            val px = (left + panX + cx * cell).toInt()
            val py = (top + panY + cy * cell).toInt()
            val size = (64 * zoom).toInt()
            val free = freeCell(cx, cy, currentLayer, dragging)
            val color = if (free) 0xffa5ce89.toInt() else 0xffe17d76.toInt()
            g.renderOutline(px, py, size, size, color)
        }
        if (wireSource != null && wireSource.layer != currentLayer && canvas(mouseX.toDouble(), mouseY.toDouble())) {
            val text = "ΔY " + elevation(currentLayer - wireSource.layer)
            val x = (mouseX - font.width(text) - 6).coerceAtLeast(left + 2)
            badge(g, text, x, minOf(mouseY + 9, bottom - 11), LABEL_COLOR)
        }
    }

    private fun drawSliceWires(g: GuiGraphics, wires: List<PlottingWire>, wireSource: PlottingNode?, mouseX: Int, mouseY: Int, time: Double) {
        wireRenderer.begin()
        for (wire in wires) {
            val from = port(wire.source, wire.outDir)
            val to = port(wire.sink, wire.inDir)
            wireRenderer.add(from, to, wire.outDir.stepX to wire.outDir.stepZ, wire.inDir.stepX to wire.inDir.stepZ,
                wire.type, time, wire.seed, zoom, left, top, right, bottom, wire.valid, if (wire.source.layer == wire.sink.layer) 255 else 128)
        }
        if (wireSource != null) {
            val x = mouseX.toDouble()
            val y = mouseY.toDouble()
            val target = if (canvas(x, y)) portAt(x, y)?.takeIf { it.second >= 0 } else null
            val candidate = target?.let { PlottingWire(wireSource, it.first, it.second) }
            val start = candidate?.outDir ?: wireSource.worldDirection(-1)
            val end = candidate?.inDir ?: Direction.WEST
            wireRenderer.add(port(wireSource, start), x to y, start.stepX to start.stepZ, end.stepX to end.stepZ,
                candidate?.type ?: PlottingConnection.THINKABLE, -1.0, -1, zoom, left, top, right, bottom,
                candidate?.valid ?: true, if (wireSource.layer == currentLayer) 255 else 128)
        }
        wireRenderer.draw(g, zoom)
    }

    private fun drawWireMarkers(g: GuiGraphics, wires: List<PlottingWire>) {
        val badges = mutableMapOf<Pair<Double, Double>, MutableSet<Pair<String, Int>>>()
        for (wire in wires) {
            val source = wire.source
            val sink = wire.sink
            val atSource = source.layer == currentLayer
            val point = if (atSource) port(source, wire.outDir) else port(sink, wire.inDir)
            if (!canvas(point.first, point.second)) continue
            val delta = (if (atSource) sink.layer else source.layer) - currentLayer
            if (delta == 0) {
                if (wire.type == PlottingConnection.ADJACENT && wire.valid) {
                    val dx = if (wire.inDir.axis == Direction.Axis.X) 5 else 1
                    val dz = if (wire.inDir.axis == Direction.Axis.Z) 5 else 1
                    g.fill((point.first - dx * zoom).toInt(), (point.second - dz * zoom).toInt(),
                        (point.first + dx * zoom).toInt() + 1, (point.second + dz * zoom).toInt() + 1, 215, 0xffe6bd6b.toInt())
                }
                continue
            }
            val vertical = wire.type == PlottingConnection.ADJACENT && abs(delta) == 1 && source.x == sink.x && source.y == sink.y
            val text = (if (vertical) "↕" else "") + elevation(delta)
            val color = when {
                !wire.valid -> 0xffff7777.toInt()
                vertical -> 0xffe6bd6b.toInt()
                delta > 0 -> ABOVE_COLOR
                else -> BELOW_COLOR
            }
            val entries = badges.getOrPut(point) { mutableSetOf() }
            if (!entries.add(text to color)) continue
            val x = (point.first.toInt() + 6).coerceAtMost(right - font.width(text) - 3).coerceAtLeast(left + 2)
            val y = (point.second.toInt() - 15 + (entries.size - 1) * 11).coerceIn(top + 1, max(top + 1, bottom - 10))
            badge(g, text, x, y, color)
        }
    }

    private fun elevation(delta: Int) = if (delta > 0) "▲+$delta" else "▼$delta"

    private fun badge(g: GuiGraphics, text: String, x: Int, y: Int, color: Int) {
        g.pose().pushPose()
        g.pose().translate(0.0, 0.0, 252.0)
        g.fill(x - 1, y - 1, x + font.width(text) + 1, y + font.lineHeight, 0xe0202828.toInt())
        g.drawString(font, text, x, y, color, false)
        g.pose().popPose()
    }

    private fun verticalSocket(g: GuiGraphics, x: Double, y: Double, side: Direction, index: Int) {
        val up = side == Direction.UP
        val color = if (up) ABOVE_COLOR else BELOW_COLOR
        g.pose().pushPose()
        g.pose().translate(x, y, 0.0)
        g.pose().scale(zoom.toFloat(), zoom.toFloat(), 1f)
        g.fill(-9, -6, 9, 6, 0xff20282c.toInt())
        g.renderOutline(-9, -6, 18, 12, color)
        val text = (if (up) "▲" else "▼") + (if (index == -1) ">" else "${'A' + index}")
        g.drawString(font, text, -font.width(text) / 2, -4, color, false)
        g.pose().popPose()
    }

    private fun drawGhostLayer(g: GuiGraphics, layer: Int) {
        val above = layer > currentLayer
        val color = if (above) ABOVE_COLOR else BELOW_COLOR
        val inset = if (above) 2 else -2
        for (n in plan.nodes) {
            if (n.layer != layer) continue
            val (x, y) = position(n)
            if (x + cell < left || x > right || y + cell < top || y > bottom) continue
            g.pose().pushPose()
            g.pose().translate(x + inset * zoom, y + inset * zoom, if (above) 240.0 else 0.0)
            g.pose().scale(zoom.toFloat(), zoom.toFloat(), 1f)
            g.fill(1, 1, 63, 63, (color and 0xffffff) or (if (above) 0x17000000 else 0x30000000))
            g.renderOutline(1, 1, 62, 62, (color and 0xffffff) or 0x82000000.toInt())
            val mark = kindSymbol(n.kind) + if (above) " +1" else " -1"
            g.drawString(font, mark, if (above) 61 - font.width(mark) else 3, 3, color, true)
            g.pose().popPose()
        }
    }

    override fun renderWindowForeground(g: GuiGraphics, mouseX: Int, mouseY: Int, partialTicks: Float) {
        dropdown?.render(g, mouseX, mouseY, partialTicks)
        contextMenu?.render(g, font, mouseX, mouseY)
    }

    private fun renderConstant(g: GuiGraphics, x: Double, y: Double) {
        g.pose().pushPose()
        g.pose().translate(x, y, 0.0)
        g.pose().scale((cell / 12).toFloat(), (cell / 12).toFloat(), 1f)
        g.blit(ITEM_FRAME_BACK, 1, 1, 3f, 3f, 10, 10, 16, 16)
        g.blit(ITEM_FRAME_WOOD, 0, 0, 2f, 2f, 12, 1, 16, 16)
        g.blit(ITEM_FRAME_WOOD, 0, 11, 2f, 13f, 12, 1, 16, 16)
        g.blit(ITEM_FRAME_WOOD, 0, 1, 2f, 3f, 1, 10, 16, 16)
        g.blit(ITEM_FRAME_WOOD, 11, 1, 13f, 3f, 1, 10, 16, 16)
        g.pose().translate(3.0, 3.0, 1.0)
        g.pose().scale(0.375f, 0.375f, 1f)
        g.renderItem(Items.PAPER.defaultInstance, 0, 0)
        g.pose().popPose()
    }

    private fun renderBackgroundTexture(g: GuiGraphics) {
        val sourceX = intArrayOf(0, 32, 462, 628)
        val sourceY = intArrayOf(0, 51, 363, 388)
        val targetX = intArrayOf(0, 32, windowWidth - 166, windowWidth)
        val targetY = intArrayOf(0, 51, windowHeight - 25, windowHeight)
        for (column in 0..2) for (row in 0..2) {
            val tileWidth = sourceX[column + 1] - sourceX[column]
            val tileHeight = sourceY[row + 1] - sourceY[row]
            var y = targetY[row]
            while (y < targetY[row + 1]) {
                val h = minOf(tileHeight, targetY[row + 1] - y)
                var x = targetX[column]
                while (x < targetX[column + 1]) {
                    val w = minOf(tileWidth, targetX[column + 1] - x)
                    g.blit(BACKGROUND, guiLeft + x, guiTop + y, sourceX[column].toFloat(), sourceY[row].toFloat(), w, h, 628, 388)
                    x += w
                }
                y += h
            }
        }
    }

    private fun deviceName(n: PlottingNode): Component = if (n.device.isEmpty()) tr("device.generic")
        else ResourceLocation.tryParse(n.device)?.takeIf { BuiltInRegistries.BLOCK.containsKey(it) }
            ?.let { BuiltInRegistries.BLOCK.get(it).name } ?: Component.literal(n.device)

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        contextMenu?.let { return it.mouseClicked(mouseX, mouseY, button) }
        dropdown?.let { return it.mouseClicked(mouseX, mouseY, button) }
        if (!canvas(mouseX, mouseY)) return super.mouseClicked(mouseX, mouseY, button)
        setFocused(null)
        if (preview3D) {
            if (button in 0..2) orbitButton = button
            return true
        }
        if (button == 1) { rightClick = mouseX to mouseY; return true }
        val hit = portAt(mouseX, mouseY)
        if (hit != null && button == 0 && placing == null) {
            val (n, index) = hit
            if (index == -1) { wire = n.id; playing = false; fileMessage = null }
            else if (wire != null) bind(n.id, index, wire)
            else { select(n); selectedInput = index; ioTab = true }
            return true
        }
        if (button == 2) { panning = true; return true }
        if (button != 0) return true
        val (x, y) = grid(mouseX, mouseY)
        if (placing != null) {
            addNode(x, y, placing!!)
            return true
        }
        select(nodeAt(x, y))
        dragging = selected
        return true
    }

    override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double): Boolean {
        if (dropdown != null || contextMenu != null) return true
        if (preview3D && orbitButton == button) {
            previewRenderer.drag(button, dragX, dragY)
            return true
        }
        rightClick?.let { (x, y) ->
            if (button == 1 && (abs(mouseX - x) > 3 || abs(mouseY - y) > 3)) {
                rightClick = null; panning = true; wire = null; placing = null; dragging = null
                panX += mouseX - x; panY += mouseY - y
            }
            return true
        }
        if (panning) { panX += dragX; panY += dragY; return true }
        if (dragging != null) return true
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY)
    }

    override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (dropdown != null || contextMenu != null) return true
        if (preview3D && orbitButton == button) { orbitButton = null; return true }
        if (button == 1) rightClick?.let { (x, y) ->
            rightClick = null
            if (canvas(mouseX, mouseY)) openContextMenu(x, y)
            return true
        }
        if (panning) { panning = false; return true }
        val id = dragging
        dragging = null
        if (id != null && canvas(mouseX, mouseY)) {
            val (x, y) = grid(mouseX, mouseY)
            if (freeCell(x, y, currentLayer, id)) {
                val n = node
                if (n != null && (n.x != x || n.y != y)) {
                    update(id, reset = false) { it.copy(x = x, y = y) }
                    editSound(true); rebuildPending = true
                }
            }
            return true
        }
        return super.mouseReleased(mouseX, mouseY, button)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double): Boolean {
        contextMenu?.let { return it.scroll(delta) }
        if (rightClick != null) return true
        dropdown?.let { return it.scroll(delta) }
        if (mouseX >= guiLeft + inspector && mouseX < guiLeft + windowWidth && mouseY >= top && mouseY < bottom) {
            val next = (inspectorScroll - (delta * 20).toInt()).coerceIn(0, maxInspectorScroll())
            if (next != inspectorScroll) { inspectorScroll = next; rebuildPending = true }
            return true
        }
        if (!canvas(mouseX, mouseY)) return super.mouseScrolled(mouseX, mouseY, delta)
        if (hasShiftDown() && focused !is EditBox && delta != 0.0) {
            stepLayer(if (delta > 0) 1 else -1)
            return true
        }
        if (preview3D) { previewRenderer.scroll(delta); return true }
        val next = (zoom * 1.15.pow(delta)).coerceIn(0.1, 1.6)
        panX = mouseX - left - (mouseX - left - panX) * next / zoom
        panY = mouseY - top - (mouseY - top - panY) * next / zoom
        zoom = next
        return true
    }

    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        contextMenu?.let { return it.keyPressed(keyCode) }
        if (rightClick != null && keyCode == GLFW.GLFW_KEY_ESCAPE) { rightClick = null; return true }
        dropdown?.let { return it.keyPressed(keyCode, scanCode, modifiers) }
        if (focused !is EditBox) {
            when (keyCode) {
                GLFW.GLFW_KEY_PAGE_UP, GLFW.GLFW_KEY_RIGHT_BRACKET -> { stepLayer(1); return true }
                GLFW.GLFW_KEY_PAGE_DOWN, GLFW.GLFW_KEY_LEFT_BRACKET -> { stepLayer(-1); return true }
            }
            if (keyCode == GLFW.GLFW_KEY_DELETE) { removeSelected(); return true }
            if (hasControlDown() && keyCode == GLFW.GLFW_KEY_Z) { history(undo, redo); return true }
            if (hasControlDown() && keyCode == GLFW.GLFW_KEY_Y) { history(redo, undo); return true }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE && (wire != null || placing != null)) { wire = null; placing = null; return true }
        }
        return super.keyPressed(keyCode, scanCode, modifiers)
    }

    override fun charTyped(character: Char, modifiers: Int): Boolean = if (contextMenu != null) true else dropdown?.charTyped(character, modifiers)
        ?: super.charTyped(character, modifiers)

    override fun onClose() {
        if (!closing && documents.any { it.dirty }) {
            playing = false
            minecraft?.setScreen(ConfirmScreen({ discard ->
                if (discard) { closing = true; minecraft?.setScreen(null) } else minecraft?.setScreen(this)
            }, tr("discard"), tr("discard_hint")))
        } else super.onClose()
    }

    private fun loadDocuments(): MutableList<PlottingDocument> {
        return try {
            val library = files.load()
            fileMessage = library.errors.takeIf { it.isNotEmpty() }?.let { tr("load_errors", it.joinToString("; ")) }
            library.documents.toMutableList().apply { if (isEmpty()) add(PlottingDocument(PlottingPlan(), saved = PlottingPlan().write())) }
        } catch (e: Exception) {
            fileMessage = tr("file_error", e.message ?: e.javaClass.simpleName)
            mutableListOf(PlottingDocument(PlottingPlan(), saved = PlottingPlan().write()))
        }
    }

    private fun reloadDocuments() {
        val loaded = loadDocuments()
        documents.clear()
        documents.addAll(loaded)
        activePlan = 0
        changePlan()
    }

    private fun deletePlan() {
        playing = false
        minecraft?.setScreen(ConfirmScreen({ confirm ->
            if (confirm) {
                fileAction {
                    files.trash(documents[activePlan])
                    documents.removeAt(activePlan)
                    if (documents.isEmpty()) documents.add(PlottingDocument(PlottingPlan()))
                    activePlan = activePlan.coerceAtMost(documents.lastIndex)
                    changePlan()
                }
            }
            minecraft?.setScreen(this)
        }, tr("delete_plan"), tr("trash_confirm", plan.name)))
    }

    private fun savePlans(close: Boolean) {
        if (invalid.isNotEmpty()) return
        fileAction {
            documents.indices.forEach { index -> documents[index] = files.save(documents[index]) }
            if (close) {
                closing = true
                super.onClose()
            } else rebuildPending = true
        }
    }

    private fun fileAction(action: () -> Unit) {
        try { action(); fileMessage = null }
        catch (e: Exception) { fileMessage = tr("file_error", e.message ?: e.javaClass.simpleName) }
    }

    private fun editSound(drawing: Boolean) {
        sketchSound?.let { minecraft?.soundManager?.stop(it) }
        val started = Util.getMillis()
        val duration = if (drawing) 350L else 450L
        sketchSound = VdexSketchSound(drawing) {
            val elapsed = Util.getMillis() - started
            if (minecraft?.screen !== this || elapsed >= duration) null
            else minOf(elapsed / 40f, (duration - elapsed) / 100f, 1f).coerceAtLeast(0f)
        }.also { minecraft?.soundManager?.play(it) }
    }

    override fun removed() {
        sketchSound?.let { minecraft?.soundManager?.stop(it) }
        sketchSound = null
        super.removed()
    }

    private fun fit(text: String, width: Int) = font.plainSubstrByWidth(text, width.coerceAtLeast(0))
    private fun functionName(n: PlottingNode) = Component.translatable("gui.vs_clockwork.combobulator.function.${n.operation.function.name.lowercase()}")

    companion object {
        private val LABEL_COLOR = 0xffe1d8be.toInt()
        private val ABOVE_COLOR = 0xffedbf7c.toInt()
        private val BELOW_COLOR = 0xff93b9e5.toInt()
        private fun kindSymbol(kind: PlottingKind) = when (kind) {
            PlottingKind.FUNCTION -> "ƒ"
            PlottingKind.CONSTANT -> "#"
            PlottingKind.INPUT -> "I"
            PlottingKind.OUTPUT -> "O"
            PlottingKind.RELAY -> "⇄"
        }
        private val ITEM_FRAME_BACK = ResourceLocation("minecraft", "textures/block/item_frame.png")
        private val ITEM_FRAME_WOOD = ResourceLocation("minecraft", "textures/block/birch_planks.png")
        private val BACKGROUND = ResourceLocation("vs_clockwork", "textures/gui/plotting_table.png")
        private fun tr(key: String, vararg args: Any): Component = Component.translatable("gui.vs_clockwork.plotting.$key", *args)
        private fun format(value: Double): String = if (!value.isFinite()) "Unavailable" else
            java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString().let {
                if (it.length <= 10) it else String.format(Locale.ROOT, "%.4g", value)
            }
    }
}
