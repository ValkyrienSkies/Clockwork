package org.valkyrienskies.clockwork.content.logistics.gas.redstone

import net.minecraft.network.chat.Component
import org.valkyrienskies.clockwork.content.logistics.gas.filter.GasFilterScreen

/** Gas filter editor opened from the Redstone Duct screen; edits the parent's draft and returns to it. */
class RedstoneGasFilterScreen(
    private val parent: RedstoneDuctScreen, private val draft: RedstoneDuctDraft,
) : GasFilterScreen(
    Component.translatable("vs_clockwork.gui.redstone_duct.gas_filter"),
    draft.filter,
    draft.filterBlacklist,
    Component.translatable("vs_clockwork.gui.redstone_duct.allow_list_hint"),
    Component.translatable("vs_clockwork.gui.redstone_duct.deny_list_hint"),
) {
    override fun onClose() {
        draft.filterBlacklist = blacklist
        minecraft?.setScreen(parent)
    }
}
