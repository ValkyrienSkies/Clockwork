package org.valkyrienskies.clockwork.forge;

import org.valkyrienskies.clockwork.content.curiosities.tools.gatemakyr.GatemakyrClient;
import org.valkyrienskies.clockwork.content.schematics.VdexPlacementClient;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.createmod.catnip.animation.AnimationTickHolder;
import net.createmod.catnip.render.DefaultSuperRenderTypeBuffer;
import net.createmod.catnip.render.SuperRenderTypeBuffer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.valkyrienskies.clockwork.ClockworkModClient;
import org.valkyrienskies.clockwork.client.render.airpocket.AirpocketRenderer;
import org.valkyrienskies.clockwork.client.render.debug.KelvinEdgeRenderer;
import org.valkyrienskies.clockwork.content.curiosities.meteor.MeteorRenderer;
import org.valkyrienskies.clockwork.util.arc.LightningRenderer;
import org.valkyrienskies.core.api.ships.ClientShip;
import org.valkyrienskies.core.api.world.ClientShipWorld;
import org.valkyrienskies.mod.api.ValkyrienSkies;

import static net.createmod.ponder.PonderClient.isGameActive;

@Mod.EventBusSubscriber(Dist.CLIENT)
public class ClockworkClientEvents {
    @SubscribeEvent
    public static void onRenderWorld(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            Minecraft client = Minecraft.getInstance();
            if (client.level == null) return;
            PoseStack ms = event.getPoseStack();
            Camera camera = event.getCamera();
            float partialTicks = event.getPartialTick();
            MultiBufferSource.BufferSource buffers = client.renderBuffers().bufferSource();
            AirpocketRenderer.render(client.level, ms, camera);
            ClientShipWorld shipWorld = ValkyrienSkies.getShipWorld(client);
            if (shipWorld != null) {
                for (ClientShip ship : shipWorld.getLoadedShips()) {
                    MeteorRenderer.INSTANCE.onShipRender(ship, ms, camera, buffers, partialTicks);
                }
            }
            MeteorRenderer.INSTANCE.renderWorldEffects(ms, camera, buffers, partialTicks);
        }

        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }



        PoseStack ms = event.getPoseStack();

        assert Minecraft.getInstance().level != null;
        KelvinEdgeRenderer.render(Minecraft.getInstance().level, event.getPoseStack(), event.getCamera());

        ms.pushPose();
        SuperRenderTypeBuffer buffer = DefaultSuperRenderTypeBuffer.getInstance();
        float partialTicks = AnimationTickHolder.getPartialTicks();
        LightningRenderer.INSTANCE.onRenderLevelStage(ms, partialTicks);

        buffer.draw();
        RenderSystem.enableCull();
        ms.popPose();
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            MeteorRenderer.INSTANCE.resetForLevel(Minecraft.getInstance().level);
            return;
        }
        if (!isGameActive()) {
            return;
        }

        ClockworkModForgeClient.GRAVITRON_HANDLER.tick();
        ClockworkModForgeClient.WANDERWAND_HANDLER.tick();

        ClockworkModClient.getOUTLINER().tickOutlines();
        ClockworkModClient.getWANDER_OUTLINER().tickOutlines();
    }

    @SubscribeEvent
    public static void onKeyInput(InputEvent.Key event) {
        if (Minecraft.getInstance().screen != null) {
            return;
        }

        int key = event.getKey();
        boolean pressed = !(event.getAction() == 0);

        GatemakyrClient.onKeyInput(key, event.getScanCode(), pressed);
        ClockworkModForgeClient.GRAVITRON_HANDLER.onKeyInput(key, pressed);
        ClockworkModForgeClient.WANDERWAND_HANDLER.onKeyInput(key, pressed);
    }

    @SubscribeEvent
    public static void onMouseScrolled(InputEvent.MouseScrollingEvent event) {
        if (Minecraft.getInstance().screen != null) {
            return;
        }

        double delta = event.getScrollDelta();
        boolean cancelled = GatemakyrClient.scroll(delta) || VdexPlacementClient.mouseScrolled(delta) || ClockworkModForgeClient.GRAVITRON_HANDLER.mouseScrolled(delta) || ClockworkModForgeClient.WANDERWAND_HANDLER.mouseScrolled(delta);
        event.setCanceled(cancelled);
    }

    @SubscribeEvent
    public static void onMouseInput(InputEvent.MouseButton event) {
        if (Minecraft.getInstance().screen != null ||  !event.isCancelable()) return;


        int button = event.getButton();
        boolean pressed = !(event.getAction() == 0);

        if (GatemakyrClient.onMouseInput(button, pressed)) { event.setCanceled(true); return; }

        if (VdexPlacementClient.onMouseInput(button, pressed)) { event.setCanceled(true); return; }

        if (ClockworkModForgeClient.GRAVITRON_HANDLER.onMouseInput(button, pressed)) {
            event.setCanceled(true);
        }

        if (ClockworkModForgeClient.WANDERWAND_HANDLER.onMouseInput(button, pressed)) {
            event.setCanceled(true);
        }
    }
}
