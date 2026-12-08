package org.valkyrienskies.clockwork

import org.valkyrienskies.clockwork.content.adventure.fauna.spider.WanderliteSpiderController
import org.valkyrienskies.clockwork.content.adventure.fauna.spider.WanderliteSpiderCoreBlock
import org.valkyrienskies.clockwork.content.curiosities.tools.gatemakyr.GatemakyrServer
import org.valkyrienskies.clockwork.content.physicalities.wheel.WheelContacts
import org.valkyrienskies.clockwork.content.physicalities.wheel.WheelSurface
import org.valkyrienskies.clockwork.content.curiosities.aeronaut.AeronautContactTelemetry
import org.valkyrienskies.clockwork.content.curiosities.aeronaut.AeronautShipReadout

import org.valkyrienskies.clockwork.content.curiosities.magnet.Magnetism
import org.valkyrienskies.clockwork.content.curiosities.clampotron.ClampotronController
import com.mojang.logging.LogUtils
import com.simibubi.create.AllBlocks
import com.simibubi.create.api.boiler.BoilerHeater
import com.simibubi.create.api.contraption.BlockMovementChecks
import com.simibubi.create.api.contraption.BlockMovementChecks.CheckResult
import com.simibubi.create.foundation.data.CreateRegistrate
import com.simibubi.create.foundation.item.ItemDescription
import com.simibubi.create.foundation.item.TooltipModifier
import dev.architectury.event.events.common.CommandRegistrationEvent
import dev.architectury.event.events.common.InteractionEvent
import dev.architectury.event.events.common.LifecycleEvent
import dev.architectury.event.events.common.PlayerEvent
import dev.architectury.event.events.common.TickEvent
import dev.architectury.platform.Platform
import dev.architectury.registry.CreativeTabRegistry
import dev.architectury.registry.registries.DeferredRegister
import dev.architectury.registry.registries.RegistrySupplier
import net.createmod.catnip.lang.FontHelper
import net.createmod.ponder.api.level.PonderLevel
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.item.CreativeModeTab
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.ComposterBlock
import org.slf4j.LoggerFactory
import org.valkyrienskies.clockwork.client.render.airpocket.AirpocketRenderer
import org.valkyrienskies.clockwork.content.contraptions.flap.dual_link.DualLinkHandler
import org.valkyrienskies.clockwork.content.contraptions.phys.bearing.PhysBearingBlockEntity
import org.valkyrienskies.clockwork.content.contraptions.phys.gimbal.GimbalBearingBlockEntity
import org.valkyrienskies.clockwork.content.contraptions.phys.gimbal.quad_link.QuadLinkHandler
import org.valkyrienskies.clockwork.content.contraptions.phys.hinge.HingeLinks
import org.valkyrienskies.clockwork.content.physicalities.steering.DrivingControlLinks
import org.valkyrienskies.clockwork.util.universal_joint.BlockAnchorLinks
import org.valkyrienskies.clockwork.content.contraptions.phys.linear.PhysicalLinearBlockEntity
import org.valkyrienskies.clockwork.content.contraptions.phys.linear.PhysicalPistonBlock
import org.valkyrienskies.clockwork.content.curiosities.grippad.GripPadController
import org.valkyrienskies.clockwork.content.curiosities.lubricant.LubricantData
import org.valkyrienskies.clockwork.content.curiosities.lubricant.LubricantItem
import org.valkyrienskies.clockwork.content.curiosities.meteor.MeteorShipAttachment
import org.valkyrienskies.clockwork.content.curiosities.meteor.MeteorShowerData
import org.valkyrienskies.clockwork.content.curiosities.harpoon.HarpoonProjectiles
import org.valkyrienskies.clockwork.content.curiosities.harpoon.HarpoonArmInteraction
import org.valkyrienskies.clockwork.content.logistics.gas.pump.OzoniteGeneratorArmInteraction
import org.valkyrienskies.clockwork.content.curiosities.meteor.MeteorStorm
import org.valkyrienskies.clockwork.content.curiosities.spring.SpringBendingController
import org.valkyrienskies.clockwork.content.events.CollisionSoundEffectHandler
import org.valkyrienskies.clockwork.content.physicalities.goo.GooBlockController
import org.valkyrienskies.clockwork.content.schematics.VdexBlueprintLibrary
import org.valkyrienskies.clockwork.content.schematics.VdexConstruction
import org.valkyrienskies.clockwork.content.curiosities.tools.gravitron.GravitronFrozenShip
import org.valkyrienskies.clockwork.content.curiosities.tools.wanderwand.WanderwandServer
import org.valkyrienskies.clockwork.content.kinetics.combobulator.CombobulatorNetwork
import org.valkyrienskies.clockwork.content.forces.*
import org.valkyrienskies.clockwork.content.forces.GravitronController
import org.valkyrienskies.clockwork.content.forces.contraption.BearingController
import org.valkyrienskies.clockwork.content.physicalities.gyro.GyroShipControl
import org.valkyrienskies.clockwork.integration.cc.GenericPeripheralsCommon
import org.valkyrienskies.clockwork.util.builder.ClockworkExpandedCreateRegistrate
import org.valkyrienskies.clockwork.util.gui.DuctStats
import org.valkyrienskies.core.api.VsBeta
import org.valkyrienskies.core.api.world.PhysLevel
import org.valkyrienskies.core.api.world.properties.DimensionId
import org.valkyrienskies.kelvin.KelvinMod
import org.valkyrienskies.kelvin.api.DuctNetwork
import org.valkyrienskies.kelvin.impl.DuctNetworkServer
import org.valkyrienskies.kelvin.impl.registry.GasTypeRegistry
import org.valkyrienskies.kelvin.util.INodeBlock
import org.valkyrienskies.kelvin.util.KelvinExtensions.toDuctNodePos
import org.valkyrienskies.mod.api.vsApi
import org.valkyrienskies.mod.common.assembly.VSAssemblyEvents
import org.valkyrienskies.mod.common.shipObjectWorld
import org.valkyrienskies.mod.common.vsCore
import java.util.concurrent.ConcurrentLinkedQueue


object ClockworkMod {
    const val MOD_ID = "vs_clockwork"

    // versioning
    const val BUILD_VERSION = 1
    const val NETWORK_VERSION = 3
    const val NETWORK_VERSION_STR = NETWORK_VERSION.toString()

    val NETWORK_CHANNEL: ResourceLocation = asResource("main")

    val REGISTRATE: CreateRegistrate = ClockworkExpandedCreateRegistrate.create(MOD_ID).setTooltipModifierFactory { item ->
        ItemDescription . Modifier (item, FontHelper.Palette.STANDARD_CREATE)
        .andThen(TooltipModifier.mapNull(DuctStats.create(item)))
    }
    val MIXIN_LOGGER = LoggerFactory.getLogger("ClockworkMixins")
    val LOGGER = LogUtils.getLogger()

    private val TAB_REGISTRY = DeferredRegister.create(MOD_ID, Registries.CREATIVE_MODE_TAB)

    val BASE_CREATIVE_TAB: RegistrySupplier<CreativeModeTab> = TAB_REGISTRY.register("clockwork_main") {
        CreativeTabRegistry.create(Component.translatable("itemGroup.vs_clockwork")) {
            ItemStack(ClockworkItems.WANDERWAND.asItem())
        }
    }

    val PHYSICAL_CREATIVE_TAB: RegistrySupplier<CreativeModeTab> = TAB_REGISTRY.register("clockwork_physicalities") {
        CreativeTabRegistry.create(Component.translatable("itemGroup.vs_clockwork.physicalities")) {
            ItemStack(ClockworkBlocks.PHYSICS_INFUSER.asItem())
        }
    }

    val GAS_CREATIVE_TAB: RegistrySupplier<CreativeModeTab> = TAB_REGISTRY.register("clockwork_gasses") {
        CreativeTabRegistry.create(Component.translatable("itemGroup.vs_clockwork.gasses")) {
            ItemStack(ClockworkBlocks.AIR_COMPRESSOR.get())
        }
    }

    val BASE_CREATIVE_TABINFO: ResourceKey<CreativeModeTab> = BASE_CREATIVE_TAB.key
    val PHYSICAL_CREATIVE_TABINFO: ResourceKey<CreativeModeTab> = PHYSICAL_CREATIVE_TAB.key
    val GAS_CREATIVE_TABINFO: ResourceKey<CreativeModeTab> = GAS_CREATIVE_TAB.key

    val physTickOnce = ConcurrentLinkedQueue<Pair<DimensionId, (PhysLevel, Double, () -> Unit) -> Unit>>()



    @OptIn(VsBeta::class)
    @JvmStatic
    fun init() {
        ClockworkPackets.init()
        CommandRegistrationEvent.EVENT.register { dispatcher, _, _ -> ClockworkCommands.register(dispatcher) }
        PlayerEvent.PLAYER_JOIN.register { player -> MeteorShowerData.get(player.serverLevel()).sync(player) }
        PlayerEvent.CHANGE_DIMENSION.register { player, _, _ -> MeteorShowerData.get(player.serverLevel()).sync(player) }
        LifecycleEvent.SERVER_STOPPED.register {
            AeronautShipReadout.clear()
            AeronautContactTelemetry.clear()
        }
        ClockworkTags.init()
        ClockworkRecipes.init()
        HarpoonArmInteraction.register()
        OzoniteGeneratorArmInteraction.register()
        TAB_REGISTRY.register()
        PhysicalPistonBlock.registerPhysicsShape()
        WheelSurface.registerPhysics()
        BlockMovementChecks.registerMovementAllowedCheck { _, world, pos ->
            when (val be = world.getBlockEntity(pos)) {
                is PhysBearingBlockEntity -> if (be.isRunning || be.partnerPos != null) CheckResult.FAIL else CheckResult.PASS
                is PhysicalLinearBlockEntity -> if (be.isAssembled) CheckResult.FAIL else CheckResult.PASS
                is GimbalBearingBlockEntity -> if (be.isRunning) CheckResult.FAIL else CheckResult.PASS
                else -> CheckResult.PASS
            }
        }

        vsCore.registerAttachment(PocketForcesController::class.java)
        vsCore.registerAttachment(WanderliteSpiderController::class.java) { useTransientSerializer() }
        vsCore.registerAttachment(WanderShipControl::class.java)
        //vsCore.registerAttachment(GasThrusterController::class.java)
        vsCore.registerAttachment(PropellerController::class.java)
        vsCore.registerAttachment(ReactionWheelController::class.java)
        vsCore.registerAttachment(EncasedFanController::class.java)
        vsCore.registerAttachment(GyroShipControl::class.java)
        vsCore.registerAttachment(SugarRocketController::class.java)
        vsCore.registerAttachment(GravitronController::class.java) { useTransientSerializer() }
        vsCore.registerAttachment(ClampotronController::class.java) { useTransientSerializer() }
        vsCore.registerAttachment(VdexConstruction::class.java) { useJacksonSerializer() }
        vsCore.registerAttachment(GravitronFrozenShip::class.java) {
            useJacksonSerializer()
        }
        vsCore.registerAttachment(BearingController::class.java) { useTransientSerializer() }
        vsCore.registerAttachment(BalloonController::class.java)
        vsCore.registerAttachment(MeteorShipAttachment::class.java)

        vsApi.shipLoadEvent.on { event -> val ship = event.ship;
            //TODO: UNCOMMENT WHEN POCKET FORCES IS FIXED
            //PocketForcesController.getOrCreate(ship)
            //DragController.getOrCreate(ship)
            WanderShipControl.getOrCreate(ship).onShipLoad()
            MeteorStorm.onShipLoad(ship)

            //TODO remove when attachment bug is fixed
//            GasThrusterController.getOrCreate(ship)
//            PropellerController.getOrCreate(ship)
//            ReactionWheelController.getOrCreate(ship)
//            EncasedFanController.getOrCreate(ship)
//            GyroShipControl.getOrCreate(ship)
//            GravitronController.getOrCreate(ship)
//            SugarRocketController.getOrCreate(ship)
//            BearingController.getOrCreate(ship)
        }

        ClockworkWorldgen.register()

        ClockworkDamageTypes.init()

        //Register gas types
        ClockworkGasses.init()

        LifecycleEvent.SERVER_STARTED.register {
            ClockworkAugmentations.registerComponentAvgAugmentation("heatEnergy", it.shipObjectWorld)
            ClockworkAugmentations.registerComponentAvgAugmentation("pressure", it.shipObjectWorld)
            for (gas in GasTypeRegistry.getGasTypes()) {
                ClockworkAugmentations.registerComponentAvgAugmentation("gas/${gas.resourceLocation}", it.shipObjectWorld)
            }
            //println("augments ${ClockworkAugmentations.componentAugmentKeys}")

            ClockworkAugmentations.registerComponentSumAugmentation("airupdated", it.shipObjectWorld)
            ClockworkAugmentations.registerSumAugmentation("sealed", it.shipObjectWorld)
        }

        LifecycleEvent.SERVER_STOPPED.register {
            Magnetism.clear()
            WheelContacts.clear()
            GripPadController.clear()
            GooBlockController.clear()
            HarpoonProjectiles.clear()
            GatemakyrServer.clear()
            MeteorStorm.clear()
            BalloonPocketGasEffects.clear()
            CombobulatorNetwork.clear()
        }

        LifecycleEvent.SERVER_LEVEL_UNLOAD.register {
            CombobulatorNetwork.clear(it)
        }

        TickEvent.SERVER_LEVEL_PRE.register {
            CombobulatorNetwork.tick(it)
        }

        TickEvent.SERVER_LEVEL_POST.register {
            GatemakyrServer.tick(it)
            Magnetism.tick(it)
            WheelContacts.tick(it)
            GooBlockController.tick(it)
            VdexBlueprintLibrary.tick(it)
            HingeLinks.get(it).tick(it)
            DrivingControlLinks.get(it).finishRemovals()
            BlockAnchorLinks.get(it).tick(it)
            LubricantData.get(it).tick(it)
            WanderwandServer.tick(it)
            for (ship in it.shipObjectWorld.loadedShips) {
                ship.getAttachment(WanderShipControl::class.java)?.reconcileBlocks(it, ship)
                VdexConstruction.tick(it, ship)
                GravitronFrozenShip.tick(it, ship)
                //TODO: UNCOMMENT WHEN POCKET FORCES IS FIXED
                //ship.getAttachment(PocketForcesController::class.java)?.gameTick(it, ship.id)
                ship.getAttachment(BalloonController::class.java)?.gameTick(it, ship)
            }
            BalloonPocketGasEffects.tick(it)

            if (ClockworkConfig.CLIENT.debug.debugRender) AirpocketRenderer.tick(it)
            CollisionSoundEffectHandler.tick(it)
            MeteorStorm.tick(it)
            HarpoonProjectiles.tick(it)

        }

        InteractionEvent.RIGHT_CLICK_BLOCK.register(WanderliteSpiderCoreBlock::guardFace)
        InteractionEvent.RIGHT_CLICK_BLOCK.register(InteractionEvent.RightClickBlock { player, hand, pos, face ->
            LubricantItem.interact(player, hand, pos, face)
        })
        InteractionEvent.RIGHT_CLICK_BLOCK.register(InteractionEvent.RightClickBlock { player, hand, pos, face ->
            DualLinkHandler.handler(player, hand, pos, face)
        })
        InteractionEvent.RIGHT_CLICK_BLOCK.register(InteractionEvent.RightClickBlock { player, hand, pos, face ->
            QuadLinkHandler.handler(player, hand, pos, face)
        })

        vsApi.collisionStartEvent.on(CollisionSoundEffectHandler::onCollide)
        vsApi.collisionStartEvent.on(GooBlockController::onCollision)
        vsApi.collisionStartEvent.on(MeteorStorm::onCollision)

        VSAssemblyEvents.beforeCopy.on { event ->
            val movedNodes = event.blockPositions.filter { pos ->
                val block = event.level.getBlockState(pos).block
                block is INodeBlock || block is ComposterBlock
            }
            if (movedNodes.isNotEmpty()) {
                event.tempData["ClockworkKelvinNodes"] = CompoundTag().apply {
                    putLongArray("Positions", movedNodes.map { it.asLong() }.toLongArray())
                }
            }
        }
        VSAssemblyEvents.onPasteAfterBlocksAreLoaded.on { event ->
            val tag = event.tempData["ClockworkKelvinNodes"] ?: return@on
            cleanupRelocatedKelvinNodes(event.level, tag.getLongArray("Positions").map(BlockPos::of))
        }

        vsApi.physTickEvent.on {
            GravitronController.timeStep(it.world, it.delta)
            Magnetism.physicsTick(it.world)
            MeteorStorm.physicsTick(it.world)
            WheelContacts.physicsTick(it.world)
            GripPadController.tick(it.world, it.delta)
            GooBlockController.physicsTick(it.world, it.delta)
            AeronautContactTelemetry.tick(it.world)
            SpringBendingController.tick(it.world, it.delta)
            val temp = mutableListOf<Pair<DimensionId, (PhysLevel, Double, () -> Unit) -> Unit>>()
            while (physTickOnce.isNotEmpty()) {
                val (dimension, fn) = physTickOnce.poll() ?: continue
                if (it.world.dimension != dimension) {
                    temp.add(dimension to fn)
                    continue
                }
                fn(it.world, it.delta) {temp.add(dimension to fn)}
            }
            physTickOnce.addAll(temp)
        }

        if (Platform.isModLoaded("computercraft")) {
            GenericPeripheralsCommon.register()
        }

        KelvinMod.disableReactionJEI()
    }

    @JvmStatic
    fun registerHeaters() {
        // Needs to be deferred (event.enqueueWork) on forge, but fabric it can be run immediately
        ClockworkBoilerHeaters.init()
    }

    internal fun cleanupRelocatedKelvinNodes(level: ServerLevel, positions: Collection<BlockPos>) {
        if (positions.isEmpty()) return
        val kelvin = getKelvin(level)
        val dimension = level.dimension().location()
        for (pos in positions) {
            val block = level.getBlockState(pos).block
            if (block is INodeBlock || block is ComposterBlock) continue
            val nodePos = pos.toDuctNodePos(dimension)
            val incident = kelvin.edges.keys.filter { it.first == nodePos || it.second == nodePos }
            for ((nodeA, nodeB) in incident) kelvin.removeEdge(nodeA, nodeB)
            if (kelvin.getNodeAt(nodePos) != null) kelvin.removeNode(nodePos)
        }
    }
    @JvmStatic
    fun physTickOnce(dimensionId: String, fn: (level: PhysLevel, delta: Double, tryNextTick: () -> Unit) -> Unit) {
        physTickOnce.add(dimensionId to fn)
    }

    @Deprecated(message = "Shouldn't be used directly anymore. Causes crashes if called during a ponder")
    @JvmStatic
    fun getKelvin(): DuctNetwork<*> {
        KelvinMod.Kelvin.solver = ClockworkConfig.KELVIN.kelvinSolver.getSolver()
        return KelvinMod.getKelvin() as DuctNetworkServer
    }

    @JvmStatic
    fun getKelvin(level: Level?): DuctNetwork<*> {
        if (level?.isClientSide == true) {
            return if (level is PonderLevel) ClockworkModClient.getKelvin(level) else ClockworkModClient.getKelvin()
        }
        return getKelvin()
    }

    @JvmStatic
    fun asResource(path: String): ResourceLocation {
        return ResourceLocation(MOD_ID, path)
    }

}
