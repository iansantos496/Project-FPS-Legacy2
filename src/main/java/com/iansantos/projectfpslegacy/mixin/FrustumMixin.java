package com.iansantos.projectfpslegacy.mixin;

import com.iansantos.projectfpslegacy.visibility.VisibilityDiagnostics;
import net.minecraft.client.render.Frustum;
import org.joml.Matrix4f;
import net.minecraft.util.math.Box;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Frustum.class)
public abstract class FrustumMixin {
    @Inject(method = "setPosition(DDD)V", at = @At("HEAD"))
    private void projectfpslegacy$invalidateAfterFrustumMoves(
            double cameraX,
            double cameraY,
            double cameraZ,
            org.spongepowered.asm.mixin.injection.callback.CallbackInfo callbackInfo
    ) {
        FrameFrustumCache.INSTANCE.invalidateFrustum(this);
    }

    @Inject(
            method = "init(Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V",
            at = @At("HEAD")
    )
    private void projectfpslegacy$invalidateAfterProjectionChanges(
            Matrix4f positionMatrix,
            Matrix4f projectionMatrix,
            org.spongepowered.asm.mixin.injection.callback.CallbackInfo callbackInfo
    ) {
        FrameFrustumCache.INSTANCE.invalidateFrustum(this);
    }

    @Inject(
            method = "isVisible(Lnet/minecraft/util/math/Box;)Z",
            at = @At("RETURN")
    )
    private void projectfpslegacy$recordFrustumDecision(
            Box box,
            CallbackInfoReturnable<Boolean> callbackInfo
    ) {
        VisibilityDiagnostics.INSTANCE.recordFrustumResult(callbackInfo.getReturnValueZ());
    }
}
