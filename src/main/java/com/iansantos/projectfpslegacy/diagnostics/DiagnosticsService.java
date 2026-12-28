package com.iansantos.projectfpslegacy.diagnostics;

import net.minecraft.server.MinecraftServer;

import java.util.concurrent.atomic.AtomicLong;

public final class DiagnosticsService {
    public static final DiagnosticsService INSTANCE = new DiagnosticsService();

    private final RollingDurationRecorder clientTicks = new RollingDurationRecorder();
    private final RollingDurationRecorder integratedServerTicks = new RollingDurationRecorder();
    private final AtomicLong integratedServerTickStart = new AtomicLong();
    private long clientTickStart;

    private DiagnosticsService() {
    }

    public void beginClientTick(net.minecraft.client.MinecraftClient client) {
        clientTickStart = System.nanoTime();
    }

    public void endClientTick(net.minecraft.client.MinecraftClient client) {
        long start = clientTickStart;
        clientTickStart = 0L;
        if (start > 0L) {
            clientTicks.record(System.nanoTime() - start);
        }
    }

    public void beginIntegratedServerTick(MinecraftServer server) {
        integratedServerTickStart.set(System.nanoTime());
    }

    public void endIntegratedServerTick(MinecraftServer server) {
        long start = integratedServerTickStart.getAndSet(0L);
        if (start > 0L) {
            integratedServerTicks.record(System.nanoTime() - start);
        }
    }

    public Report createReport() {
        return new Report(
                FrameTimeRecorder.INSTANCE.snapshot(),
                clientTicks.snapshot(),
                integratedServerTicks.snapshot(),
                MemorySnapshot.capture()
        );
    }

    public void reset() {
        FrameTimeRecorder.INSTANCE.reset();
        clientTicks.reset();
        integratedServerTicks.reset();
        clientTickStart = 0L;
        integratedServerTickStart.set(0L);
    }

    public record Report(
            FrameMetrics frameMetrics,
            DurationMetrics clientTickMetrics,
            DurationMetrics serverTickMetrics,
            MemorySnapshot memory
    ) {
    }
}
