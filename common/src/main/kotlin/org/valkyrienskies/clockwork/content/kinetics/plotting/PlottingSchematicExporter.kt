package org.valkyrienskies.clockwork.content.kinetics.plotting

import com.simibubi.create.foundation.block.IBE
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity
import net.minecraft.FileUtil
import net.minecraft.SharedConstants
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.IntTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.NbtIo
import net.minecraft.nbt.NbtUtils
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.DyeItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.levelgen.structure.BoundingBox
import org.valkyrienskies.clockwork.ClockworkMod
import org.valkyrienskies.clockwork.content.contraptions.phys.bearing.PhysBearingBlock
import org.valkyrienskies.clockwork.content.kinetics.combobulator.CombobulatorBlock
import org.valkyrienskies.clockwork.content.kinetics.combobulator.CombobulatorChannel
import org.valkyrienskies.clockwork.content.kinetics.combobulator.CombobulatorProgram
import org.valkyrienskies.clockwork.content.kinetics.combobulator.IThinkable
import org.valkyrienskies.clockwork.content.kinetics.combobulator.ThinkableItem
import org.valkyrienskies.clockwork.content.kinetics.combobulator.ThinkableSchematicBehaviour
import org.valkyrienskies.clockwork.content.logistics.gas.pump.PumpDuctBlock
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.Locale

enum class PlottingExportMode { STUB_IO_RELAYS, CIRCUIT_ONLY, INCLUDE_DEVICES }

data class ExportIssue(val message: String, val nodeId: Int? = null, val port: Int? = null)

data class ExportValidation(
    val errors: List<ExportIssue>,
    val warnings: List<ExportIssue>,
    val bounds: BlockPos,
    val blockCount: Int,
    val cableCount: Int,
    val wirelessCount: Int,
)

data class CompiledSchematic(val data: CompoundTag?, val validation: ExportValidation)

object PlottingSchematicExporter {
    fun compile(plan: PlottingPlan, mode: PlottingExportMode = PlottingExportMode.STUB_IO_RELAYS): CompiledSchematic =
        SchematicCompiler(plan, mode).compile()

    fun schematicPath(schematicsDir: Path, name: String): Path {
        val title = name.trim()
        require('/' !in title && '\\' !in title && !Regex("^[A-Za-z]:").containsMatchIn(title) && title != "." && title != "..") {
            "Invalid schematic name"
        }
        val stem = title.lowercase(Locale.ROOT).removeSuffix(".nbt").replace(Regex("[^a-z0-9_-]+"), "-")
            .trim('-').take(80).ifEmpty { "schematic" }
        val filename = if (FileUtil.isPathPortable(Path.of("$stem.nbt"))) "$stem.nbt" else "_$stem.nbt"
        val directory = schematicsDir.toAbsolutePath().normalize()
        val target = directory.resolve(filename)
        require(target.parent == directory) { "Invalid schematic path" }
        return target
    }

    fun writeSchematic(schematicsDir: Path, name: String, data: CompoundTag, overwrite: Boolean): Path {
        val target = schematicPath(schematicsDir, name)
        val directory = target.parent
        Files.createDirectories(directory)
        require(!Files.isSymbolicLink(target)) { "Invalid schematic path" }
        val temporary = Files.createTempFile(directory, ".plotting-", ".tmp")
        try {
            Files.newOutputStream(temporary).buffered().use { NbtIo.writeCompressed(data, it) }
            if (overwrite) {
                try { Files.move(temporary, target, ATOMIC_MOVE, REPLACE_EXISTING) }
                catch (_: AtomicMoveNotSupportedException) { Files.move(temporary, target, REPLACE_EXISTING) }
            } else {
                try { Files.createLink(target, temporary) }
                catch (_: UnsupportedOperationException) {
                    if (Files.exists(target, NOFOLLOW_LINKS)) throw FileAlreadyExistsException(target.toString())
                    Files.move(temporary, target)
                }
            }
        } finally {
            Files.deleteIfExists(temporary)
        }
        return target
    }
}

private class SchematicCompiler(val plan: PlottingPlan, val mode: PlottingExportMode) {
    private class Placement(val node: PlottingNode, val state: BlockState, var entityId: ResourceLocation? = null) {
        val cables = ListTag()
        val outgoing = mutableSetOf<PlottingConnection>()
    }

    private val nodes = plan.nodes.associateBy { it.id }
    private val blocks = mutableMapOf<Int, Placement>()
    private val errors = mutableListOf<ExportIssue>()
    private val warnings = mutableListOf<ExportIssue>()
    private var wirelessCount = 0

    fun compile(): CompiledSchematic {
        if (nodes.size != plan.nodes.size || nodes.keys.any { it !in 1..PlottingPlan.MAX_NODES })
            errors.add(ExportIssue("Each node needs a unique ID between 1 and ${PlottingPlan.MAX_NODES}"))
        for (node in nodes.values) placement(node)?.let { blocks[node.id] = it }
        val positions = blocks.values.associate { it.node.worldPos to it.state }
        if (positions.size != blocks.size) errors.add(ExportIssue("Multiple blocks occupy the same cell"))
        if (blocks.isEmpty()) errors.add(ExportIssue("No exportable blocks"))

        for (sink in blocks.values) {
            for (port in 0 until sink.node.inputCount) connect(sink, port)
        }
        for (block in blocks.values) {
            if (PlottingConnection.LINK !in block.outgoing) continue
            if (block.outgoing.size > 1)
                errors.add(ExportIssue("A Combobulator output cannot drive both wireless and physical connections", block.node.id, -1))
            else warnings.add(ExportIssue("A placeholder Redstone Link frequency was assigned to this output", block.node.id, -1))
        }

        val box = BoundingBox.encapsulatingPositions(positions.keys).orElse(null)
        val bounds = if (box == null) BlockPos.ZERO else BlockPos(box.xSpan, box.ySpan, box.zSpan)
        val validation = ExportValidation(errors, warnings, bounds, blocks.size, blocks.values.sumOf { it.cables.size }, wirelessCount)
        val data = if (errors.isEmpty() && box != null)
            structure(BlockPos(box.minX(), box.minY(), box.minZ()), bounds, positions) else null
        return CompiledSchematic(data, validation)
    }

    private fun placement(node: PlottingNode): Placement? {
        val id = when (node.kind) {
            PlottingKind.FUNCTION -> CONTROLLER
            PlottingKind.RELAY -> RELAY
            PlottingKind.CONSTANT -> return null
            PlottingKind.INPUT, PlottingKind.OUTPUT -> when (mode) {
                PlottingExportMode.STUB_IO_RELAYS -> RELAY
                PlottingExportMode.CIRCUIT_ONLY -> {
                    warnings.add(ExportIssue("I/O terminal omitted in circuit-only mode", node.id))
                    return null
                }
                PlottingExportMode.INCLUDE_DEVICES -> return devicePlacement(node)
            }
        }
        val block = BuiltInRegistries.BLOCK.get(id)
        val state = if (node.kind == PlottingKind.FUNCTION) {
            val faces = (-1 until node.inputCount).map(node::face)
            if (faces.distinct().size != faces.size) errors.add(ExportIssue("Multiple ports use the same face", node.id))
            block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, node.facing)
                .setValue(CombobulatorBlock.FUNCTION_GROUP, node.operation.function.group)
        } else {
            val input = if (node.kind == PlottingKind.INPUT) node.worldDirection(-1).opposite else node.worldDirection(0)
            block.defaultBlockState().setValue(BlockStateProperties.FACING, input)
        }
        return Placement(node, state, BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey((block as IBE<*>).blockEntityType))
    }

    private fun devicePlacement(node: PlottingNode): Placement? {
        if (node.device.isEmpty()) {
            warnings.add(ExportIssue("Generic I/O terminal omitted in device mode", node.id))
            return null
        }
        val id = ResourceLocation.tryParse(node.device)
        val block = id?.let { BuiltInRegistries.BLOCK.getOptional(it).orElse(null) }
        if (block == null || block.defaultBlockState().isAir) {
            errors.add(ExportIssue("Unknown device ${node.device}", node.id))
            return null
        }
        if (node.kind == PlottingKind.OUTPUT) when (block) {
            is PhysBearingBlock -> warnings.add(ExportIssue("Set the bearing to Follow Angle after placement", node.id))
            is PumpDuctBlock -> warnings.add(ExportIssue("Pressure control requires a powered Smart Gas Pump and its control face", node.id))
        }
        return Placement(node, block.defaultBlockState().rotate(node.blockRotation))
    }

    private fun connect(sink: Placement, port: Int) {
        val node = sink.node
        val binding = node.input(port)
        val source = nodes[binding.source]
        if (binding.source != null && source == null) {
            errors.add(ExportIssue("Source node ${binding.source} is missing", node.id, port))
            return
        }
        if (source == null || source.kind == PlottingKind.CONSTANT) {
            if (node.kind != PlottingKind.FUNCTION)
                warnings.add(ExportIssue("Only a Combobulator input can store a constant. This terminal needs a source.", node.id, port))
            if (source != null && !node.canConnect(source, port)) {
                val reason = if (binding.connection == PlottingConnection.LINK) "A relay cannot receive a Redstone Link"
                    else "Adjacent ports must touch on opposing faces"
                errors.add(ExportIssue(reason, node.id, port))
            }
            return
        }
        if (!source.hasOutput) {
            errors.add(ExportIssue("Node ${source.id} has no output", node.id, port))
            return
        }
        val sender = blocks[source.id] ?: return
        when (binding.connection) {
            PlottingConnection.LINK -> {
                if (source.kind != PlottingKind.FUNCTION || node.kind != PlottingKind.FUNCTION) {
                    errors.add(ExportIssue("A Redstone Link requires a Combobulator at both ends", node.id, port))
                    return
                }
                wirelessCount++
            }
            PlottingConnection.ADJACENT -> if (!node.touches(source, port))
                errors.add(ExportIssue("Adjacent ports must touch on opposing faces", node.id, port))
            PlottingConnection.THINKABLE -> connectCable(source, sink, port)
        }
        sender.outgoing.add(binding.connection)
    }

    private fun connectCable(source: PlottingNode, sink: Placement, port: Int) {
        val node = sink.node
        if (source.worldPos == node.worldPos) {
            errors.add(ExportIssue("A Thinkable cable needs two different blocks", node.id, port))
            return
        }
        if (!cableInRange(source, node, port)) {
            errors.add(ExportIssue("Thinkable cable exceeds the ${ThinkableItem.MAX_RANGE.toInt()}-block range", node.id, port))
            return
        }
        if (sink.entityId == null) {
            val entity = (sink.state.block as? EntityBlock)?.newBlockEntity(node.worldPos, sink.state)
            if (entity !is SmartBlockEntity || entity !is IThinkable) {
                warnings.add(ExportIssue("This device needs an ADJACENT connection for schematic wiring", node.id, port))
                return
            }
            sink.entityId = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(entity.type)
        }
        sink.cables.add(CompoundTag().apply {
            putLong("Source", source.worldPos.subtract(node.worldPos).asLong())
            putInt("SourceFace", source.cableOutputDirection(node, port).ordinal)
            putInt("SinkFace", node.worldDirection(port).ordinal)
        })
    }

    private fun program(block: Placement): CombobulatorProgram {
        val node = block.node
        val controller = CombobulatorProgram.controller(node.operation)
        return controller.copy(channels = controller.channels.map { channel ->
            if (channel.input) inputChannel(node, channel)
            else if (PlottingConnection.LINK in block.outgoing) wireless(channel, node.id)
            else channel.copy(face = node.outputFace, device = true)
        })
    }

    private fun inputChannel(node: PlottingNode, channel: CombobulatorChannel): CombobulatorChannel {
        val binding = node.input(channel.id)
        val source = nodes[binding.source] ?: return channel.copy(constant = binding.constant)
        if (source.kind == PlottingKind.CONSTANT) return channel.copy(constant = binding.connection.transmit(source.value))
        if (binding.connection == PlottingConnection.LINK && source.id in blocks) return wireless(channel, source.id)
        val adjacent = binding.connection == PlottingConnection.ADJACENT
        return channel.copy(face = node.face(channel.id), constant = null, device = adjacent, thinkable = !adjacent,
            reading = resolvedReading(source))
    }

    private fun resolvedReading(source: PlottingNode): String {
        var node = source
        val visited = mutableSetOf<Int>()
        while (node.kind == PlottingKind.RELAY) {
            if (!visited.add(node.id)) return ""
            node = nodes[node.input(0).source] ?: return ""
        }
        return if (node.kind == PlottingKind.INPUT) node.reading else ""
    }

    private fun wireless(channel: CombobulatorChannel, source: Int): CombobulatorChannel {
        val colors = DyeColor.entries
        val index = source - 1
        return channel.copy(face = null, constant = null, device = false, wireless = true,
            first = ItemStack(DyeItem.byColor(colors[index / colors.size])),
            second = ItemStack(DyeItem.byColor(colors[index % colors.size])))
    }

    private fun structure(origin: BlockPos, bounds: BlockPos, states: Map<BlockPos, BlockState>): CompoundTag {
        val palette = mutableMapOf<BlockState, Int>()
        val entries = ListTag()
        for (block in blocks.values) {
            val pos = block.node.worldPos
            var state = block.state
            if (CombobulatorBlock.connects(state)) {
                for ((side, property) in CombobulatorBlock.CONNECTIONS) {
                    val neighbor = states[pos.relative(side)]
                    state = state.setValue(property, neighbor != null && CombobulatorBlock.connects(neighbor))
                }
            }
            entries.add(CompoundTag().apply {
                put("pos", coordinates(pos.subtract(origin)))
                putInt("state", palette.getOrPut(state) { palette.size })
                block.entityId?.let { id -> put("nbt", CompoundTag().apply {
                    putString("id", id.toString())
                    if (block.node.kind == PlottingKind.FUNCTION) put("Program", program(block).write())
                    if (block.cables.isNotEmpty()) put(ThinkableSchematicBehaviour.KEY, block.cables)
                }) }
            })
        }
        return CompoundTag().apply {
            putInt("DataVersion", SharedConstants.getCurrentVersion().dataVersion.version)
            put("size", coordinates(bounds))
            put("palette", ListTag().apply { palette.keys.forEach { add(NbtUtils.writeBlockState(it)) } })
            put("blocks", entries)
            put("entities", ListTag())
        }
    }

    private fun coordinates(pos: BlockPos) = ListTag().apply {
        add(IntTag.valueOf(pos.x))
        add(IntTag.valueOf(pos.y))
        add(IntTag.valueOf(pos.z))
    }

    companion object {
        private val CONTROLLER = ResourceLocation(ClockworkMod.MOD_ID, "combobulator")
        private val RELAY = ResourceLocation(ClockworkMod.MOD_ID, "thinkable_relay")
    }
}
