package org.valkyrienskies.clockwork

import org.valkyrienskies.clockwork.content.adventure.fauna.spider.SpiderControlPacket
import org.valkyrienskies.clockwork.content.curiosities.tools.gatemakyr.GatemakyrEntityTransitPacket
import org.valkyrienskies.clockwork.content.curiosities.tools.gatemakyr.GatemakyrEffectPacket
import org.valkyrienskies.clockwork.content.curiosities.tools.gatemakyr.GatemakyrCrossingPacket
import org.valkyrienskies.clockwork.content.curiosities.tools.gatemakyr.GatemakyrChunkWatchPacket
import org.valkyrienskies.clockwork.content.curiosities.tools.gatemakyr.GatemakyrInputPacket
import org.valkyrienskies.clockwork.content.physicalities.wheel.WheelContactPacket
import org.valkyrienskies.clockwork.content.physicalities.wheel.ResizeTirePacket
import org.valkyrienskies.clockwork.content.physicalities.steering.HandbrakeEffectPacket
import org.valkyrienskies.clockwork.content.physicalities.steering.SteeringWheelInputPacket

import org.valkyrienskies.clockwork.content.schematics.VdexBlueprintActionPacket
import org.valkyrienskies.clockwork.content.schematics.VdexBlueprintUploadPacket
import org.valkyrienskies.clockwork.content.schematics.VdexBlueprintDownloadPacket
import org.valkyrienskies.clockwork.content.schematics.VdexBlueprintNoticePacket
import org.valkyrienskies.clockwork.content.schematics.VdexBlueprintCapturePacket
import org.valkyrienskies.clockwork.content.schematics.VdexBlueprintSavePacket
import org.valkyrienskies.clockwork.content.schematics.VdexBlueprintSaveResultPacket
import org.valkyrienskies.clockwork.content.schematics.VdexBuildEffectPacket
import org.valkyrienskies.clockwork.content.curiosities.magnet.MagneticFieldPacket
import net.minecraft.core.BlockPos
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.Level
import org.valkyrienskies.clockwork.client.render.BladeAngleSyncPacket
import org.valkyrienskies.clockwork.content.curiosities.lubricant.LubricantSyncPacket
import org.valkyrienskies.clockwork.content.curiosities.lubricant.LubricantRemovePacket
import org.valkyrienskies.clockwork.content.curiosities.spring.SpringAdjustPacket
import org.valkyrienskies.clockwork.content.curiosities.strut.StrutAdjustPacket
import org.valkyrienskies.clockwork.content.curiosities.tools.gravitron.GravitronInputPacket
import org.valkyrienskies.clockwork.client.render.airpocket.AirpocketSyncPacket
import org.valkyrienskies.clockwork.content.contraptions.flap.smart_flap.FlapLinkedControllerBindPacket
import org.valkyrienskies.clockwork.content.contraptions.phys.gimbal.quad_link.GimbalLinkedControllerBindPacket
import org.valkyrienskies.clockwork.content.curiosities.altmeter.UpdateAltMeterPacket
import org.valkyrienskies.clockwork.content.curiosities.aeronaut.AeronautGogglesTogglePacket
import org.valkyrienskies.clockwork.content.curiosities.aeronaut.AeronautShipRequestPacket
import org.valkyrienskies.clockwork.content.curiosities.aeronaut.AeronautShipReadoutPacket
import org.valkyrienskies.clockwork.content.curiosities.meteor.MeteorImpactPacket
import org.valkyrienskies.clockwork.content.curiosities.meteor.MeteorShipSyncPacket
import org.valkyrienskies.clockwork.content.curiosities.meteor.MeteorShowerStatePacket
import org.valkyrienskies.clockwork.content.contraptions.phys.infuser.PhysicsInfuserSyncPacket
import org.valkyrienskies.clockwork.content.contraptions.phys.slicker.SlickerAttachmentSyncPacket
import org.valkyrienskies.clockwork.content.curiosities.tools.gravitron.GravitronDisassemblyPacket
import org.valkyrienskies.clockwork.content.curiosities.tools.gravitron.GravitronAnimationPacket
import org.valkyrienskies.clockwork.content.curiosities.tools.gravitron.GravitronFreezePacket
import org.valkyrienskies.clockwork.content.curiosities.tools.gravitron.GravitronDialPacket
import org.valkyrienskies.clockwork.content.curiosities.tools.gravitron.GravitronGrabPacket
import org.valkyrienskies.clockwork.content.curiosities.tools.gravitron.GravitronLeftClickPacket
import org.valkyrienskies.clockwork.content.curiosities.tools.wanderwand.WandJumpPacket
import org.valkyrienskies.clockwork.content.curiosities.tools.wanderwand.WandSelectionPacket
import org.valkyrienskies.clockwork.content.curiosities.tools.wanderwand.WanderwandRenderUpdatePacket
import org.valkyrienskies.clockwork.content.curiosities.tools.wanderwand.WanderwandStatePacket
import org.valkyrienskies.clockwork.content.curiosities.tools.wanderwand.WanderwandReelPacket
import org.valkyrienskies.clockwork.content.curiosities.tools.wanderwand.WandRopeRidePacket
import org.valkyrienskies.clockwork.content.kinetics.sequenced_seat.SequencedSeatDrivingPacket
import org.valkyrienskies.clockwork.content.kinetics.sequenced_seat.UpdateSeatRulesPacket
import org.valkyrienskies.clockwork.content.kinetics.combobulator.ConfigureCombobulatorPacket
import org.valkyrienskies.clockwork.content.logistics.gas.duct.DuctEdgeSyncPacket
import org.valkyrienskies.clockwork.content.logistics.gas.filter.FilterClosePacket
import org.valkyrienskies.clockwork.content.logistics.gas.filter.FilterScreenOpenPacket
import org.valkyrienskies.clockwork.content.logistics.gas.generation.creative_generator.CreativeGeneratorPacket
import org.valkyrienskies.clockwork.content.logistics.gas.redstone.RedstoneDuctScreenPacket
import org.valkyrienskies.clockwork.content.logistics.gas.smart.SmartScreenClosePacket
import org.valkyrienskies.clockwork.content.logistics.gas.smart.SmartScreenOpenPacket
import org.valkyrienskies.clockwork.content.logistics.solid.delivery.frequency_slot.UpdateFrequencySlotPacket
import org.valkyrienskies.clockwork.content.physicalities.wing.BlockEntityColorPacket
import org.valkyrienskies.clockwork.platform.SharedValues.packetChannel
import org.valkyrienskies.clockwork.platform.api.network.C2SCWPacket
import org.valkyrienskies.clockwork.platform.api.network.CWPacket
import org.valkyrienskies.clockwork.platform.api.network.S2CCWPacket
import org.valkyrienskies.clockwork.util.kelvin.KNodeSyncPacket
import org.valkyrienskies.clockwork.util.blocktype.SyncableStoragePacket
import org.valkyrienskies.clockwork.util.universal_joint.UniversalJointItemPacket
import java.util.function.Function

@Suppress("UNCHECKED_CAST")
enum class ClockworkPackets(
    private val type: Class<out CWPacket>,
    private val factory: Function<FriendlyByteBuf, out CWPacket>
) {
    // Client to Server
    GRAVITRON_INPUT(GravitronInputPacket::class.java, ::GravitronInputPacket),
    LUBRICANT_REMOVE(LubricantRemovePacket::class.java, ::LubricantRemovePacket),
    UPDATE_SEAT_RULES(UpdateSeatRulesPacket::class.java, ::UpdateSeatRulesPacket),
    SEQUENCER_SEAT_DRIVING(SequencedSeatDrivingPacket::class.java, ::SequencedSeatDrivingPacket),
    UPDATE_ALT_METER(UpdateAltMeterPacket::class.java, ::UpdateAltMeterPacket),
    UPDATE_CHUTE_SLOT_PACKET(UpdateFrequencySlotPacket::class.java, ::UpdateFrequencySlotPacket),
    CREATIVE_GENERATOR_PACKET(CreativeGeneratorPacket::class.java, ::CreativeGeneratorPacket),

    GRAVITRON_GRAB_PACKET(GravitronGrabPacket::class.java, ::GravitronGrabPacket),
    GRAVITRON_LEFT_CLICK_PACKET(GravitronLeftClickPacket::class.java, ::GravitronLeftClickPacket),
    GRAVITRON_DESTROY_PACKET(GravitronDisassemblyPacket::class.java, ::GravitronDisassemblyPacket),
    WAND_SELECTION_PACKET(WandSelectionPacket::class.java, ::WandSelectionPacket),

    // Server to Client
    WHEEL_CONTACTS(WheelContactPacket::class.java, ::WheelContactPacket),
    LUBRICANT_SYNC(LubricantSyncPacket::class.java, ::LubricantSyncPacket),
    COLORBLOCKENTITY(BlockEntityColorPacket::class.java, ::BlockEntityColorPacket),
    SYNCABLESTORAGE(SyncableStoragePacket::class.java, ::SyncableStoragePacket),
    BLADEANGLESYNC(BladeAngleSyncPacket::class.java, ::BladeAngleSyncPacket),

    SLICKERATTACHMENT(SlickerAttachmentSyncPacket::class.java, ::SlickerAttachmentSyncPacket),
    GRAVITRON_DIAL_PACKET(GravitronDialPacket::class.java, ::GravitronDialPacket),

    FILTER_SCREEN_OPEN_PACKET(FilterScreenOpenPacket::class.java, ::FilterScreenOpenPacket),
    FILTER_SCREEN_CLOSE_PACKET(FilterClosePacket::class.java, ::FilterClosePacket),
    SMART_SCREEN_OPEN_PACKET(SmartScreenOpenPacket::class.java, ::SmartScreenOpenPacket),
    SMART_SCREEN_CLOSE_PACKET(SmartScreenClosePacket::class.java, ::SmartScreenClosePacket),
    REDSTONE_DUCT_SCREEN_PACKET(RedstoneDuctScreenPacket::class.java, ::RedstoneDuctScreenPacket),

    //SYNC_TEMPERATURE(TemperatureSyncPacket::class.java, ::TemperatureSyncPacket),

    PHYSICS_INFUSER(PhysicsInfuserSyncPacket::class.java, ::PhysicsInfuserSyncPacket),
    STEERING_WHEEL_INPUT(SteeringWheelInputPacket::class.java, ::SteeringWheelInputPacket),

    WAND_RENDER_UPDATE_PACKET(WanderwandRenderUpdatePacket::class.java, ::WanderwandRenderUpdatePacket),

    UPDATE_DUCT_EDGE(DuctEdgeSyncPacket::class.java, ::DuctEdgeSyncPacket),

    NODE_SYNC(KNodeSyncPacket::class.java, ::KNodeSyncPacket),

    UNIVERSAL_JOINT_ITEM_PACKET(UniversalJointItemPacket::class.java, ::UniversalJointItemPacket),
    AIRPOCKET_SYNC_PACKET(AirpocketSyncPacket::class.java, ::AirpocketSyncPacket),

    FLAP_LINKED_CONTROLLER_BIND_PACKET(FlapLinkedControllerBindPacket::class.java, ::FlapLinkedControllerBindPacket),
    GIMBAL_LINKED_CONTROLLER_BIND_PACKET(GimbalLinkedControllerBindPacket::class.java, ::GimbalLinkedControllerBindPacket),
    METEOR_SHIP_SYNC(MeteorShipSyncPacket::class.java, ::MeteorShipSyncPacket),
    GRAVITRON_ANIMATION_PACKET(GravitronAnimationPacket::class.java, ::GravitronAnimationPacket),
    GRAVITRON_FREEZE_PACKET(GravitronFreezePacket::class.java, ::GravitronFreezePacket),
    WAND_STATE_PACKET(WanderwandStatePacket::class.java, ::WanderwandStatePacket),
    WAND_REEL_PACKET(WanderwandReelPacket::class.java, ::WanderwandReelPacket),
    WAND_ROPE_RIDE_PACKET(WandRopeRidePacket::class.java, ::WandRopeRidePacket),
    SPRING_ADJUST_PACKET(SpringAdjustPacket::class.java, { SpringAdjustPacket(it) }),
    WAND_ROPE_RIDE_JUMP_PACKET(WandJumpPacket::class.java, ::WandJumpPacket),
    CONFIGURE_COMBOBULATOR(ConfigureCombobulatorPacket::class.java, ::ConfigureCombobulatorPacket),
    VDEX_ACTION(VdexBlueprintActionPacket::class.java, ::VdexBlueprintActionPacket),
    VDEX_UPLOAD(VdexBlueprintUploadPacket::class.java, ::VdexBlueprintUploadPacket),
    VDEX_DOWNLOAD(VdexBlueprintDownloadPacket::class.java, ::VdexBlueprintDownloadPacket),
    VDEX_NOTICE(VdexBlueprintNoticePacket::class.java, ::VdexBlueprintNoticePacket),
    VDEX_BUILD_EFFECT(VdexBuildEffectPacket::class.java, ::VdexBuildEffectPacket),
    VDEX_CAPTURE(VdexBlueprintCapturePacket::class.java, ::VdexBlueprintCapturePacket),
    VDEX_SAVE(VdexBlueprintSavePacket::class.java, ::VdexBlueprintSavePacket),
    VDEX_SAVE_RESULT(VdexBlueprintSaveResultPacket::class.java, ::VdexBlueprintSaveResultPacket),
    AERONAUT_GOGGLES_TOGGLE_PACKET(AeronautGogglesTogglePacket::class.java, ::AeronautGogglesTogglePacket),
    AERONAUT_SHIP_REQUEST_PACKET(AeronautShipRequestPacket::class.java, ::AeronautShipRequestPacket),
    AERONAUT_SHIP_READOUT_PACKET(AeronautShipReadoutPacket::class.java, ::AeronautShipReadoutPacket),
    MAGNETIC_FIELD_PACKET(MagneticFieldPacket::class.java, ::MagneticFieldPacket),
    GATEMAKYR_INPUT(GatemakyrInputPacket::class.java, ::GatemakyrInputPacket),
    GATEMAKYR_EFFECT(GatemakyrEffectPacket::class.java, ::GatemakyrEffectPacket),
    GATEMAKYR_CROSSING(GatemakyrCrossingPacket::class.java, ::GatemakyrCrossingPacket),
    GATEMAKYR_ENTITY_TRANSIT(GatemakyrEntityTransitPacket::class.java, ::GatemakyrEntityTransitPacket),
    GATEMAKYR_CHUNKS(GatemakyrChunkWatchPacket::class.java, ::GatemakyrChunkWatchPacket),
    HANDBRAKE_EFFECT(HandbrakeEffectPacket::class.java, ::HandbrakeEffectPacket),
    RESIZE_TIRE(ResizeTirePacket::class.java, ::ResizeTirePacket),
    ADJUST_STRUT(StrutAdjustPacket::class.java, ::StrutAdjustPacket),
    METEOR_IMPACT(MeteorImpactPacket::class.java, ::MeteorImpactPacket),
    METEOR_SHOWER_STATE(MeteorShowerStatePacket::class.java, ::MeteorShowerStatePacket),
    SPIDER_CONTROL(SpiderControlPacket::class.java, ::SpiderControlPacket);

    init {
        packetChannel.registerPacket(type as Class<CWPacket>, factory as Function<FriendlyByteBuf, CWPacket>)
    }


    companion object {

        @JvmStatic
        fun sendToNear(world: Level?, pos: BlockPos?, range: Int, message: S2CCWPacket?) {
            packetChannel.sendToNear(world!!, pos!!, range, message!!)
        }

        @JvmStatic
        fun sendToServer(packet: C2SCWPacket?) {
            packetChannel.sendToServer(packet!!)
        }

        @JvmStatic
        fun sendToClientsTracking(packet: S2CCWPacket?, entity: Entity?) {
            packetChannel.sendToClientsTracking(packet!!, entity!!)
        }

        @JvmStatic
        fun sendToClientsTrackingAndSelf(packet: S2CCWPacket?, player: ServerPlayer?) {
            packetChannel.sendToClientsTrackingAndSelf(packet!!, player!!)
        }

        @JvmStatic
        fun sendTo(packet: S2CCWPacket?, player: ServerPlayer?) {
            packetChannel.sendTo(packet!!, player!!)
        }


        @JvmStatic
        fun init() {

        }
    }
}

