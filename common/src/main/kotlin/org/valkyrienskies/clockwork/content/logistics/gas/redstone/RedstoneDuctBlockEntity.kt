package org.valkyrienskies.clockwork.content.logistics.gas.redstone

import com.simibubi.create.content.redstone.link.LinkBehaviour
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform
import net.createmod.catnip.gui.ScreenOpener
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import org.valkyrienskies.clockwork.ClockworkLang
import org.valkyrienskies.clockwork.ClockworkMod
import org.valkyrienskies.clockwork.content.kinetics.combobulator.IThinkable
import org.valkyrienskies.clockwork.content.logistics.gas.IConnectable
import org.valkyrienskies.clockwork.content.logistics.gas.redstone.RedstoneDuctConditional.ConditionalType
import org.valkyrienskies.clockwork.content.logistics.gas.redstone.RedstoneDuctConditional.OutputMode
import org.valkyrienskies.clockwork.util.DuctNetworkUtils.simulatesGas
import org.valkyrienskies.clockwork.util.gui.DuctTextUtil
import org.valkyrienskies.clockwork.util.kelvin.KNodeBlockEntity
import org.valkyrienskies.kelvin.util.INodeBlock
import org.valkyrienskies.kelvin.util.INodeBlockEntity
import org.valkyrienskies.kelvin.util.KelvinExtensions.toDuctNodePos
import java.util.Locale

class RedstoneDuctBlockEntity(type: BlockEntityType<*>?, pos: BlockPos, state: BlockState) : KNodeBlockEntity(type, pos, state), IConnectable, IThinkable {

    override fun providesThinkable(side: Direction) = side.axis != RedstoneDuctBlock.getDuctAxis(blockState)
    override fun thinkablePortName(side: Direction): Component? = if (providesThinkable(side))
        Component.translatable("thinkable.vs_clockwork.port.gas.${conditional?.type?.name?.lowercase() ?: "none"}") else null
    override fun thinkableValue(side: Direction): Double? {
        if (level?.simulatesGas != true || !providesThinkable(side)) return null
        return conditional?.measurement(ClockworkMod.getKelvin(level), getDuctNodePosition())
    }

    lateinit var linkBehaviour: LinkBehaviour
        private set

    // Last strength handed to Create's redstone link network; -1 forces the first sync.
    private var transmittedPower = -1

    override fun addBehaviours(behaviours: MutableList<BlockEntityBehaviour>) {
        linkBehaviour = LinkBehaviour.transmitter(this, ValueBoxTransform.Dual.makeSlots(::RedstoneDuctLinkSlot)) { getWirelessPower() }
        behaviours.add(linkBehaviour)
    }

    var conditional: RedstoneDuctConditional? = null

    override fun tick() {
        super.tick()

        if (level?.simulatesGas != true) return

        updatePower()
    }

    /** Recomputes the emitted strength, updating the wired output and the wireless link network when it changed. */
    fun updatePower() {
        val level = level ?: return
        // Ponder doesn't refresh the block entity's cached state when the signal changes.
        val state = if (isVirtual) level.getBlockState(blockPos) else blockState
        val oldPower = state.getValue(RedstoneDuctBlock.POWER)
        val power = getPower()
        if (oldPower != power) {
            level.setBlockAndUpdate(blockPos, state.setValue(RedstoneDuctBlock.POWER, power))
        }
        syncWirelessPower()
    }

    private fun syncWirelessPower() {
        val level = level ?: return
        if (level.isClientSide || !::linkBehaviour.isInitialized) return
        val wireless = getWirelessPower()
        if (wireless == transmittedPower) return
        transmittedPower = wireless
        linkBehaviour.notifySignalChange()
    }

    fun openScreen(player: Player) {
        ScreenOpener.open(RedstoneDuctScreen(this))
    }

    fun getPower(): Int {
        return conditional?.signalStrength(ClockworkMod.getKelvin(level), getDuctNodePosition()) ?: 0
    }

    /** True when at least one redstone link frequency slot holds an item. */
    fun hasWirelessFrequency(): Boolean {
        if (!::linkBehaviour.isInitialized) return false
        val key = linkBehaviour.networkKey
        return !key.first.stack.isEmpty || !key.second.stack.isEmpty
    }

    /**
     * Strength sent over Create's redstone link network. Both slots empty would join the shared "empty" frequency
     * network, so stay silent unless the player picked a frequency.
     */
    fun getWirelessPower(): Int {
        if (!hasWirelessFrequency()) return 0
        return blockState.getValue(RedstoneDuctBlock.POWER)
    }

    override fun updateConnection(level: Level, blockPos: BlockPos, direction: Direction) {
        if (!level.simulatesGas) return
        val neighbor = blockPos.relative(direction)
        if (!level.hasChunkAt(neighbor)) return
        val selfBlock = level.getBlockState(blockPos).block as? INodeBlock ?: return
        val otherBlock = level.getBlockState(neighbor).block as? INodeBlock
        if (otherBlock == null || !selfBlock.canConnectTo(blockPos, neighbor, direction, level) ||
            !otherBlock.canConnectTo(neighbor, blockPos, direction.opposite, level)) {
            // Drop edges left over from an old orientation or a neighbour that can no longer connect.
            val otherPos = (level.getBlockEntity(neighbor) as? INodeBlockEntity)?.getDuctNodePosition()
                ?: neighbor.toDuctNodePos(level.dimension().location())
            ClockworkMod.getKelvin(level).removeEdge(getDuctNodePosition(), otherPos)
            return
        }
        super<IConnectable>.updateConnection(level, blockPos, direction)
    }

    override fun addToGoggleTooltip(tooltip: List<Component>?, isPlayerSneaking: Boolean): Boolean {
        val added = super.addToGoggleTooltip(tooltip, isPlayerSneaking)
        val lines = tooltip as? MutableList<Component> ?: return added

        ClockworkLang.translate("gui.redstone_duct.goggle.title").forGoggles(lines)
        ClockworkLang.builder().add(ruleSummary(conditional)).style(ChatFormatting.GRAY).forGoggles(lines, 1)

        val power = blockState.getValue(RedstoneDuctBlock.POWER)
        ClockworkLang.translate("gui.redstone_duct.goggle.output", power)
            .style(if (power > 0) ChatFormatting.RED else ChatFormatting.DARK_GRAY)
            .forGoggles(lines, 1)

        if (hasWirelessFrequency()) {
            ClockworkLang.translate("gui.redstone_duct.goggle.wireless")
                .style(ChatFormatting.AQUA)
                .forGoggles(lines, 1)
        }
        return true
    }

    override fun write(tag: CompoundTag, clientPacket: Boolean) {
        super.write(tag, clientPacket)
        if (conditional != null)
        tag.put("Conditional", conditional!!.serialize(CompoundTag()))
    }

    override fun read(tag: CompoundTag, clientPacket: Boolean) {
        super.read(tag, clientPacket)

        conditional = if (tag.contains("Conditional"))
            RedstoneDuctConditional.deserialize(tag.get("Conditional") as CompoundTag) else null
    }

    companion object {
        /** Measurements in the order offered by the GUI. */
        val MEASUREMENTS = listOf(
            ConditionalType.PRESSURE, ConditionalType.TEMPERATURE, ConditionalType.HEAT_ENERGY,
            ConditionalType.MASS, ConditionalType.NONE,
        )

        fun typeName(type: ConditionalType): MutableComponent =
            Component.translatable("vs_clockwork.gui.redstone_duct.measurement." + type.name.lowercase(Locale.ROOT))

        /** Formats a base-unit (Kelvin network) value in the player's configured display unit. */
        fun formatValue(type: ConditionalType, value: Double): MutableComponent {
            val builder = ClockworkLang.builder()
            return when (type) {
                ConditionalType.PRESSURE -> DuctTextUtil.translatePressure(builder, value, true)
                ConditionalType.TEMPERATURE -> DuctTextUtil.translateTemperature(builder, value, true)
                ConditionalType.HEAT_ENERGY -> DuctTextUtil.translateEnergy(builder, value, true)
                ConditionalType.MASS -> DuctTextUtil.translateMass(builder, value, true)
                ConditionalType.NONE -> builder
            }.component()
        }

        fun ruleSummary(conditional: RedstoneDuctConditional?): MutableComponent {
            if (conditional == null || conditional.type.isNone())
                return Component.translatable("vs_clockwork.gui.redstone_duct.goggle.rule_disabled")
            val name = typeName(conditional.type)
            return when (conditional.outputMode) {
                OutputMode.THRESHOLD -> Component.translatable(
                    "vs_clockwork.gui.redstone_duct.goggle.rule_" + if (conditional.moreThan) "above" else "below",
                    name, formatValue(conditional.type, conditional.comparisonValue)
                )
                OutputMode.ANALOG -> Component.translatable(
                    "vs_clockwork.gui.redstone_duct.goggle.rule_" + if (conditional.moreThan) "rising" else "falling",
                    name, formatValue(conditional.type, conditional.comparisonValue),
                    formatValue(conditional.type, conditional.rangeEnd)
                )
            }
        }
    }
}
