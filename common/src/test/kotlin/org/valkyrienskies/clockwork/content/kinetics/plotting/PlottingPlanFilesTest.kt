package org.valkyrienskies.clockwork.content.kinetics.plotting

import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import net.minecraft.SharedConstants
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.NbtIo
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.Bootstrap
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockBehaviour
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.valkyrienskies.clockwork.content.kinetics.combobulator.CombobulatorBlock
import org.valkyrienskies.clockwork.content.kinetics.combobulator.CombobulatorBlockEntity
import org.valkyrienskies.clockwork.content.kinetics.combobulator.CombobulatorFace
import org.valkyrienskies.clockwork.content.kinetics.combobulator.CombobulatorProgram
import org.valkyrienskies.clockwork.content.kinetics.combobulator.ThinkableRelayBlock
import org.valkyrienskies.clockwork.content.kinetics.combobulator.ThinkableRelayBlockEntity
import org.valkyrienskies.clockwork.content.kinetics.combobulator.ThinkableSchematicBehaviour
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path

class PlottingPlanFilesTest {
    @TempDir lateinit var directory: Path
    companion object {
        @JvmStatic @BeforeAll fun bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap() }
    }

    @Test fun emptyFolderHasNoAutomaticExample() {
        val library = PlottingPlanFiles(directory).load()
        assertTrue(library.documents.isEmpty())
        assertTrue(library.errors.isEmpty())
    }

    @Test fun planRoundTripsThroughPortableJsonAndAnotherTableLibrary() {
        val files = PlottingPlanFiles(directory)
        val plan = layeredPlan()
        val saved = files.save(PlottingDocument(plan))
        assertFalse(saved.dirty)
        assertTrue(Files.readString(saved.file).contains("\"version\": 2"))
        val loaded = PlottingPlanFiles(directory).load()
        assertEquals(listOf(plan), loaded.documents.map { it.plan })
        assertTrue(loaded.errors.isEmpty())
    }

    @Test fun legacyJsonUsesLayerZeroAndOriginalHorizontalPorts() {
        Files.writeString(directory.resolve("legacy.json"), """
            {"version":1,"plan":{"Name":"Old plan","Nodes":[
                {"Id":1,"X":0,"Y":0,"Kind":"INPUT"},
                {"Id":2,"X":1,"Y":0,"Kind":"FUNCTION","Rotation":1,"Inputs":[{"Source":1,"Redstone":1}]}
            ]}}
        """.trimIndent())
        val files = PlottingPlanFiles(directory)
        val library = files.load()
        assertTrue(library.errors.isEmpty())
        val document = library.documents.single()
        val plan = document.plan
        assertTrue(plan.nodes.all { it.layer == 0 })
        val node = plan.nodes.last()
        assertEquals(listOf(CombobulatorFace.FRONT, CombobulatorFace.BACK, CombobulatorFace.LEFT, CombobulatorFace.RIGHT),
            (-1..2).map(node::face))
        assertEquals(listOf(Direction.SOUTH, Direction.NORTH, Direction.EAST, Direction.WEST), (-1..2).map(node::worldDirection))
        assertEquals(PlottingConnection.LINK, node.input(0).connection)
        val saved = files.save(document)
        assertEquals(document.file, saved.file)
        assertTrue(Files.readString(saved.file).contains("\"version\": 2"))
    }

    @Test fun namesCannotEscapeDirectoryAndDuplicatesGetSeparateFiles() {
        val files = PlottingPlanFiles(directory)
        val first = files.save(PlottingDocument(PlottingPlan("../../CON")))
        val second = files.save(PlottingDocument(first.plan))
        assertEquals(directory.toAbsolutePath(), first.file!!.parent)
        assertNotEquals(first.file, second.file)
        assertEquals(2, files.load().documents.size)
    }

    @Test fun editingRetainsFileIdentityAndLeavesNoTemporaryFiles() {
        val files = PlottingPlanFiles(directory)
        val first = files.save(PlottingDocument(PlottingPlan("One")))
        val second = files.save(first.copy(plan = first.plan.copy(name = "Two")))
        assertEquals(first.file, second.file)
        assertEquals("Two", files.load().documents.single().plan.name)
        Files.list(directory).use { assertEquals(1, it.count()) }
    }

    @Test fun externalEditsAreNotOverwrittenOrDeleted() {
        val files = PlottingPlanFiles(directory)
        val saved = files.save(PlottingDocument(PlottingPlan("One")))
        Files.writeString(saved.file, "external edit")
        assertThrows(IllegalStateException::class.java) { files.save(saved.copy(plan = PlottingPlan("Two"))) }
        assertThrows(IllegalStateException::class.java) { files.trash(saved) }
        assertEquals("external edit", Files.readString(saved.file))
    }

    @Test fun malformedAndFutureFilesRemainIntactAndDoNotHideValidPlans() {
        val files = PlottingPlanFiles(directory)
        files.save(PlottingDocument(PlottingPlan("Valid")))
        Files.writeString(directory.resolve("broken.json"), "invalid")
        Files.writeString(directory.resolve("future.json"), "{\"version\":3,\"plan\":{}}")
        val loaded = files.load()
        assertEquals(1, loaded.documents.size)
        assertEquals(2, loaded.errors.size)
        assertTrue(loaded.errors.any { "Unsupported plan version" in it })
        assertEquals("invalid", Files.readString(directory.resolve("broken.json")))
    }

    @Test fun deletedFilesAreRecoverableFromTrash() {
        val files = PlottingPlanFiles(directory)
        val saved = files.save(PlottingDocument(PlottingPlan.example()))
        val content = Files.readString(saved.file)
        files.trash(saved)
        assertTrue(files.load().documents.isEmpty())
        Files.list(directory.resolve(".trash")).use { assertEquals(content, Files.readString(it.findFirst().orElseThrow())) }
    }

    private fun inputs(vararg ports: PlottingInput) = List(3) { ports.getOrElse(it) { PlottingInput() } }

    private fun layeredPlan(): PlottingPlan {
        val sensor = PlottingNode(1, -2, 4, PlottingKind.INPUT, layer = -1, device = "minecraft:furnace",
            rotation = 1, deviceSide = Direction.NORTH, reading = "addon:angle", value = 1.25)
        val relay = PlottingNode(2, -1, 4, PlottingKind.RELAY,
            inputs = inputs(PlottingInput(sensor.id, face = CombobulatorFace.BOTTOM)))
        val literal = PlottingNode(3, -64, 50, PlottingKind.CONSTANT, value = -2.75)
        val controller = PlottingNode(4, -1, 4, layer = 1, rotation = 1, outputFace = CombobulatorFace.TOP,
            inputs = inputs(PlottingInput(relay.id, connection = PlottingConnection.ADJACENT, face = CombobulatorFace.BOTTOM),
                PlottingInput(literal.id)))
        val output = PlottingNode(5, 1, 5, PlottingKind.OUTPUT, layer = 2, inputs = inputs(PlottingInput(controller.id)))
        return PlottingPlan("Layered circuit", listOf(sensor, relay, literal, controller, output))
    }

    @Test fun layersAndFacesAreBoundedAndSwappingPreservesBindings() {
        val node = PlottingNode(1, 0, 0, inputs = inputs(PlottingInput(2), PlottingInput(3)))
        val swapped = node.withPortFace(0, CombobulatorFace.FRONT)
        assertEquals(CombobulatorFace.BACK, swapped.outputFace)
        assertEquals(CombobulatorFace.FRONT, swapped.face(0))
        assertEquals(2, swapped.input(0).source)
        assertEquals(3, swapped.input(1).source)
        assertTrue(CombobulatorFace.TOP in swapped.availableFaces(0))

        val conflicting = node.copy(layer = -80, inputs = inputs(PlottingInput(face = node.outputFace), PlottingInput(face = node.outputFace)))
        val plan = PlottingPlan(nodes = listOf(conflicting, node.copy(id = 2, layer = 80)))
        val loaded = PlottingPlan.read(plan.write())
        assertEquals(listOf(-PlottingPlan.LAYER_LIMIT, PlottingPlan.LAYER_LIMIT), loaded.nodes.map { it.layer })
        assertEquals(listOf(CombobulatorFace.FRONT, CombobulatorFace.BACK, CombobulatorFace.LEFT),
            (-1..1).map(loaded.nodes.first()::face))
    }

    @Test fun relayPullsThroughVerticalAdjacencyAndUsesAllFiveOutputFaces() {
        val source = PlottingNode(1, 0, 0, PlottingKind.INPUT, layer = -1, outputFace = CombobulatorFace.TOP, value = 7.125)
        val relay = PlottingNode(2, 0, 0, PlottingKind.RELAY,
            inputs = inputs(PlottingInput(source.id, connection = PlottingConnection.ADJACENT, face = CombobulatorFace.BOTTOM)))
        assertTrue(relay.touches(source, 0))
        assertEquals(BlockPos(0, -1, 0), relay.direction3D(0))
        assertEquals(0 to 0, relay.direction(0))
        for (side in Direction.entries) {
            val pos = relay.worldPos.relative(side)
            val sink = PlottingNode(3, pos.x, pos.z, PlottingKind.OUTPUT, layer = pos.y,
                inputs = inputs(PlottingInput(relay.id, connection = PlottingConnection.ADJACENT)))
                .withPortFace(0, CombobulatorFace.entries.single { it.direction(Direction.EAST) == side.opposite })
            assertEquals(side != Direction.DOWN, sink.touches(relay, 0))
            if (side == Direction.DOWN) continue
            val plan = PlottingPlan(nodes = listOf(sink, relay, source))
            val simulation = PlottingSimulation().apply { reset(plan); tick(plan) }
            assertEquals(7.125, simulation.values[sink.id])
            simulation.tick(plan.copy(nodes = listOf(sink, relay, source.copy(layer = -2))))
            assertTrue(simulation.values.getValue(sink.id).isNaN())
        }
        val other = relay.copy(id = 3, x = 2, inputs = inputs(PlottingInput(relay.id)))
        val cycle = PlottingPlan(nodes = listOf(relay.copy(inputs = inputs(PlottingInput(other.id))), other))
        val simulation = PlottingSimulation().apply { reset(cycle); tick(cycle) }
        assertTrue(simulation.values.values.all { it.isNaN() })
        val wireless = relay.copy(inputs = inputs(PlottingInput(source.id, connection = PlottingConnection.LINK)))
        simulation.tick(PlottingPlan(nodes = listOf(source, wireless)))
        assertTrue(simulation.values.getValue(relay.id).isNaN())
    }

    private fun withCircuitBlocks(test: () -> Unit) {
        val blocks = BuiltInRegistries.BLOCK
        val types = BuiltInRegistries.BLOCK_ENTITY_TYPE
        mockkObject(blocks) {
            every { blocks.createIntrusiveHolder(any()) } returns mockk(relaxed = true)
            val controller = CombobulatorBlock(BlockBehaviour.Properties.of())
            val relay = ThinkableRelayBlock(BlockBehaviour.Properties.of())
            val controllerId = ResourceLocation("vs_clockwork:combobulator")
            val relayId = ResourceLocation("vs_clockwork:thinkable_relay")
            mockkObject(controller, relay, types) {
                val controllerType = mockk<BlockEntityType<CombobulatorBlockEntity>>()
                val relayType = mockk<BlockEntityType<ThinkableRelayBlockEntity>>()
                every { blocks.get(controllerId) } returns controller
                every { blocks.get(relayId) } returns relay
                every { blocks.getKey(controller) } returns controllerId
                every { blocks.getKey(relay) } returns relayId
                every { controller.getBlockEntityType() } returns controllerType
                every { relay.getBlockEntityType() } returns relayType
                every { types.getKey(controllerType) } returns controllerId
                every { types.getKey(relayType) } returns relayId
                test()
            }
        }
    }

    private fun CompoundTag.pos(key: String) = getList(key, 3).let { BlockPos(it.getInt(0), it.getInt(1), it.getInt(2)) }
    private fun CompoundTag.blockAt(pos: BlockPos) = getList("blocks", 10).filterIsInstance<CompoundTag>().single { it.pos("pos") == pos }
    private fun CompoundTag.stateOf(block: CompoundTag) = getList("palette", 10).getCompound(block.getInt("state"))
    private fun CompoundTag.program() = CombobulatorProgram.read(getCompound("nbt").getCompound("Program"))
    private fun CompoundTag.cable() = getCompound("nbt").getList(ThinkableSchematicBehaviour.KEY, 10).single() as CompoundTag

    @Test fun stubExportPreservesProgramFacesCablesAndTightThreeDimensionalBounds() = withCircuitBlocks {
        val compiled = PlottingSchematicExporter.compile(layeredPlan())
        val report = compiled.validation
        assertEquals(emptyList<ExportIssue>(), report.errors)
        assertEquals(4, report.blockCount)
        assertEquals(2, report.cableCount)
        assertEquals(BlockPos(4, 4, 2), report.bounds)
        val data = requireNotNull(compiled.data)
        assertEquals(SharedConstants.getCurrentVersion().dataVersion.version, data.getInt("DataVersion"))
        assertEquals(report.bounds, data.pos("size"))
        assertTrue(data.contains("entities", 9))
        assertTrue(data.getList("entities", 10).isEmpty())
        val sensor = data.blockAt(BlockPos.ZERO)
        val relay = data.blockAt(BlockPos(1, 1, 0))
        val controller = data.blockAt(BlockPos(1, 2, 0))
        val output = data.blockAt(BlockPos(3, 3, 1))
        assertEquals("west", data.stateOf(sensor).getCompound("Properties").getString("facing"))
        assertEquals("vs_clockwork:thinkable_relay", relay.getCompound("nbt").getString("id"))
        val relayState = data.stateOf(relay)
        assertEquals("vs_clockwork:thinkable_relay", relayState.getString("Name"))
        assertEquals("true", relayState.getCompound("Properties").getString("up"))
        assertEquals("down", relayState.getCompound("Properties").getString("facing"))
        val props = data.stateOf(controller).getCompound("Properties")
        assertEquals("true", props.getString("down"))
        assertEquals("false", props.getString("up"))
        assertEquals("south", props.getString("facing"))
        assertEquals("arithmetic", props.getString("function_group"))
        assertEquals("vs_clockwork:combobulator", controller.getCompound("nbt").getString("id"))
        val channels = controller.program().channels.associateBy { it.id }
        assertEquals("addon:angle", channels.getValue(0).reading)
        assertTrue(channels.getValue(0).device)
        assertEquals(CombobulatorFace.BOTTOM, channels.getValue(0).face)
        assertEquals(-2.75, channels.getValue(1).constant)
        assertEquals(CombobulatorFace.TOP, channels.getValue(3).face)
        assertTrue(channels.getValue(3).device)
        assertEquals(BlockPos(-1, -1, 0), BlockPos.of(relay.cable().getLong("Source")))
        assertEquals(Direction.EAST.ordinal, relay.cable().getInt("SourceFace"))
        assertEquals(Direction.DOWN.ordinal, relay.cable().getInt("SinkFace"))
        assertEquals(BlockPos(-2, -1, -1), BlockPos.of(output.cable().getLong("Source")))
        assertEquals(Direction.UP.ordinal, output.cable().getInt("SourceFace"))
        assertEquals(Direction.WEST.ordinal, output.cable().getInt("SinkFace"))
    }

    @Test fun exportModesLeaveOmittedInputsBindableAndRotateRealDevices() = withCircuitBlocks {
        val sensor = PlottingNode(1, 0, 0, PlottingKind.INPUT, reading = "addon:distance")
        val controller = PlottingNode(2, 3, 0, inputs = inputs(PlottingInput(sensor.id)), outputFace = CombobulatorFace.TOP)
        val output = PlottingNode(3, 6, 0, PlottingKind.OUTPUT, device = "minecraft:furnace",
            rotation = 1, deviceSide = Direction.NORTH, inputs = inputs(PlottingInput(controller.id)))
        val plan = PlottingPlan(nodes = listOf(sensor, controller, output))
        val circuit = PlottingSchematicExporter.compile(plan, PlottingExportMode.CIRCUIT_ONLY)
        assertTrue(circuit.validation.errors.isEmpty())
        assertEquals(setOf(1, 3), circuit.validation.warnings.map { it.nodeId }.toSet())
        assertEquals(BlockPos(1, 1, 1), circuit.validation.bounds)
        val channels = requireNotNull(circuit.data).blockAt(BlockPos.ZERO).program().channels.associateBy { it.id }
        assertTrue(channels.getValue(0).thinkable)
        assertEquals(CombobulatorFace.BACK, channels.getValue(0).face)
        assertEquals("addon:distance", channels.getValue(0).reading)
        assertEquals(CombobulatorFace.TOP, channels.getValue(3).face)
        assertTrue(channels.getValue(3).device)

        val devices = PlottingSchematicExporter.compile(plan, PlottingExportMode.INCLUDE_DEVICES)
        assertEquals(emptyList<ExportIssue>(), devices.validation.errors)
        assertEquals(2, devices.validation.blockCount)
        assertEquals(0, devices.validation.cableCount)
        assertEquals(setOf(1, 3), devices.validation.warnings.map { it.nodeId }.toSet())
        val data = requireNotNull(devices.data)
        val device = data.blockAt(BlockPos(3, 0, 0))
        assertEquals("minecraft:furnace", data.stateOf(device).getString("Name"))
        assertEquals("east", data.stateOf(device).getCompound("Properties").getString("facing"))
        assertFalse(device.contains("nbt"))
        assertEquals(Direction.EAST, output.worldDirection(0))
        assertEquals(Direction.UP, output.copy(deviceSide = Direction.UP).worldDirection(0))
    }

    @Test fun wirelessInputsShareTheirSendersFrequencyIndependentlyOfNodeOrder() = withCircuitBlocks {
        val a = PlottingNode(17, -1, 0)
        val b = PlottingNode(128, 1, 0)
        val sink = PlottingNode(1, 0, 0, inputs = inputs(PlottingInput(a.id, connection = PlottingConnection.LINK),
            PlottingInput(b.id, connection = PlottingConnection.LINK)))
        val nodes = listOf(a, b, sink)
        val pairs = listOf(nodes, nodes.reversed()).map { ordered ->
            val result = PlottingSchematicExporter.compile(PlottingPlan(nodes = ordered))
            assertEquals(2, result.validation.wirelessCount)
            assertEquals(setOf(a.id, b.id), result.validation.warnings.map { it.nodeId }.toSet())
            val data = requireNotNull(result.data)
            val channels = data.blockAt(BlockPos(1, 0, 0)).program().channels
            listOf(a, b).mapIndexed { port, node ->
                val tx = data.blockAt(BlockPos(node.x + 1, 0, 0)).program().channels.single { it.id == 3 }
                val rx = channels.single { it.id == port }
                assertTrue(tx.wireless && rx.wireless && !tx.first.isEmpty && !tx.second.isEmpty)
                assertNull(tx.face)
                assertNull(rx.constant)
                assertEquals(tx.first.item to tx.second.item, rx.first.item to rx.second.item)
                tx.first.item to tx.second.item
            }
        }
        assertEquals(pairs[0], pairs[1])
        assertNotEquals(pairs[0][0], pairs[0][1])
    }

    @Test fun exporterBlocksUnbuildableConnectionsAndWarnsAboutVirtualConstants() = withCircuitBlocks {
        val from = PlottingNode(1, 0, 0)
        val link = PlottingNode(2, 1, 0, inputs = inputs(PlottingInput(1, connection = PlottingConnection.LINK)))
        val cable = PlottingNode(3, 20, 14, layer = 8, inputs = inputs(PlottingInput(1)))
        val adjacent = PlottingNode(4, 0, 0, layer = 1, inputs = inputs(PlottingInput(1, connection = PlottingConnection.ADJACENT)))
        val relay = PlottingNode(5, 3, 0, PlottingKind.RELAY, inputs = inputs(PlottingInput(2, connection = PlottingConnection.LINK)))
        val receiver = PlottingNode(6, 4, 2, inputs = inputs(PlottingInput(5, connection = PlottingConnection.LINK)))
        val plan = PlottingPlan(nodes = listOf(from, link, cable, adjacent, relay, receiver))
        val bad = PlottingSchematicExporter.compile(plan)
        assertNull(bad.data)
        assertEquals(setOf(1, 3, 4, 5, 6), bad.validation.errors.map { it.nodeId }.toSet())
        assertTrue(bad.validation.errors.any { "24-block" in it.message })

        val outward = from.copy(outputFace = CombobulatorFace.BACK)
        val edge = cable.copy(x = 23, y = 0, layer = 0, inputs = inputs(PlottingInput(1, face = CombobulatorFace.FRONT)),
            outputFace = CombobulatorFace.TOP)
        assertEquals(24.0, cableDistance(outward, edge, 0))
        assertFalse(cableInRange(outward, edge, 0))
        val literal = from.copy(kind = PlottingKind.CONSTANT)
        val terminal = PlottingNode(2, 1, 0, PlottingKind.OUTPUT, inputs = inputs(PlottingInput(1)))
        val warning = PlottingSchematicExporter.compile(PlottingPlan(nodes = listOf(literal, terminal)))
        assertNotNull(warning.data)
        assertEquals(terminal.id, warning.validation.warnings.single().nodeId)
        assertTrue(PlottingSchematicExporter.compile(PlottingPlan(nodes = listOf(literal))).validation.errors.isNotEmpty())
    }

    @Test fun exportUsesTheSameConnectionRulesForVirtualConstantsAsSimulation() = withCircuitBlocks {
        val literal = PlottingNode(1, 0, 0, PlottingKind.CONSTANT, value = 3.625)
        val controller = PlottingNode(2, 2, 0, inputs = inputs(PlottingInput(literal.id, connection = PlottingConnection.LINK),
            PlottingInput(constant = -1.75, connection = PlottingConnection.LINK)))
        val plan = PlottingPlan(nodes = listOf(controller, literal))
        val exported = PlottingSchematicExporter.compile(plan)
        val program = requireNotNull(exported.data).blockAt(BlockPos.ZERO).program()
        assertEquals(4.0, program.channels.single { it.id == 0 }.constant)
        assertEquals(-1.75, program.channels.single { it.id == 1 }.constant)
        assertEquals(0, exported.validation.wirelessCount)

        val invalid = controller.copy(inputs = inputs(PlottingInput(literal.id, connection = PlottingConnection.ADJACENT),
            PlottingInput(99, constant = 5.0)))
        val rejected = PlottingSchematicExporter.compile(plan.copy(nodes = listOf(invalid, literal)))
        assertNull(rejected.data)
        assertEquals(setOf(0, 1), rejected.validation.errors.map { it.port }.toSet())
    }

    @Test fun schematicFileIsCompressedAndOverwriteIsExplicit() {
        val first = CompoundTag().apply { putInt("version", 1) }
        val second = CompoundTag().apply { putInt("version", 2) }
        val exporter = PlottingSchematicExporter
        val path = exporter.writeSchematic(directory, "Left Leg.NBT", first, false)
        assertEquals(directory.resolve("left-leg.nbt"), path)
        assertThrows(FileAlreadyExistsException::class.java) { exporter.writeSchematic(directory, "Left leg", second, false) }
        assertEquals(first, Files.newInputStream(path).use(NbtIo::readCompressed))
        assertEquals(path, exporter.writeSchematic(directory, "Left leg", second, true))
        assertEquals(second, Files.newInputStream(path).use(NbtIo::readCompressed))
        for (name in listOf("../outside", "..\\outside", "/outside")) {
            assertThrows(IllegalArgumentException::class.java) { exporter.writeSchematic(directory, name, first, true) }
        }
        Files.list(directory).use { assertEquals(1, it.count()) }
    }
}
