package com.iansantos.projectfpslegacy.mixin;

import com.iansantos.projectfpslegacy.diagnostics.ChunkPipelineDiagnostics;
import com.iansantos.projectfpslegacy.diagnostics.ChunkPipelineDiagnostics.Phase;
import net.minecraft.client.render.chunk.ChunkBuilder;
import net.minecraft.client.render.chunk.ChunkRendererRegionBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkBuilder.class)
public abstract class ChunkBuilderMixin {
    @Inject(
            method = "rebuild(Lnet/minecraft/client/render/chunk/ChunkBuilder$BuiltChunk;Lnet/minecraft/client/render/chunk/ChunkRendererRegionBuilder;)V",
            at = @At("HEAD")
    )
    private void projectfpslegacy$beginRebuildDispatch(
            ChunkBuilder.BuiltChunk chunk,
            ChunkRendererRegionBuilder builder,
            CallbackInfo callbackInfo
    ) {
        ChunkPipelineDiagnostics.INSTANCE.begin(Phase.REBUILD_DISPATCH);
    }

    @Inject(
            method = "rebuild(Lnet/minecraft/client/render/chunk/ChunkBuilder$BuiltChunk;Lnet/minecraft/client/render/chunk/ChunkRendererRegionBuilder;)V",
            at = @At("RETURN")
    )
    private void projectfpslegacy$endRebuildDispatch(
            ChunkBuilder.BuiltChunk chunk,
            ChunkRendererRegionBuilder builder,
            CallbackInfo callbackInfo
    ) {
        ChunkPipelineDiagnostics.INSTANCE.end(Phase.REBUILD_DISPATCH);
    }

    @Inject(
            method = "send(Lnet/minecraft/client/render/chunk/ChunkBuilder$BuiltChunk$Task;)V",
            at = @At("HEAD")
    )
    private void projectfpslegacy$beginTaskSend(
            ChunkBuilder.BuiltChunk.Task task,
            CallbackInfo callbackInfo
    ) {
        ChunkPipelineDiagnostics.INSTANCE.begin(Phase.TASK_SEND);
    }

    @Inject(
            method = "send(Lnet/minecraft/client/render/chunk/ChunkBuilder$BuiltChunk$Task;)V",
            at = @At("RETURN")
    )
    private void projectfpslegacy$endTaskSend(
            ChunkBuilder.BuiltChunk.Task task,
            CallbackInfo callbackInfo
    ) {
        ChunkPipelineDiagnostics.INSTANCE.end(Phase.TASK_SEND);
    }

    @Inject(method = "scheduleRunTasks()V", at = @At("HEAD"))
    private void projectfpslegacy$beginScheduleRunTasks(CallbackInfo callbackInfo) {
        ChunkPipelineDiagnostics.INSTANCE.begin(Phase.TASK_SCHEDULING);
    }

    @Inject(method = "scheduleRunTasks()V", at = @At("RETURN"))
    private void projectfpslegacy$endScheduleRunTasks(CallbackInfo callbackInfo) {
        ChunkPipelineDiagnostics.INSTANCE.end(Phase.TASK_SCHEDULING);
    }

    @Inject(method = "upload()V", at = @At("HEAD"))
    private void projectfpslegacy$beginChunkUpload(CallbackInfo callbackInfo) {
        ChunkPipelineDiagnostics.INSTANCE.begin(Phase.CHUNK_UPLOAD_STAGE);
    }

    @Inject(method = "upload()V", at = @At("RETURN"))
    private void projectfpslegacy$endChunkUpload(CallbackInfo callbackInfo) {
        ChunkPipelineDiagnostics.INSTANCE.end(Phase.CHUNK_UPLOAD_STAGE);
    }
}
