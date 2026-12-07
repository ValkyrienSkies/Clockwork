package org.valkyrienskies.clockwork.content.adventure.fauna.spider

import net.minecraft.client.Minecraft
import org.valkyrienskies.clockwork.ClockworkPackets

internal object SpiderRidingClient {
    private var lastKeys = -1

    fun tick(client: Minecraft) {
        val player = client.player
        val seat = player?.vehicle as? WanderliteSpiderSeatEntity
        if (seat == null) {
            lastKeys = -1
            return
        }
        // A tap shorter than a client tick never shows up in isDown, but it still leaves a click behind.
        var tapped = false
        while (client.options.keyJump.consumeClick()) tapped = lastKeys != -1
        val keys = player.input
        val forward = keys.up.compareTo(keys.down)
        val steer = keys.left.compareTo(keys.right)
        val sprinting = client.options.keySprint.isDown
        val jumping = keys.jumping || tapped
        val mask = (forward + 1) + 3 * (steer + 1) + (if (jumping) 9 else 0) + (if (sprinting) 18 else 0)
        if (mask != lastKeys || player.tickCount % 5 == 0)
            ClockworkPackets.sendToServer(SpiderControlPacket(seat.id, forward, steer, jumping, sprinting))
        lastKeys = mask
    }
}
