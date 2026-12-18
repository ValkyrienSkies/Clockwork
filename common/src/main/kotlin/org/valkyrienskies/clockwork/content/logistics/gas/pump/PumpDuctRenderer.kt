package org.valkyrienskies.clockwork.content.logistics.gas.pump

import com.simibubi.create.AllPartialModels
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer
import net.createmod.catnip.render.CachedBuffers
import net.createmod.catnip.render.SuperByteBuffer
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import org.valkyrienskies.clockwork.ClockworkPartials

class PumpDuctRenderer(context: BlockEntityRendererProvider.Context) : KineticBlockEntityRenderer<PumpDuctBlockEntity>(
    context
) {
    override fun getRotatedModel(be: PumpDuctBlockEntity, state: BlockState): SuperByteBuffer {
        if (be is OzoniteGeneratorBlockEntity) {
            return CachedBuffers.partialFacingVertical(ClockworkPartials.OZONITE_GENERATOR_FAN, state, state.getValue(BlockStateProperties.FACING))
        }
        return CachedBuffers.partialFacing(AllPartialModels.MECHANICAL_PUMP_COG, state)
    }
}
