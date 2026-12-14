package org.valkyrienskies.clockwork.content.contraptions.propeller

import com.simibubi.create.AllSoundEvents
import com.simibubi.create.AllTags
import com.simibubi.create.content.contraptions.AbstractContraptionEntity
import com.simibubi.create.content.contraptions.AssemblyException
import com.simibubi.create.content.contraptions.ControlledContraptionEntity
import com.simibubi.create.content.contraptions.bearing.BearingBlock
import com.simibubi.create.content.contraptions.bearing.IBearingBlockEntity
import com.simibubi.create.content.kinetics.base.KineticBlockEntity
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.INamedIconOptions
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollOptionBehaviour
import com.simibubi.create.foundation.gui.AllIcons
import com.simibubi.create.foundation.utility.ServerSpeedProvider
import net.createmod.catnip.lang.Lang
import net.fabricmc.api.EnvType
import net.fabricmc.api.Environment
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.Direction.Axis
import net.minecraft.core.Direction.AxisDirection.POSITIVE
import net.minecraft.nbt.CompoundTag
import net.minecraft.server.level.ServerLevel
import net.minecraft.util.Mth
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import org.joml.Quaterniondc
import org.joml.Vector3d
import org.joml.Vector3dc
import org.joml.Vector3ic
import org.valkyrienskies.clockwork.ClockworkBlocks
import org.valkyrienskies.clockwork.ClockworkLang
import org.valkyrienskies.clockwork.ClockworkPackets
import org.valkyrienskies.clockwork.ClockworkSoundScapes
import org.valkyrienskies.clockwork.ClockworkSounds
import org.valkyrienskies.clockwork.client.render.BladeAngleSyncPacket
import org.valkyrienskies.clockwork.content.contraptions.propeller.blades.BladeData
import org.valkyrienskies.clockwork.content.contraptions.propeller.contraption.PropellerContraption
import org.valkyrienskies.clockwork.content.contraptions.propeller.copter.CopterBearingBlock
import org.valkyrienskies.clockwork.content.contraptions.propeller.data.PropCreateData
import org.valkyrienskies.clockwork.content.contraptions.propeller.data.PropData
import org.valkyrienskies.clockwork.content.contraptions.propeller.data.PropUpdateData
import org.valkyrienskies.clockwork.content.forces.PropellerController
import org.valkyrienskies.clockwork.content.generic.IForceApplierBE
import org.valkyrienskies.clockwork.util.blocktype.SyncableStoragePacket
import org.valkyrienskies.clockwork.util.sound.PropellerSoundInstance
import org.valkyrienskies.mod.common.getLoadedShipManagingPos
import org.valkyrienskies.mod.common.util.toJOML
import org.valkyrienskies.mod.common.util.toJOMLD
import kotlin.math.abs
import kotlin.math.absoluteValue
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

open class PropellerBearingBlockEntity(type: BlockEntityType<*>, pos: BlockPos, state: BlockState, val brass: Boolean = false) : KineticBlockEntity(type, pos, state), IBearingBlockEntity, IForceApplierBE<PropUpdateData, PropData, PropCreateData, PropellerController>, org.valkyrienskies.clockwork.content.curiosities.aeronaut.AeronautForceSource {

    override fun addPotentialForces(level: ServerLevel, ship: org.valkyrienskies.core.api.ships.LoadedServerShip,
        thrust: org.valkyrienskies.clockwork.content.curiosities.aeronaut.AeronautForceAccumulator) {
        org.valkyrienskies.clockwork.content.curiosities.aeronaut.AeronautPropellerReadout.potential(this, ship, thrust)
    }

    var sailPositions: MutableList<Vector3ic> = ArrayList()
    var blades: MutableList<BladeData> = ArrayList()
    private var sailRadius = 0.0
    private var waterSample: PropellerSubmersion? = null
    override var physID: Int = -1

    var propellerContraption: ControlledContraptionEntity? = null

    @Environment(value = EnvType.CLIENT)
    var soundInstance: PropellerSoundInstance? = null

    var targetOmega = 0.0
    var currentOmega = 0.0
    var previousOmega = 0.0

    var angle = 0.0
    var previousAngle = 0.0

    var active = false
    @Volatile
    var running = false

    var starting = false
    var startingProgress = 0.0

    @Volatile
    var stopping = false
    var disassemblyProgress = 0.0
    var totalDisassemblyTime = 0.0

    var assembleNextTick = false
    var assembleCooldown = 0

    var clientAngleDiff = 0.0f

    var lastException: AssemblyException? = null

    lateinit var rotationDirection: ScrollOptionBehaviour<RotationDirection>

    var powerOne = 0
    var powerTwo = 0
    var lastPowerOne = 0
    var lastPowerTwo = 0

    /**
     * Only used by the CC peripheral so that it can set the blade angle manually
     * without it resetting / being meddled with by redstone
     */
    var isLocked = false

    override fun newCreateData(): PropCreateData {
        return PropCreateData(
            worldPosition.toJOML(), blockState.getValue(BlockStateProperties.FACING).normal.toJOMLD(), angle,
            currentOmega, ArrayList(sailPositions), isInverted(), active, brass && blades.isEmpty(), ArrayList(blades),
            submersion = waterSample?.submersion ?: 0.0, waterFlow = waterSample?.waterFlow
        )
    }

    override fun newUpdateData(): PropUpdateData = newUpdateData(null, null)

    protected fun newUpdateData(tiltedAxis: Vector3dc?, tilt: Quaterniondc?): PropUpdateData {
        return PropUpdateData(
            currentOmega, angle, isInverted(), active, ArrayList(blades), tiltedAxis, tilt, lastStressApplied,
            submersion = waterSample?.submersion ?: 0.0, waterFlow = waterSample?.waterFlow
        )
    }

    protected open fun currentTiltQuaternion(): Quaterniondc? = null

    override fun invalidate() {
        if (level != null && level!!.isClientSide) clientInvalidate()
        super.invalidate()
    }

    fun clientInvalidate() {
        soundInstance?.stopNow()
        soundInstance = null
    }

    fun shutDown() {
        if (assembleCooldown > 0) return
        this.assembleCooldown = 10
        this.active = false
        this.stopping = true
        this.disassemblyProgress = currentOmega.absoluteValue
        this.totalDisassemblyTime = disassemblyProgress
        setChanged()
        if (!level!!.isClientSide) ClockworkSounds.PROPELLER_STOP.playOnServer(level, worldPosition, 0.75f)
        sendData()
    }

    fun getSails() {
        sailPositions = ArrayList()
        if (propellerContraption != null) {
            val blocks = propellerContraption!!.contraption.blocks
            for ((key, value) in blocks) {
                if (AllTags.AllBlockTags.WINDMILL_SAILS.matches(value.state)) {
                    //println("Found sail at ${key}")
                    sailPositions.add(key.toJOML())
                }
            }
        }
    }

    fun getBlades() {
        // No controller (or no saved controller data) means no blades in this assembly.
        blades = ArrayList()
        if (propellerContraption != null) {
            val blocks = propellerContraption!!.contraption.blocks
            for ((key, value) in blocks) {
                if (value.state.`is`(ClockworkBlocks.BLADE_CONTROLLER.get())) {
                    if (value.nbt != null) {
                        value.nbt!!.putBoolean("ShouldUpdatePhys", false)
                        blades = BladeData.fromTag(value.nbt!!)
                    }
                }
            }
        }
    }

    internal fun refreshGeometry() {
        getBlades()
        sailPositions = ArrayList()
        if (brass && blades.isEmpty()) getSails()
        sailRadius = if (sailPositions.isEmpty()) 0.0 else {
            val axis = blockState.getValue(BlockStateProperties.FACING).normal.toJOMLD()
            val radial = Vector3d()
            sqrt(sailPositions.maxOf { sail ->
                axis.cross(sail.x().toDouble(), sail.y().toDouble(), sail.z().toDouble(), radial).lengthSquared()
            })
        }
        waterSample = null
    }

    private fun clearGeometry() {
        blades = ArrayList()
        sailPositions = ArrayList()
        sailRadius = 0.0
        waterSample = null
    }

    private fun sweptRadius(): Double {
        if (blades.isEmpty()) return sailRadius
        var radius = 0.0
        for (i in blades.indices) {
            val length = blades[i].length
            if (length.isFinite() && length > radius) radius = length
        }
        return radius
    }

    private fun retirePhysicsApplier() {
        if (physID >= 0) removeApplier(PropellerController::class.java, level, worldPosition)
        // Even if the old ship/attachment is gone, the next assembly needs a fresh snapshot.
        physID = -1
    }

    fun setNewBladeAngle(bladeAngle: Double) {
        if (propellerContraption != null) {
            val blocks = propellerContraption!!.contraption.blocks
            for ((key, value) in blocks) {
                if (value.state.`is`(ClockworkBlocks.BLADE_CONTROLLER.get())) {
                    value.nbt?.putDouble("BladeAngle", bladeAngle)
                    break
                }
            }

            if (!level!!.isClientSide) {
                ClockworkPackets.sendToNear(
                    level,
                    this.worldPosition,
                    64,
                    BladeAngleSyncPacket(propellerContraption!!.id, bladeAngle)
                )
            }
        }
    }

    override fun tickAudio() {
        if (level == null || !level!!.isClientSide) return
        if (this.active && !this.stopping && !this.starting && this.getAngularSpeed().absoluteValue > 0.5) {
            val pitch = Mth.clamp((backFromAngular(this.currentOmega.absoluteValue).toFloat() / 256f) + .45f, .85f, 1f)
            if (!this.brass) {
                val scape = ClockworkSoundScapes.AmbienceGroup.RICKETY
                ClockworkSoundScapes.play(scape, this.worldPosition, pitch)
            }
            val sound = if (this.brass) ClockworkSounds.PROPELLER.mainEvent else ClockworkSounds.JUNK_PROPELLER.mainEvent
            if (sound != null) {
                val soundManager = Minecraft.getInstance().soundManager
                if (this.soundInstance == null || this.soundInstance!!.isStopped || !soundManager.isActive(this.soundInstance!!)) {
                    this.soundInstance = PropellerSoundInstance(this, level!!.random)
                    soundManager.play(this.soundInstance!!)
                }
            }
        }
    }

    private fun backFromAngular(angular: Double): Double {
        return angular / 3.0 * 10.0
    }

    override fun tick() {
        super.tick()
        if (level == null) return
        if (level!!.isClientSide) {
            clientAngleDiff /= 2f
        } else {
            if (assembleNextTick && assembleCooldown == 0) {
                assembleNextTick = false
                assembleCooldown = 10
                assemble()
            }
            if (assembleCooldown > 0) {
                assembleCooldown--
            }
        }
        if (!running) return

        if (starting) startingProgress++

        if (startingProgress >= targetOmega.absoluteValue) {
            starting = false
            startingProgress = 0.0
        }

        lastPowerOne = powerOne
        lastPowerTwo = powerTwo
        val power = getPower()
        powerOne = power.first
        powerTwo = power.second

        previousAngle = angle
        previousOmega = currentOmega
        if (!stopping) {
            val stalled = propellerContraption?.isStalled ?: true
            active = !overStressed && !stalled
            updateSpinDir(currentOmega < 0)
            val lastTargetOmega = targetOmega
            targetOmega = convertToAngular(this.getSpeed()).toDouble() * (if (isInverted()) -1.0 else 1.0)

            if (lastTargetOmega != targetOmega) {
                sendData()
            }
            currentOmega += Mth.clamp((targetOmega - currentOmega) / 2.0 / (if (starting) (targetOmega.absoluteValue + 1.0 - min(startingProgress.toDouble(), targetOmega.absoluteValue)) else 1.0), convertToAngular(-32f).toDouble(), convertToAngular(32f).toDouble())
        } else {
            active = false
            disassemblyProgress--
            if (disassemblyProgress <= 0) {
                if (!level!!.isClientSide) {
                    propellerContraption?.contraption?.stop(level!!)
                    disassemble()
                }
                stopping = false
            } else {
                val stoppingPoint = angle + currentOmega * disassemblyProgress * 0.5
                val optimalStoppingPoint = 90.0 * Math.round(stoppingPoint / 90.0)
                val Q = (optimalStoppingPoint - stoppingPoint) / disassemblyProgress
                currentOmega = (currentOmega + 6.0 * Q / disassemblyProgress) * (1.0 - 1.0 / disassemblyProgress)
            }
        }

        updatePhysicsData(refreshBlades = true)

        if (propellerContraption != null && running) {
            var angularSpeed = getAngularSpeed().toFloat()
            val newAngle = (angle + angularSpeed).toFloat()
            angle = (newAngle % 360).toDouble()
            applyPowerEffect()

        }

        applyRotation()
    }

    // reminder: override this for copter bearing since their redstone controls something different
    open fun applyPowerEffect() {
        if (!this.brass || blades.isEmpty() || (powerOne == 0 && powerTwo == 0) || isLocked) return

        val powerEffect = Mth.clamp((powerOne + powerTwo).toFloat() / 30f, -1f, 1f)
        val angleChange = 2f * powerEffect

        // save spamming the network if nothing is changing
        if (angleChange == 0f) return;

        val currentAngle = blades[0].angle
        val newAngle = (currentAngle + angleChange).coerceIn(-90.0, 90.0)

        setNewBladeAngle(newAngle.toDouble())
        //update our blades
        blades.clear()
        getBlades()

        this.orCreateNetwork?.updateStressFor(this, calculateStressApplied())
    }

    fun getAngularSpeed(): Double {
        var speed = currentOmega
        if (level!!.isClientSide) {
            speed *= ServerSpeedProvider.get()
            speed += clientAngleDiff / 3.0
        }
        return speed
    }


    override fun remove() {
        if (!level!!.isClientSide) {
            disassemble()
        }
        super.remove()
    }

    fun updateSpinDir(negativeSpeed: Boolean) {
        if ((!isInverted() && negativeSpeed) || (isInverted() && !negativeSpeed)) {
            if (blockState.getValue(PropellerBearingBlock.SPIN_DIRECTION) == PropellerBearingBlock.SpinDirection.PUSH) return

            level!!.setBlockAndUpdate(worldPosition, blockState.setValue(PropellerBearingBlock.SPIN_DIRECTION, PropellerBearingBlock.SpinDirection.PUSH))
        } else if ((!isInverted() && !negativeSpeed) || (isInverted() && negativeSpeed)) {
            if (blockState.getValue(PropellerBearingBlock.SPIN_DIRECTION) == PropellerBearingBlock.SpinDirection.PULL) return

            level!!.setBlockAndUpdate(worldPosition, blockState.setValue(PropellerBearingBlock.SPIN_DIRECTION, PropellerBearingBlock.SpinDirection.PULL))
        }
    }

    override fun tickData(attachment: PropellerController, shouldUpdate: Boolean) {
        if (running && propellerContraption != null) super.tickData(attachment, shouldUpdate) else removeApplier(PropellerController::class.java, level, worldPosition)
    }

    private fun updatePhysicsData(refreshBlades: Boolean) {
        val serverLevel = level as? ServerLevel ?: return
        val ship = serverLevel.getLoadedShipManagingPos(worldPosition) ?: return
        if (running && propellerContraption != null) {
            if (refreshBlades) getBlades()
            val sampler = waterSample ?: PropellerSubmersion(serverLevel).also { waterSample = it }
            if (sampler.shouldSample(worldPosition)) {
                sampler.sample(worldPosition, blockState.getValue(BlockStateProperties.FACING),
                    currentTiltQuaternion(), sweptRadius(), ship.transform.shipToWorld)
            }
        }
        tickData(PropellerController.getOrCreate(ship)!!, true)
    }

    open fun assemble() {
        if (level!!.getBlockState(worldPosition)
                .block !is PropellerBearingBlock
            && level!!.getBlockState(worldPosition).block !is CopterBearingBlock) return
        val direction = blockState.getValue(BlockStateProperties.FACING)
        val contraption: PropellerContraption
        try {
            contraption = PropellerContraption.assembleProp(level!!, worldPosition, direction, brass)!!
            lastException = null
        } catch (e: AssemblyException) {
            lastException = e
            sendData()
            return
        }
        if (contraption.blocks.isEmpty()) return
        val anchor = worldPosition.relative(direction)
        contraption.removeBlocksFromWorld(level, BlockPos.ZERO)
        propellerContraption = createContraptionEntity(contraption)
        propellerContraption!!.setPos(anchor.x.toDouble(), anchor.y.toDouble(), anchor.z.toDouble())
        propellerContraption!!.rotationAxis = direction.axis
        propellerContraption?.let { level!!.addFreshEntity(it) }
        ClockworkSounds.PROPELLER_START.playOnServer(level, worldPosition)
        running = true
        starting = true
        stopping = false
        totalDisassemblyTime = 0.0
        startingProgress = 0.0
        angle = 0.0
        currentOmega = 0.0

        targetOmega = convertToAngular(this.getSpeed()).toDouble() * (if (isInverted()) -1.0 else 1.0)

        refreshGeometry()
        retirePhysicsApplier()

        val stressImpact = calculateStressApplied()
        orCreateNetwork?.updateStressFor(this, stressImpact)

        updatePhysicsData(refreshBlades = false)
        sendData()
    }

    open fun createContraptionEntity(contraption: PropellerContraption): ControlledContraptionEntity {
        return ControlledContraptionEntity.create(level, this, contraption)
    }

    open fun disassemble() {
        if (!running && propellerContraption == null) {
            clearGeometry()
            retirePhysicsApplier()
            active = false
            return
        }

        targetOmega = 0.0
        currentOmega = 0.0
        angle = 0.0
        stopping = false
        starting = false
        startingProgress = 0.0
        disassemblyProgress = 0.0
        if (propellerContraption != null) {
            propellerContraption!!.disassemble()
            AllSoundEvents.CONTRAPTION_DISASSEMBLE.playOnServer(level, worldPosition)
        }
        propellerContraption = null
        running = false
        active = false
        clearGeometry()
        retirePhysicsApplier()

        // Remove stress impact
        val stressImpact = calculateStressApplied()
        orCreateNetwork?.updateStressFor(this, stressImpact)

        sendData()
    }

    // Create calculates stress *before* speed when kinetic network updates from a non-zero speed
    // Therefore we force a recalc here
    override fun onSpeedChanged(previousSpeed: Float) {
        super.onSpeedChanged(previousSpeed)

        this.calculateStressApplied()
    }

    override fun addBehaviours(behaviours: MutableList<BlockEntityBehaviour?>) {
        super.addBehaviours(behaviours)
        rotationDirection = ScrollOptionBehaviour(
            RotationDirection::class.java,
            ClockworkLang.translateDirect("contraptions.propeller.rotation_direction"), this,
            movementModeSlot
        )
        behaviours.add(rotationDirection)
    }

    enum class RotationDirection(private val icon: AllIcons) : INamedIconOptions {
        NORMAL(AllIcons.I_REFRESH),
        INVERTED(AllIcons.I_ROTATE_CCW);

        private val translationKey: String = "propeller.rotation_direction." + Lang.asId(name)

        override fun getIcon(): AllIcons {
            return icon
        }

        override fun getTranslationKey(): String {
            return translationKey
        }
    }

    fun isInverted(): Boolean {
        return rotationDirection.get() == RotationDirection.INVERTED
    }

    override fun isAttachedTo(contraption: AbstractContraptionEntity): Boolean {
        return if (contraption.contraption !is PropellerContraption) false else propellerContraption === contraption
    }

    override fun attach(contraption: ControlledContraptionEntity?) {
        val blockState = blockState
        if (contraption!!.contraption !is PropellerContraption) return
        if (!blockState.hasProperty(BearingBlock.FACING)) return

        this.propellerContraption = contraption
        refreshGeometry()
        setChanged()
        val anchor = worldPosition.relative(blockState.getValue(BlockStateProperties.FACING))
        propellerContraption!!.setPos(anchor.x.toDouble(), anchor.y.toDouble(), anchor.z.toDouble())
        if (!level!!.isClientSide) {
            retirePhysicsApplier()
            this.running = true
            orCreateNetwork?.updateStressFor(this, calculateStressApplied())
            sendData()
        }
    }

    fun applyRotation() {
        if (propellerContraption == null) return
        propellerContraption!!.setAngle(angle.toFloat())
        val blockState = blockState
        if (blockState.hasProperty<Direction>(BlockStateProperties.FACING)) propellerContraption!!.setRotationAxis(
            blockState.getValue<Direction>(
                BlockStateProperties.FACING
            )
                .axis
        )
    }

    override fun onStall() {
        if (!level!!.isClientSide) {
            targetOmega = 0.0
            sendData()
        }
    }

    override fun isValid(): Boolean {
        return !this.isRemoved
    }

    override fun getBlockPosition(): BlockPos {
        return worldPosition
    }

    override fun getInterpolatedAngle(partialTicks: Float): Float {
        var pT = partialTicks
        if (isVirtual) {
            return Mth.lerp((partialTicks + .5f).toDouble(), previousAngle, angle).toFloat()
        }
        if (propellerContraption == null || !running) pT = 0f

        val renderedOmega = if (!isInverted()) Mth.lerp(pT.toDouble(), getAngularSpeed(), targetOmega) else Mth.lerp(pT.toDouble(), -getAngularSpeed(), -targetOmega)
        return Mth.lerp(pT.toDouble(), angle, angle + getAngularSpeed()).toFloat()
    }

    override fun isWoodenTop(): Boolean {
        return false
    }

    override fun setAngle(forcedAngle: Float) {
        previousAngle = angle
        angle = forcedAngle.toDouble()
    }

    override fun read(compound: CompoundTag, clientPacket: Boolean) {
        super.read(compound, clientPacket)

        val angleBefore = angle
        if (compound.contains("Stopping")) {
            if (clientPacket && !stopping && compound.getBoolean("Stopping")) {
                starting = false
                startingProgress = 0.0
                disassemblyProgress = currentOmega.absoluteValue
                totalDisassemblyTime = disassemblyProgress
            }
            stopping = compound.getBoolean("Stopping")
        }
        if (compound.contains("Starting")) {
            if (clientPacket && !starting && compound.getBoolean("Starting")) {
                stopping = false
                disassemblyProgress = 0.0
                startingProgress = 0.0
            }
            starting = compound.getBoolean("Starting")
        }
        if (compound.contains("PhysID")) {
            physID = compound.getInt("PhysID")
        }
        if (compound.contains("Running")) {
            running = compound.getBoolean("Running")
        }
        if (compound.contains("Active")) {
            active = compound.getBoolean("Active") && !stopping
        }
        if (compound.contains("TargetOmega")) {
            targetOmega = compound.getDouble("TargetOmega")
        }
        if (compound.contains("CurrentOmega")) {
            currentOmega = compound.getDouble("CurrentOmega")
        }
        if (compound.contains("Angle")) {
            angle = compound.getDouble("Angle")
        }
        if (compound.contains("RotationDirection")) {
            rotationDirection.setValue(compound.getInt("RotationDirection"))
        }

//        if (clientPacket && ()) {
//            clientAngleDiff = AngleHelper.getShortestAngleDiff(angleBefore, angle.toDouble())
//            angle = angleBefore
//        }
    }

    override fun write(compound: CompoundTag, clientPacket: Boolean) {

        compound.putBoolean("Stopping", stopping)
        compound.putBoolean("Starting", starting)
        compound.putInt("PhysID", physID)
        compound.putBoolean("Running", running)
        compound.putBoolean("Active", active)
        compound.putDouble("TargetOmega", targetOmega)
        compound.putDouble("CurrentOmega", currentOmega)
        compound.putDouble("Angle", angle)
        compound.putInt("RotationDirection", rotationDirection.getValue())

        super.write(compound, clientPacket)
    }

    override fun lazyTick() {
        super.lazyTick()
        if (running && propellerContraption != null) {
            sendData()
        }
    }

    companion object {
        fun rpmToOmega(rpm: Float): Double {
            return (rpm * (2.0 * Math.PI)) / 60.0
        }

        fun omegaToRPM(omega: Double): Float {
            return ((omega * 60.0) / (2.0 * Math.PI)).toFloat()
        }
    }

    fun getPowerDirections(): Pair<Axis, Axis> {
        val perpendicularAxes = (Axis.values().filter {
            it != (blockState.block as BearingBlock).getRotationAxis(
                blockState
            )
        })
        return perpendicularAxes[0] to perpendicularAxes[1]
    }

    protected fun getPower(): Pair<Int, Int> {
        val perpendicularAxes = (Axis.values().filter {
            it != (blockState.block as BearingBlock).getRotationAxis(
                blockState
            )
        })

        val powerOne = run {
            val positiveDir = Direction.get(POSITIVE, perpendicularAxes[0])
            val negativeDir = positiveDir.opposite

            var power = 0
            power += level!!.getSignal(blockPos.relative(positiveDir), positiveDir)
            power -= level!!.getSignal(blockPos.relative(negativeDir), negativeDir)
            power
        }
        val powerTwo = run {
            val positiveDir = Direction.get(POSITIVE, perpendicularAxes[1])
            val negativeDir = positiveDir.opposite

            var power = 0
            power += level!!.getSignal(blockPos.relative(positiveDir), positiveDir)
            power -= level!!.getSignal(blockPos.relative(negativeDir), negativeDir)
            power
        }

        return powerOne to powerTwo
    }

    override fun calculateStressApplied(): Float {
        if(level!!.isClientSide) return lastStressApplied
        var stressImpact = 0.0
        val axis : Vector3dc = blockState.getValue(BlockStateProperties.FACING).normal.toJOMLD()
        if (propellerContraption != null) {
            if(sailPositions.isNotEmpty()) {
                // Add stress impact from propeller contraption.
                // Stress impact of propeller contraption is computed by:
                // sum((sail relative pos from bearing).cross(bearing axis))
                for (sail in sailPositions) {
                    stressImpact += axis.cross(sail.x().toDouble(), sail.y().toDouble(), sail.z().toDouble(), Vector3d()).length()
                }
            } else {
                // Add stress impact from propeller blades.
                for (blade in blades) {
                    stressImpact += abs(blade.length * sin(Math.toRadians(blade.angle)) * (if(blade.wide) 1.5 else 1.0))
                }
            }
        }
        lastStressApplied = stressImpact.toFloat()
        return stressImpact.toFloat()
    }
}
