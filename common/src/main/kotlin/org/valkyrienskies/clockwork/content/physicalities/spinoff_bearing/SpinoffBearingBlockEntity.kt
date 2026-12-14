package org.valkyrienskies.clockwork.content.physicalities.spinoff_bearing

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.Direction.*
import net.minecraft.nbt.CompoundTag
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundSource
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import org.joml.AxisAngle4d
import org.joml.Quaterniond
import org.joml.Quaterniondc
import org.joml.Vector3d
import org.joml.Vector3dc
import org.valkyrienskies.clockwork.ClockworkMod
import org.valkyrienskies.clockwork.ClockworkSounds
import org.valkyrienskies.clockwork.util.*
import org.valkyrienskies.core.api.VsBeta
import org.valkyrienskies.core.api.ships.LoadedServerShip
import org.valkyrienskies.core.api.ships.PhysShip
import org.valkyrienskies.core.api.ships.properties.ShipId
import org.valkyrienskies.core.api.util.GameTickOnly
import org.valkyrienskies.core.api.util.PhysTickOnly
import org.valkyrienskies.core.api.world.PhysLevel
import org.valkyrienskies.core.api.world.properties.DimensionId
import org.valkyrienskies.core.internal.joints.VSJointId
import org.valkyrienskies.core.internal.joints.VSJointPose
import org.valkyrienskies.core.internal.joints.VSRevoluteJoint
import org.valkyrienskies.core.internal.world.VsiPhysLevel
import org.valkyrienskies.mod.api.BlockEntityPhysicsListener
import org.valkyrienskies.mod.common.getLoadedShipManagingPos
import org.valkyrienskies.mod.common.getShipManagingPos
import org.valkyrienskies.mod.common.toWorldCoordinates
import org.valkyrienskies.mod.common.util.toJOMLD
import org.valkyrienskies.mod.common.world.clipIncludeShips
import java.lang.Math

@OptIn(PhysTickOnly::class, GameTickOnly::class, VsBeta::class)
class SpinoffBearingBlockEntity(type: BlockEntityType<*>, pos: BlockPos, state: BlockState) : SmartBlockEntity(type, pos,
    state
), BlockEntityPhysicsListener {

    var partner : SpinoffBearingBlockEntity? = null
    @Volatile
    var partnerPos : BlockPos? = null
    @Volatile
    var partnerFacing : Direction? = null
    @Volatile
    var partnerShipId : ShipId? = null
    @Volatile
    var isLeader: Boolean = false

    var wasStatic: Boolean = false

    @Volatile
    var isConnected : Boolean = false
    @Volatile
    var jointId : VSJointId = -1

    val position : BlockPos
        get() = this.worldPosition
    val facing: Direction
        get() = blockState.getValue(BlockStateProperties.FACING)

    override lateinit var dimension: DimensionId

    @Volatile
    var overrideStatic: Boolean = false
        set(value) {
            field = value
            (level as? ServerLevel).getShipManagingPos(worldPosition)?.isStatic = value
        }
    @Volatile
    var shouldVerifyConnection: Boolean = false
    @Volatile
    var shouldRemoveJoint: Boolean = false
    var shouldVerifyPartner: Boolean = false
    private var pendingRemovalJoint: VSRevoluteJoint? = null

    var reconnectDelay: Int = 0
    var canConnect : Boolean = true

    override fun write(tag: CompoundTag, clientPacket: Boolean) {
        super.write(tag, clientPacket)
        if (partnerPos != null) {
            tag.putInt("partnerX", partnerPos!!.x)
            tag.putInt("partnerY", partnerPos!!.y)
            tag.putInt("partnerZ", partnerPos!!.z)
        }

        tag.putInt("jointId", jointId)

        // We only serialize this for the ICopyableBlock.onPaste in SpinoffBearingBlock
        partnerShipId?.let {
            tag.putLong("partnerShipId", it)
        }

        tag.putBoolean("isLeader", isLeader)
    }

    override fun read(tag: CompoundTag, clientPacket: Boolean) {
        if (!clientPacket && tag.isEmpty) {
            (level as? ServerLevel)?.let(::disconnectBothAndRemoveJoint)
        }
        super.read(tag, clientPacket)
        partnerPos = if (tag.contains("partnerX") && tag.contains("partnerY") && tag.contains("partnerZ")) {
            BlockPos(tag.getInt("partnerX"), tag.getInt("partnerY"), tag.getInt("partnerZ"))
        } else {
            null
        }
        isLeader = tag.getBoolean("isLeader")

        if (tag.contains("overrideStatic")) {
            overrideStatic = true
        }

        jointId = if (tag.contains("jointId")) tag.getInt("jointId") else -1
        shouldVerifyPartner = true
    }

    override fun tick() {
        super.tick()
        if (level == null || level!!.isClientSide) return
        val sLevel = level as ServerLevel
        if (shouldVerifyPartner) {
            partner = null
            partnerPos?.let { pPos ->
                val be = sLevel.getBlockEntity(pPos)
                if (be is SpinoffBearingBlockEntity &&
                    (be.partner === this || be.partnerPos == position) &&
                    isValidPartnerLink(sLevel, be, checkProximity = true)
                ) {
                    partner = be
                    partnerShipId = sLevel.getLoadedShipManagingPos(pPos)?.id
                    partnerFacing = be.facing
                    if (isLeader) {
                        shouldVerifyConnection = true
                    }
                }
            }
            if (partner == null) {
                if (jointId != -1) {
                    ClockworkMod.LOGGER.warn(
                        "Removing orphaned spinoff bearing joint at {} because partner {} is missing or invalid after load.",
                        blockPos,
                        partnerPos
                    )
                    removeTrackedJoint(sLevel)
                }
                partnerPos = null
                partnerShipId = null
                partnerFacing = null
                isLeader = false
                overrideStatic = false
            }
            shouldVerifyPartner = false
        }
        partner?.let { currentPartner ->
            val partnerAtPos = partnerPos?.let { pPos ->
                pPos == currentPartner.position && sLevel.getBlockEntity(pPos) === currentPartner
            } == true
            val mutual = currentPartner.partner === this ||
                (currentPartner.shouldVerifyPartner && currentPartner.partnerPos == position)
            if (!partnerAtPos || !mutual || !isValidPartnerLink(sLevel, currentPartner, checkProximity = false)) {
                disconnectBothAndRemoveJoint(sLevel)
            }
        }
        val selfIsPowered = sLevel.hasNeighborSignal(position)
        canConnect = (reconnectDelay <= 0) && !selfIsPowered
        if (partner != null && !canConnect) {
            disconnectBothAndRemoveJoint(sLevel)
        }
        if (partner == null && canConnect) {
            //search for a partner

            val clip = ClipContext(
                sLevel.toWorldCoordinates(Vec3.atCenterOf(position)),
                sLevel.toWorldCoordinates(Vec3.atCenterOf(position.relative(facing, 2))),
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                null
            )

            val hitResult = sLevel.clipIncludeShips(clip, skipShip = level!!.getLoadedShipManagingPos(position)?.id)
            if (hitResult.type == HitResult.Type.BLOCK) {
                //println("hit!")
                //println(hitResult.blockPos)
                val hitPos = hitResult.blockPos
                sLevel.getBlockEntity(hitPos)?.let { be ->
                    if (be is SpinoffBearingBlockEntity && (be.partner == null || be.partner == this) && be.canConnect) {
                        //check the two bearings are facing eachother mostly
                        val selfShip = sLevel.getLoadedShipManagingPos(this.position)
                        val partnerShip = sLevel.getLoadedShipManagingPos(hitPos)

                        if (selfShip == null && partnerShip == null) return@let
                        if (selfShip?.id == partnerShip?.id) return@let

                        val selfWorldFacing = facing.normal.toJOMLD().toWorldFacing(
                            selfShip
                        )
                        val partnerWorldFacing = be.facing.normal.toJOMLD().toWorldFacing(
                            partnerShip
                        )
                        val dot = selfWorldFacing.dot(partnerWorldFacing)
                        if (dot > -0.75) return@let //not facing eachother enough

                        partner = be
                        partnerPos = hitPos
                        partnerShipId = level.getLoadedShipManagingPos(hitPos)?.id
                        partnerFacing = partner!!.facing
                        isLeader = true
                        partner!!.partner = this
                        partner!!.partnerPos = position
                        partner!!.partnerShipId = level.getLoadedShipManagingPos(position)?.id
                        partner!!.partnerFacing = this.facing
                        partner!!.isLeader = false
                        if (isLeader) {
                            shouldVerifyConnection = true
                            sLevel.playSound(
                                null, position, ClockworkSounds.GEAR_WHIRR.mainEvent!!, SoundSource.BLOCKS,
                                0.5f, 1.0f
                            )
                        }
                    }
                }
            }
        }
        if (reconnectDelay > 0) {
            reconnectDelay--
        }
    }

    override fun physTick(
        physShip: PhysShip?,
        physLevel: PhysLevel
    ) {
        if (shouldVerifyConnection) {
            val vsiPhysLevel = physLevel as VsiPhysLevel
            if (jointId != -1) {
                vsiPhysLevel.getJointById(jointId)?.let { existingJoint ->
                    if (existingJoint !is VSRevoluteJoint || !existingJoint.hasFinitePoseData()) {
                        ClockworkMod.LOGGER.warn(
                            "Discarding invalid restored spinoff bearing joint at {} (joint={}).",
                            blockPos,
                            jointId
                        )
                        vsiPhysLevel.removeJoint(jointId)
                        isConnected = false
                        jointId = -1
                        overrideStatic = false
                    } else {
                        isConnected = true
                        vsiPhysLevel.removeMatchingJointsExcept(existingJoint, jointId)
                        shouldVerifyConnection = false
                        overrideStatic = false
                    }
                }
            }
            if (!isConnected) {
                if (partnerShipId == physShip?.id) return
                if (partnerFacing == null || partnerPos == null) return
                val revoluteJoint = buildExpectedJoint(physShip?.id) ?: return
                val matchingJoint = vsiPhysLevel.findMatchingJoint(revoluteJoint)
                if (matchingJoint?.joint is VSRevoluteJoint) {
                    jointId = matchingJoint.jointId
                    isConnected = true
                    vsiPhysLevel.removeMatchingJointsExcept(matchingJoint.joint, matchingJoint.jointId)
                    shouldVerifyConnection = false
                    overrideStatic = false
                    return
                }
                if (!revoluteJoint.hasFinitePoseData()) {
                    ClockworkMod.LOGGER.warn(
                        "Rejecting corrupted spinoff bearing joint at {} during creation.",
                        blockPos
                    )
                    shouldVerifyConnection = false
                    jointId = -1
                    overrideStatic = false
                    return
                }
                jointId = vsiPhysLevel.addJoint(revoluteJoint)
                if (jointId != -1) {
                    vsiPhysLevel.removeMatchingJointsExcept(revoluteJoint, jointId)
                }
                isConnected = jointId != -1
                shouldVerifyConnection = false
                overrideStatic = false
            }
        }
        if (shouldRemoveJoint) {
            val serverLevel = level as? ServerLevel
            if (serverLevel != null) {
                removeTrackedJoint(serverLevel)
            } else {
                val vsiPhysLevel = physLevel as VsiPhysLevel
                vsiPhysLevel.removeJoint(jointId)
                isConnected = false
                jointId = -1
                shouldRemoveJoint = false
                pendingRemovalJoint = null
                overrideStatic = false
            }
        }
    }

    fun disconnect() {
        pendingRemovalJoint = buildExpectedJoint(level?.getLoadedShipManagingPos(position)?.id)
        this.shouldRemoveJoint = true
        this.shouldVerifyConnection = false
        this.isConnected = false
        partner = null
        partnerPos = null
        partnerShipId = null
        partnerFacing = null
        isLeader = false
        reconnectDelay = 10
    }

    private fun isValidPartnerLink(sLevel: ServerLevel, other: SpinoffBearingBlockEntity, checkProximity: Boolean): Boolean {
        if (other === this || other.isRemoved || other.level !== sLevel) return false
        val selfShip = sLevel.getLoadedShipManagingPos(position)
        val partnerShip = sLevel.getLoadedShipManagingPos(other.position)
        if (selfShip == null && partnerShip == null) return false
        if (selfShip?.id == partnerShip?.id) return false
        if (!checkProximity) return true

        val selfWorldFacing = facing.normal.toJOMLD().toWorldFacing(selfShip)
        val partnerWorldFacing = other.facing.normal.toJOMLD().toWorldFacing(partnerShip)
        if (selfWorldFacing.dot(partnerWorldFacing) > -0.75) return false

        val selfAnchorLocal = position.toJOMLD().add(0.5, 0.5, 0.5).fma(0.5, facing.normal.toJOMLD())
        val partnerAnchorLocal = other.position.toJOMLD().add(0.5, 0.5, 0.5).fma(0.5, other.facing.normal.toJOMLD())
        val selfAnchorWorld = sLevel.toWorldCoordinates(selfAnchorLocal)
        val partnerAnchorWorld = sLevel.toWorldCoordinates(partnerAnchorLocal)
        return selfAnchorWorld.distanceSquared(partnerAnchorWorld) <= 4.0
    }

    private fun disconnectBothAndRemoveJoint(sLevel: ServerLevel) {
        val oldPartner = partner
        partner = null
        removeTrackedJoint(sLevel)
        disconnect()
        shouldRemoveJoint = false
        pendingRemovalJoint = null
        oldPartner?.let {
            if (it.partner === this) {
                it.partner = null
                it.removeTrackedJoint(sLevel)
                it.disconnect()
                it.shouldRemoveJoint = false
                it.pendingRemovalJoint = null
            }
        }
    }

    private fun removeTrackedJoint(serverLevel: ServerLevel) {
        val idsToRemove = linkedSetOf<Int>()
        if (jointId != -1) {
            idsToRemove.add(jointId)
        }
        (pendingRemovalJoint ?: buildExpectedJoint(level?.getLoadedShipManagingPos(position)?.id))?.also { expectedJoint ->
            idsToRemove.addAll(serverLevel.gtpa.findMatchingJointIds(expectedJoint))
        }
        idsToRemove.forEach(serverLevel.gtpa::removeJoint)
        isConnected = false
        shouldVerifyConnection = false
        shouldRemoveJoint = false
        jointId = -1
        pendingRemovalJoint = null
    }

    private fun buildExpectedJoint(selfShipId: ShipId?): VSRevoluteJoint? {
        val partnerFacing = partnerFacing ?: return null
        val partnerPos = partnerPos ?: return null

        val selfRotation = facing.getQuaternion()
        val partnerRotation = partnerFacing.opposite.getQuaternion()
        val hingeOrientation = selfRotation.mul(
            Quaterniond(AxisAngle4d(Math.toRadians(90.0), 0.0, 0.0, 1.0)),
            Quaterniond()
        ).normalize()
        val partnerHingeOrientation = partnerRotation.mul(
            Quaterniond(AxisAngle4d(Math.toRadians(90.0), 0.0, 0.0, 1.0)),
            Quaterniond()
        ).normalize()
        val attachmentOffset0: Vector3dc = selfRotation.transform(Vector3d(0.0, 0.5, 0.0))
        val attachmentOffset1: Vector3dc = partnerRotation.transform(Vector3d(0.0, 0.5, 0.0))
        val selfPose = VSJointPose(
            this.position.toJOMLD().add(0.5, 0.5, 0.5).add(attachmentOffset0),
            hingeOrientation
        )
        val partnerPose = VSJointPose(
            partnerPos.toJOMLD().add(0.5, 0.5, 0.5).add(attachmentOffset1),
            partnerHingeOrientation
        )

        val joint = if (selfShipId == null) {
            VSRevoluteJoint(
                null,
                selfPose,
                partnerShipId,
                partnerPose,
                driveFreeSpin = true
            )
        } else {
            VSRevoluteJoint(
                partnerShipId,
                partnerPose,
                selfShipId,
                selfPose,
                driveFreeSpin = true
            )
        }

        joint.serialized()

        return joint
    }

    override fun remove() {
        val sLevel = level as? ServerLevel
        if (sLevel != null) {
            disconnectBothAndRemoveJoint(sLevel)
        }
        super.remove()
    }

    override fun destroy() {
        val sLevel = level as? ServerLevel
        if (sLevel != null) {
            disconnectBothAndRemoveJoint(sLevel)
        } else {
            partner?.disconnect()
            this.disconnect()
        }
        super.destroy()
    }

    private fun Vector3dc.toWorldFacing(ship: LoadedServerShip?): Vector3dc {
        if (ship == null) return this
        return ship.kinematics.rotation.transform(this, Vector3d())
    }

    private fun Quaterniondc.toWorldFacing(ship: PhysShip?): Quaterniond {
        return if (ship == null) {
            Quaterniond(this)
        } else {
            val shipRot = ship.kinematics.rotation
            Quaterniond(shipRot).mul(this)
        }
    }

    private fun Direction.getQuaternion(): Quaterniondc {
        return when (this) {
            DOWN -> {
                Quaterniond(AxisAngle4d(Math.PI, Vector3d(1.0, 0.0, 0.0)))
            }
            NORTH -> {
                Quaterniond(AxisAngle4d(Math.PI, Vector3d(0.0, 1.0, 0.0))).mul(Quaterniond(AxisAngle4d(Math.PI / 2.0, Vector3d(1.0, 0.0, 0.0)))).normalize()
            }
            EAST -> {
                Quaterniond(AxisAngle4d(0.5 * Math.PI, Vector3d(0.0, 1.0, 0.0))).mul(Quaterniond(AxisAngle4d(Math.PI / 2.0, Vector3d(1.0, 0.0, 0.0)))).normalize()
            }
            SOUTH -> {
                Quaterniond(AxisAngle4d(Math.PI / 2.0, Vector3d(1.0, 0.0, 0.0))).normalize()
            }
            WEST -> {
                Quaterniond(AxisAngle4d(1.5 * Math.PI, Vector3d(0.0, 1.0, 0.0))).mul(Quaterniond(AxisAngle4d(Math.PI / 2.0, Vector3d(1.0, 0.0, 0.0)))).normalize()
            }
            UP -> {
                // Do nothing
                Quaterniond()
            }
            else -> {
                // This should be impossible, but have this here just in case
                Quaterniond()
            }
        }
    }

    override fun addBehaviours(behaviours: List<BlockEntityBehaviour?>?) {
    }
}
