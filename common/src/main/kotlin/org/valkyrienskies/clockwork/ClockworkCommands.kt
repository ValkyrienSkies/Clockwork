package org.valkyrienskies.clockwork

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.arguments.IntegerArgumentType
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands.argument
import net.minecraft.commands.Commands.literal
import net.minecraft.commands.arguments.coordinates.BlockPosArgument
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.world.phys.Vec3
import org.valkyrienskies.clockwork.content.curiosities.meteor.MeteorShowerData
import org.valkyrienskies.clockwork.content.curiosities.meteor.MeteorStorm
import org.valkyrienskies.mod.common.toWorldCoordinates

object ClockworkCommands {
    fun register(dispatcher: CommandDispatcher<CommandSourceStack>) {
        val start = literal("start")
            .executes { startShower(it.source, ClockworkConfig.SERVER.meteor.showerDurationTicks) }
            .then(argument("durationSeconds", IntegerArgumentType.integer(1, Int.MAX_VALUE / 20)).executes {
                startShower(it.source, IntegerArgumentType.getInteger(it, "durationSeconds") * 20)
            })
        val shower = literal("shower").then(start)
            .then(literal("stop").executes { stopShower(it.source) })
            .then(literal("status").executes { status(it.source) })
        val spawn = literal("spawn")
            .executes { spawnMeteor(it.source, it.source.level.toWorldCoordinates(it.source.position).add(0.0, 100.0, 0.0)) }
            .then(argument("pos", BlockPosArgument.blockPos()).executes {
                spawnMeteor(it.source, Vec3.atCenterOf(BlockPosArgument.getSpawnablePos(it, "pos")))
            })
        dispatcher.register(literal("clockwork").then(literal("meteor").requires { it.hasPermission(2) }.then(shower).then(spawn)))
    }

    private fun startShower(source: CommandSourceStack, ticks: Int): Int {
        if (!MeteorShowerData.get(source.level).start(source.level, ticks)) {
            source.sendFailure(Component.translatable("vs_clockwork.command.meteor.already_active"))
            return 0
        }
        source.sendSuccess({ Component.translatable("vs_clockwork.command.meteor.shower_started", (ticks + 19L) / 20L) }, true)
        return 1
    }

    private fun stopShower(source: CommandSourceStack): Int {
        if (!MeteorShowerData.get(source.level).stop(source.level)) {
            source.sendFailure(Component.translatable("vs_clockwork.command.meteor.already_inactive"))
            return 0
        }
        source.sendSuccess({ Component.translatable("vs_clockwork.command.meteor.shower_stopped") }, true)
        return 1
    }

    private fun status(source: CommandSourceStack): Int {
        val data = MeteorShowerData.get(source.level)
        val meteors = MeteorStorm.count(source.level)
        val message = if (data.active) {
            Component.translatable("vs_clockwork.command.meteor.status_active", (data.remainingTicks + 19L) / 20L, meteors)
        } else {
            val cooldown = (data.nextNaturalAllowedGameTime - source.level.gameTime).coerceAtLeast(0L)
            Component.translatable("vs_clockwork.command.meteor.status_inactive", (cooldown + 19L) / 20L, meteors)
        }
        source.sendSuccess({ message }, false)
        return 1
    }

    private fun spawnMeteor(source: CommandSourceStack, position: Vec3): Int {
        val level = source.level
        val pos = BlockPos.containing(position)
        if (!level.worldBorder.isWithinBounds(pos)) {
            source.sendFailure(Component.translatable("vs_clockwork.command.meteor.outside_border"))
            return 0
        }
        if (!MeteorStorm.spawn(level, position)) {
            source.sendFailure(Component.translatable("vs_clockwork.command.meteor.at_capacity", ClockworkConfig.SERVER.meteor.maxActiveMeteors))
            return 0
        }
        source.sendSuccess({ Component.translatable("vs_clockwork.command.meteor.spawned", pos.x, pos.y, pos.z) }, true)
        return 1
    }
}
