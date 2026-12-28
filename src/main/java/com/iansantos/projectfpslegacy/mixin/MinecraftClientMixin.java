package com.iansantos.projectfpslegacy.mixin;

import com.iansantos.projectfpslegacy.diagnostics.FrameTimeRecorder;
import com.iansantos.projectfpslegacy.diagnostics.WorldRenderDiagnostics;
import com.iansantos.projectfpslegacy.visibility.VisibilityDiagnostics;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftClient.class)
public abstract class MinecraftClientMixin {
    @Unique
    private long projectfpslegacy$frameStartNanos;

    @Inject(method = "render(Z)V", at = @At("HEAD"))
    private void projectfpslegacy$beginRenderCycle(boolean tick, CallbackInfo callbackInfo) {
        projectfpslegacy$frameStartNanos = System.nanoTime();
        VisibilityDiagnostics.INSTANCE.beginFrame();
        WorldRenderDiagnostics.INSTANCE.beginFrame();
    }

    @Inject(method = "render(Z)V", at = @At("RETURN"))
    private void projectfpslegacy$endRenderCycle(boolean tick, CallbackInfo callbackInfo) {
        long start = projectfpslegacy$frameStartNanos;
        projectfpslegacy$frameStartNanos = 0L;
        if (start > 0L) {
            FrameTimeRecorder.INSTANCE.record(System.nanoTime() - start);
        }
        VisibilityDiagnostics.INSTANCE.endFrame();
        WorldRenderDiagnostics.INSTANCE.endFrame();
    }
}
