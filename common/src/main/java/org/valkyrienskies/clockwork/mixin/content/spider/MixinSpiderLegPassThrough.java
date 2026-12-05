package org.valkyrienskies.clockwork.mixin.content.spider;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.clockwork.content.adventure.fauna.spider.WanderliteSpiderLegEntity;

@Mixin(Minecraft.class)
public abstract class MixinSpiderLegPassThrough {
    @Unique private HitResult clockwork$savedLegHit;

    @Inject(method = "startUseItem", at = @At("HEAD"))
    private void clockwork$useThroughLeg(CallbackInfo ci) {
        Minecraft mc = (Minecraft) (Object) this;
        if (!(mc.hitResult instanceof EntityHitResult leg) || !(leg.getEntity() instanceof WanderliteSpiderLegEntity)) return;
        Entity camera = mc.getCameraEntity();
        if (camera == null || mc.gameMode == null) return;

        float partialTick = mc.getFrameTime();
        double range = mc.gameMode.getPickRange();
        HitResult block = camera.pick(range, partialTick, false);
        Vec3 eye = camera.getEyePosition(partialTick);
        Vec3 aim = camera.getViewVector(partialTick);
        boolean creativeReach = mc.gameMode.hasFarPickRange();
        Vec3 ray = aim.scale(creativeReach ? 6.0 : range);
        AABB bounds = camera.getBoundingBox().expandTowards(ray).inflate(1.0);
        double blockDistance = eye.distanceToSqr(block.getLocation());
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(camera, eye, eye.add(ray), bounds,
            e -> !e.isSpectator() && e.isPickable() && !(e instanceof WanderliteSpiderLegEntity), blockDistance);

        clockwork$savedLegHit = leg;
        mc.hitResult = block;
        if (entity != null && eye.distanceToSqr(entity.getLocation()) < blockDistance) {
            Vec3 hit = entity.getLocation();
            mc.hitResult = !creativeReach && eye.distanceToSqr(hit) > 9.0
                ? BlockHitResult.miss(hit, Direction.getNearest(aim.x, aim.y, aim.z), BlockPos.containing(hit))
                : entity;
        }
    }

    @Inject(method = "startUseItem", at = @At("RETURN"))
    private void clockwork$restoreLegHit(CallbackInfo ci) {
        clockwork$restorePick();
    }

    // Fabric interaction callbacks can cancel use before a vanilla return.
    @WrapMethod(method = "startUseItem")
    private void clockwork$scopeLegHit(Operation<Void> use) {
        HitResult outer = clockwork$savedLegHit;
        clockwork$savedLegHit = null;
        try {
            use.call();
        } finally {
            clockwork$restorePick();
            clockwork$savedLegHit = outer;
        }
    }

    @Unique
    private void clockwork$restorePick() {
        if (clockwork$savedLegHit != null) {
            ((Minecraft) (Object) this).hitResult = clockwork$savedLegHit;
            clockwork$savedLegHit = null;
        }
    }
}
