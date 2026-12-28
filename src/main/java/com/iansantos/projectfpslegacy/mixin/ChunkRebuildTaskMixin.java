package com.iansantos.projectfpslegacy.mixin;

import com.iansantos.projectfpslegacy.diagnostics.ChunkPipelineDiagnostics;
import com.iansantos.projectfpslegacy.diagnostics.ChunkPipelineDiagnostics.Phase;
import net.minecraft.client.render.chunk.BlockBufferAllocatorStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

@Mixin(targets = "net.minecraft.client.render.chunk.ChunkBuilder$BuiltChunk$RebuildTask")
public abstract class ChunkRebuildTaskMixin {
    @Inject(
            method = "run(Lnet/minecraft/client/render/chunk/BlockBufferAllocatorStorage;)Ljava/util/concurrent/CompletableFuture;",
            at = @At("HEAD")
    )
    private void projectfpslegacy$beginMeshBuild(
            BlockBufferAllocatorStorage buffers,
            CallbackInfoReturnable<CompletableFuture<?>> callbackInfo
    ) {
        ChunkPipelineDiagnostics.INSTANCE.begin(Phase.CHUNK_MESH_BUILD);
    }

    @Inject(
            method = "run(Lnet/minecraft/client/render/chunk/BlockBufferAllocatorStorage;)Ljava/util/concurrent/CompletableFuture;",
            at = @At("RETURN")
    )
    private void projectfpslegacy$endMeshBuild(
            BlockBufferAllocatorStorage buffers,
            CallbackInfoReturnable<CompletableFuture<?>> callbackInfo
    ) {
        ChunkPipelineDiagnostics.INSTANCE.end(Phase.CHUNK_MESH_BUILD);
    }
}
