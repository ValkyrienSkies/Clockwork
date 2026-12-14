package org.valkyrienskies.clockwork.content.contraptions.phys.gimbal

import com.simibubi.create.Create
import com.simibubi.create.content.contraptions.*
import com.simibubi.create.content.contraptions.bearing.BearingBlock
import com.simibubi.create.content.contraptions.bearing.IBearingBlockEntity
import com.simibubi.create.content.kinetics.base.GeneratingKineticBlockEntity
import com.simibubi.create.content.kinetics.base.IRotate
import com.simibubi.create.content.kinetics.base.KineticBlockEntity
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler
import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollOptionBehaviour
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour
import net.createmod.catnip.animation.AnimationTickHolder
import net.createmod.catnip.math.VecHelper
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.util.Mth
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.LevelAccessor
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import org.joml.AxisAngle4d
import org.joml.Quaterniond
import org.joml.Quaterniondc
import org.joml.Vector3d
import org.joml.Vector3dc
import org.joml.Vector3f
import org.valkyrienskies.clockwork.util.BearingAttachmentGeometry
import org.valkyrienskies.clockwork.ClockworkConfig
import org.valkyrienskies.clockwork.ClockworkMod.MOD_ID
import org.valkyrienskies.clockwork.api.thinkable.ThinkableReading
import org.valkyrienskies.clockwork.content.forces.contraption.BearingDriveSupport
import org.valkyrienskies.clockwork.content.contraptions.phys.bearing.PhysBearingAssembler
import org.valkyrienskies.clockwork.content.contraptions.phys.gimbal.quad_link.QuadLinkBehaviour
import org.valkyrienskies.clockwork.content.kinetics.combobulator.IThinkable
import org.valkyrienskies.clockwork.util.*
import org.valkyrienskies.clockwork.util.ClockworkUtils.getVector3d
import org.valkyrienskies.clockwork.util.GlueAssembler.collectGlued
import org.valkyrienskies.core.api.attachment.getAttachment
import org.valkyrienskies.core.api.ships.PhysShip
import org.valkyrienskies.core.api.ships.properties.ShipId
import org.valkyrienskies.core.api.util.PhysTickOnly
import org.valkyrienskies.core.api.world.PhysLevel
import org.valkyrienskies.core.api.world.properties.DimensionId
import org.valkyrienskies.core.impl.bodies.properties.BodyTransformFactory
import org.valkyrienskies.core.internal.joints.VSD6Joint
import org.valkyrienskies.core.internal.joints.VSD6Joint.D6Axis
import org.valkyrienskies.core.internal.joints.VSD6Joint.D6Motion
import org.valkyrienskies.core.internal.joints.VSJoint
import org.valkyrienskies.core.internal.joints.VSJointPose
import org.valkyrienskies.core.internal.joints.VSSphericalJoint
import org.valkyrienskies.core.internal.world.VsiPhysLevel
import org.valkyrienskies.core.util.datastructures.DenseBlockPosSet
import org.valkyrienskies.kelvin.util.KelvinExtensions.toMinecraft
import org.valkyrienskies.mod.api.BlockEntityPhysicsListener
import org.valkyrienskies.mod.common.*
import org.valkyrienskies.mod.common.assembly.ShipAssembler.assembleToShipFull
import org.valkyrienskies.mod.common.util.SplittingDisablerAttachment
import org.valkyrienskies.mod.common.util.toJOML
import org.valkyrienskies.mod.common.util.toJOMLD
import org.valkyrienskies.mod.common.world.clipIncludeShips
import java.util.*
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.min

class GimbalBearingBlockEntity(type: net.minecraft.world.level.block.entity.BlockEntityType<*>?, pos: BlockPos?, state: BlockState?) :
    GeneratingKineticBlockEntity(type, pos, state),
    IBearingBlockEntity,
    IDisplayAssemblyExceptions,
    BlockEntityPhysicsListener,
    IThinkable
{

    @Volatile override lateinit var dimension: DimensionId

    var assembleNextTick = false
    @Volatile var isRunning = false
        private set

    @Volatile var connectedShipId: ShipId = -1
        private set

    @Volatile var joint: VSJoint? = null
        private set
    @Volatile var jointID: Int = -1
        private set
    @Volatile private var jointCreationPending = false
    @Volatile private var jointCreationGeneration = 0L

    var modeBehaviour: ScrollOptionBehaviour<GimbalMode>? = null
    var maxAngleBehaviour: MaxAngleScrollValueBehaviour? = null

    private var lastException: AssemblyException? = null

    private var originalDirection: Direction? = null

    @Volatile private var bearingAxisLocal: Vector3d = Vector3d(0.0, 1.0, 0.0)
    @Volatile private var bearingPosInSub: Vector3d = Vector3d()
    @Volatile private var neutralRelativeRotation: Quaterniond = Quaterniond()
    private var attachedBlock: BlockPos? = null
    @Volatile private var assemblyHostRotation: Quaterniond = Quaterniond()
    @Volatile private var lastJointMaxAngleDeg: Int = DEFAULT_MAX_ANGLE_DEG

    @Volatile private var redstoneVecLocal: Vector3d = Vector3d()

    @Volatile var debugHasForceData: Boolean = false
        private set
    @Volatile var debugModeOrdinal: Int = GimbalMode.LOCKED.ordinal
        private set
    @Volatile var debugTargetAngleDeg: Double = 0.0
        private set
    @Volatile var debugMass: Double = 0.0
        private set
    @Volatile var debugRpmAbs: Double = 0.0
        private set
    @Volatile var debugMaxForce: Double = 0.0
        private set
    @Volatile var debugSubAnchorWorld: Vector3d = Vector3d()
        private set
    @Volatile var debugHostAnchorWorld: Vector3d = Vector3d()
        private set
    @Volatile var debugCurrentPointWorld: Vector3d = Vector3d()
        private set
    @Volatile var debugTargetPointWorld: Vector3d = Vector3d()
        private set
    @Volatile var debugPositionErrorWorld: Vector3d = Vector3d()
        private set
    @Volatile var debugForceWorld: Vector3d = Vector3d()
        private set
    @Volatile var debugOppositeForceWorld: Vector3d = Vector3d()
        private set
    @Volatile var debugCurrentAxisWorld: Vector3d = Vector3d()
        private set
    @Volatile var debugTargetAxisWorld: Vector3d = Vector3d()
        private set
    @Volatile var debugRedstoneWorld: Vector3d = Vector3d()
        private set
    @Volatile var debugControlledPointVelocityWorld: Vector3d = Vector3d()
        private set
    @Volatile var debugTargetPointVelocityWorld: Vector3d = Vector3d()
        private set
    @Volatile var debugRelativeVelocityWorld: Vector3d = Vector3d()
        private set
    @Volatile var debugSubAnchorVelocityWorld: Vector3d = Vector3d()
        private set
    @Volatile var debugHostAnchorVelocityWorld: Vector3d = Vector3d()
        private set
    @Volatile var debugAnchorRelativeVelocityWorld: Vector3d = Vector3d()
        private set

    private var ticks = 0
    private var lastStateChanged = 0
    private val cooldown = 20

    private var prevAngle = 0f
    private var coreAngle = 0f
    private var previousCoreAngle = 0f

    private val facing: Direction
        get() = blockState.getValue(BlockStateProperties.FACING)

    override fun providesThinkable(side: Direction) = side.axis != facing.axis

    override fun thinkablePortName(side: Direction): Component? =
        Component.translatable("thinkable.vs_clockwork.port.readings").takeIf { providesThinkable(side) }

    override fun thinkableReadings(side: Direction) = if (providesThinkable(side)) READINGS else emptyList()

    override fun thinkableValue(side: Direction) = thinkableValue(side, "tilt")

    override fun thinkableValue(side: Direction, reading: String): Double? {
        val world = level as? ServerLevel ?: return null
        if (!providesThinkable(side) || !isRunning || jointID < 0) return null
        val active = world.gtpa.getJointById(jointID) ?: return null
        if (active.shipId0 != connectedShipId) return null
        val ships = world.shipObjectWorld.loadedShips
        val payload = ships.getById(connectedShipId) ?: return null
        val host = active.shipId1?.takeIf { it >= 0 }?.let { ships.getById(it) ?: return null }
        val hostRotation = host?.transform?.shipToWorldRotation ?: Quaterniond()
        val axis = getRenderDirection().normal.toJOMLD()
        val currentAxis = payload.transform.shipToWorldRotation.transform(bearingAxisLocal, Vector3d()).normalize()
        val currentLocal = hostRotation.transformInverse(currentAxis, Vector3d())
        return when (reading) {
            "", "tilt" -> angleBetween(axis, currentLocal)
            "tilt_1", "tilt_2" -> {
                val slot = if (reading == "tilt_1") 1 else 2
                val lateral = GimbalBearingFrequencySlot.getSlotDirection(blockState, slot).normal.toJOMLD()
                Math.toDegrees(atan2(currentLocal.dot(lateral), currentLocal.dot(axis)))
            }
            "tilt_speed" -> {
                val relative = Vector3d(payload.angularVelocity).sub(host?.angularVelocity ?: Vector3d())
                Math.toDegrees(relative.cross(currentAxis).length())
            }
            "target_tilt", "tilt_error" -> {
                val mode = getMode()
                if (mode == GimbalMode.UNLOCKED) return null
                val reference = if (mode == GimbalMode.GYROSCOPIC) assemblyHostRotation else Quaterniond(hostRotation)
                val control = redstoneVecLocal
                val strength = min(control.length(), 1.0)
                val target = getTargetRotation(reference, control, strength, strength * getControllerTargetLimitRad())
                    .transform(bearingAxisLocal, Vector3d())
                if (reading == "tilt_error") angleBetween(currentAxis, target)
                else angleBetween(axis, hostRotation.transformInverse(target, Vector3d()))
            }
            else -> null
        }?.takeIf(Double::isFinite)
    }

    private fun angleBetween(a: Vector3dc, b: Vector3dc): Double =
        Math.toDegrees(atan2(a.cross(b, Vector3d()).length(), a.dot(b)))

    fun getMaxAngleDeg(): Int = (maxAngleBehaviour?.value ?: DEFAULT_MAX_ANGLE_DEG).coerceIn(0, MAX_ANGLE_LIMIT_DEG)

    fun getMode(): GimbalMode = modeBehaviour?.get() ?: GimbalMode.LOCKED

    fun getRenderHostToSubRotation(): Quaterniond = Quaterniond(neutralRelativeRotation).invert()

    fun getRenderBearingAxisLocal(): Vector3d = Vector3d(bearingAxisLocal)

    fun getRenderBearingPosInSub(): Vector3d = Vector3d(bearingPosInSub)

    fun getRenderDirection(): Direction = originalDirection ?: facing

    var firstReceivedSignal = 0
    var secondReceivedSignal = 0

    private val frequencySignals = IntArray(4)

    private var link1: QuadLinkBehaviour? = null
    private var link2: QuadLinkBehaviour? = null
    private var link3: QuadLinkBehaviour? = null
    private var link4: QuadLinkBehaviour? = null

    override fun addBehaviours(behaviours: MutableList<BlockEntityBehaviour>) {
        super.addBehaviours(behaviours)

        modeBehaviour = ScrollOptionBehaviour(
            GimbalMode::class.java,
            Component.translatable("$MOD_ID.gimbal_bearing.mode"),
            this,
            ModeSlot()
        )
        modeBehaviour!!.requiresWrench()
        behaviours.add(modeBehaviour!!)

        maxAngleBehaviour = MaxAngleScrollValueBehaviour(
            Component.translatable("$MOD_ID.gimbal_bearing.max_angle"),
            this,
            MaxAngleSlot()
        )
        maxAngleBehaviour!!.between(0, MAX_ANGLE_LIMIT_DEG)
        maxAngleBehaviour!!.withCallback { onMaxAngleChanged() }
        maxAngleBehaviour!!.value = DEFAULT_MAX_ANGLE_DEG
        behaviours.add(maxAngleBehaviour!!)

        val redstone =

        createGimbalLinks()
        behaviours.add(link1!!)
        behaviours.add(link2!!)
        behaviours.add(link3!!)
        behaviours.add(link4!!)
    }

    private fun createGimbalLinks() {
        val valueBoxes1 = ValueBoxTransform.Dual.makeSlots { first: Boolean -> GimbalBearingFrequencySlot(first, 1) }
        val valueBoxes2 = ValueBoxTransform.Dual.makeSlots { first: Boolean -> GimbalBearingFrequencySlot(first, 2) }
        val valueBoxes3 = ValueBoxTransform.Dual.makeSlots { first: Boolean -> GimbalBearingFrequencySlot(first, 3) }
        val valueBoxes4 = ValueBoxTransform.Dual.makeSlots { first: Boolean -> GimbalBearingFrequencySlot(first, 4) }

        link1 = QuadLinkBehaviour(this, valueBoxes1, { setFrequencySignal(1, it) }, 1)
        link2 = QuadLinkBehaviour(this, valueBoxes2, { setFrequencySignal(2, it) }, 2)
        link3 = QuadLinkBehaviour(this, valueBoxes3, { setFrequencySignal(3, it) }, 3)
        link4 = QuadLinkBehaviour(this, valueBoxes4, { setFrequencySignal(4, it) }, 4)
    }

    fun setFrequencySignal(side: Int, power: Int) {
        val index = (side - 1).coerceIn(0, 3)
        frequencySignals[index] = power
        if (side == 1) firstReceivedSignal = power
        if (side == 2) secondReceivedSignal = power
        updateRedstoneVector()
    }

    fun setFirstSignal(power: Int) = setFrequencySignal(1, power)

    fun setSecondSignal(power: Int) = setFrequencySignal(2, power)

    //region Custom Propagation
    private fun getAttachedBlock(): BlockPos = attachedBlock ?: Vector3d(bearingPosInSub)
        .add(originalDirection?.normal?.toJOMLD() ?: Vector3d()).floor().toMinecraft()

    private fun getAttachedKineticBlock(): KineticBlockEntity? {
        val level = level ?: return null
        if (joint == null) return null
        val pos = getAttachedBlock()
        if (!level.hasChunkAt(pos)) return null
        return level.getBlockEntity(pos) as? KineticBlockEntity
    }

    private fun canPropagateToAttachedBlock(target: KineticBlockEntity, state: BlockState): Boolean {
        val level = level ?: return false
        if (joint == null || target.blockPos != getAttachedBlock()) return false
        val block = state.block as? IRotate ?: return false
        // The attachment face is in the sub-ship's frame, which may differ from our facing.
        val face = Direction.getNearest(-bearingAxisLocal.x, -bearingAxisLocal.y, -bearingAxisLocal.z)
        return block.hasShaftTowards(level, target.blockPos, state, face)
    }

    override fun propagateRotationTo(
        target: KineticBlockEntity, stateFrom: BlockState, stateTo: BlockState, diff: BlockPos,
        connectedViaAxes: Boolean, connectedViaCogs: Boolean
    ): Float {
        return if (canPropagateToAttachedBlock(target, stateTo)) 1f else 0f
    }

    override fun addPropagationLocations(
        block: IRotate,
        state: BlockState,
        neighbours: MutableList<BlockPos>
    ): List<BlockPos> {
        val target = getAttachedKineticBlock()
        if (target != null && canPropagateToAttachedBlock(target, target.blockState)) neighbours.add(target.blockPos)
        return neighbours
    }

    override fun isCustomConnection(other: KineticBlockEntity?, state: BlockState?, otherState: BlockState?): Boolean {
        return other != null && otherState != null && canPropagateToAttachedBlock(other, otherState)
    }

    private var connectedKineticBlock: KineticBlockEntity? = null

    private fun refreshKineticConnection() {
        val target = getAttachedKineticBlock()
        if (target != null && canPropagateToAttachedBlock(target, target.blockState)) {
            if (connectedKineticBlock !== target) {
                connectedKineticBlock = target
                attachKinetics()
            }
            return
        }
        connectedKineticBlock = null
        if (target == null) return

        // Create restores saved sources without checking shaft faces. Clear either direction
        // of an old invalid link, including its dependent network, once the endpoint is loaded.
        if (target.source == worldPosition) {
            target.detachKinetics()
            target.removeSource()
            target.attachKinetics()
            target.sendData()
        }
        if (source == target.blockPos) {
            detachKinetics()
            removeSource()
            attachKinetics()
            sendData()
        }
    }
    //endregion

    private fun onMaxAngleChanged() {
        if (level == null || level!!.isClientSide) return
        rebuildJointSwingLimitIfNeeded()
        sendData()
    }

    fun onNeighborChanged() {
        refreshFrequencySignalsFromNetwork()
        updateRedstoneVector()
    }

    override fun getRenderBoundingBox(): AABB {
        return AABB(worldPosition).inflate(0.5, 1.0, 0.5)
    }

    private fun refreshFrequencySignalsFromNetwork() {
        val level = level ?: return
        if (level.isClientSide) return

        val links = listOfNotNull(link1, link2, link3, link4)
        val networks = Create.REDSTONE_LINK_NETWORK_HANDLER.networksIn(level)
        for (i in links.indices) {
            val link = links[i]
            val key = link.getNetworkKey()
            val network = networks[key]
            if (network == null) {
                setFrequencySignal(i + 1, 0)
                continue
            }
            var maxPower = 0
            for (other in network) {
                if (!other.isAlive()) continue
                if (!RedstoneLinkNetworkHandler.withinRange(link, other)) continue
                maxPower = maxOf(maxPower, other.getTransmittedStrength())
            }
            setFrequencySignal(i + 1, maxPower)
        }
    }

    private fun updateRedstoneVector() {
        val level = level ?: return
        val pos = blockPos
        val facing = this.facing
        val v = Vector3d()

        for (dir in Direction.entries) {
            if (dir.axis == facing.axis) continue
            val signal = level.getSignal(pos.relative(dir), dir)
            if (signal <= 0) continue
            val n = dir.normal
            v.add(n.x.toDouble() * signal, n.y.toDouble() * signal, n.z.toDouble() * signal)
        }

        for (slot in 1..4) {
            val signal = frequencySignals[slot - 1]
            if (signal <= 0) continue
            val dir = GimbalBearingFrequencySlot.getSlotDirection(blockState, slot)
            val n = dir.normal
            v.add(n.x.toDouble() * signal, n.y.toDouble() * signal, n.z.toDouble() * signal)
        }

        v.div(15.0)
        val len = v.length()
        if (len > 1.0) v.div(len)
        redstoneVecLocal = v
    }

    private fun rebuildJointSwingLimitIfNeeded() {
        if (!isRunning) return
        val current = joint as? VSSphericalJoint ?: return
        val newMax = getMaxAngleDeg()
        if (newMax == lastJointMaxAngleDeg) return
        val serverLevel = level as? ServerLevel ?: return
        val limitRad = Math.toRadians(newMax.toDouble()).toFloat().coerceAtLeast(MIN_LIMIT_RAD)
        val newJoint = current.copy(limitCone = VSD6Joint.LimitCone(limitRad, limitRad))
        if (jointID != -1) {
            serverLevel.gtpa.updateJoint(jointID, newJoint)
        }
        joint = newJoint
        lastJointMaxAngleDeg = newMax
    }

    override fun write(tag: CompoundTag, clientPacket: Boolean) {
        super.write(tag, clientPacket)
        tag.putBoolean(ClockworkConstants.Nbt.RUNNING, isRunning)

        tag.putLong("connectedShip", connectedShipId)

        if (jointID != -1) tag.putInt("JointID", jointID)

        tag.putVector3d("RedstoneVec", redstoneVecLocal)

        originalDirection?.let { tag.putInt(ClockworkConstants.Nbt.ORIGINAL_DIRECTION, it.ordinal) }
        AssemblyException.write(tag, lastException)
        tag.putInt("MaxAngleDeg", getMaxAngleDeg())
        tag.putInt("Mode", getMode().ordinal)

        tag.putDouble("BearingAxisLX", bearingAxisLocal.x)
        tag.putDouble("BearingAxisLY", bearingAxisLocal.y)
        tag.putDouble("BearingAxisLZ", bearingAxisLocal.z)
        tag.putDouble("BearingPosSX", bearingPosInSub.x)
        tag.putDouble("BearingPosSY", bearingPosInSub.y)
        tag.putDouble("BearingPosSZ", bearingPosInSub.z)
        tag.putDouble("AssyHostRotX", assemblyHostRotation.x)
        tag.putDouble("AssyHostRotY", assemblyHostRotation.y)
        tag.putDouble("AssyHostRotZ", assemblyHostRotation.z)
        tag.putDouble("AssyHostRotW", assemblyHostRotation.w)

        tag.putDouble("NeutralRotX", neutralRelativeRotation.x)
        tag.putDouble("NeutralRotY", neutralRelativeRotation.y)
        tag.putDouble("NeutralRotZ", neutralRelativeRotation.z)
        tag.putDouble("NeutralRotW", neutralRelativeRotation.w)
        attachedBlock?.let { tag.putLong("AttachedBlock", it.asLong()) }
        writeGimbalDebug(tag)
    }

    override fun read(tag: CompoundTag, clientPacket: Boolean) {
        if (!clientPacket && tag.isEmpty) {
            (level as? ServerLevel)?.let(::removeJointAndDuplicates)
        }
        super.read(tag, clientPacket)
        isRunning = tag.getBoolean(ClockworkConstants.Nbt.RUNNING)
        connectedShipId = if (tag.contains("connectedShip")) tag.getLong("connectedShip") else -1L
        redstoneVecLocal = tag.getVector3d("RedstoneVec") ?: Vector3d()

        jointID = if (tag.contains("JointID")) tag.getInt("JointID") else -1

        if (tag.contains(ClockworkConstants.Nbt.ORIGINAL_DIRECTION)) {
            originalDirection = Direction.entries[tag.getInt(ClockworkConstants.Nbt.ORIGINAL_DIRECTION)]
        }
        lastException = AssemblyException.read(tag)
        if (tag.contains("MaxAngleDeg")) {
            maxAngleBehaviour?.value = tag.getInt("MaxAngleDeg").coerceIn(0, MAX_ANGLE_LIMIT_DEG)
        }
        if (tag.contains("Mode")) {
            modeBehaviour?.setValue(tag.getInt("Mode").coerceIn(0, GimbalMode.entries.size - 1))
        }

        if (tag.contains("BearingAxisLX")) {
            bearingAxisLocal = Vector3d(tag.getDouble("BearingAxisLX"), tag.getDouble("BearingAxisLY"), tag.getDouble("BearingAxisLZ"))
        }
        if (tag.contains("BearingPosSX")) {
            bearingPosInSub = Vector3d(tag.getDouble("BearingPosSX"), tag.getDouble("BearingPosSY"), tag.getDouble("BearingPosSZ"))
        }
        if (tag.contains("AssyHostRotX")) {
            assemblyHostRotation = Quaterniond(
                tag.getDouble("AssyHostRotX"),
                tag.getDouble("AssyHostRotY"),
                tag.getDouble("AssyHostRotZ"),
                tag.getDouble("AssyHostRotW")
            )
        }

        neutralRelativeRotation = if (tag.contains("NeutralRotW")) Quaterniond(
            tag.getDouble("NeutralRotX"), tag.getDouble("NeutralRotY"),
            tag.getDouble("NeutralRotZ"), tag.getDouble("NeutralRotW")) else Quaterniond()
        attachedBlock = if (tag.contains("AttachedBlock")) BlockPos.of(tag.getLong("AttachedBlock")) else null
        readGimbalDebug(tag)
        lastJointMaxAngleDeg = getMaxAngleDeg()
    }

    private fun writeGimbalDebug(tag: CompoundTag) {
        tag.putBoolean("GimbalDebugHasForceData", debugHasForceData)
        tag.putInt("GimbalDebugMode", debugModeOrdinal)
        tag.putDouble("GimbalDebugTargetAngleDeg", debugTargetAngleDeg)
        tag.putDouble("GimbalDebugMass", debugMass)
        tag.putDouble("GimbalDebugRpmAbs", debugRpmAbs)
        tag.putDouble("GimbalDebugMaxForce", debugMaxForce)
        tag.putVector3d("GimbalDebugSubAnchorWorld", debugSubAnchorWorld)
        tag.putVector3d("GimbalDebugHostAnchorWorld", debugHostAnchorWorld)
        tag.putVector3d("GimbalDebugCurrentPointWorld", debugCurrentPointWorld)
        tag.putVector3d("GimbalDebugTargetPointWorld", debugTargetPointWorld)
        tag.putVector3d("GimbalDebugPositionErrorWorld", debugPositionErrorWorld)
        tag.putVector3d("GimbalDebugForceWorld", debugForceWorld)
        tag.putVector3d("GimbalDebugOppositeForceWorld", debugOppositeForceWorld)
        tag.putVector3d("GimbalDebugCurrentAxisWorld", debugCurrentAxisWorld)
        tag.putVector3d("GimbalDebugTargetAxisWorld", debugTargetAxisWorld)
        tag.putVector3d("GimbalDebugRedstoneWorld", debugRedstoneWorld)
        tag.putVector3d("GimbalDebugControlledPointVelocityWorld", debugControlledPointVelocityWorld)
        tag.putVector3d("GimbalDebugTargetPointVelocityWorld", debugTargetPointVelocityWorld)
        tag.putVector3d("GimbalDebugRelativeVelocityWorld", debugRelativeVelocityWorld)
        tag.putVector3d("GimbalDebugSubAnchorVelocityWorld", debugSubAnchorVelocityWorld)
        tag.putVector3d("GimbalDebugHostAnchorVelocityWorld", debugHostAnchorVelocityWorld)
        tag.putVector3d("GimbalDebugAnchorRelativeVelocityWorld", debugAnchorRelativeVelocityWorld)
    }

    private fun readGimbalDebug(tag: CompoundTag) {
        debugHasForceData = tag.getBoolean("GimbalDebugHasForceData")
        if (tag.contains("GimbalDebugMode")) debugModeOrdinal = tag.getInt("GimbalDebugMode")
        if (tag.contains("GimbalDebugTargetAngleDeg")) debugTargetAngleDeg = tag.getDouble("GimbalDebugTargetAngleDeg")
        if (tag.contains("GimbalDebugMass")) debugMass = tag.getDouble("GimbalDebugMass")
        if (tag.contains("GimbalDebugRpmAbs")) debugRpmAbs = tag.getDouble("GimbalDebugRpmAbs")
        if (tag.contains("GimbalDebugMaxForce")) debugMaxForce = tag.getDouble("GimbalDebugMaxForce")
        debugSubAnchorWorld = tag.getVector3d("GimbalDebugSubAnchorWorld") ?: debugSubAnchorWorld
        debugHostAnchorWorld = tag.getVector3d("GimbalDebugHostAnchorWorld") ?: debugHostAnchorWorld
        debugCurrentPointWorld = tag.getVector3d("GimbalDebugCurrentPointWorld") ?: debugCurrentPointWorld
        debugTargetPointWorld = tag.getVector3d("GimbalDebugTargetPointWorld") ?: debugTargetPointWorld
        debugPositionErrorWorld = tag.getVector3d("GimbalDebugPositionErrorWorld") ?: debugPositionErrorWorld
        debugForceWorld = tag.getVector3d("GimbalDebugForceWorld") ?: debugForceWorld
        debugOppositeForceWorld = tag.getVector3d("GimbalDebugOppositeForceWorld") ?: debugOppositeForceWorld
        debugCurrentAxisWorld = tag.getVector3d("GimbalDebugCurrentAxisWorld") ?: debugCurrentAxisWorld
        debugTargetAxisWorld = tag.getVector3d("GimbalDebugTargetAxisWorld") ?: debugTargetAxisWorld
        debugRedstoneWorld = tag.getVector3d("GimbalDebugRedstoneWorld") ?: debugRedstoneWorld
        debugControlledPointVelocityWorld = tag.getVector3d("GimbalDebugControlledPointVelocityWorld") ?: debugControlledPointVelocityWorld
        debugTargetPointVelocityWorld = tag.getVector3d("GimbalDebugTargetPointVelocityWorld") ?: debugTargetPointVelocityWorld
        debugRelativeVelocityWorld = tag.getVector3d("GimbalDebugRelativeVelocityWorld") ?: debugRelativeVelocityWorld
        debugSubAnchorVelocityWorld = tag.getVector3d("GimbalDebugSubAnchorVelocityWorld") ?: debugSubAnchorVelocityWorld
        debugHostAnchorVelocityWorld = tag.getVector3d("GimbalDebugHostAnchorVelocityWorld") ?: debugHostAnchorVelocityWorld
        debugAnchorRelativeVelocityWorld = tag.getVector3d("GimbalDebugAnchorRelativeVelocityWorld") ?: debugAnchorRelativeVelocityWorld
    }

    private fun CompoundTag.putVector3d(key: String, value: Vector3dc) {
        putDouble("${key}x", value.x())
        putDouble("${key}y", value.y())
        putDouble("${key}z", value.z())
    }

    override fun tick() {
        super.tick()
        ticks++
        if (level == null || level!!.isClientSide) return
        val level = level as ServerLevel

        val hostShipId = level.getShipManagingPos(worldPosition)?.id
        if ((isRunning || connectedShipId != -1L) &&
            (connectedShipId == -1L ||
                connectedShipId == hostShipId ||
                level.shipObjectWorld.allShips.getById(connectedShipId) == null)
        ) {
            removeJointAndDuplicates(level)
            resetState()
            return
        }

        if (jointID != -1 && joint == null) {
            joint = level.gtpa.getJointById(jointID)
            if (joint == null) {
                jointID = -1
            } else {
                level.gtpa.removeMatchingJointsExcept(joint!!, jointID)
            }
        }
        tryRestoreJointAfterLoad()
        if (jointID == -1 && joint != null && !jointCreationPending) {
            // Only try to make the joint if the other ship is loaded
            // (we know our ship is loaded... because we're ticking)
            if (level.shipObjectWorld.loadedShips.getById(connectedShipId) != null) {
                val requested = joint!!.serialized()
                val generation = jointCreationGeneration
                jointCreationPending = true
                level.gtpa.addJoint(requested) { id ->
                    if (isRemoved || generation != jointCreationGeneration) {
                        level.gtpa.removeJoint(id)
                        return@addJoint
                    }
                    jointCreationPending = false
                    isRunning = true
                    jointID = id
                    level.gtpa.removeMatchingJointsExcept(requested, id)
                }
            }
        }


        refreshFrequencySignalsFromNetwork()
        refreshKineticConnection()
        tryAssembleNextTick()
        if (isRunning) sendData()
    }

    private fun tryRestoreJointAfterLoad() {
        val serverLevel = level as? ServerLevel ?: return
        if (jointID == -1 && joint == null && isRunning) remakeJoint(serverLevel)
    }

    private fun remakeJoint(serverLevel: ServerLevel) {
        if (joint != null) return
        val hostShipId = serverLevel.getShipObjectManagingPos(worldPosition)?.id
        if (connectedShipId == -1L ||
            connectedShipId == hostShipId ||
            serverLevel.shipObjectWorld.allShips.getById(connectedShipId) == null
        ) {
            resetState()
            return
        }

        val direction = originalDirection ?: blockState.getValue(BearingBlock.FACING)
        if (bearingAxisLocal.lengthSquared() < 1e-12) {
            bearingAxisLocal = direction.normal.toJOMLD()
        }

        val maxAngle = getMaxAngleDeg()
        val limitRad = Math.toRadians(maxAngle.toDouble()).toFloat().coerceAtLeast(MIN_LIMIT_RAD)
        val motions = createGimbalJointMotions()
        val shipRot = directionHingeRotation(direction)

        joint = VSD6Joint(
            shipId0 = connectedShipId,
            pose0 = VSJointPose(getSubJointAnchorLocal(), Quaterniond(neutralRelativeRotation).invert().mul(shipRot)),
            shipId1 = hostShipId,
            pose1 = VSJointPose(getOwnerJointAnchorLocal(), shipRot),
            compliance = 1e-100,
            motions = motions,
            swingLimit = VSD6Joint.LimitCone(limitRad, limitRad)
        )
        lastJointMaxAngleDeg = maxAngle
    }

    private fun createGimbalJointMotions(): EnumMap<VSD6Joint.D6Axis, D6Motion> {
        val motions = EnumMap<VSD6Joint.D6Axis, D6Motion>(D6Axis::class.java)
        motions[D6Axis.X] = D6Motion.LOCKED
        motions[D6Axis.Y] = D6Motion.LOCKED
        motions[D6Axis.Z] = D6Motion.LOCKED
        motions[D6Axis.TWIST] = D6Motion.LOCKED
        motions[D6Axis.SWING1] = D6Motion.LIMITED
        motions[D6Axis.SWING2] = D6Motion.LIMITED
        return motions
    }

    private fun tryAssembleNextTick() {
        if (!assembleNextTick) return
        if (ticks - lastStateChanged <= cooldown) return
        assembleNextTick = false
        if (!isRunning) assemble()
    }

    @OptIn(PhysTickOnly::class)
    private fun assemble() {
        if (level!!.getBlockState(worldPosition).block !is BearingBlock) return
        val level = level as ServerLevel
        originalDirection = blockState.getValue(BearingBlock.FACING)
        val direction = originalDirection!!
        val attachPoint = worldPosition.relative(direction)

        val worldPos: Vector3dc = worldPosition.center.toJOML()
        val axis = direction.normal.toJOMLD()
        val shipOn = level.getShipObjectManagingPos(worldPosition)
        val ownerJointAnchor = Vector3d(worldPos)

        val startPos = Vector3d(worldPos).fma(0.5, axis)
        val endPos = Vector3d(worldPos).fma(1.5, axis)

        fun Vector3d.toVec3() = net.minecraft.world.phys.Vec3(this.x, this.y, this.z)

        val otherPos = level.clipIncludeShips(
            ClipContext(
                (shipOn?.transform?.shipToWorld?.transformPosition(startPos) ?: startPos).toVec3(),
                (shipOn?.transform?.shipToWorld?.transformPosition(endPos) ?: endPos).toVec3(),
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                null
            ), false, shipOn?.id
        )

        val otherShip = level.getShipObjectManagingPos(otherPos.blockPos)?.takeUnless { it.id == shipOn?.id }

        val (otherShipCenterPos, newOtherShip) = if (otherShip == null) {
            val selection: DenseBlockPosSet?
            try {
                selection = collectGlued(level, attachPoint) { pos, _ -> pos != worldPosition }
                selection?.remove(this.blockPos.x, this.blockPos.y, this.blockPos.z)
                lastException = null
            } catch (e: AssemblyException) {
                lastException = e
                sendData()
                return
            }
            if (selection == null) return

            val assembly = assembleToShipFull(level, selection.toSet().map { it.toMinecraft() }.toSet())
            val bounds = assembly.ship.shipAABB!!
            val sourceMin = Vector3d(selection.minOf { it.x() }.toDouble(),
                selection.minOf { it.y() }.toDouble(), selection.minOf { it.z() }.toDouble())
            val delta = Vector3d(bounds.minX().toDouble(), bounds.minY().toDouble(), bounds.minZ().toDouble()).sub(sourceMin)
            val newPos = Vector3d(ownerJointAnchor).add(delta)
            attachedBlock = Vector3d(attachPoint.center.toJOML()).add(delta).let { BlockPos.containing(it.x, it.y, it.z) }
            alignAssembledShip(assembly.ship, shipOn, ownerJointAnchor, Vector3d(newPos).fma(-0.15, axis))
            Pair(newPos, assembly.ship)
        } else {
            attachedBlock = otherPos.blockPos.immutable()
            val anchorLocal = BearingAttachmentGeometry.anchor(otherPos.blockPos, otherPos.direction, .65)
            Pair(anchorLocal, otherShip)
        }

        connectedShipId = newOtherShip.id
        val rotInWorld = shipOn?.transform?.shipToWorldRotation?.let { Quaterniond(it) } ?: Quaterniond()
        neutralRelativeRotation = if (otherShip == null) Quaterniond(rotInWorld).invert().mul(newOtherShip.transform.shipToWorldRotation)
            else BearingAttachmentGeometry.neutral(direction, otherPos.direction, rotInWorld, otherShip.transform.shipToWorldRotation)
        bearingAxisLocal = neutralRelativeRotation.transformInverse(axis, Vector3d())
        val subJointAnchor = if (otherShip == null) Vector3d(otherShipCenterPos).fma(-0.15, bearingAxisLocal)
            else Vector3d(otherShipCenterPos)
        bearingPosInSub = Vector3d(subJointAnchor).fma(0.15, bearingAxisLocal)
        val hostFrame = directionHingeRotation(direction)
        val pose0 = VSJointPose(subJointAnchor, Quaterniond(neutralRelativeRotation).invert().mul(hostFrame))
        val pose1 = VSJointPose(ownerJointAnchor, hostFrame)

        val maxAngle = getMaxAngleDeg()
        val limitRad = Math.toRadians(maxAngle.toDouble()).toFloat().coerceAtLeast(MIN_LIMIT_RAD)
        val motions = createGimbalJointMotions()

        joint = VSD6Joint(
            shipId0 = connectedShipId,
            pose0 = pose0,
            shipId1 = shipOn?.id,
            pose1 = pose1,
            compliance = 1e-100,
            motions = motions,
            swingLimit = VSD6Joint.LimitCone(limitRad,limitRad)
        )
        assemblyHostRotation = rotInWorld
        lastJointMaxAngleDeg = maxAngle

        sendData()
        updateGeneratedRotation()
        attachKinetics()
    }

    private fun removeJointAndDuplicates(serverLevel: ServerLevel) {
        jointCreationGeneration++
        jointCreationPending = false
        val ids = linkedSetOf<Int>()
        if (jointID != -1) ids.add(jointID)
        val trackedJoint = joint ?: jointID.takeIf { it != -1 }?.let(serverLevel.gtpa::getJointById)
        trackedJoint?.let { ids.addAll(serverLevel.gtpa.findMatchingJointIds(it)) }
        ids.forEach { serverLevel.gtpa.removeJoint(it) }
        joint = null
        jointID = -1
    }

    fun disassemble() {
        if (!isRunning && connectedShipId == -1L) return
        if (ticks - lastStateChanged <= cooldown) return
        if (connectedShipId == -1L || level!!.isClientSide) {
            resetState()
            return
        }
        val level = level as ServerLevel
        val subShip = level.shipObjectWorld.loadedShips.getById(connectedShipId) ?: run {
            removeJointAndDuplicates(level)
            resetState()
            return
        }
        val mainShip = level.getShipObjectManagingPos(worldPosition)
        val direction = originalDirection ?: blockState.getValue(BearingBlock.FACING)

        val targetRot = mainShip?.transform?.shipToWorldRotation?.let { Quaterniond(it) } ?: Quaterniond()
        val scaling = mainShip?.transform?.shipToWorldScaling ?: Vector3d(1.0, 1.0, 1.0)
        val posInWorld = mainShip?.transform?.shipToWorld?.transformPosition(
            Vector3d(worldPosition.relative(direction).center.toJOML()).sub(getAttachedBlock().center.toJOML()).add(subShip.inertiaData.centerOfMass), Vector3d()
        ) ?: Vector3d(worldPosition.relative(direction).center.toJOML()).sub(getAttachedBlock().center.toJOML()).add(subShip.inertiaData.centerOfMass)
        subShip.unsafeSetTransform(
            BodyTransformFactory.create(posInWorld, targetRot, scaling, subShip.inertiaData.centerOfMass)
        )

        val inMain = worldPosition.relative(direction, 1)
        val inSubship = getAttachedBlock()

        val aabb = subShip.shipAABB!!
        val blocks = DenseBlockPosSet()
        for (x in aabb.minX() - 1 until aabb.maxX() + 1)
            for (z in aabb.minZ() - 1 until aabb.maxZ() + 1)
                for (y in aabb.minY() - 1 until aabb.maxY() + 1)
                    blocks.add(x, y, z)

        val subCouldSplit = subShip.getAttachment<SplittingDisablerAttachment>()?.let {
            if (it.canSplit()) { it.disableSplitting(); true } else false
        } ?: false
        val mainCouldSplit = mainShip?.getAttachment<SplittingDisablerAttachment>()?.let {
            if (it.canSplit()) { it.disableSplitting(); true } else false
        } ?: false

        val moved = PhysBearingAssembler.moveBlocksFromTo(level, blocks, true, inSubship, inMain, subShip, mainShip)

        if (subCouldSplit) subShip.getAttachment<SplittingDisablerAttachment>()?.enableSplitting()
        if (mainCouldSplit) mainShip?.getAttachment<SplittingDisablerAttachment>()?.enableSplitting()

        if (!moved) return
        removeJointAndDuplicates(level)
        lastStateChanged = ticks
        resetState()
        detachKinetics()
    }

    private fun resetState() {
        jointCreationGeneration++
        jointCreationPending = false
        attachedBlock = null
        neutralRelativeRotation = Quaterniond()
        connectedShipId = -1L
        isRunning = false
        assembleNextTick = false
        joint = null
        jointID = -1
        clearGimbalDebugSnapshot()
        sendData()
        updateGeneratedRotation()
    }

    override fun remove() {
        val serverLevel = level as? ServerLevel
        if (serverLevel != null) {
            removeJointAndDuplicates(serverLevel)
        }
        super.remove()
    }

    override fun destroy() {
        // remove kinetic propagation
        remove()
        super.destroy()
        val level = level ?: return
        if (level.isClientSide || level !is ServerLevel) return
        removeJointAndDuplicates(level)
        resetState()
    }

    override fun physTick(physShip: PhysShip?, physLevel: PhysLevel) {
        if (isRemoved || !isRunning || joint == null) {
            clearGimbalDebugSnapshot()
            return
        }
        val subShip = physLevel.getShipById(connectedShipId) ?: run {
            clearGimbalDebugSnapshot()
            return
        }
        clearGimbalDebugSnapshot()
        if (subShip.isStatic) {
            clearDrive(physLevel)
            return
        }

        val rsLocal = redstoneVecLocal
        val rsLen = min(rsLocal.length(), 1.0)
        val tiltAngleRad = rsLen * getControllerTargetLimitRad()
        val mode = getMode()

        val mass = subShip.mass
        if (mass <= 0.0) return
        val rpmAbs = abs(getSpeed()).toDouble()
        if (rpmAbs < 1e-3) {
            clearDrive(physLevel)
            return
        }

        val hostRot = physShip?.transform?.shipToWorldRotation?.let { Quaterniond(it) } ?: Quaterniond()
        val refRot = if (mode == GimbalMode.GYROSCOPIC) Quaterniond(assemblyHostRotation) else hostRot
        val hostAnchorLocal = getOwnerJointAnchorLocal()
        val hostAnchorWorld = physShip?.transform?.shipToWorld?.transformPosition(hostAnchorLocal, Vector3d())
            ?: Vector3d(hostAnchorLocal)
        val subAnchorLocal = getSubJointAnchorLocal()
        val centerOfMassLocal = Vector3d(subShip.centerOfMass)
        val subAnchorWorld = subShip.transform.shipToWorld.transformPosition(subAnchorLocal, Vector3d())
        val currentAxisWorld = Vector3d(bearingAxisLocal).rotate(subShip.transform.shipToWorldRotation, Vector3d())
        val subAnchorVelocity = getPointVelocityWorld(subShip, subAnchorWorld)
        val hostAnchorVelocity = physShip?.let { getPointVelocityWorld(it, hostAnchorWorld) } ?: Vector3d()

        if (mode == GimbalMode.UNLOCKED) {
            clearDrive(physLevel)
            val forceApplicationLocal = centerOfMassLocal
            val forceApplicationWorld = subShip.transform.shipToWorld.transformPosition(forceApplicationLocal, Vector3d())
            if (rsLen < 1e-6) return
            val forceDir = Vector3d(rsLocal).rotate(hostRot)
            val forceLen = forceDir.length()
            if (forceLen < 1e-9) return
            val forceDirUnit = forceDir.div(forceLen, Vector3d())
            val forceMag = rsLen * ClockworkConfig.SERVER.gimbal.gimbalUnlockedForcePerRpmPerKg * rpmAbs * mass
            val force = forceDirUnit.mul(forceMag, Vector3d())
            setGimbalDebugSnapshot(
                mode = mode,
                targetAngleDeg = Math.toDegrees(tiltAngleRad),
                mass = mass,
                rpmAbs = rpmAbs,
                maxForce = forceMag,
                subAnchorWorld = subAnchorWorld,
                hostAnchorWorld = hostAnchorWorld,
                currentPointWorld = forceApplicationWorld,
                targetPointWorld = forceApplicationWorld,
                positionErrorWorld = Vector3d(),
                forceWorld = force,
                oppositeForceWorld = Vector3d(force).mul(-1.0),
                currentAxisWorld = currentAxisWorld,
                targetAxisWorld = Vector3d(forceDirUnit),
                redstoneWorld = Vector3d(forceDirUnit).mul(rsLen),
                controlledPointVelocityWorld = getPointVelocityWorld(subShip, forceApplicationWorld),
                targetPointVelocityWorld = Vector3d(),
                relativeVelocityWorld = Vector3d(),
                subAnchorVelocityWorld = subAnchorVelocity,
                hostAnchorVelocityWorld = hostAnchorVelocity,
                anchorRelativeVelocityWorld = subAnchorVelocity.sub(hostAnchorVelocity, Vector3d())
            )
            applyForcePair(subShip, physShip, force, forceApplicationLocal, hostAnchorLocal)
            return
        }

        val targetRot = getTargetRotation(refRot, rsLocal, rsLen, tiltAngleRad)
        val targetAxisWorld = Vector3d(bearingAxisLocal).rotate(targetRot, Vector3d())
        val redstoneWorld = if (rsLen > 1e-6) Vector3d(rsLocal).rotate(refRot) else Vector3d()
        val controlledPointLocal = getControlledForcePointLocal(
            subShip,
            subAnchorLocal,
            centerOfMassLocal,
            rsLocal,
            rsLen,
            currentAxisWorld,
            targetAxisWorld
        )
        val forceApplicationLocal = controlledPointLocal
        val targetOffsetWorld = controlledPointLocal.sub(subAnchorLocal, Vector3d()).rotate(targetRot)
        val targetPointWorld = Vector3d(hostAnchorWorld).add(targetOffsetWorld)
        val currentPointWorld = subShip.transform.shipToWorld.transformPosition(controlledPointLocal, Vector3d())

        val positionError = targetPointWorld.sub(currentPointWorld, Vector3d())

        val subPointVelocity = getPointVelocityWorld(subShip, currentPointWorld)
        val targetPointVelocity = getTargetPointVelocityWorld(physShip, hostAnchorWorld, targetOffsetWorld, mode)
        val relativeVelocity = subPointVelocity.sub(targetPointVelocity, Vector3d())

        val kp = ClockworkConfig.SERVER.gimbal.gimbalPositionErrorMultiplier
        val kd = ClockworkConfig.SERVER.gimbal.gimbalVelocityErrorMultiplier
        val desiredControlledPointAcceleration = positionError.mul(kp, Vector3d())
            .sub(relativeVelocity.mul(kd, Vector3d()))
        val force = desiredControlledPointAcceleration.mul(mass)
        if (!force.isFiniteVec()) return

        val maxForce = ClockworkConfig.SERVER.gimbal.gimbalMaxForcePerRpmPerKg * rpmAbs * mass
        if (maxForce > 0.0 && force.lengthSquared() > maxForce * maxForce) {
            force.normalize(maxForce)
        }
        if (positionError.lengthSquared() < 1e-12 && relativeVelocity.lengthSquared() < 1e-12) {
            force.set(0.0, 0.0, 0.0)
        }
        setGimbalDebugSnapshot(
            mode = mode,
            targetAngleDeg = Math.toDegrees(tiltAngleRad),
            mass = mass,
            rpmAbs = rpmAbs,
            maxForce = maxForce,
            subAnchorWorld = subAnchorWorld,
            hostAnchorWorld = hostAnchorWorld,
            currentPointWorld = currentPointWorld,
            targetPointWorld = targetPointWorld,
            positionErrorWorld = positionError,
            forceWorld = force,
            oppositeForceWorld = Vector3d(force).mul(-1.0),
            currentAxisWorld = currentAxisWorld,
            targetAxisWorld = targetAxisWorld,
            redstoneWorld = redstoneWorld,
            controlledPointVelocityWorld = subPointVelocity,
            targetPointVelocityWorld = targetPointVelocity,
            relativeVelocityWorld = relativeVelocity,
            subAnchorVelocityWorld = subAnchorVelocity,
            hostAnchorVelocityWorld = hostAnchorVelocity,
            anchorRelativeVelocityWorld = subAnchorVelocity.sub(hostAnchorVelocity, Vector3d())
        )
        if (updateDrive(physLevel, hostRot, targetRot, rpmAbs,
                subShip.transform.shipToWorldRotation,
                if (mode == GimbalMode.GYROSCOPIC) physShip?.angularVelocity ?: Vector3d() else Vector3d(),
                swingAxisWorld =
                subShip.transform.shipToWorldRotation.transform(
                    getSwingAxisLocal(subShip, rsLocal, rsLen, currentAxisWorld, targetAxisWorld), Vector3d()))) {
            debugForceWorld = Vector3d()
            debugOppositeForceWorld = Vector3d()
            debugMaxForce = 0.0
        } else {
            applyForcePair(subShip, physShip, force, forceApplicationLocal, hostAnchorLocal)
        }
    }

    private fun clearDrive(level: PhysLevel) {
        val physics = level as? VsiPhysLevel ?: return
        if (BearingDriveSupport.clearDrive(physics, jointID))
            joint = physics.getJointById(jointID) ?: joint
    }

    private fun updateDrive(level: PhysLevel, hostRotation: Quaterniond,
                            targetRotation: Quaterniond, rpm: Double, subRotation: Quaterniondc,
                            targetRelativeVelocity: Vector3dc, swingAxisWorld: Vector3dc): Boolean {
        val physics = level as? VsiPhysLevel ?: return false
        val current = physics.getJointById(jointID) as? VSD6Joint ?: return false
        if (!BearingDriveSupport.supportsAngularDrives())
            return !BearingDriveSupport.clearDrive(physics, jointID)
        val inertia = BearingDriveSupport.effectiveInertia(physics, jointID, current, swingAxisWorld)
        if (inertia <= 0.0) {
            clearDrive(level)
            return true
        }
        val target = BearingDriveSupport.gimbalTarget(current, hostRotation, targetRotation)
        val drives = EnumMap<VSD6Joint.D6Drive, VSD6Joint.D6JointDrive>(VSD6Joint.D6Drive::class.java)
        drives[VSD6Joint.D6Drive.SWING] = VSD6Joint.D6JointDrive(
            BearingDriveSupport.finiteGain(inertia * ClockworkConfig.SERVER.gimbal.gimbalPositionErrorMultiplier),
            BearingDriveSupport.finiteGain(inertia * ClockworkConfig.SERVER.gimbal.gimbalVelocityErrorMultiplier),
            if (ClockworkConfig.SERVER.gimbal.gimbalMaxForcePerRpmPerKg > 0.0)
                BearingDriveSupport.finiteGain(inertia * ClockworkConfig.SERVER.gimbal.gimbalMaxForcePerRpmPerKg * rpm)
            else Float.POSITIVE_INFINITY)
        val velocity = Quaterniond(subRotation).mul(current.pose0.rot)
            .transformInverse(targetRelativeVelocity, Vector3d())
        val updated = current.copy(drives = drives,
            drivePosition = VSD6Joint.DrivePosition(VSJointPose(Vector3d(), target)),
            driveVelocity = VSD6Joint.DriveVelocity(Vector3f(),
                Vector3f(velocity.x.toFloat(), velocity.y.toFloat(), velocity.z.toFloat())))
        updated.shouldBeSerialized = current.shouldBeSerialized
        if (current == updated) return true
        if (!physics.updateJoint(jointID, updated)) return true
        joint = updated
        return true
    }

    private fun getOwnerJointAnchorLocal(): Vector3d =
        Vector3d(worldPosition.center.toJOML())

    private fun getSubJointAnchorLocal(): Vector3d =
        Vector3d(bearingPosInSub).fma(-0.15, bearingAxisLocal)

    private fun getControllerTargetLimitRad(): Double {
        val physicalLimitRad = Math.toRadians(getMaxAngleDeg().toDouble())
        val marginRad = min(
            physicalLimitRad * CONTROLLER_LIMIT_MARGIN_FRACTION,
            Math.toRadians(CONTROLLER_LIMIT_MARGIN_DEG)
        )
        return (physicalLimitRad - marginRad).coerceAtLeast(0.0)
    }

    private fun getControlledForcePointLocal(
        subShip: PhysShip,
        subAnchorLocal: Vector3dc,
        centerOfMassLocal: Vector3dc,
        rsLocal: Vector3dc,
        rsLen: Double,
        currentAxisWorld: Vector3dc,
        targetAxisWorld: Vector3dc
    ): Vector3d {
        val swingAxisLocal = getSwingAxisLocal(subShip, rsLocal, rsLen, currentAxisWorld, targetAxisWorld)
        val centerLeverSq = centerOfMassLocal.sub(subAnchorLocal, Vector3d())
            .cross(swingAxisLocal, Vector3d())
            .lengthSquared()
        if (centerLeverSq >= MIN_CONTROL_LEVER_ARM_BLOCKS * MIN_CONTROL_LEVER_ARM_BLOCKS) {
            return Vector3d(centerOfMassLocal)
        }

        return Vector3d(centerOfMassLocal).fma(
            CONTROL_FORCE_POINT_OFFSET_BLOCKS,
            getFallbackForcePointDirectionLocal(swingAxisLocal)
        )
    }

    private fun getSwingAxisLocal(
        subShip: PhysShip,
        rsLocal: Vector3dc,
        rsLen: Double,
        currentAxisWorld: Vector3dc,
        targetAxisWorld: Vector3dc
    ): Vector3d {
        if (rsLen > 1e-6) {
            val tiltDirLocal = neutralRelativeRotation.transformInverse(rsLocal, Vector3d()).normalize()
            val swingAxisLocal = Vector3d(bearingAxisLocal).cross(tiltDirLocal, Vector3d())
            val axisLen = swingAxisLocal.length()
            if (axisLen > 1e-9) return swingAxisLocal.div(axisLen)
        }

        val swingAxisWorld = Vector3d(currentAxisWorld).cross(targetAxisWorld, Vector3d())
        val axisLen = swingAxisWorld.length()
        if (axisLen > 1e-9) {
            return subShip.transform.worldToShip.transformDirection(swingAxisWorld.div(axisLen), Vector3d()).normalize()
        }

        return getPerpendicularDirectionLocal(bearingAxisLocal)
    }

    private fun getFallbackForcePointDirectionLocal(swingAxisLocal: Vector3dc): Vector3d {
        val direction = Vector3d(swingAxisLocal).cross(bearingAxisLocal, Vector3d())
        if (direction.lengthSquared() > 1e-12) return direction.normalize()
        return getPerpendicularDirectionLocal(swingAxisLocal)
    }

    private fun getPerpendicularDirectionLocal(axisLocal: Vector3dc): Vector3d {
        val seed = if (abs(axisLocal.y()) < 0.9) Vector3d(0.0, 1.0, 0.0) else Vector3d(1.0, 0.0, 0.0)
        return Vector3d(axisLocal).cross(seed, Vector3d()).normalize()
    }

    private fun getTargetRotation(refRot: Quaterniond, rsLocal: Vector3dc, rsLen: Double, tiltAngleRad: Double): Quaterniond {
        val targetRot = Quaterniond(refRot).mul(neutralRelativeRotation)
        if (rsLen <= 1e-6 || tiltAngleRad <= 1e-9) return targetRot

        val tiltDirLocal = neutralRelativeRotation.transformInverse(rsLocal, Vector3d()).normalize()
        val tiltAxisLocal = Vector3d(bearingAxisLocal).cross(tiltDirLocal, Vector3d())
        val axisLen = tiltAxisLocal.length()
        if (axisLen < 1e-9) return targetRot

        val tiltRot = Quaterniond(AxisAngle4d(tiltAngleRad, tiltAxisLocal.div(axisLen)))
        return targetRot.mul(tiltRot).normalize()
    }

    private fun getPointVelocityWorld(ship: PhysShip, pointWorld: Vector3dc): Vector3d {
        val offset = pointWorld.sub(ship.transform.positionInWorld, Vector3d())
        return Vector3d(ship.angularVelocity).cross(offset, Vector3d()).add(ship.velocity)
    }

    private fun getTargetPointVelocityWorld(
        hostShip: PhysShip?,
        hostAnchorWorld: Vector3dc,
        targetOffsetWorld: Vector3dc,
        mode: GimbalMode
    ): Vector3d {
        if (hostShip == null) return Vector3d()
        val velocity = getPointVelocityWorld(hostShip, hostAnchorWorld)
        if (mode == GimbalMode.LOCKED) {
            velocity.add(Vector3d(hostShip.angularVelocity).cross(targetOffsetWorld, Vector3d()))
        }
        return velocity
    }

    private fun applyForcePair(
        subShip: PhysShip,
        hostShip: PhysShip?,
        force: Vector3dc,
        subForceApplicationLocal: Vector3dc,
        hostAnchorLocal: Vector3dc
    ) {
        if (!force.isFiniteVec()) return
        subShip.applyWorldForceToModelPos(force, Vector3d(subForceApplicationLocal))
        hostShip?.applyWorldForceToModelPos(Vector3d(force).mul(-1.0), Vector3d(hostAnchorLocal))
    }

    private fun setGimbalDebugSnapshot(
        mode: GimbalMode,
        targetAngleDeg: Double,
        mass: Double,
        rpmAbs: Double,
        maxForce: Double,
        subAnchorWorld: Vector3dc,
        hostAnchorWorld: Vector3dc,
        currentPointWorld: Vector3dc,
        targetPointWorld: Vector3dc,
        positionErrorWorld: Vector3dc,
        forceWorld: Vector3dc,
        oppositeForceWorld: Vector3dc,
        currentAxisWorld: Vector3dc,
        targetAxisWorld: Vector3dc,
        redstoneWorld: Vector3dc,
        controlledPointVelocityWorld: Vector3dc,
        targetPointVelocityWorld: Vector3dc,
        relativeVelocityWorld: Vector3dc,
        subAnchorVelocityWorld: Vector3dc,
        hostAnchorVelocityWorld: Vector3dc,
        anchorRelativeVelocityWorld: Vector3dc
    ) {
        debugHasForceData = true
        debugModeOrdinal = mode.ordinal
        debugTargetAngleDeg = targetAngleDeg
        debugMass = mass
        debugRpmAbs = rpmAbs
        debugMaxForce = maxForce
        debugSubAnchorWorld = Vector3d(subAnchorWorld)
        debugHostAnchorWorld = Vector3d(hostAnchorWorld)
        debugCurrentPointWorld = Vector3d(currentPointWorld)
        debugTargetPointWorld = Vector3d(targetPointWorld)
        debugPositionErrorWorld = Vector3d(positionErrorWorld)
        debugForceWorld = Vector3d(forceWorld)
        debugOppositeForceWorld = Vector3d(oppositeForceWorld)
        debugCurrentAxisWorld = Vector3d(currentAxisWorld)
        debugTargetAxisWorld = Vector3d(targetAxisWorld)
        debugRedstoneWorld = Vector3d(redstoneWorld)
        debugControlledPointVelocityWorld = Vector3d(controlledPointVelocityWorld)
        debugTargetPointVelocityWorld = Vector3d(targetPointVelocityWorld)
        debugRelativeVelocityWorld = Vector3d(relativeVelocityWorld)
        debugSubAnchorVelocityWorld = Vector3d(subAnchorVelocityWorld)
        debugHostAnchorVelocityWorld = Vector3d(hostAnchorVelocityWorld)
        debugAnchorRelativeVelocityWorld = Vector3d(anchorRelativeVelocityWorld)
    }

    private fun clearGimbalDebugSnapshot() {
        debugHasForceData = false
        debugMaxForce = 0.0
        debugForceWorld = Vector3d()
        debugOppositeForceWorld = Vector3d()
        debugPositionErrorWorld = Vector3d()
        debugControlledPointVelocityWorld = Vector3d()
        debugTargetPointVelocityWorld = Vector3d()
        debugRelativeVelocityWorld = Vector3d()
        debugSubAnchorVelocityWorld = Vector3d()
        debugHostAnchorVelocityWorld = Vector3d()
        debugAnchorRelativeVelocityWorld = Vector3d()
    }

    private fun Vector3dc.isFiniteVec(): Boolean =
        java.lang.Double.isFinite(x()) && java.lang.Double.isFinite(y()) && java.lang.Double.isFinite(z())

    override fun getInterpolatedAngle(partialTicks: Float): Float = 0f
    override fun isWoodenTop(): Boolean = false
    override fun setAngle(forcedAngle: Float) { /* no-op: gimbal does not have a single-axis angle */ }

    override fun attach(contraption: ControlledContraptionEntity) {}
    override fun onStall() { if (!level!!.isClientSide) sendData() }
    override fun isValid(): Boolean = !isRemoved
    override fun isAttachedTo(contraption: AbstractContraptionEntity): Boolean = false
    override fun getLastAssemblyException(): AssemblyException? = lastException
    override fun getBlockPosition(): BlockPos = worldPosition

    private class ModeSlot : DirectionalExtenderScrollOptionSlot({ state, dir ->
        dir.axis != state.getValue(BearingBlock.FACING).axis
    }) {
        override fun getSouthLocation(): Vec3 {
            return VecHelper.voxelSpace(8.0, 8.0, 14.0)
        }

        override fun getLocalOffset(level: LevelAccessor, pos: BlockPos, state: BlockState): Vec3 {
            return super.getLocalOffset(level, pos, state)
                .add(
                    Vec3.atLowerCornerOf(state.getValue(BlockStateProperties.FACING).normal)
                        .scale((2 / 16f).toDouble())
                )
        }

        override fun getScale(): Float = 0.2f
    }


    private class MaxAngleSlot : DirectionalExtenderScrollOptionSlot({ state, dir ->
        dir.axis != state.getValue(BearingBlock.FACING).axis
    }) {
        override fun getSouthLocation(): Vec3 {
            return VecHelper.voxelSpace(8.0, 8.0, 14.0)
        }

        override fun getLocalOffset(level: LevelAccessor, pos: BlockPos, state: BlockState): Vec3 {
            return super.getLocalOffset(level, pos, state)
                .add(
                    Vec3.atLowerCornerOf(state.getValue(BlockStateProperties.FACING).normal)
                        .scale((2 / 16f).toDouble())
                )
        }

        override fun getScale(): Float = 0.2f
    }

    class MaxAngleScrollValueBehaviour(
        label: Component,
        be: com.simibubi.create.foundation.blockEntity.SmartBlockEntity,
        slot: ValueBoxTransform
    ) : ScrollValueBehaviour(label, be, slot) {
        override fun getType(): BehaviourType<*> = TYPE
        override fun netId(): Int = NET_ID

        override fun isActive(): Boolean {
            if (!super.isActive()) return false

            // On the client, hide the box if the player is holding a wrench in either hand
            val level = blockEntity.level
            if (level != null && level.isClientSide) {
                val player = net.minecraft.client.Minecraft.getInstance().player
                if (player != null) {
                    val isHoldingWrench = com.simibubi.create.AllTags.AllItemTags.WRENCH.matches(player.mainHandItem) ||
                            com.simibubi.create.AllTags.AllItemTags.WRENCH.matches(player.offhandItem)
                    if (isHoldingWrench) return false
                }
            }
            return true
        }

        override fun write(nbt: CompoundTag, clientPacket: Boolean) {
            nbt.putInt(NBT_KEY, value)
        }

        override fun read(nbt: CompoundTag, clientPacket: Boolean) {
            if (nbt.contains(NBT_KEY)) value = nbt.getInt(NBT_KEY)
        }

        companion object {
            @JvmField val TYPE = BehaviourType<MaxAngleScrollValueBehaviour>()
            private const val NET_ID = 1
            private const val NBT_KEY = "GimbalMaxAngleScrollValue"
        }
    }

    private fun directionHingeRotation(localDirection: Direction): Quaterniond {
        val base: Quaterniond = when (localDirection) {
            Direction.UP -> Quaterniond()
            Direction.DOWN -> Quaterniond(AxisAngle4d(Math.PI, Vector3d(1.0, 0.0, 0.0)))
            Direction.NORTH -> Quaterniond(AxisAngle4d(Math.PI, Vector3d(0.0, 1.0, 0.0))).mul(
                Quaterniond(AxisAngle4d(Math.PI / 2.0, Vector3d(1.0, 0.0, 0.0)))
            ).normalize()
            Direction.EAST -> Quaterniond(AxisAngle4d(0.5 * Math.PI, Vector3d(0.0, 1.0, 0.0))).mul(
                Quaterniond(AxisAngle4d(Math.PI / 2.0, Vector3d(1.0, 0.0, 0.0)))
            ).normalize()
            Direction.SOUTH -> Quaterniond(AxisAngle4d(Math.PI / 2.0, Vector3d(1.0, 0.0, 0.0))).normalize()
            Direction.WEST -> Quaterniond(AxisAngle4d(1.5 * Math.PI, Vector3d(0.0, 1.0, 0.0))).mul(
                Quaterniond(AxisAngle4d(Math.PI / 2.0, Vector3d(1.0, 0.0, 0.0)))
            ).normalize()
        }
        return base.mul(
            Quaterniond(AxisAngle4d(Math.toRadians(90.0), 0.0, 0.0, 1.0)),
            Quaterniond()
        ).normalize()
    }

    fun getInterpolatedCoreAngle(partialTicks: Float): Float {
        previousCoreAngle = coreAngle
        coreAngle++
        if (coreAngle == 360f) {
            coreAngle = 0f
        }
        return if (isVirtual) Mth.lerp(partialTicks + .5f, previousCoreAngle, coreAngle) else Mth.lerp(
            partialTicks,
            coreAngle,
            coreAngle + 4f
        )
    }

    fun getAngleForBe(be: KineticBlockEntity, pos: BlockPos?, axis: Direction.Axis?): Float {
        val time = AnimationTickHolder.getRenderTime(be.getLevel())
        val offset = KineticBlockEntityRenderer.getRotationOffsetForPosition(be, pos, axis)
        val angle = ((time * be.getSpeed() * 3f / 10 + offset) % 360) / 180 * Math.PI.toFloat()
        return angle
    }

    companion object {
        private val READINGS = listOf("tilt", "tilt_1", "tilt_2", "tilt_speed", "target_tilt", "tilt_error").map {
            ThinkableReading(it, Component.translatable("thinkable.vs_clockwork.reading.gimbal.$it"))
        }
        const val DEFAULT_MAX_ANGLE_DEG = 45
        const val MAX_ANGLE_LIMIT_DEG = 60
        private const val MIN_LIMIT_RAD = 1e-3f
        private const val CONTROLLER_LIMIT_MARGIN_DEG = 1.0
        private const val CONTROLLER_LIMIT_MARGIN_FRACTION = 0.02
        private const val MIN_CONTROL_LEVER_ARM_BLOCKS = 0.15
        private const val CONTROL_FORCE_POINT_OFFSET_BLOCKS = 0.15

        fun maxAngleAxisFor(facingAxis: Direction.Axis): Direction.Axis = when (facingAxis) {
            Direction.Axis.X -> Direction.Axis.Z
            Direction.Axis.Y -> Direction.Axis.Z
            Direction.Axis.Z -> Direction.Axis.Y
        }
    }
}
