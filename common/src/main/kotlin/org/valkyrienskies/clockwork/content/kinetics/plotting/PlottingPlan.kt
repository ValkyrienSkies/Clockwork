package org.valkyrienskies.clockwork.content.kinetics.plotting

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.level.block.Rotation
import net.minecraft.world.phys.Vec3
import org.valkyrienskies.clockwork.content.curiosities.tools.wanderwand.WandAnchor
import org.valkyrienskies.clockwork.content.kinetics.combobulator.CombobulatorFace
import org.valkyrienskies.clockwork.content.kinetics.combobulator.CombobulatorFunction
import org.valkyrienskies.clockwork.content.kinetics.combobulator.CombobulatorOperation
import org.valkyrienskies.clockwork.content.kinetics.combobulator.CombobulatorOperationRuntime
import org.valkyrienskies.clockwork.content.kinetics.combobulator.CombobulatorScheduler
import org.valkyrienskies.clockwork.content.kinetics.combobulator.ThinkableItem
import kotlin.math.roundToInt

enum class PlottingKind { FUNCTION, CONSTANT, INPUT, OUTPUT, RELAY }
enum class PlottingConnection { THINKABLE, LINK, ADJACENT }

internal fun PlottingConnection.transmit(value: Double): Double =
    if (this != PlottingConnection.LINK) value
    else if (value.isFinite()) value.coerceIn(0.0, 15.0).roundToInt().toDouble() else 0.0

data class PlottingInput(
    val source: Int? = null,
    val constant: Double = 0.0,
    val connection: PlottingConnection = PlottingConnection.THINKABLE,
    val face: CombobulatorFace? = null,
)

data class PlottingNode(
    val id: Int,
    val x: Int,
    val y: Int,
    val kind: PlottingKind = PlottingKind.FUNCTION,
    val name: String = "",
    val operation: CombobulatorOperation = CombobulatorOperation(),
    val inputs: List<PlottingInput> = List(3) { PlottingInput() },
    val value: Double = 0.0,
    val device: String = "",
    val rotation: Int = 0,
    val deviceSide: Direction = Direction.NORTH,
    val reading: String = "",
    val layer: Int = 0,
    val outputFace: CombobulatorFace = CombobulatorFace.FRONT,
) {
    val inputCount get() = when (kind) {
        PlottingKind.FUNCTION -> operation.function.inputs
        PlottingKind.OUTPUT, PlottingKind.RELAY -> 1
        else -> 0
    }
    val hasOutput get() = kind != PlottingKind.OUTPUT
    val worldPos get() = BlockPos(x, layer, y)
    val blockRotation get() = when (rotation.mod(4)) {
        0 -> Rotation.NONE
        1 -> Rotation.CLOCKWISE_90
        2 -> Rotation.CLOCKWISE_180
        else -> Rotation.COUNTERCLOCKWISE_90
    }
    val facing get() = blockRotation.rotate(Direction.EAST)
    private val ports get() = (if (hasOutput) -1 else 0) until inputCount

    fun input(port: Int) = inputs.getOrElse(port) { PlottingInput() }

    fun face(port: Int): CombobulatorFace = when (port) {
        -1 -> outputFace
        0 -> input(0).face ?: CombobulatorFace.BACK
        1 -> input(1).face ?: CombobulatorFace.LEFT
        2 -> input(2).face ?: CombobulatorFace.RIGHT
        else -> throw IllegalArgumentException("Invalid port $port")
    }

    fun availableFaces(port: Int) = CombobulatorFace.entries.filter { candidate ->
        ports.none { it != port && face(it) == candidate }
    }

    fun withPortFace(port: Int, face: CombobulatorFace): PlottingNode {
        require(port in ports) { "Inactive port $port" }
        val previous = face(port)
        if (previous == face) return this
        val other = ports.firstOrNull { it != port && face(it) == face }
        val swapped = if (other == null) this else setFace(other, previous)
        return swapped.setFace(port, face)
    }

    private fun setFace(port: Int, face: CombobulatorFace): PlottingNode {
        if (port == -1) return copy(outputFace = face)
        return copy(inputs = List(maxOf(inputs.size, port + 1)) {
            if (it == port) input(it).copy(face = face) else input(it)
        })
    }

    fun worldDirection(port: Int): Direction =
        if (device.isNotEmpty() && (kind == PlottingKind.INPUT || kind == PlottingKind.OUTPUT))
            blockRotation.rotate(deviceSide)
        else face(port).direction(facing)

    fun direction3D(port: Int) = BlockPos.ZERO.relative(worldDirection(port))
    fun direction(port: Int) = worldDirection(port).let { it.stepX to it.stepZ }

    fun faceCenter(side: Direction): Vec3 = Vec3.atCenterOf(worldPos).relative(side, 0.5)

    fun cableOutputDirection(sink: PlottingNode, sinkPort: Int): Direction {
        val preferred = worldDirection(-1)
        if (kind != PlottingKind.RELAY) return preferred
        val input = worldDirection(0)
        val target = sink.faceCenter(sink.worldDirection(sinkPort))
        return Direction.entries.filter { it != input }.minWith(
            compareBy<Direction> { faceCenter(it).distanceToSqr(target) }.thenBy { it != preferred })
    }

    fun touches(source: PlottingNode, port: Int): Boolean {
        if (port !in 0 until inputCount || !source.hasOutput) return false
        val towardSource = worldDirection(port)
        if (worldPos.relative(towardSource) != source.worldPos) return false
        return if (source.kind == PlottingKind.RELAY) source.worldDirection(0) != towardSource.opposite
            else source.worldDirection(-1) == towardSource.opposite
    }

    internal fun canConnect(source: PlottingNode, port: Int): Boolean = source.hasOutput && when (input(port).connection) {
        PlottingConnection.LINK -> kind != PlottingKind.RELAY && source.kind != PlottingKind.RELAY
        PlottingConnection.ADJACENT -> touches(source, port)
        PlottingConnection.THINKABLE -> source.kind == PlottingKind.CONSTANT || cableInRange(source, this, port)
    }
}

fun cableDistance(source: PlottingNode, sink: PlottingNode, sinkPort: Int): Double =
    source.faceCenter(source.cableOutputDirection(sink, sinkPort)).distanceTo(sink.faceCenter(sink.worldDirection(sinkPort)))

fun cableInRange(source: PlottingNode, sink: PlottingNode, sinkPort: Int): Boolean {
    val start = WandAnchor(source.worldPos, source.cableOutputDirection(sink, sinkPort)).local()
    val end = WandAnchor(sink.worldPos, sink.worldDirection(sinkPort)).local()
    return start.distanceToSqr(end) <= ThinkableItem.MAX_RANGE * ThinkableItem.MAX_RANGE
}

data class PlottingPlan(val name: String = "Untitled", val nodes: List<PlottingNode> = emptyList()) {
    fun write() = CompoundTag().apply {
        putString("Name", name)
        put("Nodes", ListTag().apply {
            nodes.forEach { node -> add(CompoundTag().apply {
                putInt("Id", node.id)
                putInt("X", node.x)
                putInt("Y", node.y)
                putInt("Layer", node.layer)
                putString("Kind", node.kind.name)
                putString("Name", node.name)
                put("Operation", node.operation.write())
                putDouble("Value", node.value)
                putString("Device", node.device)
                putString("DeviceSide", node.deviceSide.serializedName)
                putString("Reading", node.reading)
                putInt("Rotation", node.rotation)
                putString("OutputFace", node.outputFace.name)
                put("Inputs", ListTag().apply {
                    node.inputs.forEach { input -> add(CompoundTag().apply {
                        input.source?.let { putInt("Source", it) }
                        putDouble("Constant", input.constant)
                        putString("Connection", input.connection.name)
                        input.face?.let { putString("Face", it.name) }
                    }) }
                })
            }) }
        })
    }

    companion object {
        const val MAX_PLANS = 8
        const val MAX_NODES = 128
        const val GRID_LIMIT = 64
        const val LAYER_LIMIT = 16

        fun read(tag: CompoundTag): PlottingPlan {
            val ids = mutableSetOf<Int>()
            val cells = mutableSetOf<BlockPos>()
            val nodes = tag.getList("Nodes", Tag.TAG_COMPOUND.toInt()).take(MAX_NODES).mapNotNull { entry ->
                val n = entry as CompoundTag
                val id = n.getInt("Id")
                val x = n.getInt("X").coerceIn(-GRID_LIMIT, GRID_LIMIT)
                val y = n.getInt("Y").coerceIn(-GRID_LIMIT, GRID_LIMIT)
                val layer = n.getInt("Layer").coerceIn(-LAYER_LIMIT, LAYER_LIMIT)
                if (id !in 1..MAX_NODES || id in ids || !cells.add(BlockPos(x, layer, y))) return@mapNotNull null
                ids.add(id)
                val bindings = n.getList("Inputs", Tag.TAG_COMPOUND.toInt())
                PlottingNode(id, x, y,
                    PlottingKind.entries.firstOrNull { it.name == n.getString("Kind") } ?: PlottingKind.FUNCTION,
                    n.getString("Name").take(40), CombobulatorOperation.read(n.getCompound("Operation")),
                    List(3) { index ->
                        val input = bindings.getCompound(index)
                        PlottingInput(input.getInt("Source").takeIf { input.contains("Source") && it in 1..MAX_NODES },
                            input.getDouble("Constant").takeIf { it.isFinite() } ?: 0.0,
                            PlottingConnection.entries.firstOrNull { it.name == input.getString("Connection") }
                                ?: if (input.getBoolean("Redstone")) PlottingConnection.LINK else PlottingConnection.THINKABLE,
                            readFace(input.getString("Face")))
                    }, n.getDouble("Value").takeIf { it.isFinite() } ?: 0.0,
                    readDevice(n.getString("Device")), n.getInt("Rotation").mod(4),
                    Direction.byName(n.getString("DeviceSide")) ?: Direction.NORTH,
                    n.getString("Reading").take(128), layer,
                    readFace(n.getString("OutputFace")) ?: CombobulatorFace.FRONT).let(::uniqueFaces)
            }
            return PlottingPlan(tag.getString("Name").take(40), nodes)
        }

        fun example() = PlottingPlan("Threshold test", listOf(
            PlottingNode(1, 0, 1, PlottingKind.INPUT, "Foot distance", value = -1.0, device = "vs_clockwork:distance_sensor"),
            PlottingNode(2, 2, 0, name = "Valid hit", operation = CombobulatorOperation(CombobulatorFunction.COMPARE, high = 1.0),
                inputs = listOf(PlottingInput(1), PlottingInput(constant = 0.0), PlottingInput())),
            PlottingNode(3, 2, 2, name = "Near ground", operation = CombobulatorOperation(CombobulatorFunction.COMPARE,
                comparison = org.valkyrienskies.clockwork.content.kinetics.combobulator.CombobulatorComparison.LESS_OR_EQUAL, high = 1.0),
                inputs = listOf(PlottingInput(1), PlottingInput(constant = 0.5), PlottingInput())),
            PlottingNode(4, 4, 1, name = "Grounded", operation = CombobulatorOperation(CombobulatorFunction.AND, high = 1.0),
                inputs = listOf(PlottingInput(2), PlottingInput(3), PlottingInput())),
            PlottingNode(5, 6, 1, PlottingKind.OUTPUT, "Ready", inputs = listOf(PlottingInput(4), PlottingInput(), PlottingInput()))
        ))

        private fun readFace(name: String) = CombobulatorFace.entries.firstOrNull { it.name == name }

        private fun uniqueFaces(node: PlottingNode): PlottingNode {
            if (node.kind != PlottingKind.FUNCTION) return node
            val used = mutableSetOf(node.outputFace)
            return node.copy(inputs = node.inputs.mapIndexed { port, input ->
                if (port >= node.inputCount || used.add(node.face(port))) input
                else input.copy(face = CombobulatorFace.entries.first(used::add))
            })
        }

        private fun readDevice(id: String) = id.takeIf { it.length <= 256 && ResourceLocation.tryParse(it) != null } ?: ""
    }
}

class PlottingSimulation {
    private val runtimes = mutableMapOf<Int, CombobulatorOperationRuntime>()
    private val testInputs = mutableMapOf<Int, Double>()
    var values: Map<Int, Double> = emptyMap()
        private set
    var ticks = 0L
        private set

    fun reset(plan: PlottingPlan) {
        runtimes.clear()
        testInputs.clear()
        ticks = 0
        values = plan.nodes.associate { it.id to if (it.inputCount == 0) it.value else 0.0 }
    }

    fun inputValue(node: PlottingNode) = if (node.kind == PlottingKind.INPUT) testInputs[node.id] ?: node.value else node.value

    fun setInput(id: Int, value: Double) {
        require(value.isFinite())
        testInputs[id] = value
    }

    fun tick(plan: PlottingPlan) {
        val previous = values
        val nodes = plan.nodes.associateBy { it.id }
        val relayInputs = mutableMapOf<Int, PlottingInput>()
        val disconnected = PlottingInput(constant = Double.NaN)

        fun resolveInput(sink: PlottingNode, port: Int): PlottingInput {
            val binding = sink.input(port)
            val id = binding.source ?: return binding
            val source = nodes[id]
            if (source == null || !sink.canConnect(source, port)) {
                return if (binding.connection == PlottingConnection.LINK && sink.kind != PlottingKind.RELAY)
                    PlottingInput(constant = 0.0) else disconnected
            }
            if (source.kind != PlottingKind.RELAY) return binding
            // A second visit before the relay's input resolves closes a cycle.
            relayInputs.putIfAbsent(id, disconnected)?.let { return it }
            return resolveInput(source, 0).also { relayInputs[id] = it }
        }

        val ports = plan.nodes.associate { node -> node.id to List(node.inputCount) { resolveInput(node, it) } }
        val batches = CombobulatorScheduler.schedule(
            nodes = plan.nodes.filter { it.kind != PlottingKind.RELAY },
            dependencies = { node -> ports.getValue(node.id).mapNotNull { nodes[it.source] } },
            isSequential = { node -> node.kind == PlottingKind.FUNCTION && node.operation.function.sequential },
        )

        val current = mutableMapOf<Int, Double>()
        fun sample(binding: PlottingInput, preTickReads: Set<PlottingNode>): Double {
            val id = binding.source ?: return binding.constant
            val source = nodes.getValue(id)
            val value = if (source in preTickReads) preTickValue(source, previous) else current[id] ?: Double.NaN
            return binding.connection.transmit(value)
        }

        for (batch in batches) {
            val sampled = batch.nodes.map { node ->
                val inputs = DoubleArray(3)
                ports.getValue(node.id).forEachIndexed { index, binding -> inputs[index] = sample(binding, batch.preTickReads) }
                node to inputs
            }
            for ((node, inputs) in sampled) {
                current[node.id] = when (node.kind) {
                    PlottingKind.FUNCTION -> runtimes.getOrPut(node.id) { CombobulatorOperationRuntime() }
                        .apply { tick(node.operation, inputs) }.output
                    PlottingKind.CONSTANT, PlottingKind.INPUT -> inputValue(node)
                    PlottingKind.OUTPUT, PlottingKind.RELAY -> inputs[0]
                }
            }
        }
        for (node in plan.nodes) {
            if (node.kind == PlottingKind.RELAY) current[node.id] = sample(ports.getValue(node.id).single(), emptySet())
        }
        values = current
        ticks++
    }

    private fun preTickValue(source: PlottingNode, previous: Map<Int, Double>): Double {
        if (source.kind == PlottingKind.FUNCTION && source.operation.function == CombobulatorFunction.DELAY) {
            return runtimes[source.id]?.peekDelayOutput(source.operation) ?: 0.0
        }
        return previous[source.id] ?: 0.0
    }
}
