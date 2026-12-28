package com.iansantos.projectfpslegacy;

import com.iansantos.projectfpslegacy.diagnostics.DiagnosticsService;
import com.iansantos.projectfpslegacy.scheduler.LegacyTaskScheduler;
import com.iansantos.projectfpslegacy.scheduler.SchedulerSnapshot;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.text.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ProjectFpsLegacyClient implements ClientModInitializer {
    public static final String MOD_ID = "projectfpslegacy";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    // One lazy worker is the conservative starting point for low-core-count systems.
    // No worker thread is created until the first task is submitted.
    public static final LegacyTaskScheduler SCHEDULER = new LegacyTaskScheduler(1, 64);

    @Override
    public void onInitializeClient() {
        DiagnosticsService diagnostics = DiagnosticsService.INSTANCE;

        ClientTickEvents.START_CLIENT_TICK.register(diagnostics::beginClientTick);
        ClientTickEvents.END_CLIENT_TICK.register(diagnostics::endClientTick);

        // These events fire for the integrated server. On a remote multiplayer server,
        // there is no local logical server and the report correctly displays N/D.
        ServerTickEvents.START_SERVER_TICK.register(diagnostics::beginIntegratedServerTick);
        ServerTickEvents.END_SERVER_TICK.register(diagnostics::endIntegratedServerTick);

        // Stop the daemon worker cleanly when the client begins to shut down.
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> SCHEDULER.close());

        registerCommands();
        LOGGER.info("Project FPS Legacy {} inicializado. Diagnósticos e Scheduler ativos.", "0.2.0-dev");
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
                        .then(ClientCommandManager.literal("scheduler")
                                .executes(context -> {
                                    sendSchedulerStatus(context.getSource()::sendFeedback);
                                    return 1;
                                })
                                .then(ClientCommandManager.literal("status").executes(context -> {
                                    sendSchedulerStatus(context.getSource()::sendFeedback);
                                    return 1;
                                })))
                        .then(ClientCommandManager.literal("help").executes(context -> {
                            context.getSource().sendFeedback(Text.literal("/fpslegacy status — mostra métricas"));
                            context.getSource().sendFeedback(Text.literal("/fpslegacy reset — zera as amostras"));
                            context.getSource().sendFeedback(Text.literal("/fpslegacy scheduler status — mostra o Scheduler"));
                            context.getSource().sendFeedback(Text.literal("/fpslegacy help — mostra esta ajuda"));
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
        sendSchedulerStatus(feedback);
    }

    private static void sendSchedulerStatus(java.util.function.Consumer<Text> feedback) {
        SchedulerSnapshot snapshot = SCHEDULER.snapshot();
        feedback.accept(Text.literal("§6[Project FPS Legacy] Task Scheduler"));
        feedback.accept(Text.literal(String.format(java.util.Locale.ROOT,
                "§fTrabalhadores configurados: %d | Threads criadas: %d | Tarefas ativas: %d | Fila: %d/%d",
                snapshot.configuredWorkers(), snapshot.poolThreads(), snapshot.activeTasks(),
                snapshot.queuedTasks(), snapshot.queueCapacity())));
        feedback.accept(Text.literal(String.format(java.util.Locale.ROOT,
                "§fEnviadas: %d | Iniciadas: %d | Concluídas: %d | Falhas: %d | Rejeitadas: %d | Canceladas: %d",
                snapshot.submittedTasks(), snapshot.startedTasks(), snapshot.completedTasks(),
                snapshot.failedTasks(), snapshot.rejectedTasks(), snapshot.cancelledTasks())));
        feedback.accept(Text.literal(String.format(java.util.Locale.ROOT,
                "§fTempo médio das tarefas: %.3f ms | Encerrado: %s",
                snapshot.averageExecutionTimeMs(), snapshot.closed() ? "sim" : "não")));
        feedback.accept(Text.literal("§7Nesta fase, nenhum sistema de gameplay envia tarefas ao Scheduler ainda."));
    }
}
