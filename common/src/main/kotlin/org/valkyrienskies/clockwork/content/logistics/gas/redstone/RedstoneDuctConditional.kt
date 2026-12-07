package org.valkyrienskies.clockwork.content.logistics.gas.redstone

import net.createmod.catnip.nbt.NBTHelper
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag
import net.minecraft.resources.ResourceLocation
import org.valkyrienskies.kelvin.api.DuctNetwork
import org.valkyrienskies.kelvin.api.DuctNodePos
import org.valkyrienskies.kelvin.api.GasType
import org.valkyrienskies.kelvin.impl.client.DuctNetworkClient
import org.valkyrienskies.kelvin.impl.registry.GasTypeRegistry
import kotlin.math.roundToInt

/**
 * Rule evaluated by a Redstone Duct.
 *
 * [OutputMode.THRESHOLD]: emits 15 while the measurement is above ([moreThan]) or below [comparisonValue], else 0.
 * [OutputMode.ANALOG]: maps the measurement linearly from [comparisonValue] (min) to [rangeEnd] (max) onto 0..15,
 * rising when [moreThan] is true and falling otherwise.
 */
class RedstoneDuctConditional(
    var type: ConditionalType,
    var moreThan: Boolean,
    var comparisonValue: Double,
    var filter: List<GasType> = listOf(),
    var filterBlacklist: Boolean = true,
    var outputMode: OutputMode = OutputMode.THRESHOLD,
    var rangeEnd: Double = 0.0,
) {

    fun passes(network: DuctNetwork<*>, ductNodePos: DuctNodePos): Boolean = signalStrength(network, ductNodePos) > 0

    fun signalStrength(network: DuctNetwork<*>, ductNodePos: DuctNodePos): Int {
        val value = measurement(network, ductNodePos) ?: return 0
        return strengthFor(value)
    }

    /** Pure mapping from a measured value to a 0..15 redstone strength using this rule. */
    fun strengthFor(value: Double): Int {
        if (type.isNone() || !value.isFinite()) return 0
        return when (outputMode) {
            OutputMode.THRESHOLD -> if ((moreThan && value > comparisonValue) || (!moreThan && value < comparisonValue)) 15 else 0
            OutputMode.ANALOG -> {
                val min = comparisonValue
                val max = rangeEnd
                if (!min.isFinite() || !max.isFinite()) return 0
                val fraction = if (max == min) {
                    if (value >= min) 1.0 else 0.0
                } else {
                    ((value - min) / (max - min)).coerceIn(0.0, 1.0)
                }
                val scaled = if (moreThan) fraction else 1.0 - fraction
                (scaled * 15.0).roundToInt().coerceIn(0, 15)
            }
        }
    }

    fun measurement(network: DuctNetwork<*>, ductNodePos: DuctNodePos): Double? {
        if (type.isNone()) return null
        // DuctNetworkClient does not store server DuctNode instances, only synced DuctNodeInfo.
        val exists = if (network is DuctNetworkClient) network.nodeInfo[ductNodePos] != null
            else network.getNodeAt(ductNodePos) != null
        if (!exists) return null
        val gasMasses = network.getGasMassAt(ductNodePos)
        val filteredGasMasses = gasMasses.filter { (filter.contains(it.key) && !filterBlacklist) || (!filter.contains(it.key) && filterBlacklist)  }


        return when (type) {
            ConditionalType.TEMPERATURE -> network.getTemperatureAt(ductNodePos)
            ConditionalType.HEAT_ENERGY -> network.getHeatEnergy(ductNodePos)
            ConditionalType.PRESSURE ->  {
                val pressure = network.getPressureAt(ductNodePos)

                val totalMoles = gasMasses.entries.sumOf { it.key.massToMoles(it.value) }
                val filteredMoles = filteredGasMasses.entries.sumOf { it.key.massToMoles(it.value) }

                if (totalMoles > 0.0) pressure * filteredMoles / totalMoles else 0.0
            }
            ConditionalType.MASS -> {
                filteredGasMasses.values.sum()
            }
            ConditionalType.NONE -> 0.0
        }.takeIf { it.isFinite() }

    }

    fun copy(): RedstoneDuctConditional =
        RedstoneDuctConditional(type, moreThan, comparisonValue, filter.toList(), filterBlacklist, outputMode, rangeEnd)

    fun serialize(tag: CompoundTag): CompoundTag {
        NBTHelper.writeEnum(tag, "ConditionalType", type)
        tag.putBoolean("MoreThan", moreThan)
        tag.putDouble("ComparisonValue", comparisonValue)

        val filterTag = CompoundTag()
        filter.forEach { filterTag.putString(it.name, it.resourceLocation.toString()) }
        tag.put("FilterList", filterTag)
        tag.putBoolean("FilterBlacklist", filterBlacklist)
        NBTHelper.writeEnum(tag, "OutputMode", outputMode)
        tag.putDouble("RangeEnd", rangeEnd)

        return tag
    }

    companion object {
        fun deserialize(tag: CompoundTag): RedstoneDuctConditional {
            val type = NBTHelper.readEnum(tag, "ConditionalType", ConditionalType::class.java)
            val moreThan = tag.getBoolean("MoreThan")
            val comparisonValue = tag.getDouble("ComparisonValue")

            // filterTag might be null if pasting from a schematic, this is just in case
            val filterTag = tag.get("FilterList") as? CompoundTag
            val filter: MutableList<GasType> = mutableListOf()
            filterTag?.allKeys?.forEach {
                val resourceLocation  = ResourceLocation.read(filterTag.getString(it)).result()
                if (!resourceLocation.isEmpty) {
                    val gasType = GasTypeRegistry.getGasType(resourceLocation.get())
                    if (gasType != null) {
                        filter.add(gasType)
                    }
                }
            }
            val blacklist = tag.getBoolean("FilterBlacklist")
            // Older ducts predate output modes; they were always binary threshold ducts.
            val outputMode = if (tag.contains("OutputMode", Tag.TAG_STRING.toInt()))
                NBTHelper.readEnum(tag, "OutputMode", OutputMode::class.java) else OutputMode.THRESHOLD
            val rangeEnd = if (tag.contains("RangeEnd", Tag.TAG_ANY_NUMERIC.toInt())) tag.getDouble("RangeEnd") else 0.0
            return RedstoneDuctConditional(type, moreThan, comparisonValue, filter, blacklist, outputMode, rangeEnd)
        }
    }

    enum class OutputMode {
        THRESHOLD,
        ANALOG,
    }

    enum class ConditionalType {
        NONE,
        TEMPERATURE,
        HEAT_ENERGY,
        PRESSURE,
        MASS;

        fun isNone(): Boolean {
            return this == NONE
        }

        fun next(): ConditionalType {
            return when (this) {
                NONE -> TEMPERATURE
                TEMPERATURE -> HEAT_ENERGY
                HEAT_ENERGY -> PRESSURE
                PRESSURE -> MASS
                MASS -> NONE
            }
        }
    }
}
