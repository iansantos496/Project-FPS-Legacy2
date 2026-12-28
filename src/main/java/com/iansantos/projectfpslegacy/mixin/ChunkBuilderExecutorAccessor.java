package com.iansantos.projectfpslegacy.mixin;

import net.minecraft.client.render.chunk.ChunkBuilder;
import net.minecraft.util.thread.NameableExecutor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read-only accessor for the executor already owned by vanilla's ChunkBuilder. */
@Mixin(ChunkBuilder.class)
public interface ChunkBuilderExecutorAccessor {
    @Accessor("executor")
    NameableExecutor projectfpslegacy$getExecutor();
}
