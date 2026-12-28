package com.iansantos.projectfpslegacy.mixin;

import com.iansantos.projectfpslegacy.diagnostics.ChunkPipelineDiagnostics;
import com.iansantos.projectfpslegacy.diagnostics.ChunkPipelineDiagnostics.Phase;
import net.minecraft.client.render.chunk.ChunkBuilder;
import net.minecraft.client.render.chunk.ChunkRenderTaskScheduler;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkRenderTaskScheduler.class)
public abstract class ChunkRenderTaskSchedulerMixin {
    @Inject(
            method = "enqueue(Lnet/minecraft/client/render/chunk/ChunkBuilder$BuiltChunk$Task;)V",
            at = @At("HEAD")
    )
    private void projectfpslegacy$beginQueueEnqueue(
            ChunkBuilder.BuiltChunk.Task task,
            CallbackInfo callbackInfo
    ) {
        ChunkPipelineDiagnostics.INSTANCE.begin(Phase.TASK_QUEUE_ENQUEUE);
    }

    @Inject(
            method = "enqueue(Lnet/minecraft/client/render/chunk/ChunkBuilder$BuiltChunk$Task;)V",
            at = @At("RETURN")
    )
    private void projectfpslegacy$endQueueEnqueue(
            ChunkBuilder.BuiltChunk.Task task,
            CallbackInfo callbackInfo
    ) {
        ChunkPipelineDiagnostics.INSTANCE.end(Phase.TASK_QUEUE_ENQUEUE);
    }

    @Inject(
            method = "dequeueNearest(Lnet/minecraft/util/math/Vec3d;)Lnet/minecraft/client/render/chunk/ChunkBuilder$BuiltChunk$Task;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void projectfpslegacy$beginQueueDequeue(
            Vec3d cameraPosition,
            CallbackInfoReturnable<ChunkBuilder.BuiltChunk.Task> callbackInfo
    ) {
        ChunkPipelineDiagnostics diagnostics = ChunkPipelineDiagnostics.INSTANCE;
        diagnostics.begin(Phase.TASK_QUEUE_DEQUEUE);

        // Back-pressure only. Returning null leaves the vanilla scheduler's
        // pending task and its priority order untouched; it is reconsidered
        // the next time vanilla asks its queue for a task.
        if (diagnostics.shouldDeferTaskDispatch()) {
            diagnostics.end(Phase.TASK_QUEUE_DEQUEUE);
            callbackInfo.setReturnValue(null);
        }
    }

    @Inject(
            method = "dequeueNearest(Lnet/minecraft/util/math/Vec3d;)Lnet/minecraft/client/render/chunk/ChunkBuilder$BuiltChunk$Task;",
            at = @At("RETURN")
    )
    private void projectfpslegacy$endQueueDequeue(
            Vec3d cameraPosition,
            CallbackInfoReturnable<ChunkBuilder.BuiltChunk.Task> callbackInfo
    ) {
        ChunkPipelineDiagnostics.INSTANCE.end(Phase.TASK_QUEUE_DEQUEUE);
    }
}
