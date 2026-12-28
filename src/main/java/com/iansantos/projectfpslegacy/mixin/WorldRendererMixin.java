package com.iansantos.projectfpslegacy.mixin;

import com.iansantos.projectfpslegacy.diagnostics.WorldRenderDiagnostics;
import com.iansantos.projectfpslegacy.visibility.FrameFrustumCache;
import com.iansantos.projectfpslegacy.diagnostics.WorldRenderDiagnostics.Phase;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.command.OrderedRenderCommandQueueImpl;
import net.minecraft.client.render.state.WorldRenderState;
import net.minecraft.client.util.memory.ObjectAllocator;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldRenderer.class)
public abstract class WorldRendererMixin {
    @Unique private long projectfpslegacy$worldRenderStart;
    @Unique private long projectfpslegacy$entityStateStart;
    @Unique private long projectfpslegacy$blockEntityStateStart;
    @Unique private long projectfpslegacy$entityQueueStart;
    @Unique private long projectfpslegacy$blockEntityQueueStart;

    @Inject(
            method = "render(Lnet/minecraft/client/util/memory/ObjectAllocator;Lnet/minecraft/client/render/RenderTickCounter;ZLnet/minecraft/client/render/Camera;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;Z)V",
            at = @At("HEAD")
    )
    private void projectfpslegacy$beginWorldRender(
            ObjectAllocator allocator,
            RenderTickCounter tickCounter,
            boolean renderBlockOutline,
            Camera camera,
            Matrix4f positionMatrix,
            Matrix4f basicProjectionMatrix,
            Matrix4f projectionMatrix,
            GpuBufferSlice fogBuffer,
            Vector4f fogColor,
            boolean renderSky,
            CallbackInfo callbackInfo
    ) {
        FrameFrustumCache.INSTANCE.beginWorldRender();
        WorldRenderDiagnostics diagnostics = WorldRenderDiagnostics.INSTANCE;
        projectfpslegacy$worldRenderStart = diagnostics.startMethod();
        diagnostics.beginInterval(Phase.WORLD_EXTRACTION);
    }

    @Inject(
            method = "render(Lnet/minecraft/client/util/memory/ObjectAllocator;Lnet/minecraft/client/render/RenderTickCounter;ZLnet/minecraft/client/render/Camera;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;Z)V",
            at = @At("RETURN")
    )
    private void projectfpslegacy$endWorldRender(
            ObjectAllocator allocator,
            RenderTickCounter tickCounter,
            boolean renderBlockOutline,
            Camera camera,
            Matrix4f positionMatrix,
            Matrix4f basicProjectionMatrix,
            Matrix4f projectionMatrix,
            GpuBufferSlice fogBuffer,
            Vector4f fogColor,
            boolean renderSky,
            CallbackInfo callbackInfo
    ) {
        FrameFrustumCache.INSTANCE.endWorldRender();
        WorldRenderDiagnostics.INSTANCE.endMethod(Phase.WORLD_RENDER_TOTAL, projectfpslegacy$worldRenderStart);
        projectfpslegacy$worldRenderStart = 0L;
    }

    @Inject(
            method = "fillEntityRenderStates(Lnet/minecraft/client/render/Camera;Lnet/minecraft/client/render/Frustum;Lnet/minecraft/client/render/RenderTickCounter;Lnet/minecraft/client/render/state/WorldRenderState;)V",
            at = @At("HEAD")
    )
    private void projectfpslegacy$beginEntityStateExtraction(
            Camera camera, Frustum frustum, RenderTickCounter tickCounter,
            WorldRenderState renderStates, CallbackInfo callbackInfo
    ) {
        projectfpslegacy$entityStateStart = WorldRenderDiagnostics.INSTANCE.startMethod();
    }

    @Inject(
            method = "fillEntityRenderStates(Lnet/minecraft/client/render/Camera;Lnet/minecraft/client/render/Frustum;Lnet/minecraft/client/render/RenderTickCounter;Lnet/minecraft/client/render/state/WorldRenderState;)V",
            at = @At("RETURN")
    )
    private void projectfpslegacy$endEntityStateExtraction(
            Camera camera, Frustum frustum, RenderTickCounter tickCounter,
            WorldRenderState renderStates, CallbackInfo callbackInfo
    ) {
        WorldRenderDiagnostics.INSTANCE.endMethod(Phase.ENTITY_STATE_EXTRACTION, projectfpslegacy$entityStateStart);
        projectfpslegacy$entityStateStart = 0L;
    }

    @Inject(
            method = "fillBlockEntityRenderStates(Lnet/minecraft/client/render/Camera;FLnet/minecraft/client/render/state/WorldRenderState;)V",
            at = @At("HEAD")
    )
    private void projectfpslegacy$beginBlockEntityStateExtraction(
            Camera camera, float tickProgress, WorldRenderState renderStates,
            CallbackInfo callbackInfo
    ) {
        projectfpslegacy$blockEntityStateStart = WorldRenderDiagnostics.INSTANCE.startMethod();
    }

    @Inject(
            method = "fillBlockEntityRenderStates(Lnet/minecraft/client/render/Camera;FLnet/minecraft/client/render/state/WorldRenderState;)V",
            at = @At("RETURN")
    )
    private void projectfpslegacy$endBlockEntityStateExtraction(
            Camera camera, float tickProgress, WorldRenderState renderStates,
            CallbackInfo callbackInfo
    ) {
        WorldRenderDiagnostics.INSTANCE.endMethod(
                Phase.BLOCK_ENTITY_STATE_EXTRACTION,
                projectfpslegacy$blockEntityStateStart
        );
        projectfpslegacy$blockEntityStateStart = 0L;
    }

    @Inject(
            method = "pushEntityRenders(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/state/WorldRenderState;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;)V",
            at = @At("HEAD")
    )
    private void projectfpslegacy$beginEntityQueueSubmission(
            MatrixStack matrices, WorldRenderState renderStates,
            OrderedRenderCommandQueue queue, CallbackInfo callbackInfo
    ) {
        projectfpslegacy$entityQueueStart = WorldRenderDiagnostics.INSTANCE.startMethod();
    }

    @Inject(
            method = "pushEntityRenders(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/state/WorldRenderState;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;)V",
            at = @At("RETURN")
    )
    private void projectfpslegacy$endEntityQueueSubmission(
            MatrixStack matrices, WorldRenderState renderStates,
            OrderedRenderCommandQueue queue, CallbackInfo callbackInfo
    ) {
        WorldRenderDiagnostics.INSTANCE.endMethod(
                Phase.ENTITY_COMMAND_SUBMISSION,
                projectfpslegacy$entityQueueStart
        );
        projectfpslegacy$entityQueueStart = 0L;
    }

    @Inject(
            method = "renderBlockEntities(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/state/WorldRenderState;Lnet/minecraft/client/render/command/OrderedRenderCommandQueueImpl;)V",
            at = @At("HEAD")
    )
    private void projectfpslegacy$beginBlockEntityQueueSubmission(
            MatrixStack matrices, WorldRenderState renderStates,
            OrderedRenderCommandQueueImpl queue, CallbackInfo callbackInfo
    ) {
        projectfpslegacy$blockEntityQueueStart = WorldRenderDiagnostics.INSTANCE.startMethod();
    }

    @Inject(
            method = "renderBlockEntities(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/state/WorldRenderState;Lnet/minecraft/client/render/command/OrderedRenderCommandQueueImpl;)V",
            at = @At("RETURN")
    )
    private void projectfpslegacy$endBlockEntityQueueSubmission(
            MatrixStack matrices, WorldRenderState renderStates,
            OrderedRenderCommandQueueImpl queue, CallbackInfo callbackInfo
    ) {
        WorldRenderDiagnostics.INSTANCE.endMethod(
                Phase.BLOCK_ENTITY_COMMAND_SUBMISSION,
                projectfpslegacy$blockEntityQueueStart
        );
        projectfpslegacy$blockEntityQueueStart = 0L;
    }
}
