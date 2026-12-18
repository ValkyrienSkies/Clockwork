package org.valkyrienskies.clockwork

import org.valkyrienskies.clockwork.content.adventure.fauna.spider.WanderliteSpiderCoreBlockEntity
import org.valkyrienskies.clockwork.content.adventure.fauna.spider.WanderliteSpiderCoreRenderer
import org.valkyrienskies.clockwork.content.physicalities.wheel.WheelHubBlockEntity
import org.valkyrienskies.clockwork.content.physicalities.wheel.WheelHubRenderer
import org.valkyrienskies.clockwork.content.physicalities.steering.HandbrakeBlockEntity
import org.valkyrienskies.clockwork.content.physicalities.steering.ThrottleLeverBlockEntity
import org.valkyrienskies.clockwork.content.physicalities.steering.ThrottleLeverRenderer
import org.valkyrienskies.clockwork.content.physicalities.steering.SteeringWheelBlockEntity
import org.valkyrienskies.clockwork.content.physicalities.steering.SteeringWheelRenderer

import org.valkyrienskies.clockwork.content.kinetics.plotting.PlottingTableBlockEntity

import org.valkyrienskies.clockwork.content.curiosities.clampotron.ClampotronBlockEntity
import org.valkyrienskies.clockwork.content.curiosities.clampotron.ClampotronRenderer
import com.simibubi.create.AllPartialModels
import com.simibubi.create.content.contraptions.bearing.BearingRenderer
import com.simibubi.create.content.contraptions.bearing.BearingVisual
import com.simibubi.create.content.kinetics.base.KineticBlockEntity
import com.simibubi.create.content.kinetics.base.ShaftRenderer
import com.simibubi.create.content.kinetics.base.ShaftVisual
import com.simibubi.create.content.kinetics.base.SingleAxisRotatingVisual
import com.tterrag.registrate.util.entry.BlockEntityEntry
import com.tterrag.registrate.util.nullness.NonNullFunction
import dev.engine_room.flywheel.lib.model.Models
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider
import com.simibubi.create.foundation.blockEntity.renderer.SmartBlockEntityRenderer
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import org.valkyrienskies.clockwork.client.render.WingBlockEntityRenderer
import org.valkyrienskies.clockwork.content.contraptions.flap.FlapBearingBlockEntity
import org.valkyrienskies.clockwork.content.contraptions.flap.FlapBearingRenderer
import org.valkyrienskies.clockwork.content.contraptions.flap.FlapBearingVisual
import org.valkyrienskies.clockwork.content.contraptions.flap.smart_flap.SmartFlapBearingBlockEntity
import org.valkyrienskies.clockwork.content.contraptions.phys.bearing.PhysBearingBlockEntity
import org.valkyrienskies.clockwork.content.contraptions.phys.bearing.PhysBearingRenderer
import org.valkyrienskies.clockwork.content.contraptions.phys.gimbal.GimbalBearingBlockEntity
import org.valkyrienskies.clockwork.content.contraptions.phys.gimbal.GimbalBearingRenderer
import org.valkyrienskies.clockwork.content.contraptions.phys.hinge.HingeRenderer
import org.valkyrienskies.clockwork.content.contraptions.phys.hinge.HingeBlockEntity
import org.valkyrienskies.clockwork.content.contraptions.phys.infuser.PhysicsInfuserBlockEntity
import org.valkyrienskies.clockwork.content.contraptions.phys.infuser.PhysicsInfuserRenderer
import org.valkyrienskies.clockwork.content.contraptions.phys.linear.PhysicalGantryBlockEntity
import org.valkyrienskies.clockwork.content.contraptions.phys.linear.PhysicalGantryRenderer
import org.valkyrienskies.clockwork.content.contraptions.phys.linear.PhysicalPistonBlockEntity
import org.valkyrienskies.clockwork.content.contraptions.phys.linear.PhysicalPistonRenderer
import org.valkyrienskies.clockwork.content.contraptions.phys.slicker.SlickerBlockEntity
import org.valkyrienskies.clockwork.content.contraptions.phys.slicker.SlickerBlockEntityRenderer
import org.valkyrienskies.clockwork.content.contraptions.propeller.PropellerBearingBlockEntity
import org.valkyrienskies.clockwork.content.contraptions.propeller.blades.BladeControllerBlockEntity
import org.valkyrienskies.clockwork.content.contraptions.propeller.blades.BladeControllerRenderer
import org.valkyrienskies.clockwork.content.contraptions.propeller.copter.CopterBearingBlockEntity
import org.valkyrienskies.clockwork.content.contraptions.propeller.copter.CopterBearingRenderer
import org.valkyrienskies.clockwork.content.curiosities.altmeter.AltMeterBlockEntity
import org.valkyrienskies.clockwork.content.curiosities.altmeter.AltMeterRenderer
import org.valkyrienskies.clockwork.content.curiosities.clock.ClockBlockEntity
import org.valkyrienskies.clockwork.content.curiosities.clock.ClockRenderer
import org.valkyrienskies.clockwork.content.curiosities.debug.DebugLightningArcerBlockEntity
import org.valkyrienskies.clockwork.content.curiosities.grippad.GripPadBlockEntity
import org.valkyrienskies.clockwork.content.curiosities.grippad.GripPadRenderer
import org.valkyrienskies.clockwork.content.curiosities.harpoon.HarpoonBlockEntity
import org.valkyrienskies.clockwork.content.curiosities.harpoon.SiphonHarpoonBlockEntity
import org.valkyrienskies.clockwork.content.curiosities.harpoon.HarpoonRenderer
import org.valkyrienskies.clockwork.content.curiosities.rope.RopeWinchBlockEntity
import org.valkyrienskies.clockwork.content.curiosities.rope.RopeWinchRenderer
import org.valkyrienskies.clockwork.content.curiosities.sensor.rotation.LodefocusBlockEntity
import org.valkyrienskies.clockwork.content.curiosities.sensor.rotation.LodefocusRenderer
import org.valkyrienskies.clockwork.content.curiosities.solver.SolverBlockEntity
import org.valkyrienskies.clockwork.content.curiosities.solver.SolverRenderer
import org.valkyrienskies.clockwork.content.generic.ColorBlockEntity
import org.valkyrienskies.clockwork.content.kinetics.resistor.RedstoneResistorBlockEntity
import org.valkyrienskies.clockwork.content.kinetics.resistor.RedstoneResistorRenderer
import org.valkyrienskies.clockwork.content.kinetics.sequenced_seat.SequencedSeatBlockEntity
import org.valkyrienskies.clockwork.content.kinetics.combobulator.CombobulatorBlockEntity
import org.valkyrienskies.clockwork.content.kinetics.combobulator.ThinkableRelayBlockEntity
import org.valkyrienskies.clockwork.content.kinetics.sequenced_seat.SequencedSeatRenderer
import org.valkyrienskies.clockwork.content.kinetics.universal_shaft.UniversalShaftBlockEntity
import org.valkyrienskies.clockwork.content.kinetics.universal_shaft.UniversalShaftRenderer
import org.valkyrienskies.clockwork.content.logistics.gas.backtank.GasBacktankBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.backtank.GasBacktankRenderer
import org.valkyrienskies.clockwork.content.logistics.gas.crafter.GasCrafterBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.combustor.GasCombustorBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.crafter.GasCrafterBlockEntityRenderer
import org.valkyrienskies.clockwork.content.logistics.gas.duct.DuctBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.duct.DuctRenderer
import org.valkyrienskies.clockwork.content.logistics.gas.engine.GasEngineBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.engine.SterlingEngineBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.engine.SterlingEngineRenderer
import org.valkyrienskies.clockwork.content.logistics.gas.exhaust.ExhaustBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.generation.coal_burner.CoalBurnerBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.generation.compressor.AirCompressorBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.generation.intake.AirIntakeBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.generation.compressor.AirCompressorRenderer
import org.valkyrienskies.clockwork.content.logistics.gas.generation.creative_generator.CreativeGeneratorBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.generation.steam_generator.SteamGeneratorBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.heater.GasHeaterBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.thermal.HeatExchangerBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.thermal.RadiatorBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.hoseport.HosePortRenderer
import org.valkyrienskies.clockwork.content.logistics.gas.hoseport.HosePortBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.pockets.blimp.BlimpPortBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.pockets.blimp.BlimpPortRenderer
import org.valkyrienskies.clockwork.content.logistics.gas.pockets.blimp.BlimpPortVisual
import org.valkyrienskies.clockwork.content.logistics.gas.pockets.nozzle.GasNozzleBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.pockets.nozzle.GasNozzleRenderer
import org.valkyrienskies.clockwork.content.logistics.gas.pump.PumpDuctBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.pump.OzoniteGeneratorBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.pump.PumpDuctRenderer
import org.valkyrienskies.clockwork.content.logistics.gas.redstone.RedstoneDuctBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.storage.tank.DuctTankBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.valve.SmartValveBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.valve.ValveDuctBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.valve.ValveDuctRenderer
import org.valkyrienskies.clockwork.content.logistics.gas.valve.ValveDuctVisual
import org.valkyrienskies.clockwork.content.logistics.solid.delivery.cannon.DeliveryCannonBlockEntity
import org.valkyrienskies.clockwork.content.logistics.solid.delivery.cannon.DeliveryCannonRenderer
import org.valkyrienskies.clockwork.content.logistics.solid.delivery.chute.DeliveryChuteBlockEntity
import org.valkyrienskies.clockwork.content.logistics.solid.delivery.frequency_slot.FrequencySlotRenderer
import org.valkyrienskies.clockwork.content.physicalities.ClockworkWheelVisual
import org.valkyrienskies.clockwork.content.physicalities.extendon.ExtendonBlockEntity
import org.valkyrienskies.clockwork.content.physicalities.extendon.ExtendonRenderer
import org.valkyrienskies.clockwork.content.physicalities.gas_thruster.GasThrusterBlockEntity
import org.valkyrienskies.clockwork.content.physicalities.gas_thruster.GasThrusterRenderer
import org.valkyrienskies.clockwork.content.physicalities.gyro.GyroBlockEntity
import org.valkyrienskies.clockwork.content.physicalities.gyro.GyroBlockEntityRenderer
import org.valkyrienskies.clockwork.content.physicalities.reactionwheel.ReactionWheelBlockEntity
import org.valkyrienskies.clockwork.content.physicalities.reactionwheel.ReactionWheelRenderer
import org.valkyrienskies.clockwork.content.physicalities.spinoff_bearing.SpinoffBearingBlockEntity
import org.valkyrienskies.clockwork.content.propulsion.sugar_rocket.SugarRocketBlockEntity
import org.valkyrienskies.clockwork.content.propulsion.sugar_rocket.SugarRocketRenderer
import org.valkyrienskies.clockwork.util.builder.ClockworkBlockEntityBuilder
import org.valkyrienskies.clockwork.util.builder.ClockworkSimpleBlockEntityVisualFactory

object ClockworkBlockEntities {

    @JvmField
    val SUGAR_ROCKET: BlockEntityEntry<SugarRocketBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity<SugarRocketBlockEntity>(
            "sugar_rocket"
        ) { type: BlockEntityType<SugarRocketBlockEntity?>?, pos: BlockPos?, state: BlockState? ->
            SugarRocketBlockEntity(
                type!!,
                pos!!,
                state!!
            )
        }
        .validBlocks(ClockworkBlocks.SUGAR_ROCKET)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                SugarRocketRenderer(
                    context!!
                )
            }
        }
        .register()

    @JvmField
    val PROPELLER_BEARING: BlockEntityEntry<PropellerBearingBlockEntity> = (ClockworkMod.REGISTRATE
        .blockEntity<PropellerBearingBlockEntity>(
            "propeller_bearing"
        ) { type: BlockEntityType<PropellerBearingBlockEntity?>?, pos: BlockPos?, state: BlockState? ->
            PropellerBearingBlockEntity(
                type!!, pos!!, state!!
            )
        } as ClockworkBlockEntityBuilder)
        .clockworkVisual {
            ClockworkSimpleBlockEntityVisualFactory { ctx, blockEntity, partialTick ->
                BearingVisual(ctx, blockEntity, partialTick)
            }
        }
        .validBlocks(ClockworkBlocks.JURYRIGGED_PROPELLER_BEARING)
        .validBlocks(ClockworkBlocks.BRASS_PROPELLER_BEARING)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                BearingRenderer<PropellerBearingBlockEntity>(
                    context!!
                )
            }
        }
        .register()

    @JvmField
    val COPTER_BEARING: BlockEntityEntry<CopterBearingBlockEntity> = (ClockworkMod.REGISTRATE
        .blockEntity<CopterBearingBlockEntity>(
            "copter_bearing"
        ) { type: BlockEntityType<CopterBearingBlockEntity?>?, pos: BlockPos?, state: BlockState? ->
            CopterBearingBlockEntity(
                type!!, pos!!, state!!
            )
        } as ClockworkBlockEntityBuilder)
//        .clockworkVisual {
//            ClockworkSimpleBlockEntityVisualFactory { ctx, blockEntity, partialTick ->
//                BearingVisual(ctx, blockEntity, partialTick)
//            }
//        }
        .validBlocks(ClockworkBlocks.COPTER_BEARING)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                CopterBearingRenderer(
                    context!!
                )
            }
        }
        .register()

    @JvmField
    val BLADE_CONTROLLER: BlockEntityEntry<BladeControllerBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity<BladeControllerBlockEntity>(
            "blade_controller"
        ) { type: BlockEntityType<BladeControllerBlockEntity?>?, pos: BlockPos?, state: BlockState? ->
            BladeControllerBlockEntity(
                type!!,
                pos!!,
                state!!
            )
        }
        .validBlocks(ClockworkBlocks.BLADE_CONTROLLER)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                BladeControllerRenderer(
                    context!!
                )
            }
        }
        .register()

    @JvmField
    val PHYS_BEARING: BlockEntityEntry<PhysBearingBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity<PhysBearingBlockEntity>(
            "phys_bearing"
        ) { type: BlockEntityType<PhysBearingBlockEntity?>?, pos: BlockPos?, state: BlockState? ->
            PhysBearingBlockEntity(
                type,
                pos,
                state
            )
        }
        .validBlocks(ClockworkBlocks.PHYS_BEARING)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                PhysBearingRenderer(
                    context!!
                )
            }
        }
        .register()

    @JvmField
    val PHYS_GANTRY: BlockEntityEntry<PhysicalGantryBlockEntity> = (ClockworkMod.REGISTRATE
        .blockEntity("phys_gantry", ::PhysicalGantryBlockEntity) as ClockworkBlockEntityBuilder)
        .clockworkVisual {
            ClockworkSimpleBlockEntityVisualFactory { context, blockEntity, partialTick ->
                SingleAxisRotatingVisual.shaft(context, blockEntity, partialTick)
            }
        }
        .validBlocks(ClockworkBlocks.PHYS_GANTRY)
        .renderer { NonNullFunction(::PhysicalGantryRenderer) }
        .register()

    @JvmField
    val PHYS_PISTON: BlockEntityEntry<PhysicalPistonBlockEntity> = (ClockworkMod.REGISTRATE
        .blockEntity("phys_piston", ::PhysicalPistonBlockEntity) as ClockworkBlockEntityBuilder)
        .clockworkVisual {
            ClockworkSimpleBlockEntityVisualFactory { context, blockEntity, partialTick ->
                SingleAxisRotatingVisual.shaft(context, blockEntity, partialTick)
            }
        }
        .validBlocks(ClockworkBlocks.PHYS_PISTON)
        .renderer { NonNullFunction(::PhysicalPistonRenderer) }
        .register()

    @JvmField
    val HINGE = ClockworkMod.REGISTRATE
        .blockEntity("hinge") { type: BlockEntityType<HingeBlockEntity>, pos: BlockPos, state: BlockState ->
            HingeBlockEntity(type, pos, state)
        }
        .validBlocks(ClockworkBlocks.HINGE, ClockworkBlocks.HINGE_ATTACHMENT)
        .renderer { NonNullFunction(::HingeRenderer) }
        .register()

    @JvmField
    val GIMBAL_BEARING: BlockEntityEntry<GimbalBearingBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity<GimbalBearingBlockEntity>(
            "gimbal_bearing"
        ) { type: BlockEntityType<GimbalBearingBlockEntity?>?, pos: BlockPos?, state: BlockState? ->
            GimbalBearingBlockEntity(
                type,
                pos,
                state
            )
        }
        .validBlocks(ClockworkBlocks.GIMBAL_BEARING)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                GimbalBearingRenderer(
                    context!!
                )
            }
        }
        .register()

    @JvmField
    val PLOTTING_TABLE: BlockEntityEntry<PlottingTableBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity("plotting_table", ::PlottingTableBlockEntity)
        .validBlocks(ClockworkBlocks.PLOTTING_TABLE)
        .register()

    @JvmField
    val COMBOBULATOR: BlockEntityEntry<CombobulatorBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity("combobulator", ::CombobulatorBlockEntity)
        .validBlocks(ClockworkBlocks.COMBOBULATOR)
        .register()

    @JvmField
    val THINKABLE_RELAY: BlockEntityEntry<ThinkableRelayBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity("thinkable_relay", ::ThinkableRelayBlockEntity)
        .validBlocks(ClockworkBlocks.THINKABLE_RELAY)
        .register()

    @JvmField
    val COMMAND_SEAT: BlockEntityEntry<SequencedSeatBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity<SequencedSeatBlockEntity>(
            "sequenced_seat"
        ) { typeIn: BlockEntityType<SequencedSeatBlockEntity?>?, pos: BlockPos?, state: BlockState? ->
            SequencedSeatBlockEntity(
                typeIn,
                pos,
                state
            )
        }
        .validBlocks(ClockworkBlocks.COMMAND_SEAT)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                SequencedSeatRenderer(
                    context!!
                )
            }
        }
        .register()

    @JvmField
    val FLAP_BEARING: BlockEntityEntry<FlapBearingBlockEntity> = (ClockworkMod.REGISTRATE
        .blockEntity<FlapBearingBlockEntity>(
            "flap_bearing"
        ) { type: BlockEntityType<FlapBearingBlockEntity?>?, pos: BlockPos?, state: BlockState? ->
            FlapBearingBlockEntity(
                type,
                pos!!, state!!
            )
        } as ClockworkBlockEntityBuilder)
        .clockworkVisual {
            ClockworkSimpleBlockEntityVisualFactory { ctx, blockEntity, partialTick ->
                FlapBearingVisual(ctx, blockEntity, partialTick)
            }
        }
        .validBlocks(ClockworkBlocks.ANDESITE_FLAP_BEARING)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                FlapBearingRenderer(
                    context!!
                )
            }
        }
        .register()

    @JvmField
    val SMART_FLAP_BEARING: BlockEntityEntry<SmartFlapBearingBlockEntity> = (ClockworkMod.REGISTRATE
        .blockEntity<SmartFlapBearingBlockEntity>(
            "smart_flap_bearing"
        ) { type: BlockEntityType<SmartFlapBearingBlockEntity?>?, pos: BlockPos?, state: BlockState? ->
            SmartFlapBearingBlockEntity(
                type,
                pos!!, state!!
            )
        } as ClockworkBlockEntityBuilder)
        .clockworkVisual {
            ClockworkSimpleBlockEntityVisualFactory { ctx, blockEntity, partialTick ->
                FlapBearingVisual(ctx, blockEntity, partialTick)
            }
        }
        .validBlocks(ClockworkBlocks.SMART_FLAP_BEARING)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                FlapBearingRenderer(
                    context!!
                )
            }
        }
        .register()

    @JvmField
    val ALT_METER: BlockEntityEntry<AltMeterBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity<AltMeterBlockEntity>(
            "alt_meter"
        ) { typeIn: BlockEntityType<AltMeterBlockEntity?>?, pos: BlockPos?, state: BlockState? ->
            AltMeterBlockEntity(
                typeIn,
                pos!!, state!!
            )
        }
        .validBlocks(ClockworkBlocks.ALT_METER)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                AltMeterRenderer(
                    context
                )
            }
        }
        .register()

    @JvmField
    val LODEFOCUS = ClockworkMod.REGISTRATE.blockEntity("lodefocus") { type: BlockEntityType<*>, pos: BlockPos, state: BlockState ->
        LodefocusBlockEntity(
            type,
            pos,
            state
        )
    }
        .validBlocks(ClockworkBlocks.LODEFOCUS)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                LodefocusRenderer(
                    context
                )
            }
        }
        .register()

    @JvmField
    val REACTIONWHEEL: BlockEntityEntry<ReactionWheelBlockEntity> = (ClockworkMod.REGISTRATE
        .blockEntity<ReactionWheelBlockEntity>(
            "reactionwheel"
        ) { typeIn: BlockEntityType<ReactionWheelBlockEntity?>?, pos: BlockPos?, state: BlockState? ->
            ReactionWheelBlockEntity(
                typeIn!!,
                pos!!, state!!
            )
        } as ClockworkBlockEntityBuilder)
        .clockworkVisual {
            ClockworkSimpleBlockEntityVisualFactory { ctx, blockEntity, partialTick ->
                ClockworkWheelVisual(ctx, blockEntity, partialTick)
            }
        }
        .validBlocks(ClockworkBlocks.REACTIONWHEEL)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                ReactionWheelRenderer(
                    context!!
                )
            }
        }
        .register()

    @JvmField
    val REDSTONE_RESISTOR: BlockEntityEntry<RedstoneResistorBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity<RedstoneResistorBlockEntity>(
            "redstone_resistor"
        ) { type: BlockEntityType<RedstoneResistorBlockEntity?>?, pos: BlockPos?, state: BlockState? ->
            RedstoneResistorBlockEntity(
                type, pos!!, state!!
            )
        }
        .validBlocks(ClockworkBlocks.REDSTONE_RESISTOR)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                RedstoneResistorRenderer(
                    context
                )
            }
        }
        .register()

    @JvmField
    val COLOR_BLOCK_ENTITY: BlockEntityEntry<ColorBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity<ColorBlockEntity>(
            "color_block_entity"
        ) { type: BlockEntityType<ColorBlockEntity?>?, pos: BlockPos?, state: BlockState? ->
            ColorBlockEntity(
                type,
                pos,
                state
            )
        }
        .validBlocks(ClockworkBlocks.WING, ClockworkBlocks.FLAP)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                WingBlockEntityRenderer(
                    context
                )
            }
        }
        .register()

    @JvmField
    val GYRO: BlockEntityEntry<GyroBlockEntity> = (ClockworkMod.REGISTRATE
        .blockEntity<GyroBlockEntity>(
            "gyro"
        ) { typeIn: BlockEntityType<GyroBlockEntity?>?, pos: BlockPos?, state: BlockState? ->
            GyroBlockEntity(
                typeIn,
                pos!!, state!!
            )
        } as ClockworkBlockEntityBuilder)
        .clockworkVisual {
            ClockworkSimpleBlockEntityVisualFactory { ctx, blockEntity, partialTick ->
                ClockworkWheelVisual(ctx, blockEntity, partialTick)
            }
        }
        .validBlocks(ClockworkBlocks.GYRO)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                GyroBlockEntityRenderer(
                    context
                )
            }
        }
        .register()


    @JvmField
    val PHYSICS_INFUSER: BlockEntityEntry<PhysicsInfuserBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity<PhysicsInfuserBlockEntity>(
            "physics_infuser"
        ) { typeIn: BlockEntityType<PhysicsInfuserBlockEntity?>?, pos: BlockPos?, state: BlockState? ->
            PhysicsInfuserBlockEntity(
                typeIn,
                pos!!, state!!
            )
        }
        .validBlocks(ClockworkBlocks.PHYSICS_INFUSER)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                PhysicsInfuserRenderer(
                    context
                )
            }
        }
        .register()

    @JvmField
    val DUCT: BlockEntityEntry<DuctBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity("duct") { type: BlockEntityType<*>, pos: BlockPos, state: BlockState ->
            DuctBlockEntity(
                type,
                pos,
                state
            )
        }
        .validBlocks(ClockworkBlocks.DUCT)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                DuctRenderer(
                    context!!
                )
            }
        }
        .register()


    @JvmField
    val PUMP_DUCT: BlockEntityEntry<PumpDuctBlockEntity> = (ClockworkMod.REGISTRATE
        .blockEntity("pump_duct") { type: BlockEntityType<*>, pos: BlockPos, state: BlockState ->
            if (state.`is`(ClockworkBlocks.OZONITE_GENERATOR.get())) {
                OzoniteGeneratorBlockEntity(type, pos, state)
            } else {
                PumpDuctBlockEntity(type, pos, state)
            }
        } as ClockworkBlockEntityBuilder)
        .clockworkVisual {
            ClockworkSimpleBlockEntityVisualFactory { ctx, blockEntity, partialTick ->
                if (blockEntity is OzoniteGeneratorBlockEntity) {
                    // Create aligns the model to the positive axis, regardless of which way the pump faces.
                    val facing = blockEntity.blockState.getValue(BlockStateProperties.FACING)
                    val from = if (facing.axisDirection == Direction.AxisDirection.POSITIVE) Direction.UP else Direction.DOWN
                    SingleAxisRotatingVisual(ctx, blockEntity, partialTick, from, Models.partial(ClockworkPartials.OZONITE_GENERATOR_FAN))
                } else {
                    SingleAxisRotatingVisual(ctx, blockEntity, partialTick, Direction.SOUTH, Models.partial(AllPartialModels.MECHANICAL_PUMP_COG))
                }
            }
        }
        .validBlocks(ClockworkBlocks.PUMP_DUCT, ClockworkBlocks.SMART_GAS_PUMP, ClockworkBlocks.OZONITE_GENERATOR)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                PumpDuctRenderer(
                    context!!
                )
            }
        }
        .register()

    @JvmField
    val GAS_COMBUSTOR: BlockEntityEntry<GasCombustorBlockEntity> =
        ClockworkMod.REGISTRATE.blockEntity("gas_combustor", ::GasCombustorBlockEntity)
        .validBlocks(ClockworkBlocks.GAS_COMBUSTOR).register()

    @JvmField
    val SMART_VALVE: BlockEntityEntry<SmartValveBlockEntity> =
        ClockworkMod.REGISTRATE.blockEntity("smart_valve", ::SmartValveBlockEntity)
        .validBlocks(ClockworkBlocks.SMART_VALVE).register()

    @JvmField
    val REDSTONE_DUCT: BlockEntityEntry<RedstoneDuctBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity("redstone_duct") { type: BlockEntityType<*>, pos: BlockPos, state: BlockState ->
            RedstoneDuctBlockEntity(
                type,
                pos,
                state
            )
        }
        .validBlocks(ClockworkBlocks.REDSTONE_DUCT)
        // Renders the redstone link frequency items and slot outlines on the brass plate.
        .renderer { NonNullFunction { context -> SmartBlockEntityRenderer<RedstoneDuctBlockEntity>(context) } }
        .register()

    @JvmField
    val VALVE_DUCT: BlockEntityEntry<ValveDuctBlockEntity> = (ClockworkMod.REGISTRATE
        .blockEntity("valve_duct") { type: BlockEntityType<*>, pos: BlockPos, state: BlockState ->
            ValveDuctBlockEntity(
                type,
                pos,
                state
            )
        } as ClockworkBlockEntityBuilder)
        .clockworkVisual {
            ClockworkSimpleBlockEntityVisualFactory { ctx, blockEntity, partialTick ->
                ValveDuctVisual(ctx, blockEntity, partialTick)
            }
        }
        .validBlocks(ClockworkBlocks.VALVE_DUCT)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                ValveDuctRenderer(
                    context!!
                )
            }
        }
        .register()

    @JvmField
    val COAL_BURNER: BlockEntityEntry<CoalBurnerBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity("coal_burner") { type: BlockEntityType<*>, pos: BlockPos, state: BlockState ->
            CoalBurnerBlockEntity(
                type,
                pos,
                state
            )
        }
        .validBlocks(ClockworkBlocks.COAL_BURNER)
        .register()

    @JvmField
    val CREATIVE_GENERATOR: BlockEntityEntry<CreativeGeneratorBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity("creative_gas_generator") { type: BlockEntityType<*>, pos: BlockPos, state: BlockState ->
            CreativeGeneratorBlockEntity(
                type,
                pos,
                state
            )
        }
        .validBlocks(ClockworkBlocks.CREATIVE_GENERATOR)
        .register()

    @JvmField
    val DUCT_TANK: BlockEntityEntry<DuctTankBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity("duct_tank") { type: BlockEntityType<*>, pos: BlockPos, state: BlockState ->
            DuctTankBlockEntity(
                type,
                pos,
                state
            )
        }
        .validBlocks(ClockworkBlocks.DUCT_TANK)
        .register()

    @JvmField
    val AIR_COMPRESSOR: BlockEntityEntry<AirCompressorBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity("air_compressor") { type: BlockEntityType<*>, pos: BlockPos, state: BlockState ->
            AirCompressorBlockEntity(
                type,
                pos,
                state
            )
        }
        .validBlocks(ClockworkBlocks.AIR_COMPRESSOR)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                AirCompressorRenderer(
                    context
                )
            }
        }
        .register()

    @JvmField
    val AIR_INTAKE: BlockEntityEntry<AirIntakeBlockEntity> =
        ClockworkMod.REGISTRATE.blockEntity("air_intake", ::AirIntakeBlockEntity)
            .validBlocks(ClockworkBlocks.AIR_INTAKE).register()

    @JvmField
    val GAS_NOZZLE: BlockEntityEntry<GasNozzleBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity("gas_nozzle") { type: BlockEntityType<*>, pos: BlockPos, state: BlockState ->
            GasNozzleBlockEntity(
                type,
                pos,
                state
            )
        }
//        .instance {
//            BiFunction<MaterialManager?, GasNozzleBlockEntity?, BlockEntityInstance<in GasNozzleBlockEntity?>> { materialManager: MaterialManager?, blockEntity: GasNozzleBlockEntity? ->
//                GasNozzleInstance(
//                    materialManager,
//                    blockEntity
//                )
//            }
//        }
        .validBlocks(ClockworkBlocks.GAS_NOZZLE)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                GasNozzleRenderer(
                    context
                )
            }
        }
        .register()

    @JvmField
    val BLIMP_PORT: BlockEntityEntry<BlimpPortBlockEntity> = (ClockworkMod.REGISTRATE
        .blockEntity("blimp_port") { type: BlockEntityType<*>, pos: BlockPos, state: BlockState ->
            BlimpPortBlockEntity(
                type,
                pos,
                state
            )
        } as ClockworkBlockEntityBuilder)
        .clockworkVisual {
            ClockworkSimpleBlockEntityVisualFactory { ctx, blockEntity, partialTick ->
                BlimpPortVisual(ctx, blockEntity, partialTick)
            }
        }
        .validBlocks(ClockworkBlocks.BLIMP_PORT)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                BlimpPortRenderer(
                    context!!
                )
            }
        }
        .register()

    @JvmField
    val GAS_THRUSTER: BlockEntityEntry<GasThrusterBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity("gas_thruster") { type: BlockEntityType<*>, pos: BlockPos, state: BlockState ->
            GasThrusterBlockEntity(
                type,
                pos,
                state
            )
        }
        .validBlocks(ClockworkBlocks.GAS_THRUSTER)
        .renderer { NonNullFunction { GasThrusterRenderer() } }
        .register()

    @JvmField
    val STEAM_GENERATOR: BlockEntityEntry<SteamGeneratorBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity("steam_generator") { type: BlockEntityType<*>, pos: BlockPos, state: BlockState ->
            SteamGeneratorBlockEntity(
                type,
                pos,
                state
            )
        }
        .validBlocks(ClockworkBlocks.STEAM_GENERATOR)
        .register()

    @JvmField
    val GAS_ENGINE: BlockEntityEntry<GasEngineBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity("gas_engine") { type: BlockEntityType<*>, pos: BlockPos, state: BlockState ->
            GasEngineBlockEntity(
                type,
                pos,
                state
            )
        }
        .validBlocks(ClockworkBlocks.GAS_ENGINE)
        .register()

    @JvmField
    val STERLING_ENGINE: BlockEntityEntry<SterlingEngineBlockEntity> = (ClockworkMod.REGISTRATE
        .blockEntity("sterling_engine") { type: BlockEntityType<*>, pos: BlockPos, state: BlockState ->
            SterlingEngineBlockEntity(
                type,
                pos,
                state
            )
        } as ClockworkBlockEntityBuilder)
        .clockworkVisual {
            ClockworkSimpleBlockEntityVisualFactory { ctx, blockEntity, partialTick ->
                SingleAxisRotatingVisual(ctx, blockEntity, partialTick, Direction.SOUTH, Models.partial(AllPartialModels.MECHANICAL_PUMP_COG))
            }
        }
        .validBlocks(ClockworkBlocks.STERLING_ENGINE)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                SterlingEngineRenderer(
                    context!!
                )
            }
        }
        .register()

    @JvmField
    val GAS_CRAFTER: BlockEntityEntry<GasCrafterBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity("gas_crafter") { type: BlockEntityType<*>, pos: BlockPos, state: BlockState ->
            GasCrafterBlockEntity(
                type,
                pos,
                state
            )
        }
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                GasCrafterBlockEntityRenderer(
                    context!!
                )
            }
        }
        .validBlocks(ClockworkBlocks.GAS_CRAFTER)
        .register()

    @JvmField
    val EXHAUST: BlockEntityEntry<ExhaustBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity("exhaust") { type: BlockEntityType<*>, pos: BlockPos, state: BlockState ->
            ExhaustBlockEntity(
                type,
                pos,
                state
            )
        }
        .validBlocks(ClockworkBlocks.EXHAUST)
        .register()

    @JvmField
    val GAS_HEATER: BlockEntityEntry<GasHeaterBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity("gas_heater") { type: BlockEntityType<*>, pos: BlockPos, state: BlockState ->
            GasHeaterBlockEntity(
                type,
                pos,
                state
            )
        }

        .validBlocks(ClockworkBlocks.GAS_HEATER)
        .register()

    @JvmField
    val RADIATOR: BlockEntityEntry<RadiatorBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity("radiator") { type: BlockEntityType<*>, pos: BlockPos, state: BlockState ->
            RadiatorBlockEntity(
                type,
                pos,
                state
            )
        }

        .validBlocks(ClockworkBlocks.RADIATOR)
        .register()

    @JvmField
    val HEAT_EXCHANGER: BlockEntityEntry<HeatExchangerBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity("heat_exchanger") { type: BlockEntityType<*>, pos: BlockPos, state: BlockState ->
            HeatExchangerBlockEntity(
                type,
                pos,
                state
            )
        }

        .validBlocks(ClockworkBlocks.HEAT_EXCHANGER)
        .register()

    @JvmField
    val SLICKER = ClockworkMod.REGISTRATE.blockEntity("slicker") { type: BlockEntityType<*>, pos: BlockPos, state: BlockState ->
        SlickerBlockEntity(
            type,
            pos,
            state
        )
    }
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                SlickerBlockEntityRenderer(
                    context!!
                )
            }
        }
        .validBlocks(ClockworkBlocks.SLICKER)
        .register()

    @JvmField
    val CLOCK = ClockworkMod.REGISTRATE.blockEntity("clock") { type: BlockEntityType<*>, pos: BlockPos, state: BlockState ->
        ClockBlockEntity(
            type,
            pos,
            state
        )
    }
        .validBlocks(ClockworkBlocks.CLOCK)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                ClockRenderer(
                    context!!
                )
            }
        }
        .register()

    @JvmField
    val DELIVERY_CANNON: BlockEntityEntry<DeliveryCannonBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity<DeliveryCannonBlockEntity>(
            "delivery_cannon"
        ) { typeIn: BlockEntityType<DeliveryCannonBlockEntity?>?, pos: BlockPos?, state: BlockState? ->
            DeliveryCannonBlockEntity(
                typeIn,
                pos!!, state!!
            )
        }
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                DeliveryCannonRenderer(
                    context!!
                )
            }
        }
        .validBlocks(ClockworkBlocks.DELIVERY_CANNON)
        .register()

    @JvmField
    val DELIVERY_CHUTE: BlockEntityEntry<DeliveryChuteBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity<DeliveryChuteBlockEntity>(
            "delivery_chute"
        ) { typeIn: BlockEntityType<DeliveryChuteBlockEntity?>?, pos: BlockPos?, state: BlockState? ->
            DeliveryChuteBlockEntity(
                typeIn,
                pos!!, state!!
            )
        }
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                FrequencySlotRenderer<DeliveryChuteBlockEntity>(
                    context!!
                )
            }
        }
        .validBlocks(ClockworkBlocks.DELIVERY_CHUTE)
        .register()

    @JvmField
    val GAS_BACKTANK: BlockEntityEntry<GasBacktankBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity("gas_backtank") { type: BlockEntityType<*>, pos: BlockPos, state: BlockState ->
            GasBacktankBlockEntity(
                type,
                pos,
                state
            )
        }
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                GasBacktankRenderer(
                    context!!
                )
            }
        }
        .validBlocks(ClockworkBlocks.GAS_BACKTANK)
        .register()

    @JvmField
    val UNIVERSAL_SHAFT: BlockEntityEntry<UniversalShaftBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity<UniversalShaftBlockEntity>(
            "universal_shaft"
        ) { typeIn: BlockEntityType<UniversalShaftBlockEntity?>?, pos: BlockPos?, state: BlockState? ->
            UniversalShaftBlockEntity(
                typeIn,
                pos!!, state!!
            )
        }
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                UniversalShaftRenderer(
                    context!!
                )
            }
        }
        .validBlocks(ClockworkBlocks.UNIVERSAL_SHAFT)
        .register()

    @JvmField
    val CLAMPOTRON = ClockworkMod.REGISTRATE
        .blockEntity("clampotron") { type: BlockEntityType<ClampotronBlockEntity>, pos: BlockPos, state: BlockState ->
            ClampotronBlockEntity(type, pos, state)
        }.validBlocks(ClockworkBlocks.CLAMPOTRON)
        .renderer { NonNullFunction { context: BlockEntityRendererProvider.Context ->
            ClampotronRenderer(context)
        } }.register()

    @JvmField
    val HANDBRAKE = ClockworkMod.REGISTRATE
        .blockEntity("handbrake", ::HandbrakeBlockEntity)
        .validBlocks(ClockworkBlocks.HANDBRAKE).register()

    @JvmField
    val THROTTLE_LEVER = ClockworkMod.REGISTRATE
        .blockEntity("throttle_lever", ::ThrottleLeverBlockEntity)
        .validBlocks(ClockworkBlocks.THROTTLE_LEVER)
        .renderer { NonNullFunction { context: BlockEntityRendererProvider.Context -> ThrottleLeverRenderer(context) } }
        .register()

    @JvmField
    val STEERING_WHEEL = ClockworkMod.REGISTRATE
        .blockEntity("steering_wheel") { type: BlockEntityType<SteeringWheelBlockEntity>, pos: BlockPos, state: BlockState ->
            SteeringWheelBlockEntity(type, pos, state)
        }.validBlocks(ClockworkBlocks.STEERING_WHEEL)
        .renderer { NonNullFunction { context: BlockEntityRendererProvider.Context -> SteeringWheelRenderer(context) } }
        .register()

    @JvmField
    val WHEEL_HUB = ClockworkMod.REGISTRATE
        .blockEntity("wheel_hub") { type: BlockEntityType<WheelHubBlockEntity>, pos: BlockPos, state: BlockState ->
            WheelHubBlockEntity(type, pos, state)
        }.validBlocks(ClockworkBlocks.WHEEL_HUB)
        .renderer { NonNullFunction { context: BlockEntityRendererProvider.Context -> WheelHubRenderer(context) } }
        .register()

    @JvmField
    val HARPOON = ClockworkMod.REGISTRATE
        .blockEntity("harpoon_launcher") { type: BlockEntityType<HarpoonBlockEntity>, pos: BlockPos, state: BlockState ->
            HarpoonBlockEntity(type, pos, state)
        }.validBlocks(ClockworkBlocks.HARPOON)
        .renderer { NonNullFunction { context: BlockEntityRendererProvider.Context ->
            HarpoonRenderer(context)
        } }.register()

    @JvmField
    val SIPHON_HARPOON = ClockworkMod.REGISTRATE
        .blockEntity("siphon_harpoon") { type: BlockEntityType<SiphonHarpoonBlockEntity>, pos: BlockPos, state: BlockState ->
            SiphonHarpoonBlockEntity(type, pos, state)
        }.validBlocks(ClockworkBlocks.SIPHON_HARPOON)
        .renderer { NonNullFunction { context: BlockEntityRendererProvider.Context -> HarpoonRenderer(context) } }
        .register()

    @JvmField
    val ROPE_WINCH = ClockworkMod.REGISTRATE
        .blockEntity("rope_winch") { type: BlockEntityType<RopeWinchBlockEntity>, pos: BlockPos, state: BlockState ->
            RopeWinchBlockEntity(type, pos, state)
        }.validBlocks(ClockworkBlocks.ROPE_WINCH)
        .renderer { NonNullFunction { context: BlockEntityRendererProvider.Context ->
            RopeWinchRenderer(context)
        } }.register()

    @JvmField
    val WANDERLITE_SPIDER_CORE = ClockworkMod.REGISTRATE
        .blockEntity("wanderlite_spider_core", ::WanderliteSpiderCoreBlockEntity)
        .validBlocks(ClockworkBlocks.WANDERLITE_SPIDER_CORE)
        .renderer { NonNullFunction(::WanderliteSpiderCoreRenderer) }
        .register()

    @JvmField
    val GRIP_PAD = ClockworkMod.REGISTRATE
        .blockEntity("grip_pad") { type: BlockEntityType<GripPadBlockEntity>, pos: BlockPos, state: BlockState ->
            GripPadBlockEntity(type, pos, state)
        }.validBlocks(ClockworkBlocks.GRIP_PAD)
        .renderer { NonNullFunction { context: BlockEntityRendererProvider.Context ->
            GripPadRenderer(context)
        } }.register()

    @JvmField
    val EXTENDON: BlockEntityEntry<ExtendonBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity<ExtendonBlockEntity>(
            "extendon"
        ) { typeIn: BlockEntityType<ExtendonBlockEntity?>?, pos: BlockPos?, state: BlockState? ->
            ExtendonBlockEntity(
                typeIn,
                pos!!, state!!
            )
        }
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                ExtendonRenderer(
                    context!!
                )
            }
        }
        .validBlocks(ClockworkBlocks.EXTENDON)
        .register()

    @JvmField
    val HOSE_PORT: BlockEntityEntry<HosePortBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity<HosePortBlockEntity>(
            "hose_port"
        ) { typeIn: BlockEntityType<HosePortBlockEntity>, pos: BlockPos, state: BlockState ->
            HosePortBlockEntity(
                typeIn,
                pos, state
            )
        }
        .renderer { NonNullFunction { context -> HosePortRenderer(context) } }
        .validBlocks(ClockworkBlocks.HOSE_PORT)
        .register()

    @JvmField
    val SPINOFF_BEARING: BlockEntityEntry<SpinoffBearingBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity(
            "spinoff_bearing"
        ) { typeIn: BlockEntityType<SpinoffBearingBlockEntity>, pos: BlockPos, state: BlockState? ->
            SpinoffBearingBlockEntity(
                typeIn,
                pos, state!!
            )
        }
        .validBlocks(ClockworkBlocks.SPINOFF_BEARING)
        .register()

    @JvmField
    val ENCASED_SHAFT: BlockEntityEntry<KineticBlockEntity> = (ClockworkMod.REGISTRATE
        .blockEntity(
            "ext_encased_shaft"
        ) { typeIn: BlockEntityType<KineticBlockEntity>, pos: BlockPos, state: BlockState ->
            KineticBlockEntity(
                typeIn,
                pos, state!!
            )
        } as ClockworkBlockEntityBuilder)
        .clockworkVisual {
            ClockworkSimpleBlockEntityVisualFactory { ctx, blockEntity, partialTick ->
                ShaftVisual(ctx, blockEntity, partialTick)
            }
        }
        .validBlocks(ClockworkBlocks.BALLOON_ENCASED_SHAFT)
        .renderer() {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                ShaftRenderer(
                    context!!
                )
            }
        }
        .register()

    @JvmField
    val DEBUG_LIGHTNING_ARCER: BlockEntityEntry<DebugLightningArcerBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity(
            "debug_lightning_arcer"
        ) { typeIn: BlockEntityType<DebugLightningArcerBlockEntity>, pos: BlockPos, state: BlockState ->
            DebugLightningArcerBlockEntity(
                typeIn,
                pos, state!!
            )
        }
        .validBlocks(ClockworkBlocks.DEBUG_LIGHTNING_ARCER)
        .register()

    @JvmField
    val SOLVER: BlockEntityEntry<SolverBlockEntity> = ClockworkMod.REGISTRATE
        .blockEntity(
            "solver"
        ) { typeIn: BlockEntityType<SolverBlockEntity>, pos: BlockPos, state: BlockState ->
            SolverBlockEntity(
                typeIn,
                pos, state!!
            )
        }
        .validBlocks(ClockworkBlocks.SOLVER)
        .renderer {
            NonNullFunction { context: BlockEntityRendererProvider.Context? ->
                SolverRenderer(
                    context!!
                )
            }
        }
        .register()

    @JvmStatic
    fun register() {
    }
}
