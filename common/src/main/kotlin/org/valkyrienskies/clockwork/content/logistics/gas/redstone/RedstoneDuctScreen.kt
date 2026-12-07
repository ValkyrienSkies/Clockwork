package org.valkyrienskies.clockwork.content.logistics.gas.redstone

import com.simibubi.create.AllSoundEvents
import com.simibubi.create.foundation.gui.AllIcons
import com.simibubi.create.foundation.gui.widget.IconButton
import com.simibubi.create.foundation.gui.widget.SelectionScrollInput
import dev.architectury.platform.Platform
import net.createmod.catnip.gui.AbstractSimiScreen
import net.createmod.catnip.gui.widget.AbstractSimiWidget
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import org.lwjgl.glfw.GLFW
import org.valkyrienskies.clockwork.ClockworkConfig
import org.valkyrienskies.clockwork.ClockworkGuiTextures
import org.valkyrienskies.clockwork.ClockworkMod
import org.valkyrienskies.clockwork.ClockworkModClient
import org.valkyrienskies.clockwork.ClockworkPackets
import org.valkyrienskies.clockwork.content.logistics.gas.redstone.RedstoneDuctConditional.ConditionalType
import org.valkyrienskies.clockwork.content.logistics.gas.redstone.RedstoneDuctConditional.OutputMode
import org.valkyrienskies.clockwork.util.gui.DuctUnits
import org.valkyrienskies.kelvin.api.DuctNetwork
import org.valkyrienskies.kelvin.api.GasType
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.EnumMap
import kotlin.math.roundToLong
import kotlin.math.sign

/** Unsaved edits of a Redstone Duct rule. Shared with the gas filter sub-screen so nothing is lost while it is open. */
class RedstoneDuctDraft(
    var type: ConditionalType,
    var moreThan: Boolean,
    var outputMode: OutputMode,
    var threshold: Double,
    var analogMin: Double,
    var analogMax: Double,
    val filter: MutableSet<GasType>,
    var filterBlacklist: Boolean,
) {
    private val remembered = EnumMap<ConditionalType, DoubleArray>(ConditionalType::class.java)

    /** Switches measurement, restoring values used earlier this session or sensible defaults for the new quantity. */
    fun changeType(newType: ConditionalType) {
        if (newType == type) return
        if (!type.isNone()) remembered[type] = doubleArrayOf(threshold, analogMin, analogMax)
        type = newType
        if (newType.isNone()) return
        val values = remembered[newType] ?: defaults(newType)
        threshold = values[0]
        analogMin = values[1]
        analogMax = values[2]
    }

    fun toConditional() = RedstoneDuctConditional(
        type, moreThan, if (outputMode == OutputMode.ANALOG) analogMin else threshold,
        filter.toList(), filterBlacklist, outputMode, analogMax,
    )

    companion object {
        /** threshold, analog min, analog max in Kelvin base units (Pa, K, J, kg). */
        fun defaults(type: ConditionalType): DoubleArray = when (type) {
            ConditionalType.PRESSURE -> doubleArrayOf(101_325.0, 0.0, 200_000.0)
            ConditionalType.TEMPERATURE -> doubleArrayOf(373.15, 273.15, 773.15)
            ConditionalType.HEAT_ENERGY -> doubleArrayOf(50_000.0, 0.0, 100_000.0)
            ConditionalType.MASS -> doubleArrayOf(0.1, 0.0, 1.0)
            ConditionalType.NONE -> doubleArrayOf(0.0, 0.0, 0.0)
        }

        fun from(conditional: RedstoneDuctConditional?): RedstoneDuctDraft {
            if (conditional == null) return RedstoneDuctDraft(
                ConditionalType.NONE, true, OutputMode.THRESHOLD, 0.0, 0.0, 0.0, linkedSetOf(), true
            )
            val defaults = defaults(conditional.type)
            val analog = conditional.outputMode == OutputMode.ANALOG
            val max = if (analog || conditional.rangeEnd != 0.0) conditional.rangeEnd else defaults[2]
            return RedstoneDuctDraft(
                conditional.type, conditional.moreThan, conditional.outputMode,
                conditional.comparisonValue,
                if (analog) conditional.comparisonValue else defaults[1],
                max,
                LinkedHashSet(conditional.filter), conditional.filterBlacklist,
            )
        }
    }
}

class RedstoneDuctScreen(val be: RedstoneDuctBlockEntity) :
    AbstractSimiScreen(Component.translatable("vs_clockwork.gui.redstone_duct.title")) {

    private val draft = RedstoneDuctDraft.from(be.conditional)

    private lateinit var measurementInput: SelectionScrollInput
    private lateinit var comparisonInput: SelectionScrollInput
    private lateinit var thresholdButton: IconButton
    private lateinit var analogButton: IconButton
    private val valueFields = mutableListOf<ValueField>()

    private lateinit var editBox: EditBox
    private var editingField: ValueField? = null

    override fun init() {
        setWindowSize(WINDOW_WIDTH, WINDOW_HEIGHT)
        super.init()
        editingField = null
        valueFields.clear()

        val x = guiLeft
        val y = guiTop
        val measurements = RedstoneDuctBlockEntity.MEASUREMENTS

        measurementInput = SelectionScrollInput(x + 8, y + 25, 106, 18)
        measurementInput.forOptions(measurements.map { RedstoneDuctBlockEntity.typeName(it) })
        measurementInput.titled(tr("measurement"))
        measurementInput.setState(measurements.indexOf(draft.type).coerceAtLeast(0))
        measurementInput.calling {
            draft.changeType(measurements[it])
            rebuildWidgets()
        }
        addRenderableWidget(measurementInput)

        comparisonInput = SelectionScrollInput(x + 118, y + 25, 88, 18)
        comparisonInput.forOptions(listOf(comparisonName(true), comparisonName(false)))
        comparisonInput.titled(tr(if (analog()) "direction" else "comparison"))
        if (analog()) comparisonInput.addHint(tr("direction_hint"))
        comparisonInput.setState(if (draft.moreThan) 0 else 1)
        comparisonInput.calling { draft.moreThan = it == 0 }
        comparisonInput.active = !draft.type.isNone()
        addRenderableWidget(comparisonInput)

        if (analog()) {
            valueFields += ValueField(x + 8, y + 46, false, tr("min"), tr("analog_min"),
                { draft.analogMin }, { draft.analogMin = it })
            valueFields += ValueField(x + 98, y + 46, false, tr("max"), tr("analog_max"),
                { draft.analogMax }, { draft.analogMax = it })
        } else {
            valueFields += ValueField(x + 8, y + 46, true, null, tr("threshold"),
                { draft.threshold }, { draft.threshold = it })
        }
        valueFields.forEach { it.active = !draft.type.isNone(); addRenderableWidget(it) }

        val filterButton = IconButton(x + 188, y + 46, if (draft.filterBlacklist) AllIcons.I_BLACKLIST else AllIcons.I_WHITELIST)
        filterButton.getToolTip().add(tr("gas_filter"))
        filterButton.getToolTip().add(tr(if (draft.filterBlacklist) "filter_deny_summary" else "filter_allow_summary", draft.filter.size)
            .withStyle(ChatFormatting.GRAY))
        filterButton.withCallback<IconButton> {
            commitEdit()
            minecraft?.setScreen(RedstoneGasFilterScreen(this, draft))
        }
        addRenderableWidget(filterButton)

        thresholdButton = IconButton(x + 12, y + 108, ClockworkGuiTextures.REDSTONE_DUCT_ICON_THRESHOLD)
        thresholdButton.setToolTip(tr("mode.threshold_hint"))
        thresholdButton.withCallback<IconButton> { setMode(OutputMode.THRESHOLD) }
        analogButton = IconButton(x + 32, y + 108, ClockworkGuiTextures.REDSTONE_DUCT_ICON_ANALOG)
        analogButton.setToolTip(tr("mode.analog_hint"))
        analogButton.withCallback<IconButton> { setMode(OutputMode.ANALOG) }
        thresholdButton.active = analog()
        analogButton.active = !analog()
        addRenderableWidget(thresholdButton)
        addRenderableWidget(analogButton)

        val cancel = IconButton(x + 158, y + 108, AllIcons.I_DISABLE)
        cancel.setToolTip(tr("cancel"))
        cancel.withCallback<IconButton> { onClose() }
        addRenderableWidget(cancel)

        val confirm = IconButton(x + 189, y + 108, AllIcons.I_CONFIRM)
        confirm.setToolTip(tr("confirm"))
        confirm.withCallback<IconButton> { save() }
        addRenderableWidget(confirm)

        editBox = EditBox(font, 0, 0, 10, 10, Component.empty())
        editBox.setBordered(false)
        editBox.setMaxLength(24)
        editBox.setFilter { NUMBER_INPUT.matches(it) }
        editBox.setResponder { editBox.setTextColor(if (parseInput(it) != null) 0xFFFFFF else INVALID_COLOR) }
    }

    private fun analog() = draft.outputMode == OutputMode.ANALOG

    private fun setMode(mode: OutputMode) {
        commitEdit()
        if (draft.outputMode == mode) return
        draft.outputMode = mode
        rebuildWidgets()
    }

    private fun save() {
        commitEdit()
        ClockworkPackets.sendToServer(RedstoneDuctScreenPacket(be.blockPos, draft.toConditional()))
        onClose()
    }

    // region text editing

    private fun beginEdit(field: ValueField) {
        if (editingField === field) return
        commitEdit()
        editingField = field
        val unit = displayUnit(draft.type) ?: return
        editBox.setValue(formatEditable(unit.fromBase(field.getter())))
        editBox.setTextColor(0xFFFFFF)
        editBox.setFocused(true)
        editBox.moveCursorToEnd()
        editBox.setHighlightPos(0)
    }

    private fun commitEdit() {
        val field = editingField ?: return
        editingField = null
        editBox.setFocused(false)
        val unit = displayUnit(draft.type) ?: return
        val parsed = parseInput(editBox.value) ?: return
        val base = unit.toBase(parsed)
        if (base.isFinite()) field.setter(base.coerceAtLeast(0.0))
    }

    private fun cancelEdit() {
        editingField = null
        editBox.setFocused(false)
    }

    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (editingField != null) {
            when (keyCode) {
                GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> commitEdit()
                GLFW.GLFW_KEY_ESCAPE -> cancelEdit()
                else -> editBox.keyPressed(keyCode, scanCode, modifiers)
            }
            // Swallow everything while typing so Esc / the inventory key never close the screen mid-edit.
            return true
        }
        return super.keyPressed(keyCode, scanCode, modifiers)
    }

    override fun charTyped(codePoint: Char, modifiers: Int): Boolean {
        if (editingField != null) {
            editBox.charTyped(codePoint, modifiers)
            return true
        }
        return super.charTyped(codePoint, modifiers)
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        val field = editingField
        if (field != null) {
            if (field.isMouseOver(mouseX, mouseY)) {
                editBox.mouseClicked(mouseX, mouseY, button)
                return true
            }
            commitEdit()
        }
        return super.mouseClicked(mouseX, mouseY, button)
    }

    override fun tick() {
        super.tick()
        if (editingField != null) editBox.tick()
    }

    // endregion

    override fun renderWindow(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTicks: Float) {
        val x = guiLeft
        val y = guiTop
        ClockworkGuiTextures.REDSTONE_DUCT_BG.render(graphics, x, y)
        graphics.drawCenteredString(font, title, x + 107, y + 6, 0xFFFFFF)

        ClockworkGuiTextures.REDSTONE_DUCT_SELECTOR_WIDE.render(graphics, x + 8, y + 25)
        ClockworkGuiTextures.REDSTONE_DUCT_SELECTOR_NARROW.render(graphics, x + 118, y + 25)
        drawClipped(graphics, RedstoneDuctBlockEntity.typeName(draft.type).string, x + 12, y + 30, 106 - 16,
            if (draft.type.isNone()) MUTED_COLOR else 0xFFFFFF, true)
        drawClipped(graphics, comparisonName(draft.moreThan).string, x + 122, y + 30, 88 - 16,
            if (draft.type.isNone()) MUTED_COLOR else 0xFFFFFF, true)

        renderTelemetry(graphics, x, y)

        val modeKey = if (analog()) "mode.analog" else "mode.threshold"
        graphics.drawString(font, tr(modeKey), x + 55, y + 113, 0x404040, false)
    }

    private fun renderTelemetry(graphics: GuiGraphics, x: Int, y: Int) {
        val live = liveReading()

        // Left: live filtered measurement.
        val readingLeft = x + 13
        val readingWidth = 145 - 13
        when {
            live.value == null || live.noGas -> drawClipped(graphics, live.status!!.string, readingLeft, y + 78,
                readingWidth, MUTED_COLOR, false)
            else -> {
                val value = RedstoneDuctBlockEntity.formatValue(draft.type, live.value).string
                val label = RedstoneDuctBlockEntity.typeName(draft.type).string + " "
                val labelWidth = font.width(label)
                if (labelWidth + font.width(value) <= readingWidth) {
                    graphics.drawString(font, label, readingLeft, y + 78, MUTED_COLOR, false)
                    graphics.drawString(font, value, readingLeft + labelWidth, y + 78, READING_COLOR, false)
                } else {
                    drawClipped(graphics, value, readingLeft, y + 78, readingWidth, READING_COLOR, false)
                }
            }
        }

        // Right: wireless badge, redstone lamp and the 0..15 strength.
        val radio = if (be.hasWirelessFrequency()) ClockworkGuiTextures.REDSTONE_DUCT_RADIO_LINKED
            else ClockworkGuiTextures.REDSTONE_DUCT_RADIO_UNLINKED
        radio.render(graphics, x + 153, y + 75)

        val strength = live.strength
        val lamp = when {
            strength <= 0 -> ClockworkGuiTextures.REDSTONE_DUCT_LAMP_OFF
            strength < 8 -> ClockworkGuiTextures.REDSTONE_DUCT_LAMP_DIM
            else -> ClockworkGuiTextures.REDSTONE_DUCT_LAMP_BRIGHT
        }
        lamp.render(graphics, x + 169, y + 75)

        val strengthText = strength.toString()
        graphics.drawString(font, strengthText, x + 202 - font.width(strengthText), y + 78,
            if (strength > 0) STRENGTH_ON_COLOR else STRENGTH_OFF_COLOR, false)
    }

    override fun renderWindowForeground(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTicks: Float) {
        val x = guiLeft
        val y = guiTop
        if (mouseX in (x + 153) until (x + 165) && mouseY in (y + 75) until (y + 87)) {
            val linked = be.hasWirelessFrequency()
            val lines = mutableListOf<Component>(tr(if (linked) "wireless.linked" else "wireless.unlinked")
                .withStyle(if (linked) ChatFormatting.GOLD else ChatFormatting.GRAY))
            if (linked) lines += tr("wireless.linked_hint").withStyle(ChatFormatting.DARK_GRAY)
            graphics.renderComponentTooltip(font, lines, mouseX, mouseY)
        } else if (mouseX in (x + 167) until (x + 204) && mouseY in (y + 73) until (y + 89)) {
            graphics.renderComponentTooltip(font, listOf(tr("output_strength", liveReading().strength)), mouseX, mouseY)
        }
    }

    private class LiveReading(val value: Double?, val strength: Int, val noGas: Boolean, val status: Component?)

    private fun liveReading(): LiveReading {
        if (draft.type.isNone()) return LiveReading(null, 0, false, tr("status.disabled"))
        val network = liveNetwork() ?: return LiveReading(null, 0, false, tr("status.no_reading"))
        val pos = be.getDuctNodePosition()
        val conditional = draft.toConditional()
        val value = conditional.measurement(network, pos) ?: return LiveReading(null, 0, false, tr("status.no_reading"))
        val noGas = network.getGasMassAt(pos).values.sum() <= 0.0
        return LiveReading(value, conditional.strengthFor(value), noGas, if (noGas) tr("status.no_gas") else null)
    }

    private fun liveNetwork(): DuctNetwork<*>? = try {
        // Mirror the goggle tooltip: Fabric single-player reads the integrated server network directly.
        if (Minecraft.getInstance().isLocalServer && Platform.isFabric()) ClockworkMod.getKelvin()
        else ClockworkModClient.getKelvin()
    } catch (_: RuntimeException) {
        null
    }

    private fun drawClipped(graphics: GuiGraphics, text: String, x: Int, y: Int, width: Int, color: Int, shadow: Boolean) {
        val shown = if (font.width(text) <= width) text
            else font.plainSubstrByWidth(text, width - font.width(ELLIPSIS)) + ELLIPSIS
        graphics.drawString(font, shown, x, y, color, shadow)
    }

    private fun comparisonName(moreThan: Boolean): MutableComponent = if (analog())
        tr(if (moreThan) "direction.rising" else "direction.falling")
    else tr(if (moreThan) "more_than" else "less_than")

    override fun onClose() {
        // Closing without Confirm (Cancel button, Esc) discards the draft.
        editingField = null
        super.onClose()
    }

    /** Hybrid numeric input: scroll to step the value, click to type it in the player's display unit. */
    private inner class ValueField(
        x: Int, y: Int, private val wide: Boolean,
        private val prefix: MutableComponent?, private val fieldTitle: MutableComponent,
        val getter: () -> Double, val setter: (Double) -> Unit,
    ) : AbstractSimiWidget(x, y, if (wide) 176 else 86, 18) {

        private val editing get() = editingField === this

        override fun doRender(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTicks: Float) {
            val sprite = when {
                wide && editing -> ClockworkGuiTextures.REDSTONE_DUCT_FIELD_WIDE_FOCUSED
                wide -> ClockworkGuiTextures.REDSTONE_DUCT_FIELD_WIDE
                editing -> ClockworkGuiTextures.REDSTONE_DUCT_FIELD_HALF_FOCUSED
                else -> ClockworkGuiTextures.REDSTONE_DUCT_FIELD_HALF
            }
            sprite.render(graphics, x, y)

            var textX = x + 5
            val textY = y + 5
            val right = x + width - 5
            val unit = displayUnit(draft.type)

            if (editing && unit != null) {
                val unitText = Component.translatable("vs_clockwork." + unitKey(unit)).string
                val unitWidth = font.width(unitText)
                var available = right - textX - unitWidth - 3
                if (prefix != null && available - font.width(prefix) - 4 >= MIN_EDIT_WIDTH) {
                    graphics.drawString(font, prefix, textX, textY, LABEL_COLOR, false)
                    textX += font.width(prefix) + 4
                    available = right - textX - unitWidth - 3
                }
                graphics.drawString(font, unitText, right - unitWidth, textY, LABEL_COLOR, false)
                editBox.setX(textX)
                editBox.setY(textY)
                editBox.setWidth(available.coerceAtLeast(8))
                editBox.render(graphics, mouseX, mouseY, partialTicks)
                return
            }

            if (prefix != null) {
                graphics.drawString(font, prefix, textX, textY, LABEL_COLOR, false)
                textX += font.width(prefix) + 4
            }
            if (draft.type.isNone()) {
                graphics.drawString(font, "\u2014", textX, textY, MUTED_COLOR, false)
            } else {
                drawClipped(graphics, RedstoneDuctBlockEntity.formatValue(draft.type, getter()).string,
                    textX, textY, right - textX, 0xFFFFFF, true)
            }
        }

        override fun renderTooltip(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTicks: Float) {
            if (editing || !isMouseOver(mouseX.toDouble(), mouseY.toDouble())) return
            graphics.renderComponentTooltip(font, listOf(
                fieldTitle.copy().withStyle { it.withColor(AbstractSimiWidget.HEADER_RGB.rgb) },
                tr("scroll_type_hint").withStyle { it.withColor(AbstractSimiWidget.HINT_RGB.rgb) },
                tr("scroll_speed_hint").withStyle(ChatFormatting.ITALIC, ChatFormatting.DARK_GRAY),
            ), mouseX, mouseY)
        }

        override fun onClick(mouseX: Double, mouseY: Double) {
            if (displayUnit(draft.type) != null) beginEdit(this)
        }

        override fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double): Boolean {
            if (editing || delta == 0.0) return false
            val unit = displayUnit(draft.type) ?: return false
            val step = scrollStep(unit)
            val multiplier = if (Screen.hasControlDown()) 100 else if (Screen.hasShiftDown()) 10 else 1
            val current = getter()
            val display = unit.fromBase(current)
            val snapped = (display / step).roundToLong() * step
            val next = unit.toBase(snapped + sign(delta) * step * multiplier).coerceAtLeast(0.0)
            if (!next.isFinite() || next == current) return false
            setter(next)
            Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(AllSoundEvents.SCROLL_VALUE.mainEvent, 1.5f))
            return true
        }
    }

    companion object {
        private const val WINDOW_WIDTH = 222
        private const val WINDOW_HEIGHT = 132
        private const val MIN_EDIT_WIDTH = 28
        private const val ELLIPSIS = "\u2026"

        private const val READING_COLOR = 0xEFE4CC
        private const val MUTED_COLOR = 0x8A8279
        private const val LABEL_COLOR = 0xB8AC98
        private const val STRENGTH_ON_COLOR = 0xFF5544
        private const val STRENGTH_OFF_COLOR = 0x7A726C
        private const val INVALID_COLOR = 0xFF6B5B

        private val NUMBER_INPUT = Regex("-?[0-9]*([.,][0-9]*)?")

        private fun tr(key: String, vararg args: Any): MutableComponent =
            Component.translatable("vs_clockwork.gui.redstone_duct.$key", *args)

        /** The configured display unit for a measurement, used unsimplified while typing. */
        private fun displayUnit(type: ConditionalType): DuctUnits.Convertible<*>? {
            val ducts = ClockworkConfig.CLIENT.ducts
            return when (type) {
                ConditionalType.PRESSURE -> ducts.pressureDisplayUnit
                ConditionalType.TEMPERATURE -> ducts.tempDisplayUnit
                ConditionalType.HEAT_ENERGY -> ducts.energyDisplayUnit
                ConditionalType.MASS -> ducts.massDisplayUnit
                ConditionalType.NONE -> null
            }
        }

        private fun unitKey(unit: DuctUnits.Convertible<*>): String = when (unit) {
            is DuctUnits.TemperatureUnit -> unit.langKey
            is DuctUnits.PressureUnit -> unit.langKey
            is DuctUnits.EnergyUnit -> unit.langKey
            is DuctUnits.MassUnit -> unit.langKey
            is DuctUnits.VolumeUnit -> unit.langKey
            else -> ""
        }

        /** One scroll notch, expressed in the display unit itself. */
        private fun scrollStep(unit: DuctUnits.Convertible<*>): Double = when (unit) {
            DuctUnits.PressureUnit.PASCAL -> 1000.0
            DuctUnits.PressureUnit.BAR -> 0.01
            DuctUnits.PressureUnit.PSI -> 0.1
            DuctUnits.PressureUnit.MM_HG -> 10.0
            DuctUnits.EnergyUnit.JOULE -> 1000.0
            DuctUnits.EnergyUnit.KCAL -> 1.0
            is DuctUnits.MassUnit -> 0.01
            else -> 1.0
        }

        private fun formatEditable(value: Double): String =
            if (!value.isFinite()) "0"
            else BigDecimal(value).setScale(3, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

        private fun parseInput(text: String): Double? =
            text.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
    }
}
