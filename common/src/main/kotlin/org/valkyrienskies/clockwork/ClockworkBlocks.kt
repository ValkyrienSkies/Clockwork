package org.valkyrienskies.clockwork

import org.valkyrienskies.clockwork.content.adventure.fauna.spider.WanderliteSpiderCoreBlock
import org.valkyrienskies.clockwork.content.physicalities.wheel.WheelHubBlock
import org.valkyrienskies.clockwork.content.physicalities.steering.HandbrakeBlock
import org.valkyrienskies.clockwork.content.physicalities.steering.ThrottleLeverBlock
import org.valkyrienskies.clockwork.content.physicalities.steering.DrivingControlItem
import org.valkyrienskies.clockwork.content.physicalities.steering.SteeringWheelBlock

import org.valkyrienskies.clockwork.content.kinetics.plotting.PlottingTableBlock

import org.valkyrienskies.clockwork.content.curiosities.magnet.MagnetBlock
import org.valkyrienskies.clockwork.content.curiosities.clampotron.ClampotronBlock
import com.simibubi.create.AllBlocks
import com.simibubi.create.AllTags
import com.simibubi.create.api.behaviour.display.DisplaySource.displaySource
import com.simibubi.create.api.behaviour.movement.MovementBehaviour.movementBehaviour
import com.simibubi.create.api.stress.BlockStressValues
import com.simibubi.create.content.contraptions.piston.MechanicalPistonHeadBlock
import com.simibubi.create.content.decoration.encasing.CasingBlock
import com.simibubi.create.content.decoration.encasing.EncasingRegistry
import com.simibubi.create.content.fluids.PipeAttachmentModel
import com.simibubi.create.content.kinetics.simpleRelays.ShaftBlock
import com.simibubi.create.foundation.block.connected.SimpleCTBehaviour
import com.simibubi.create.foundation.data.AssetLookup
import com.simibubi.create.foundation.data.CreateRegistrate
import com.simibubi.create.foundation.data.CreateRegistrate.connectedTextures
import com.simibubi.create.foundation.data.ModelGen.customItemModel
import com.simibubi.create.foundation.data.SharedProperties
import com.simibubi.create.foundation.data.TagGen.axeOrPickaxe
import com.tterrag.registrate.providers.DataGenContext
import com.tterrag.registrate.providers.RegistrateBlockstateProvider
import com.tterrag.registrate.util.entry.BlockEntry
import com.tterrag.registrate.util.nullness.NonNullFunction
import dev.architectury.event.events.common.LifecycleEvent
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.resources.model.BakedModel
import net.minecraft.world.item.CreativeModeTabs
import net.minecraft.world.item.Item
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.SoundType
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import org.valkyrienskies.clockwork.ClockworkMod.REGISTRATE
import org.valkyrienskies.clockwork.client.render.WingBlockItemRenderer
import org.valkyrienskies.clockwork.content.contraptions.flap.FlapBearingBlock
import org.valkyrienskies.clockwork.content.contraptions.flap.smart_flap.SmartFlapBearingBlock
import org.valkyrienskies.clockwork.content.contraptions.phys.bearing.PhysBearingBlock
import org.valkyrienskies.clockwork.content.contraptions.phys.gimbal.GimbalBearingBlock
import org.valkyrienskies.clockwork.content.contraptions.phys.hinge.HingeBlock
import org.valkyrienskies.clockwork.content.contraptions.phys.hinge.HingeAttachmentBlock
import org.valkyrienskies.clockwork.content.contraptions.phys.infuser.PhysicsInfuserBlock
import org.valkyrienskies.clockwork.content.contraptions.phys.linear.PhysicalGantryBlock
import org.valkyrienskies.clockwork.content.contraptions.phys.linear.PhysicalPistonBlock
import org.valkyrienskies.clockwork.content.contraptions.phys.slicker.SlickerBlock
import org.valkyrienskies.clockwork.content.contraptions.propeller.PropellerBearingBlock
import org.valkyrienskies.clockwork.content.contraptions.propeller.blades.BladeControllerBlock
import org.valkyrienskies.clockwork.content.contraptions.propeller.blades.BladeControllerMovementBehaviour
import org.valkyrienskies.clockwork.content.contraptions.propeller.copter.CopterBearingBlock
import org.valkyrienskies.clockwork.content.curiosities.GenericWanderliteBlock
import org.valkyrienskies.clockwork.content.curiosities.GenericWanderliteSlab
import org.valkyrienskies.clockwork.content.curiosities.GenericWanderliteStairs
import org.valkyrienskies.clockwork.content.curiosities.GlassWanderliteBlock
import org.valkyrienskies.clockwork.content.curiosities.WanderliteOreBlock
import org.valkyrienskies.clockwork.content.curiosities.altmeter.AltMeterBlock
import org.valkyrienskies.clockwork.content.curiosities.clock.ClockBlock
import org.valkyrienskies.clockwork.content.curiosities.debug.DebugLightningArcerBlock
import org.valkyrienskies.clockwork.content.curiosities.grippad.GripPadBlock
import org.valkyrienskies.clockwork.content.curiosities.meteor.MeteorTestBlock
import org.valkyrienskies.clockwork.content.curiosities.harpoon.HarpoonBlock
import org.valkyrienskies.clockwork.content.curiosities.harpoon.SiphonHarpoonBlock
import org.valkyrienskies.clockwork.content.curiosities.rope.RopeWinchBlock
import org.valkyrienskies.clockwork.content.curiosities.sensor.distance.DistanceSensorBlock
import org.valkyrienskies.clockwork.content.curiosities.sensor.impact.ImpactSensorBlock
import org.valkyrienskies.clockwork.content.curiosities.sensor.motion.DizzitronBlock
import org.valkyrienskies.clockwork.content.curiosities.sensor.rotation.GyroscopicSensorBlock
import org.valkyrienskies.clockwork.content.curiosities.sensor.rotation.LodefocusBlock
import org.valkyrienskies.clockwork.content.curiosities.solver.SolverBlock
import org.valkyrienskies.clockwork.content.kinetics.casing.ExtendedEncasedShaftBlock
import org.valkyrienskies.clockwork.content.kinetics.resistor.RedstoneResistorBlock
import org.valkyrienskies.clockwork.content.kinetics.sequenced_seat.SequencedSeatBlock
import org.valkyrienskies.clockwork.content.kinetics.combobulator.CombobulatorBlock
import org.valkyrienskies.clockwork.content.kinetics.combobulator.ThinkableRelayBlock
import org.valkyrienskies.clockwork.content.kinetics.universal_shaft.UniversalShaftBlock
import org.valkyrienskies.clockwork.content.logistics.gas.backtank.GasBacktankBlock
import org.valkyrienskies.clockwork.content.logistics.gas.crafter.GasCrafterBlock
import org.valkyrienskies.clockwork.content.logistics.gas.GasProcessorBlock
import org.valkyrienskies.clockwork.content.logistics.gas.combustor.GasCombustorBlock
import org.valkyrienskies.clockwork.content.logistics.gas.duct.DuctBlock
import org.valkyrienskies.clockwork.content.logistics.gas.engine.GasEngineBlock
import org.valkyrienskies.clockwork.content.logistics.gas.engine.SterlingEngineBlock
import org.valkyrienskies.clockwork.content.logistics.gas.exhaust.ExhaustBlock
import org.valkyrienskies.clockwork.content.logistics.gas.generation.coal_burner.CoalBurnerBlock
import org.valkyrienskies.clockwork.content.logistics.gas.generation.compressor.AirCompressorBlock
import org.valkyrienskies.clockwork.content.logistics.gas.generation.intake.AirIntakeBlock
import org.valkyrienskies.clockwork.content.logistics.gas.generation.creative_generator.CreativeGeneratorBlock
import org.valkyrienskies.clockwork.content.logistics.gas.generation.steam_generator.SteamGeneratorBlock
import org.valkyrienskies.clockwork.content.logistics.gas.heater.GasHeaterBlock
import org.valkyrienskies.clockwork.content.logistics.gas.thermal.HeatExchangerBlock
import org.valkyrienskies.clockwork.content.logistics.gas.thermal.RadiatorBlock
import org.valkyrienskies.clockwork.content.logistics.gas.hoseport.HosePortBlock
import org.valkyrienskies.clockwork.content.logistics.gas.pockets.blimp.BlimpPortBlock
import org.valkyrienskies.clockwork.content.logistics.gas.pockets.nozzle.GasNozzleBlock
import org.valkyrienskies.clockwork.content.logistics.gas.pump.PumpDuctBlock
import org.valkyrienskies.clockwork.content.logistics.gas.redstone.RedstoneDuctBlock
import org.valkyrienskies.clockwork.content.logistics.gas.storage.tank.DuctTankBlock
import org.valkyrienskies.clockwork.content.logistics.gas.storage.tank.DuctTankItem
import org.valkyrienskies.clockwork.platform.PlatformUtils
import org.valkyrienskies.clockwork.content.logistics.gas.valve.SmartValveBlockEntity
import org.valkyrienskies.clockwork.content.logistics.gas.valve.ValveDuctBlock
import org.valkyrienskies.clockwork.content.logistics.solid.delivery.cannon.DeliveryCannonBlock
import org.valkyrienskies.clockwork.content.logistics.solid.delivery.chute.DeliveryChuteBlock
import org.valkyrienskies.clockwork.content.physicalities.extendon.ExtendonBlock
import org.valkyrienskies.clockwork.content.physicalities.gas_thruster.GasThrusterBlock
import org.valkyrienskies.clockwork.content.physicalities.goo.GooBlock
import org.valkyrienskies.clockwork.content.physicalities.gyro.GyroBlock
import org.valkyrienskies.clockwork.content.physicalities.reactionwheel.ReactionWheelBlock
import org.valkyrienskies.clockwork.content.physicalities.spinoff_bearing.SpinoffBearingBlock
import org.valkyrienskies.clockwork.content.physicalities.wing.DyedWingBlockItem
import org.valkyrienskies.clockwork.content.physicalities.wing.FlapBlock
import org.valkyrienskies.clockwork.content.physicalities.wing.WingBlock
import org.valkyrienskies.clockwork.content.propulsion.sugar_rocket.SugarRocketBlock
import org.valkyrienskies.clockwork.util.builder.BuilderTransformersClockwork
import org.valkyrienskies.clockwork.util.builder.ClockworkRegistrate
import java.util.function.DoubleSupplier
import java.util.function.Supplier


object ClockworkBlocks {

    @JvmField
    val SUGAR_ROCKET: BlockEntry<SugarRocketBlock> =
        REGISTRATE.block("sugar_rocket") { properties: BlockBehaviour.Properties? ->
            SugarRocketBlock(properties!!)
        }
            .initialProperties(AllBlocks.BELT)
            .transform(axeOrPickaxe())
            .properties { it.instabreak().explosionResistance(0f).noOcclusion() }
            .addLayer { Supplier { RenderType.cutout() } }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .item()
            .tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val BRASS_PROPELLER_BEARING: BlockEntry<PropellerBearingBlock> =
        REGISTRATE.block("brass_propeller_bearing") { properties: BlockBehaviour.Properties? ->
            PropellerBearingBlock(properties!!)
        }
            .transform(axeOrPickaxe())
            //.transform(BuilderTransformersClockwork.bearing("propeller", "gearbox"))
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .addLayer { Supplier { RenderType.cutoutMipped() } }
            .properties { it.noOcclusion() }
            .item()
            .tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val COPTER_BEARING: BlockEntry<CopterBearingBlock> =
        REGISTRATE.block("copter_bearing") { properties: BlockBehaviour.Properties? ->
            CopterBearingBlock(properties!!)
        }
            .transform(axeOrPickaxe())
            //.transform(BuilderTransformersClockwork.bearing("propeller", "gearbox"))
            .transform(displaySource(ClockworkDisplaySources.COPTER_BEARING))
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .addLayer { Supplier { RenderType.cutoutMipped() } }
            .properties { it.noOcclusion() }
            .item()
            .tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val JURYRIGGED_PROPELLER_BEARING: BlockEntry<PropellerBearingBlock> =
        REGISTRATE.block("juryrigged_propeller_bearing") { properties: BlockBehaviour.Properties? ->
            PropellerBearingBlock(properties!!)
        }
            .transform(axeOrPickaxe())
            //.transform(BuilderTransformersClockwork.bearing("propeller", "gearbox"))
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .addLayer { Supplier { RenderType.cutoutMipped() } }
            .properties { it.noOcclusion() }
            .item()
            .tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val BLADE_CONTROLLER: BlockEntry<BladeControllerBlock> =
        REGISTRATE.block("blade_controller") { properties: BlockBehaviour.Properties? ->
            BladeControllerBlock(properties!!)
        }
            .transform(axeOrPickaxe())
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutoutMipped() } }
            .onRegister(movementBehaviour(BladeControllerMovementBehaviour()))
            .item()
            .tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val GIMBAL_BEARING: BlockEntry<GimbalBearingBlock> =
        REGISTRATE.block("gimbal_bearing") { properties: BlockBehaviour.Properties? ->
            GimbalBearingBlock(properties!!)
        }
            .initialProperties { SharedProperties.stone() }
            .transform(axeOrPickaxe())
            .properties {
                it.forceSolidOn().lightLevel { state: BlockState? -> PhysBearingBlock.getLight(state) }
            }
            .addLayer { Supplier { RenderType.cutout() } }
            .blockstate { c: DataGenContext<Block?, GimbalBearingBlock>, p: RegistrateBlockstateProvider ->
                p.directionalBlock(c.entry, AssetLookup.partialBaseModel(c, p))
            }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .item()
            .tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO)
            .model(AssetLookup.customBlockItemModel("gimbal_bearing"))
            .build()
            .register()

    @JvmField
    val ANDESITE_FLAP_BEARING: BlockEntry<FlapBearingBlock> =
        REGISTRATE.block("andesite_flap_bearing") { properties: BlockBehaviour.Properties? ->
            FlapBearingBlock(properties)
        }
            .transform(axeOrPickaxe())
            .transform(ClockworkStress.setImpact(4.0))
            .transform(displaySource(ClockworkDisplaySources.FLAP_BEARING))
            .addLayer { Supplier { RenderType.cutout() } }
            .properties { it.noOcclusion() }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .item()
            .tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val SMART_FLAP_BEARING: BlockEntry<SmartFlapBearingBlock> =
        REGISTRATE.block("smart_flap_bearing") { properties: BlockBehaviour.Properties? ->
            SmartFlapBearingBlock(properties)
        }
            .transform(axeOrPickaxe())
            //.transform(flapbearing())
            .transform(ClockworkStress.setImpact(4.0))
            .transform(displaySource(ClockworkDisplaySources.FLAP_BEARING))
            .addLayer { Supplier { RenderType.cutout() } }
            .properties { it.noOcclusion() }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .item()
            .tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val ALT_METER: BlockEntry<AltMeterBlock> =
        REGISTRATE.block("alt_meter") { properties: BlockBehaviour.Properties? ->
            AltMeterBlock(properties!!)
        }
            .initialProperties { SharedProperties.stone() }
            .transform(axeOrPickaxe())
            .transform(displaySource(ClockworkDisplaySources.ALT_METER))
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutout() } }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .item()
            .tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val DISTANCE_SENSOR: BlockEntry<DistanceSensorBlock> =
        REGISTRATE.block("distance_sensor") { properties: BlockBehaviour.Properties? ->
            DistanceSensorBlock(properties!!)
        }
            .initialProperties { SharedProperties.stone() }
            .transform(axeOrPickaxe())
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutout() } }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .item()
            .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val GYROSCOPIC_SENSOR: BlockEntry<GyroscopicSensorBlock> = REGISTRATE.block("gyroscopic_sensor") { properties: BlockBehaviour.Properties? ->
        GyroscopicSensorBlock(properties!!)
    }
        .initialProperties { SharedProperties.stone() }
        .transform(axeOrPickaxe())
        .properties { it.noOcclusion() }
        .addLayer { Supplier { RenderType.cutout() } }
        .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
        .item()
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .build()
        .register()

    @JvmField
    val LODEFOCUS: BlockEntry<LodefocusBlock> = REGISTRATE.block("lodefocus") { properties: BlockBehaviour.Properties? ->
        LodefocusBlock(properties!!)
    }
        .initialProperties { Blocks.GLASS }
        .transform(axeOrPickaxe())
        .properties { it.noOcclusion() ; it.lightLevel{ _ -> 1 } ; it.isViewBlocking{ _, _, _ -> false } }
        .addLayer { Supplier { RenderType.cutout() } }
        .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
        .tag(ClockworkTags.AllBlockTags.SENSOR_LENS.tag)
        .item()
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .build()
        .register()

    @JvmField
    val IMPACT_SENSOR: BlockEntry<ImpactSensorBlock> =
        REGISTRATE.block("impact_sensor") { properties: BlockBehaviour.Properties? ->
            ImpactSensorBlock(properties!!)
        }
            .initialProperties { SharedProperties.stone() }
            .transform(axeOrPickaxe())
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutout() } }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .item()
            .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val DIZZITRON: BlockEntry<DizzitronBlock> = REGISTRATE.block("dizzitron", ::DizzitronBlock)
        .initialProperties { SharedProperties.stone() }
        .transform(axeOrPickaxe())
        .properties { it.noOcclusion() }
        .addLayer { Supplier { RenderType.cutout() } }
        .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
        .item()
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .build()
        .register()

    @JvmField
    val GYRO: BlockEntry<GyroBlock> = REGISTRATE.block("gyro") { properties: BlockBehaviour.Properties? ->
        GyroBlock(properties!!)
    }
        .initialProperties { SharedProperties.stone() }
        .properties {
            it.noOcclusion()
        }
        .transform(ClockworkStress.setImpact(16.0))
        .transform(axeOrPickaxe())
        .addLayer { Supplier { RenderType.cutout() } }
        .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
        .item()
        .tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO)
        // I have no idea why the item model is still fucked when the block model is working
        .model(AssetLookup.customBlockItemModel("gyro"))
        .build()
        .register()

    @JvmField
    val REACTIONWHEEL: BlockEntry<ReactionWheelBlock> = REGISTRATE.block(
        "reactionwheel"
    ) { properties: BlockBehaviour.Properties? ->
        ReactionWheelBlock(
            properties!!
        )
    }
        .initialProperties { SharedProperties.stone() }
        .transform(ClockworkStress.setImpact(4.0))
        .transform(axeOrPickaxe())
        .addLayer { Supplier { RenderType.cutout() } }
        .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
        .item()
        .tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO)
        .model(AssetLookup.customBlockItemModel("reactionwheel"))
        .build()
        .register()

    @JvmField
    val REDSTONE_RESISTOR: BlockEntry<RedstoneResistorBlock> =
        REGISTRATE.block("redstone_resistor") { properties: BlockBehaviour.Properties? ->
            RedstoneResistorBlock(properties!!)
        }
            .initialProperties { SharedProperties.stone() }
            .properties {
                it.noOcclusion()
            }
            .transform(
                ClockworkStress.setNoImpact()
            )
            .transform(
                axeOrPickaxe()
            )
            .addLayer { Supplier { RenderType.cutoutMipped() } }
            .item()
            .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .transform(
                customItemModel(
                    "redstone_resistor",
                    "item"
                )
            )
            .register()

    @JvmField
    val PLOTTING_TABLE: BlockEntry<PlottingTableBlock> = REGISTRATE.block("plotting_table", ::PlottingTableBlock)
        .initialProperties(AllBlocks.BRASS_CASING)
        .properties { it.noOcclusion().isRedstoneConductor { _, _, _ -> false } }
        .addLayer { Supplier { RenderType.cutout() } }
        .transform(axeOrPickaxe())
        .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
        .blockstate { _: DataGenContext<Block?, PlottingTableBlock>, _: RegistrateBlockstateProvider -> }
        .item()
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .model(AssetLookup.customBlockItemModel("plotting_table", "block"))
        .build()
        .register()

    @JvmField
    val COMBOBULATOR: BlockEntry<CombobulatorBlock> = REGISTRATE.block("combobulator", ::CombobulatorBlock)
        .initialProperties(AllBlocks.BRASS_CASING)
        .properties { it.noOcclusion().isRedstoneConductor { _, _, _ -> false } }
        .transform(axeOrPickaxe())
        .transform(displaySource(ClockworkDisplaySources.COMBOBULATOR))
        .blockstate { _: DataGenContext<Block?, CombobulatorBlock>, _: RegistrateBlockstateProvider -> }
        .item()
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .model(AssetLookup.customBlockItemModel("combobulator", "block"))
        .build()
        .register()

    @JvmField
    val THINKABLE_RELAY: BlockEntry<ThinkableRelayBlock> = REGISTRATE.block("thinkable_relay", ::ThinkableRelayBlock)
        .initialProperties(AllBlocks.BRASS_CASING)
        .properties { it.noOcclusion().isRedstoneConductor { _, _, _ -> false } }
        .transform(axeOrPickaxe())
        .blockstate { _: DataGenContext<Block?, ThinkableRelayBlock>, _: RegistrateBlockstateProvider -> }
        .item()
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .model(AssetLookup.customBlockItemModel("combobulator", "relay"))
        .build()
        .register()

    @JvmField
    val COMMAND_SEAT: BlockEntry<SequencedSeatBlock> =
        REGISTRATE.block("command_seat") { properties: BlockBehaviour.Properties? ->
            SequencedSeatBlock(properties!!)
        }
            .properties {
                it.noOcclusion()
            }
            .transform(axeOrPickaxe())
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .item()
            //.tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .transform(customItemModel("command_seat", "item"))
            .register()

    @JvmField
    val WING: BlockEntry<WingBlock> = REGISTRATE.block("wing") { properties: BlockBehaviour.Properties? ->
        WingBlock(properties)
    }
        .transform(axeOrPickaxe())
        .addLayer { Supplier { RenderType.cutoutMipped() } }
        .tag(AllTags.AllBlockTags.FAN_TRANSPARENT.tag)
        .item { block: WingBlock?, properties: Item.Properties? ->
            DyedWingBlockItem(block, properties)
        }
        .tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO)
        .transform(ClockworkRegistrate.customRenderedBlockItem { Supplier { WingBlockItemRenderer(
            ClockworkPartials.WING_FRAME_ITEM) } })
        .register()

    @JvmField
    val FLAP: BlockEntry<FlapBlock> = REGISTRATE.block("flap") { properties: BlockBehaviour.Properties? ->
        FlapBlock(properties)
    }
        .transform(axeOrPickaxe())
        .addLayer { Supplier { RenderType.cutoutMipped() } }
        .tag(AllTags.AllBlockTags.FAN_TRANSPARENT.tag)
        .item { block: FlapBlock?, properties: Item.Properties? ->
            DyedWingBlockItem(
                block,
                properties
            )
        }
        .tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO)
        .transform(ClockworkRegistrate.customRenderedBlockItem { Supplier { WingBlockItemRenderer(
            ClockworkPartials.FLAP_FRAME_ITEM) } })
        .register()

    @JvmField
    val PHYS_BEARING: BlockEntry<PhysBearingBlock> =
        REGISTRATE.block("phys_bearing") { properties: BlockBehaviour.Properties? ->
            PhysBearingBlock(properties!!)
        }
            .initialProperties { SharedProperties.stone() }
            .transform(axeOrPickaxe())
            .transform(displaySource(ClockworkDisplaySources.PHYS_BEARING))
            .properties {
                it.noOcclusion()
                it.lightLevel { state: BlockState? -> PhysBearingBlock.getLight(state) }
            }
            .addLayer { Supplier { RenderType.cutout() } }
            .blockstate { c: DataGenContext<Block?, PhysBearingBlock>, p: RegistrateBlockstateProvider ->
                p.directionalBlock(c.entry, AssetLookup.partialBaseModel(c, p))
            }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .item()
            .tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO)
            .model(AssetLookup.customBlockItemModel("phys_bearing"))
            .build()
            .register()


    @JvmField
    val PHYS_GANTRY: BlockEntry<PhysicalGantryBlock> =
        REGISTRATE.block("phys_gantry", ::PhysicalGantryBlock)
            .initialProperties(AllBlocks.GANTRY_CARRIAGE)
            .properties { it.noOcclusion() }
            .transform(axeOrPickaxe())
            .addLayer { Supplier { RenderType.cutout() } }
            .item()
            .tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val PHYS_PISTON: BlockEntry<PhysicalPistonBlock> =
        REGISTRATE.block("phys_piston", ::PhysicalPistonBlock)
            .initialProperties(AllBlocks.MECHANICAL_PISTON)
            .properties { it.noOcclusion() }
            .transform(axeOrPickaxe())
            .addLayer { Supplier { RenderType.cutout() } }
            .item()
            .tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val PHYS_PISTON_HEAD: BlockEntry<MechanicalPistonHeadBlock> =
        REGISTRATE.block("phys_piston_head", ::MechanicalPistonHeadBlock)
            .initialProperties(AllBlocks.MECHANICAL_PISTON_HEAD)
            .properties { it.noLootTable() }
            .transform(axeOrPickaxe())
            .addLayer { Supplier { RenderType.cutout() } }
            .register()

    @JvmField
    val PHYSICS_INFUSER: BlockEntry<PhysicsInfuserBlock> =
        REGISTRATE.block("physics_infuser") { properties: BlockBehaviour.Properties? ->
            PhysicsInfuserBlock(properties!!)
        }
            .initialProperties { SharedProperties.stone() }
            .transform(axeOrPickaxe())
            .addLayer { Supplier { RenderType.translucent() } }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .item()
            .tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO)
            .transform(customItemModel("physics_infuser", "item"))
            .register()

    @JvmField
    val DUCT: BlockEntry<DuctBlock> = REGISTRATE.block(
        "duct"
    ) { properties: BlockBehaviour.Properties? ->
        DuctBlock(
            properties!!
        )
    }
        .initialProperties { SharedProperties.netheriteMetal() }
        .onRegister(CreateRegistrate.blockModel {
            NonNullFunction<BakedModel?, BakedModel> { template: BakedModel? ->
                PipeAttachmentModel(
                    template,
                    false
                )
            }
        })
        .item()
        .tab(ClockworkMod.GAS_CREATIVE_TABINFO)
        .transform(customItemModel())
        .transform(displaySource(ClockworkDisplaySources.KNODE))
        .register()

    @JvmField
    val COAL_BURNER: BlockEntry<CoalBurnerBlock> = REGISTRATE.block(
        "coal_burner"
    ) { properties: BlockBehaviour.Properties? ->
        CoalBurnerBlock(
            properties!!
        )
    }
        .initialProperties { SharedProperties.netheriteMetal() }
        .addLayer { Supplier { RenderType.cutout() } }
        .transform(displaySource(ClockworkDisplaySources.KNODE))
        .properties { it.noOcclusion() }
        .item()
        .tab(ClockworkMod.GAS_CREATIVE_TABINFO)
        .build()
        .register()




    @JvmField
    val DUCT_TANK: BlockEntry<DuctTankBlock> = REGISTRATE.block(
        "duct_tank"
    ) { properties: BlockBehaviour.Properties? ->
        DuctTankBlock(
            properties!!
        )
    }
        .initialProperties { SharedProperties.netheriteMetal() }
        .addLayer { Supplier { RenderType.cutout() } }
        .properties { it.noOcclusion() }
        .transform(displaySource(ClockworkDisplaySources.KNODE))
        //.onRegister(connectedTextures { DuctTankCTBehaviour(ClockworkSpriteShifts.DUCT_TANK, ClockworkSpriteShifts.DUCT_TANK_TOP, AllSpriteShifts.FLUID_TANK_INNER) })
        .onRegister(ClockworkRegistrate.blockModel { NonNullFunction<BakedModel, BakedModel> { originalModel: BakedModel -> PlatformUtils.createDuctTankModel(originalModel) } })
        .item(::DuctTankItem)
        .tab(ClockworkMod.GAS_CREATIVE_TABINFO)
        .build()
        .register()

    @JvmField
    val AIR_COMPRESSOR: BlockEntry<AirCompressorBlock> = REGISTRATE.block(
        "air_compressor"
    ) { properties: BlockBehaviour.Properties? ->
        AirCompressorBlock(
            properties!!
        )
    }
        .initialProperties { SharedProperties.netheriteMetal() }
        .addLayer { Supplier { RenderType.cutout() } }
        .onRegister { block: AirCompressorBlock ->
            BlockStressValues.IMPACTS.register(block, DoubleSupplier { 4.0 })
        }
        .transform(displaySource(ClockworkDisplaySources.KNODE))
        .properties { it.noOcclusion() }
        .item()
        .tab(ClockworkMod.GAS_CREATIVE_TABINFO)
        .build()
        .register()

    @JvmField
    val AIR_INTAKE: BlockEntry<AirIntakeBlock> =
        REGISTRATE.block("air_intake") { p: BlockBehaviour.Properties -> AirIntakeBlock(p) }
            .initialProperties { SharedProperties.netheriteMetal() }
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutoutMipped() } }
            .transform(displaySource(ClockworkDisplaySources.KNODE))
            .item().tab(ClockworkMod.GAS_CREATIVE_TABINFO).build().register()

    @JvmField
    val PUMP_DUCT: BlockEntry<PumpDuctBlock> = REGISTRATE.block(
        "pump_duct"
    ) { properties: BlockBehaviour.Properties? ->
        PumpDuctBlock(
            properties!!
        )
    }
        .initialProperties { SharedProperties.netheriteMetal() }
        .addLayer { Supplier { RenderType.cutoutMipped() } }
        .properties { it.noOcclusion() }
        .item()
        .tab(ClockworkMod.GAS_CREATIVE_TABINFO)
        .model(AssetLookup.customBlockItemModel("pump", "item"))
        .transform(customItemModel())
        .transform(ClockworkStress.setImpact(4.0))
        .register()

    @JvmField
    val SMART_GAS_PUMP = REGISTRATE.block("smart_gas_pump") { p: BlockBehaviour.Properties ->
        PumpDuctBlock(p, PumpDuctBlock.Mode.SMART)
    }.initialProperties { SharedProperties.netheriteMetal() }
        .properties { it.noOcclusion() }
        .addLayer { Supplier { RenderType.cutoutMipped() } }
        .transform(ClockworkStress.setImpact(16.0))
        .transform(displaySource(ClockworkDisplaySources.KNODE))
        .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
        .item().tab(ClockworkMod.GAS_CREATIVE_TABINFO).build().register()

    @JvmField
    val SMART_VALVE: BlockEntry<GasProcessorBlock<SmartValveBlockEntity>> = REGISTRATE.block("smart_valve") { p: BlockBehaviour.Properties ->
        GasProcessorBlock(p, SmartValveBlockEntity::class.java) { ClockworkBlockEntities.SMART_VALVE.get() }
    }.initialProperties { SharedProperties.netheriteMetal() }
        .properties { it.noOcclusion() }
        .addLayer { Supplier { RenderType.cutoutMipped() } }
        .transform(displaySource(ClockworkDisplaySources.KNODE))
        .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
        .item().tab(ClockworkMod.GAS_CREATIVE_TABINFO).build().register()

    @JvmField
    val OZONITE_GENERATOR = REGISTRATE.block("ozonite_generator") { p: BlockBehaviour.Properties ->
        PumpDuctBlock(p, PumpDuctBlock.Mode.OZONITE)
    }.initialProperties { SharedProperties.netheriteMetal() }
        .properties { it.noOcclusion() }
        .addLayer { Supplier { RenderType.cutoutMipped() } }
        .transform(ClockworkStress.setImpact(8.0))
        .transform(displaySource(ClockworkDisplaySources.KNODE))
        .item().tab(ClockworkMod.GAS_CREATIVE_TABINFO).build().register()

    @JvmField
    val GAS_COMBUSTOR: BlockEntry<GasCombustorBlock> = REGISTRATE.block("gas_combustor") { p: BlockBehaviour.Properties ->
        GasCombustorBlock(p)
    }.initialProperties { SharedProperties.netheriteMetal() }
        .properties { it.noOcclusion() }
        .addLayer { Supplier { RenderType.cutoutMipped() } }
        .transform(displaySource(ClockworkDisplaySources.KNODE))
        .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
        .item().tab(ClockworkMod.GAS_CREATIVE_TABINFO).build().register()

    @JvmField
    val REDSTONE_DUCT: BlockEntry<RedstoneDuctBlock> = REGISTRATE.block(
        "redstone_duct"
    ) { properties: BlockBehaviour.Properties? ->
        RedstoneDuctBlock(
            properties!!
        )
    }
        .initialProperties { SharedProperties.netheriteMetal() }
        .addLayer { Supplier { RenderType.cutoutMipped() } }
        .properties { it.noOcclusion() }
        .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
//        .blockstate { c: DataGenContext<Block?, RedstoneDuctBlock>, p: RegistrateBlockstateProvider ->
//            BlockStateGen.axisBlock(c, p, { AssetLookup.partialBaseModel(c, p, "redstone_duct") })
//        }
        .item()
        .tab(ClockworkMod.GAS_CREATIVE_TABINFO)
        .model(AssetLookup.customBlockItemModel("redstone_duct", "block"))
        .transform(customItemModel())
        .transform(ClockworkStress.setImpact(4.0))
        .register()

    @JvmField
    val VALVE_DUCT: BlockEntry<ValveDuctBlock> =
        REGISTRATE.block("valve_duct") { properties: BlockBehaviour.Properties? ->
            ValveDuctBlock(properties!!)
        }
            .initialProperties { SharedProperties.netheriteMetal() }
            .transform(axeOrPickaxe())
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutout() } }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .item()
            .tab(ClockworkMod.GAS_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val GAS_NOZZLE: BlockEntry<GasNozzleBlock> =
        REGISTRATE.block("gas_nozzle") { properties: BlockBehaviour.Properties? ->
            GasNozzleBlock(properties!!)
        }
            .initialProperties { Blocks.IRON_BLOCK }
            .transform(axeOrPickaxe())
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutout() } }
            .properties { it.noOcclusion() }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .transform(displaySource(ClockworkDisplaySources.GAS_NOZZLE))
            .item()
            .tab(ClockworkMod.GAS_CREATIVE_TABINFO)
            .model(AssetLookup.customBlockItemModel("gas_nozzle"))
            .build()
            .register()

    @JvmField
    val BLIMP_PORT: BlockEntry<BlimpPortBlock> =
        REGISTRATE.block("blimp_port") { properties: BlockBehaviour.Properties? ->
            BlimpPortBlock(properties!!)
        }
            .initialProperties { SharedProperties.netheriteMetal() }
            .transform(axeOrPickaxe())
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutout() } }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .transform(displaySource(ClockworkDisplaySources.BLIMP_PORT))
            .item()
            .tab(ClockworkMod.GAS_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val STEAM_GENERATOR: BlockEntry<SteamGeneratorBlock> =
        REGISTRATE.block("steam_generator") { properties: BlockBehaviour.Properties? ->
            SteamGeneratorBlock(properties!!)
        }
            .initialProperties { Blocks.IRON_BLOCK }
            .transform(axeOrPickaxe())
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutout() } }
            .properties { it.noOcclusion() }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .transform(displaySource(ClockworkDisplaySources.KNODE))
            .item()
            .tab(ClockworkMod.GAS_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val GAS_ENGINE: BlockEntry<GasEngineBlock> =
        REGISTRATE.block("gas_engine") { properties: BlockBehaviour.Properties? ->
            GasEngineBlock(properties!!)
        }
            .initialProperties { Blocks.IRON_BLOCK }
            .transform(axeOrPickaxe())
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutout() } }
            .properties { it.noOcclusion() }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .transform(displaySource(ClockworkDisplaySources.KNODE))
            .item()
            .tab(ClockworkMod.GAS_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val STERLING_ENGINE: BlockEntry<SterlingEngineBlock> =
        REGISTRATE.block("sterling_engine") { properties: BlockBehaviour.Properties? ->
            SterlingEngineBlock(properties!!)
        }
            .initialProperties { Blocks.IRON_BLOCK }
            .transform(axeOrPickaxe())
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutout() } }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .transform(displaySource(ClockworkDisplaySources.KNODE))
            .onRegister { block: SterlingEngineBlock ->
                BlockStressValues.CAPACITIES.register(
                    block,
                    DoubleSupplier { ClockworkConfig.SERVER.gasEngine.sterlingEngineStressCapacity }
                )
            }
            .onRegister(BlockStressValues.setGeneratorSpeed(64, true))
            .item()
            .tab(ClockworkMod.GAS_CREATIVE_TABINFO)
            .model(AssetLookup.customBlockItemModel("sterling_engine", "block"))
            .build()
            .register()

    @JvmField
    val GAS_CRAFTER: BlockEntry<GasCrafterBlock> =
        REGISTRATE.block("gas_crafter") { properties: BlockBehaviour.Properties? ->
            GasCrafterBlock(properties!!)
        }
            .initialProperties { Blocks.IRON_BLOCK }
            .transform(axeOrPickaxe())
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutout() } }
            .properties { it.noOcclusion() }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .transform(displaySource(ClockworkDisplaySources.KNODE))
            .item()
            .tab(ClockworkMod.GAS_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val EXHAUST: BlockEntry<ExhaustBlock> =
        REGISTRATE.block("exhaust") { properties: BlockBehaviour.Properties? ->
            ExhaustBlock(properties!!)
        }
            .initialProperties { Blocks.IRON_BLOCK }
            .transform(axeOrPickaxe())
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutout() } }
            .properties { it.noOcclusion() }
            .transform(displaySource(ClockworkDisplaySources.KNODE))
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .item()
            .tab(ClockworkMod.GAS_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val GAS_HEATER: BlockEntry<GasHeaterBlock> =
        REGISTRATE.block("gas_heater") { properties: BlockBehaviour.Properties? ->
            GasHeaterBlock(properties!!)
        }
            .initialProperties { Blocks.IRON_BLOCK }
            .transform(axeOrPickaxe())
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutout() } }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .transform(displaySource(ClockworkDisplaySources.KNODE))
            .item()
            .tab(ClockworkMod.GAS_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val RADIATOR: BlockEntry<RadiatorBlock> =
        REGISTRATE.block("radiator") { properties: BlockBehaviour.Properties? ->
            RadiatorBlock(properties!!)
        }
            .initialProperties { Blocks.IRON_BLOCK }
            .transform(axeOrPickaxe())
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutout() } }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .transform(displaySource(ClockworkDisplaySources.KNODE))
            .item()
            .tab(ClockworkMod.GAS_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val HEAT_EXCHANGER: BlockEntry<HeatExchangerBlock> =
        REGISTRATE.block("heat_exchanger") { properties: BlockBehaviour.Properties? ->
            HeatExchangerBlock(properties!!)
        }
            .initialProperties { Blocks.IRON_BLOCK }
            .transform(axeOrPickaxe())
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutout() } }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .transform(displaySource(ClockworkDisplaySources.KNODE))
            .item()
            .tab(ClockworkMod.GAS_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val GAS_THRUSTER: BlockEntry<GasThrusterBlock> =
        REGISTRATE.block("gas_thruster") { properties: BlockBehaviour.Properties? ->
            GasThrusterBlock(properties!!)
        }
            .initialProperties { Blocks.IRON_BLOCK }
            .transform(axeOrPickaxe())
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutout() } }
            .properties { it.noOcclusion() }
            .transform(displaySource(ClockworkDisplaySources.KNODE))
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .item()
            .tab(ClockworkMod.GAS_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val HANDBRAKE = REGISTRATE.block("handbrake") { p: BlockBehaviour.Properties -> HandbrakeBlock(p) }
        .initialProperties { SharedProperties.softMetal() }.transform(axeOrPickaxe())
        .properties { it.noOcclusion() }
        .item(::DrivingControlItem).tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO).build().register()

    @JvmField
    val THROTTLE_LEVER = REGISTRATE.block("throttle_lever") { p: BlockBehaviour.Properties -> ThrottleLeverBlock(p) }
        .initialProperties { SharedProperties.softMetal() }.transform(axeOrPickaxe())
        .properties { it.noOcclusion() }
        .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
        .item(::DrivingControlItem).tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO).build().register()

    @JvmField
    val STEERING_WHEEL = REGISTRATE.block("steering_wheel") { p: BlockBehaviour.Properties -> SteeringWheelBlock(p) }
        .initialProperties { SharedProperties.softMetal() }.transform(axeOrPickaxe())
        .properties { it.noOcclusion() }.addLayer { Supplier { RenderType.cutout() } }
        .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
        .item(::DrivingControlItem).tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO).build().register()

    @JvmField
    val WHEEL_HUB = REGISTRATE.block("wheel_hub") { p: BlockBehaviour.Properties -> WheelHubBlock(p) }
        .initialProperties { SharedProperties.softMetal() }.transform(axeOrPickaxe())
        .properties { it.noOcclusion() }.addLayer { Supplier { RenderType.cutout() } }
        .item().tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO).build().register()

    @JvmField
    val HINGE = REGISTRATE.block("hinge") { p: BlockBehaviour.Properties ->
        HingeBlock(p, false)
    }.initialProperties { SharedProperties.softMetal() }
        .transform(axeOrPickaxe()).properties { it.noOcclusion() }
        .addLayer { Supplier { RenderType.cutout() } }
        .item().tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO).build().register()

    @JvmField
    val HINGE_ATTACHMENT = REGISTRATE.block("hinge_attachment") { p: BlockBehaviour.Properties ->
        HingeAttachmentBlock(p)
    }.initialProperties { SharedProperties.softMetal() }
        .transform(axeOrPickaxe()).properties { it.noOcclusion().forceSolidOff() }
        .addLayer { Supplier { RenderType.cutout() } }
        .register()

    @JvmField
    val MAGNET = REGISTRATE.block("magnet") { p: BlockBehaviour.Properties -> MagnetBlock(p, false) }
        .initialProperties { SharedProperties.softMetal() }.transform(axeOrPickaxe())
        .item().tab(ClockworkMod.BASE_CREATIVE_TABINFO).build().register()

    @JvmField
    val ELECTROMAGNET = REGISTRATE.block("electromagnet") { p: BlockBehaviour.Properties -> MagnetBlock(p, true) }
        .initialProperties { SharedProperties.softMetal() }.transform(axeOrPickaxe())
        .item().tab(ClockworkMod.BASE_CREATIVE_TABINFO).build().register()

    @JvmField
    val CLAMPOTRON = REGISTRATE.block("clampotron") { p: BlockBehaviour.Properties ->
        ClampotronBlock(p)
    }.initialProperties { SharedProperties.softMetal() }
        .transform(axeOrPickaxe()).properties { it.noOcclusion() }
        .addLayer { Supplier { RenderType.cutout() } }
        .item().tab(ClockworkMod.BASE_CREATIVE_TABINFO).build().register()

    @JvmField
    val HARPOON = REGISTRATE.block("harpoon_launcher") { p: BlockBehaviour.Properties ->
        HarpoonBlock(p)
    }.initialProperties { SharedProperties.softMetal() }
        .transform(axeOrPickaxe()).properties { it.noOcclusion() }
        .addLayer { Supplier { RenderType.cutout() } }
        .item().tab(ClockworkMod.BASE_CREATIVE_TABINFO).build().register()

    @JvmField
    val SIPHON_HARPOON = REGISTRATE.block("siphon_harpoon", ::SiphonHarpoonBlock)
        .initialProperties { SharedProperties.softMetal() }
        .transform(axeOrPickaxe()).properties { it.noOcclusion() }
        .addLayer { Supplier { RenderType.cutout() } }
        .item().tab(ClockworkMod.GAS_CREATIVE_TABINFO).build().register()

    @JvmField
    val ROPE_WINCH = REGISTRATE.block("rope_winch") { p: BlockBehaviour.Properties ->
        RopeWinchBlock(p)
    }.initialProperties { SharedProperties.softMetal() }
        .transform(axeOrPickaxe()).properties { it.noOcclusion() }
        .addLayer { Supplier { RenderType.cutout() } }
        .item().tab(ClockworkMod.BASE_CREATIVE_TABINFO).build().register()

    @JvmField
    val GRIP_PAD = REGISTRATE.block("grip_pad") { p: BlockBehaviour.Properties ->
        GripPadBlock(p)
    }.initialProperties { SharedProperties.softMetal() }
        .transform(axeOrPickaxe()).properties { it.noOcclusion() }
        .addLayer { Supplier { RenderType.cutout() } }
        .item().tab(ClockworkMod.BASE_CREATIVE_TABINFO).build().register()

    @JvmField
    val EXTENDON: BlockEntry<ExtendonBlock> =
        REGISTRATE.block("extendon") { properties: BlockBehaviour.Properties? ->
            ExtendonBlock(properties!!)
        }
            .initialProperties { SharedProperties.netheriteMetal() }
            .transform(axeOrPickaxe())
            .properties { it.noOcclusion() }
            .transform(displaySource(ClockworkDisplaySources.KNODE))
            .addLayer { Supplier { RenderType.cutout() } }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .item()
            .tab(ClockworkMod.GAS_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val HOSE_PORT: BlockEntry<HosePortBlock> =
        REGISTRATE.block("hose_port") { properties: BlockBehaviour.Properties? ->
            HosePortBlock(properties!!)
        }
            .initialProperties { SharedProperties.netheriteMetal() }
            .transform(axeOrPickaxe())
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutout() } }
            .transform(displaySource(ClockworkDisplaySources.KNODE))
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .item()
            //.tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .build()
            .register()


    @JvmField
    val GAS_BACKTANK: BlockEntry<GasBacktankBlock> =
        REGISTRATE.block("gas_backtank") { properties: BlockBehaviour.Properties? ->
            GasBacktankBlock(properties!!)
        }
            .initialProperties { SharedProperties.softMetal() }
            .transform(axeOrPickaxe())
            .properties { it.noOcclusion() }
            .transform(displaySource(ClockworkDisplaySources.KNODE))
            .addLayer { Supplier { RenderType.cutout() } }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .register()

    @JvmField
    val CREATIVE_GENERATOR: BlockEntry<CreativeGeneratorBlock> = REGISTRATE.block(
        "creative_gas_generator"
    ) { properties: BlockBehaviour.Properties? ->
        CreativeGeneratorBlock(
            properties!!
        )
    }
        .initialProperties { SharedProperties.netheriteMetal() }
        .addLayer { Supplier { RenderType.cutout() } }
        .properties { it.noOcclusion() }
        .transform(displaySource(ClockworkDisplaySources.KNODE))
        .item()
        .tab(ClockworkMod.GAS_CREATIVE_TABINFO)
        .build()
        .register()

    @JvmField
    val GOO_BLOCK = REGISTRATE.block("goo_block") { properties: BlockBehaviour.Properties? ->
        GooBlock(
            properties!!
        )
    }
        .initialProperties { Blocks.SLIME_BLOCK }
        .addLayer { Supplier { RenderType.translucent() } }
        .item()
        .tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO)
        .build()
        .register()

    @JvmField
    val SLICKER = REGISTRATE.block(
        "slicker"
    ) { properties: BlockBehaviour.Properties? ->
        SlickerBlock(
            properties!!
        )
    }
        .initialProperties { SharedProperties.softMetal() }
        .addLayer { Supplier { RenderType.translucent() } }
        .item()
        //.tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO)
        .transform(customItemModel())
        .register()

    @JvmField
    val WANDERLITE_DEEPSLATE_ORE = REGISTRATE.block(
        "wanderlite_deepslate_ore"
    ) { properties: BlockBehaviour.Properties? ->
        WanderliteOreBlock(
            properties!!
        )
    }
        .initialProperties { SharedProperties.netheriteMetal() }
        .item()
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .build()
        .register()

    @JvmField
    val WANDERLITE_END_ORE = REGISTRATE.block(
        "wanderlite_end_ore"
    ) { properties: BlockBehaviour.Properties? ->
        WanderliteOreBlock(
            properties!!
        )
    }
        .initialProperties { SharedProperties.netheriteMetal() }
        .item()
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .build()
        .register()

    @JvmField
    val WANDERLITE_NYX_ORE = REGISTRATE.block(
        "wanderlite_nyx_ore"
    ) { properties: BlockBehaviour.Properties? ->
        WanderliteOreBlock(
            properties!!
        )
    }
        .initialProperties { SharedProperties.netheriteMetal() }
        .item()
        .properties {
            it.fireResistant()
        }
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .build()
        .register()

    @JvmField
    val NYX = REGISTRATE.block(
        "nyx"
    ) { properties: BlockBehaviour.Properties? ->
        Block(
            properties!!
        )
    }
        .initialProperties { SharedProperties.netheriteMetal() }
        .item()
        .properties {
            it.fireResistant()
        }
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .build()
        .register()

    @JvmField
    val COBBLED_NYX = REGISTRATE.block(
        "cobbled_nyx"
    ) { properties: BlockBehaviour.Properties? ->
        Block(
            properties!!
        )
    }
        .initialProperties { SharedProperties.netheriteMetal() }
        .item()
        .properties {
            it.fireResistant()
        }
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .build()
        .register()

    @JvmField
    val CHARGED_NYX = REGISTRATE.block(
        "charged_nyx"
    ) { properties: BlockBehaviour.Properties? ->
        Block(
            properties!!
        )
    }
        .initialProperties { SharedProperties.netheriteMetal() }
        .item()
        .properties {
            it.fireResistant()
        }
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .build()
        .register()

    @JvmField
    val WANDERLITE_SPIDER_CORE = REGISTRATE.block("wanderlite_spider_core", ::WanderliteSpiderCoreBlock)
        .properties { it.strength(3f, 6f).sound(SoundType.AMETHYST) }
        .register()

    @JvmField
    val WANDERLITE_BLOCK = REGISTRATE.block(
        "wanderlite_block"
    ) { properties: BlockBehaviour.Properties? ->
        GenericWanderliteBlock(
            properties!!
        )
    }
        .initialProperties { SharedProperties.netheriteMetal() }
        .item()
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .build()
        .register()

    @JvmField
    val CHISELED_WANDERLITE = REGISTRATE.block(
        "chiseled_wanderlite"
    ) { properties: BlockBehaviour.Properties? ->
        GenericWanderliteBlock(
            properties!!
        )
    }
        .initialProperties { SharedProperties.netheriteMetal() }
        .item()
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .build()
        .register()

    @JvmField
    val SMOOTH_WANDERLITE = REGISTRATE.block(
        "smooth_wanderlite"
    ) { properties: BlockBehaviour.Properties? ->
        GenericWanderliteBlock(
            properties!!
        )
    }
        .initialProperties { SharedProperties.netheriteMetal() }
        .item()
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .build()
        .register()

    @JvmField
    val SMOOTH_WANDERLITE_SLAB = REGISTRATE.block(
        "smooth_wanderlite_slab"
    ) { properties: BlockBehaviour.Properties? ->
        GenericWanderliteSlab(
            properties!!
        )
    }
        .initialProperties { SharedProperties.netheriteMetal() }
        .item()
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .build()
        .register()

    @JvmField
    val SMOOTH_WANDERLITE_STAIRS = REGISTRATE.block(
        "smooth_wanderlite_stairs"
    ) { properties: BlockBehaviour.Properties? ->
        GenericWanderliteStairs(
            properties!!
        )
    }
        .initialProperties { SharedProperties.netheriteMetal() }
        .item()
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .build()
        .register()

    @JvmField
    val WANDERLITE_BRICKS = REGISTRATE.block(
        "wanderlite_bricks"
    ) { properties: BlockBehaviour.Properties? ->
        GenericWanderliteBlock(
            properties!!
        )
    }
        .initialProperties { SharedProperties.netheriteMetal() }
        .item()
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .build()
        .register()

    @JvmField
    val WANDERGLASS = REGISTRATE.block(
        "wanderglass"
    ) { properties: BlockBehaviour.Properties? ->
        GlassWanderliteBlock(
            properties!!
        )
    }
        .initialProperties { SharedProperties.netheriteMetal() }
        .properties { it.noOcclusion() ; it.lightLevel{ _ -> 1 } ; it.isViewBlocking{ _, _, _ -> false } }
        .addLayer { Supplier { RenderType.cutout() } }
        .onRegister(connectedTextures {SimpleCTBehaviour(ClockworkSpriteShifts.WANDERGLASS) })
        .tag(ClockworkTags.AllBlockTags.SENSOR_LENS.tag)
        .item()
        .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .build()
        .register()

    @JvmField
    val BALLOON_CASING = REGISTRATE.block(
        "balloon_casing"
    ) { properties: BlockBehaviour.Properties? ->
        CasingBlock(
            properties!!
        )
    }.initialProperties { SharedProperties.wooden() }
        .transform(BuilderTransformersClockwork.casing { ClockworkSpriteShifts.BALLOON_CASING })

        .register()

    @JvmField
    val BALLOON_ENCASED_SHAFT = REGISTRATE.block(
        "balloon_encased_shaft"
    ) { properties: BlockBehaviour.Properties? ->
        ExtendedEncasedShaftBlock.balloon(
            properties!!,
        )
    }
        .initialProperties { SharedProperties.wooden() }
        .transform(axeOrPickaxe())
        .transform(BuilderTransformersClockwork.encasedShaft("balloon") { ClockworkSpriteShifts.BALLOON_CASING })
        .item()
        .build()
        .register()

    @JvmField
    val CLOCK: BlockEntry<ClockBlock> = REGISTRATE.block(
        "clock"
    ) { properties: BlockBehaviour.Properties? ->
        ClockBlock(
            properties!!
        )
    }
        .initialProperties { SharedProperties.wooden() }
        .addLayer { Supplier { RenderType.cutoutMipped() } }
        .item()
        //.tab(ClockworkMod.BASE_CREATIVE_TABINFO)
        .transform(customItemModel())
        .register()

    @JvmField
    val DELIVERY_CANNON: BlockEntry<DeliveryCannonBlock> =
        REGISTRATE.block("delivery_cannon") { properties: BlockBehaviour.Properties? ->
            DeliveryCannonBlock(properties!!)
        }
            .initialProperties { SharedProperties.wooden() }
            .transform(axeOrPickaxe())
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutout() } }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .item()
            .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val DELIVERY_CHUTE: BlockEntry<DeliveryChuteBlock> =
        REGISTRATE.block("delivery_chute") { properties: BlockBehaviour.Properties? ->
            DeliveryChuteBlock(properties!!)
        }
            .initialProperties { SharedProperties.wooden() }
            .transform(axeOrPickaxe())
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutout() } }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .item()
            .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val ASTEROID: BlockEntry<MeteorTestBlock> =
        REGISTRATE.block("asteroid_block") { properties: BlockBehaviour.Properties? ->
            MeteorTestBlock(properties!!)
        }
            .initialProperties { SharedProperties.wooden() }
            .transform(axeOrPickaxe())
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutout() } }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .item()
            .tab(CreativeModeTabs.OP_BLOCKS)
            .build()
            .register()

    @JvmField
    val UNIVERSAL_SHAFT: BlockEntry<UniversalShaftBlock> =
        REGISTRATE.block("universal_shaft") { properties: BlockBehaviour.Properties? ->
            UniversalShaftBlock(properties!!)
        }
            .initialProperties { SharedProperties.stone() }
            .transform(axeOrPickaxe())
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutout() } }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .item()
            .tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val SPINOFF_BEARING: BlockEntry<SpinoffBearingBlock> =
        REGISTRATE.block("spinoff_bearing") { properties: BlockBehaviour.Properties? ->
            SpinoffBearingBlock(properties!!)
        }
            .transform(axeOrPickaxe())
            //.transform(BuilderTransformersClockwork.bearing("propeller", "gearbox"))
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutout() } }
            .item()
            .tab(ClockworkMod.PHYSICAL_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val DEBUG_LIGHTNING_ARCER: BlockEntry<DebugLightningArcerBlock> =
        REGISTRATE.block("debug_lightning_arcer") { properties: BlockBehaviour.Properties? ->
            DebugLightningArcerBlock(properties!!)
        }
            .initialProperties { SharedProperties.stone() }
            .transform(axeOrPickaxe())
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutout() } }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .item()
            //.tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmField
    val SOLVER: BlockEntry<SolverBlock> =
        REGISTRATE.block("solver") { properties: BlockBehaviour.Properties? ->
            SolverBlock(properties!!)
        }
            .initialProperties { SharedProperties.netheriteMetal() }
            .transform(axeOrPickaxe())
            .properties { it.noOcclusion() }
            .addLayer { Supplier { RenderType.cutout() } }
            .tag(AllTags.AllBlockTags.SAFE_NBT.tag)
            .item()
            //.tab(ClockworkMod.BASE_CREATIVE_TABINFO)
            .build()
            .register()

    @JvmStatic
    fun register() {
        // This needs to be deferred because fabric idk
        LifecycleEvent.SETUP.register {
            EncasingRegistry.addVariant<ShaftBlock, ExtendedEncasedShaftBlock, Any>(
                AllBlocks.SHAFT.get(), BALLOON_ENCASED_SHAFT.get()
            )
        }
    }

}
