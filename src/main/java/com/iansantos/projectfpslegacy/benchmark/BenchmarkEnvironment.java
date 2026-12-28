package com.iansantos.projectfpslegacy.benchmark;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;

/**
 * Non-sensitive local environment metadata attached to each benchmark CSV.
 * No world name, player name, account data or network identifiers are stored.
 */
public record BenchmarkEnvironment(
        String operatingSystem,
        String operatingSystemVersion,
        String architecture,
        String javaVersion,
        String javaVendor,
        int availableProcessors,
        long maxHeapBytes,
        int framebufferWidth,
        int framebufferHeight,
        String dimension,
        int playerBlockX,
        int playerBlockY,
        int playerBlockZ
) {
    public static BenchmarkEnvironment capture(MinecraftClient client) {
        if (client == null) {
            throw new IllegalArgumentException("MinecraftClient is required");
        }

        int width = -1;
        int height = -1;
        String dimension = "N/D";
        int blockX = 0;
        int blockY = 0;
        int blockZ = 0;

        if (client.getWindow() != null) {
            width = client.getWindow().getFramebufferWidth();
            height = client.getWindow().getFramebufferHeight();
        }

        if (client.world != null) {
            dimension = client.world.getRegistryKey().getValue().toString();
        }

        if (client.player != null) {
            BlockPos position = client.player.getBlockPos();
            blockX = position.getX();
            blockY = position.getY();
            blockZ = position.getZ();
        }

        Runtime runtime = Runtime.getRuntime();
        return new BenchmarkEnvironment(
                property("os.name"),
                property("os.version"),
                property("os.arch"),
                property("java.version"),
                property("java.vendor"),
                runtime.availableProcessors(),
                runtime.maxMemory(),
                width,
                height,
                dimension,
                blockX,
                blockY,
                blockZ
        );
    }

    private static String property(String name) {
        return System.getProperty(name, "N/D");
    }
}
