package org.valkyrienskies.clockwork.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.clockwork.content.curiosities.lubricant.LubricantData;
import org.valkyrienskies.clockwork.content.curiosities.magnet.Magnetism;
import org.valkyrienskies.clockwork.content.physicalities.goo.GooBlock;
import org.valkyrienskies.clockwork.content.physicalities.goo.GooBlockController;
import org.valkyrienskies.clockwork.util.BlockUpdateCollector;

@Mixin(LevelChunk.class)
public class MixinBlockStateInfoProvider {

    @Final
    @Shadow
    Level level;

    @Inject(method = "setLoaded", at = @At("TAIL"))
    private void clockwork$chunkLoaded(boolean loaded, CallbackInfo ci) {
        if (level instanceof ServerLevel serverLevel) {
            LevelChunk chunk = (LevelChunk) (Object) this;
            Magnetism.INSTANCE.chunkLoaded(serverLevel, chunk, loaded);
            GooBlockController.INSTANCE.chunkLoaded(serverLevel, chunk, loaded);
        }
    }

    @Inject(method = "setBlockState", at = @At("TAIL"))
    private void vs_clockwork$postSetBlockState(BlockPos pos, BlockState state, boolean isMoving, CallbackInfoReturnable<BlockState> cir) {
        if (this.level instanceof ServerLevel serverLevel) {
            BlockState previous = cir.getReturnValue();
            if (previous != null && previous.getBlock() != state.getBlock()) {
                LubricantData.get(serverLevel).blockChanged(pos);
                if (previous.getBlock() instanceof GooBlock || state.getBlock() instanceof GooBlock)
                    GooBlockController.INSTANCE.blockChanged(serverLevel, pos, state);
            }
            BlockUpdateCollector.INSTANCE.onSetBlock(serverLevel, pos, state, previous);
        }
    }
}
