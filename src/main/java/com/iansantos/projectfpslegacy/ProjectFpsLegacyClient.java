package com.iansantos.projectfpslegacy;

import com.iansantos.projectfpslegacy.diagnostics.DiagnosticsService;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.text.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ProjectFpsLegacyClient implements ClientModInitializer {
    public static final String MOD_ID = "projectfpslegacy";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitializeClient() {
        DiagnosticsService diagnostics = DiagnosticsService.INSTANCE;

        ClientTickEvents.START_CLIENT_TICK.register(diagnostics::beginClientTick);
        ClientTickEvents.END_CLIENT_TICK.register(diagnostics::endClientTick);

        // These events fire for the integrated server. On a remote multiplayer server,
        // there is no local logical server and the report correctly displays N/D.
        ServerTickEvents.START_SERVER_TICK.register(diagnostics::beginIntegratedServerTick);
        ServerTickEvents.END_SERVER_TICK.register(diagnostics::endIntegratedServerTick);

        registerCommands();
        LOGGER.info("Project FPS Legacy {} inicializado. Diagnósticos ativos.", "0.1.0-dev");
    }

    private static void registerCommands() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommandManager.literal("fpslegacy")
                        .executes(context -> {
                            sendStatus(context.getSource()::sendFeedback);
                            return 1;
                        })
                        .then(ClientCommandManager.literal("status").executes(context -> {
                            sendStatus(context.getSource()::sendFeedback);
                            return 1;
                        }))
                        .then(ClientCommandManager.literal("reset").executes(context -> {
                            DiagnosticsService.INSTANCE.reset();
                            context.getSource().sendFeedback(Text.literal("[Project FPS Legacy] Amostras zeradas."));
                            return 1;
                        }))
                        .then(ClientCommandManager.literal("help").executes(context -> {
                            context.getSource().sendFeedback(Text.literal("/fpslegacy status — mostra métricas"));
                            context.getSource().sendFeedback(Text.literal("/fpslegacy reset — zera as amostras"));
                            return 1;
                        }))));
    }

    private static void sendStatus(java.util.function.Consumer<Text> feedback) {
        DiagnosticsService.Report report = DiagnosticsService.INSTANCE.createReport();
        feedback.accept(Text.literal("§6[Project FPS Legacy] Diagnóstico recente"));
        feedback.accept(Text.literal(String.format(java.util.Locale.ROOT,
                "§fQuadros: %d | FPS médio: %.1f | 1%% Low: %.1f",
                report.frameMetrics().sampleCount(), report.frameMetrics().averageFps(),
                report.frameMetrics().onePercentLowFps())));
        feedback.accept(Text.literal(String.format(java.util.Locale.ROOT,
                "§fFrametime: média %.2f ms | P95 %.2f ms | P99 %.2f ms",
                report.frameMetrics().averageFrameTimeMs(), report.frameMetrics().p95FrameTimeMs(),
                report.frameMetrics().p99FrameTimeMs())));
        feedback.accept(Text.literal(String.format(java.util.Locale.ROOT,
                "§fTick cliente: média %.2f ms | P95 %.2f ms | máximo %.2f ms (%d amostras)",
                report.clientTickMetrics().averageMs(), report.clientTickMetrics().p95Ms(),
                report.clientTickMetrics().maxMs(), report.clientTickMetrics().sampleCount())));
        if (report.serverTickMetrics().sampleCount() == 0) {
            feedback.accept(Text.literal("§fTick servidor integrado: N/D (sem servidor local/amostras)"));
        } else {
            feedback.accept(Text.literal(String.format(java.util.Locale.ROOT,
                    "§fTick servidor integrado: média %.2f ms | P95 %.2f ms | máximo %.2f ms (%d amostras)",
                    report.serverTickMetrics().averageMs(), report.serverTickMetrics().p95Ms(),
                    report.serverTickMetrics().maxMs(), report.serverTickMetrics().sampleCount())));
        }
        feedback.accept(Text.literal("§fHeap: " + report.memory().heapUsedMiBText() + " / "
                + report.memory().heapMaxMiBText() + " | Não-heap: "
                + report.memory().nonHeapUsedMiBText() + " | Buffers diretos: "
                + report.memory().directBufferUsedMiBText()));
        feedback.accept(Text.literal(String.format(java.util.Locale.ROOT,
                "§fGC: %d coletas / %d ms | CPU processo: %s | CPU sistema: %s | Threads JVM: %d",
                report.memory().gcCollectionCount(), report.memory().gcCollectionTimeMs(),
                report.memory().processCpuLoadText(), report.memory().systemCpuLoadText(),
                report.memory().threadCount())));
        feedback.accept(Text.literal("§7Janela: até 1.200 quadros/ticks. CPU/heap são amostrados ao gerar o relatório."));
    }
}
