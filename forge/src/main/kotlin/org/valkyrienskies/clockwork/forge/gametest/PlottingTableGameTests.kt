package org.valkyrienskies.clockwork.forge.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.nbt.NbtIo
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.Rotation
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.valkyrienskies.clockwork.ClockworkBlocks
import org.valkyrienskies.clockwork.ClockworkMod
import org.valkyrienskies.clockwork.content.curiosities.tools.wanderwand.WandAnchor
import org.valkyrienskies.clockwork.content.kinetics.combobulator.CombobulatorBlockEntity
import org.valkyrienskies.clockwork.content.kinetics.combobulator.CombobulatorFace
import org.valkyrienskies.clockwork.content.kinetics.combobulator.CombobulatorFunction
import org.valkyrienskies.clockwork.content.kinetics.combobulator.CombobulatorOperation
import org.valkyrienskies.clockwork.content.kinetics.combobulator.ThinkableConnections
import org.valkyrienskies.clockwork.content.kinetics.combobulator.ThinkableRelayBlockEntity
import org.valkyrienskies.clockwork.content.kinetics.plotting.PlottingConnection
import org.valkyrienskies.clockwork.content.kinetics.plotting.PlottingInput
import org.valkyrienskies.clockwork.content.kinetics.plotting.PlottingKind
import org.valkyrienskies.clockwork.content.kinetics.plotting.PlottingNode
import org.valkyrienskies.clockwork.content.kinetics.plotting.PlottingPlan
import org.valkyrienskies.clockwork.content.kinetics.plotting.PlottingSchematicExporter
import org.valkyrienskies.clockwork.content.kinetics.plotting.PlottingSimulation
import org.valkyrienskies.clockwork.content.kinetics.plotting.PlottingTableBlockEntity
import java.io.ByteArrayOutputStream

@GameTestHolder(ClockworkMod.MOD_ID)
@PrefixGameTestTemplate(false)
class PlottingTableGameTests {
    companion object {
        @JvmStatic
        @GameTest(template = "clockworkforgegametests.bladetestpositive", batch = "plotting")
        fun legacyPlansRemainAvailableForFileImport(helper: GameTestHelper) {
            val pos = helper.absolutePos(BlockPos(3, 3, 3))
            val level = helper.level
            level.setBlockAndUpdate(pos, ClockworkBlocks.PLOTTING_TABLE.defaultState)
            val table = level.getBlockEntity(pos) as PlottingTableBlockEntity
            val plans = listOf(PlottingPlan.example(), PlottingPlan("Left leg"))
            helper.assertTrue(table.plans.isEmpty(), "New tables should not contain plans")
            table.load(net.minecraft.nbt.CompoundTag().apply { put("Plans", net.minecraft.nbt.ListTag().apply { plans.forEach { add(it.write()) } }) })
            val saved = table.saveWithoutMetadata()
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState())
            level.setBlockAndUpdate(pos, ClockworkBlocks.PLOTTING_TABLE.defaultState)
            val restored = level.getBlockEntity(pos) as PlottingTableBlockEntity
            restored.load(saved)
            helper.assertTrue(restored.plans == plans, "Plan library did not survive NBT reload")
            helper.succeed()
        }

        @JvmStatic
        @GameTest(template = "clockworkforgegametests.bladetestpositive", batch = "plotting")
        fun droppedTableRetainsPlans(helper: GameTestHelper) {
            val pos = helper.absolutePos(BlockPos(3, 3, 3))
            val level = helper.level
            val state = ClockworkBlocks.PLOTTING_TABLE.defaultState
            level.setBlockAndUpdate(pos, state)
            val table = level.getBlockEntity(pos) as PlottingTableBlockEntity
            table.load(net.minecraft.nbt.CompoundTag().apply { put("Plans", net.minecraft.nbt.ListTag().apply { add(PlottingPlan.example().copy(name = "Saved circuit").write()) }) })
            val drop = Block.getDrops(state, level, pos, table).singleOrNull()
            helper.assertTrue(drop != null && drop.`is`(ClockworkBlocks.PLOTTING_TABLE.asItem()), "Missing table drop")
            val stored = drop!!.tag?.getCompound("BlockEntityTag")?.getList("Plans", 10)
            helper.assertTrue(stored?.size == 1 && stored.getCompound(0).getString("Name") == "Saved circuit", "Table drop lost its plan library")
            helper.succeed()
        }

        @JvmStatic
        @GameTest(template = "clockworkforgegametests.bladetestpositive", batch = "plotting")
        fun layeredSchematicRunsAfterRotatedPlacement(helper: GameTestHelper) {
            val literal = PlottingNode(1, -8, 6, PlottingKind.CONSTANT, value = 3.625)
            val source = PlottingNode(2, 0, 0, layer = -1, outputFace = CombobulatorFace.TOP,
                inputs = listOf(PlottingInput(literal.id), PlottingInput(constant = 0.5)))
            val relay = PlottingNode(3, 0, 0, PlottingKind.RELAY,
                inputs = listOf(PlottingInput(source.id, connection = PlottingConnection.ADJACENT, face = CombobulatorFace.BOTTOM)))
            val receiver = PlottingNode(4, 2, 1, layer = 1, outputFace = CombobulatorFace.RIGHT,
                operation = CombobulatorOperation(CombobulatorFunction.MULTIPLY),
                inputs = listOf(PlottingInput(relay.id), PlottingInput(constant = -2.0)))
            val terminal = PlottingNode(5, 2, 2, PlottingKind.OUTPUT, layer = 1,
                inputs = listOf(PlottingInput(receiver.id, connection = PlottingConnection.ADJACENT, face = CombobulatorFace.LEFT)))
            val plan = PlottingPlan(nodes = listOf(literal, source, relay, receiver, terminal))
            val compiled = PlottingSchematicExporter.compile(plan)
            helper.assertTrue(compiled.validation.errors.isEmpty(), "Export failed: ${compiled.validation.errors}")
            val bytes = ByteArrayOutputStream().apply { NbtIo.writeCompressed(requireNotNull(compiled.data), this) }.toByteArray()
            val level = helper.level
            val template = StructureTemplate().apply {
                load(level.holderLookup(Registries.BLOCK), NbtIo.readCompressed(bytes.inputStream()))
            }
            val placements = listOf(BlockPos(1, 1, 1) to Rotation.NONE, BlockPos(5, 1, 4) to Rotation.CLOCKWISE_90)
            for ((offset, rotation) in placements) {
                val origin = helper.absolutePos(offset)
                helper.assertTrue(template.placeInWorld(level, origin, origin, StructurePlaceSettings().setRotation(rotation),
                    level.random, Block.UPDATE_ALL), "Structure placement failed for $rotation")
            }

            val simulation = PlottingSimulation().apply { reset(plan); repeat(4) { tick(plan) } }
            helper.succeedWhen {
                for ((offset, rotation) in placements) {
                    val settings = StructurePlaceSettings().setRotation(rotation)
                    fun pos(node: PlottingNode) = helper.absolutePos(offset).offset(
                        StructureTemplate.calculateRelativePosition(settings, node.worldPos.subtract(source.worldPos)))
                    val sink = WandAnchor.at(level, pos(receiver), rotation.rotate(receiver.worldDirection(0)))
                    val expectedSource = WandAnchor.at(level, pos(relay), rotation.rotate(relay.cableOutputDirection(receiver, 0)))
                    helper.assertTrue(ThinkableConnections.incoming(level, sink)?.a == expectedSource,
                        "Schematic cable did not reconnect on its planned faces for $rotation")
                    for (node in listOf(source, receiver)) {
                        val controller = level.getBlockEntity(pos(node)) as CombobulatorBlockEntity
                        helper.assertTrue(controller.value(3) == simulation.values[node.id],
                            "Node ${node.id} produced ${controller.value(3)} for $rotation, expected ${simulation.values[node.id]}")
                    }
                    val output = level.getBlockEntity(pos(terminal)) as ThinkableRelayBlockEntity
                    helper.assertTrue(output.thinkableValue(output.inputSide.opposite) == simulation.values[terminal.id],
                        "Output terminal disagrees with the simulation for $rotation")
                }
            }
        }
    }
}
