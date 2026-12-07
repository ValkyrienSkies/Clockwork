package org.valkyrienskies.clockwork.content.curiosities.meteor

import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.level.saveddata.SavedData
import org.valkyrienskies.clockwork.ClockworkConfig
import org.valkyrienskies.clockwork.ClockworkPackets

class MeteorShowerData : SavedData() {
    var active = false
        private set
    var remainingTicks = 0
        private set
    var nextSpawnTicks = 0
        private set
    var nextNaturalAllowedGameTime = 0L
        private set
    var lastCheckedDay = Long.MIN_VALUE
        private set
    internal val shipSpawnTicks = mutableMapOf<Long, Long>()

    fun start(level: ServerLevel, durationTicks: Int): Boolean {
        if (active) return false
        active = true
        remainingTicks = durationTicks.coerceAtLeast(1)
        nextSpawnTicks = 1
        announce(level)
        setDirty()
        return true
    }

    fun stop(level: ServerLevel): Boolean {
        if (!active) return false
        active = false
        remainingTicks = 0
        nextSpawnTicks = 0
        nextNaturalAllowedGameTime = level.gameTime + ClockworkConfig.SERVER.meteor.cooldownDays * 24000L
        announce(level)
        setDirty()
        return true
    }

    internal fun tick(level: ServerLevel) {
        val config = ClockworkConfig.SERVER.meteor
        val day = Math.floorDiv(level.dayTime, 24000L)
        if (Math.floorMod(level.dayTime, 24000L) in 13000L..22000L && lastCheckedDay != day && level.players().any { !it.isSpectator }) {
            lastCheckedDay = day
            setDirty()
            val dimension = level.dimension().location().toString()
            if (!active && level.gameTime >= nextNaturalAllowedGameTime && config.allowedDimensions.split(',').any { it.trim() == dimension } &&
                level.random.nextDouble() < config.nightlyChance) {
                start(level, config.showerDurationTicks)
            }
        }

        if (!active) return
        if (--remainingTicks <= 0) {
            stop(level)
            return
        }
        if (--nextSpawnTicks <= 0) {
            MeteorStorm.spawnShowerMeteor(level)
            val min = config.spawnIntervalMinTicks.coerceAtLeast(1)
            nextSpawnTicks = level.random.nextIntBetweenInclusive(min, config.spawnIntervalMaxTicks.coerceAtLeast(min))
        }
        setDirty()
    }

    private fun announce(level: ServerLevel) {
        val message = Component.translatable(if (active) "vs_clockwork.meteor.shower_start" else "vs_clockwork.meteor.shower_end")
        for (player in level.players()) {
            player.displayClientMessage(message, true)
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.AMBIENT, 0.4f, if (active) 1.15f else 0.75f)
            sync(player)
        }
    }

    fun sync(player: ServerPlayer) {
        ClockworkPackets.sendTo(MeteorShowerStatePacket(active), player)
    }

    internal fun rememberShip(shipId: Long, spawnedAtTick: Long) {
        if (shipSpawnTicks.put(shipId, spawnedAtTick) != spawnedAtTick) setDirty()
    }

    internal fun forgetShip(shipId: Long) {
        if (shipSpawnTicks.remove(shipId) != null) setDirty()
    }

    override fun save(tag: CompoundTag): CompoundTag = tag.apply {
        putBoolean("Active", active)
        putInt("RemainingTicks", remainingTicks)
        putInt("NextSpawnTicks", nextSpawnTicks)
        putLong("NextNaturalAllowedGameTime", nextNaturalAllowedGameTime)
        putLong("LastCheckedDay", lastCheckedDay)
        put("MeteorShips", CompoundTag().also { ships ->
            for ((id, tick) in shipSpawnTicks) ships.putLong(id.toString(), tick)
        })
    }

    companion object {
        fun get(level: ServerLevel): MeteorShowerData =
            level.dataStorage.computeIfAbsent(::load, ::MeteorShowerData, "clockwork_meteor_shower")

        private fun load(tag: CompoundTag) = MeteorShowerData().apply {
            active = tag.getBoolean("Active")
            remainingTicks = tag.getInt("RemainingTicks")
            nextSpawnTicks = tag.getInt("NextSpawnTicks")
            nextNaturalAllowedGameTime = tag.getLong("NextNaturalAllowedGameTime")
            if (tag.contains("LastCheckedDay")) lastCheckedDay = tag.getLong("LastCheckedDay")
            val ships = tag.getCompound("MeteorShips")
            for (key in ships.allKeys) key.toLongOrNull()?.let { shipSpawnTicks[it] = ships.getLong(key) }
        }
    }
}
