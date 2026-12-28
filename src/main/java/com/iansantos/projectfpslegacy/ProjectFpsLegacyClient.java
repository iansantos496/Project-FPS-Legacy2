package com.iansantos.projectfpslegacy;

import com.iansantos.projectfpslegacy.benchmark.LegacyBenchmarkService;
import com.iansantos.projectfpslegacy.diagnostics.ChunkPipelineDiagnostics;
import com.iansantos.projectfpslegacy.diagnostics.DiagnosticsService;
import com.iansantos.projectfpslegacy.diagnostics.WorldRenderDiagnostics;
import com.iansantos.projectfpslegacy.diagnostics.WorldRenderDiagnostics.Phase;
import com.iansantos.projectfpslegacy.diagnostics.WorldRenderDiagnostics.PhaseMetrics;
import com.iansantos.projectfpslegacy.scheduler.LegacyTaskScheduler;
import com.iansantos.projectfpslegacy.ui.LegacyDiagnosticsHud;
import com.iansantos.projectfpslegacy.scheduler.SchedulerSnapshot;
import com.iansantos.projectfpslegacy.visibility.FrameFrustumCache;
import com.iansantos.projectfpslegacy.visibility.VisibilityDiagnostics;
import com.iansantos.projectfpslegacy.visibility.VisibilityMetrics;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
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
        ClientTickEvents.END_CLIENT_TICK.register(ChunkPipelineDiagnostics.INSTANCE::updateAdaptiveController);

        // These events fire for the integrated server. On a remote multiplayer server,
        // there is no local logical server and the report correctly displays N/D.
        ServerTickEvents.START_SERVER_TICK.register(diagnostics::beginIntegratedServerTick);
        ServerTickEvents.END_SERVER_TICK.register(diagnostics::endIntegratedServerTick);

        registerWorldRenderProfilingEvents();
        LegacyDiagnosticsHud.register();

        // Stop the daemon worker cleanly when the client begins to shut down.
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            SCHEDULER.close();
            LegacyBenchmarkService.INSTANCE.shutdown();
        });

        registerCommands();
        LOGGER.info("Project FPS Legacy {} inicializado. Diagnósticos de pipeline de chunks ativos.", "1.1.0-dev");
    }

    private static void registerWorldRenderProfilingEvents() {
        // The API defines these boundaries around the extraction and drawing phases.
        // No world state is read or modified by these callbacks.
        WorldRenderEvents.END_EXTRACTION.register(context ->
                WorldRenderDiagnostics.INSTANCE.endInterval(Phase.WORLD_EXTRACTION));

        WorldRenderEvents.START_MAIN.register(context ->
                WorldRenderDiagnostics.INSTANCE.beginInterval(Phase.MAIN_WORLD_DRAW_PASS));
        WorldRenderEvents.END_MAIN.register(context ->
                WorldRenderDiagnostics.INSTANCE.endInterval(Phase.MAIN_WORLD_DRAW_PASS));

        WorldRenderEvents.BEFORE_ENTITIES.register(context ->
                WorldRenderDiagnostics.INSTANCE.beginInterval(Phase.ENTITY_AND_BLOCK_ENTITY_DRAW_PASS));
        WorldRenderEvents.AFTER_ENTITIES.register(context ->
                WorldRenderDiagnostics.INSTANCE.endInterval(Phase.ENTITY_AND_BLOCK_ENTITY_DRAW_PASS));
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
                            VisibilityDiagnostics.INSTANCE.reset();
                            WorldRenderDiagnostics.INSTANCE.reset();
                            ChunkPipelineDiagnostics.INSTANCE.reset();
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
                        .then(ClientCommandManager.literal("visibility")
                                .executes(context -> {
                                    sendVisibilityStatus(context.getSource()::sendFeedback);
                                    return 1;
                                })
                                .then(ClientCommandManager.literal("status").executes(context -> {
                                    sendVisibilityStatus(context.getSource()::sendFeedback);
                                    return 1;
                                }))
                                .then(ClientCommandManager.literal("on").executes(context -> {
                                    VisibilityDiagnostics.INSTANCE.setEnabled(true);
                                    context.getSource().sendFeedback(Text.literal(
                                            "[Project FPS Legacy] Telemetria de visibilidade ativada. Nenhuma regra de renderização foi alterada."
                                    ));
                                    return 1;
                                }))
                                .then(ClientCommandManager.literal("off").executes(context -> {
                                    VisibilityDiagnostics.INSTANCE.setEnabled(false);
                                    context.getSource().sendFeedback(Text.literal(
                                            "[Project FPS Legacy] Telemetria de visibilidade desativada."
                                    ));
                                    return 1;
                                }))
                                .then(ClientCommandManager.literal("reset").executes(context -> {
                                    VisibilityDiagnostics.INSTANCE.reset();
                                    context.getSource().sendFeedback(Text.literal(
                                            "[Project FPS Legacy] Histórico de visibilidade zerado."
                                    ));
                                    return 1;
                                })))
                        .then(ClientCommandManager.literal("visibility-cache")
                                .executes(context -> {
                                    sendFrustumCacheStatus(context.getSource()::sendFeedback);
                                    return 1;
                                })
                                .then(ClientCommandManager.literal("status").executes(context -> {
                                    sendFrustumCacheStatus(context.getSource()::sendFeedback);
                                    return 1;
                                }))
                                .then(ClientCommandManager.literal("on").executes(context -> {
                                    FrameFrustumCache.INSTANCE.setEnabled(true);
                                    context.getSource().sendFeedback(Text.literal(
                                            "[Project FPS Legacy] Cache experimental de frustum ativado."
                                    ));
                                    return 1;
                                }))
                                .then(ClientCommandManager.literal("off").executes(context -> {
                                    FrameFrustumCache.INSTANCE.setEnabled(false);
                                    context.getSource().sendFeedback(Text.literal(
                                            "[Project FPS Legacy] Cache experimental de frustum desativado."
                                    ));
                                    return 1;
                                }))
                                .then(ClientCommandManager.literal("reset").executes(context -> {
                                    FrameFrustumCache.INSTANCE.reset();
                                    context.getSource().sendFeedback(Text.literal(
                                            "[Project FPS Legacy] Estatísticas do cache de frustum zeradas."
                                    ));
                                    return 1;
                                })))
                        .then(ClientCommandManager.literal("render")
                                .executes(context -> {
                                    sendWorldRenderStatus(context.getSource()::sendFeedback);
                                    return 1;
                                })
                                .then(ClientCommandManager.literal("status").executes(context -> {
                                    sendWorldRenderStatus(context.getSource()::sendFeedback);
                                    return 1;
                                }))
                                .then(ClientCommandManager.literal("on").executes(context -> {
                                    WorldRenderDiagnostics.INSTANCE.setEnabled(true);
                                    context.getSource().sendFeedback(Text.literal(
                                            "[Project FPS Legacy] Perfil de tempos do renderizador ativado."
                                    ));
                                    return 1;
                                }))
                                .then(ClientCommandManager.literal("off").executes(context -> {
                                    WorldRenderDiagnostics.INSTANCE.setEnabled(false);
                                    context.getSource().sendFeedback(Text.literal(
                                            "[Project FPS Legacy] Perfil de tempos do renderizador desativado."
                                    ));
                                    return 1;
                                }))
                                .then(ClientCommandManager.literal("reset").executes(context -> {
                                    WorldRenderDiagnostics.INSTANCE.reset();
                                    context.getSource().sendFeedback(Text.literal(
                                            "[Project FPS Legacy] Histórico de renderização zerado."
                                    ));
                                    return 1;
                                })))
                        .then(ClientCommandManager.literal("chunks")
                                .executes(context -> {
                                    sendChunkPipelineStatus(context.getSource()::sendFeedback);
                                    return 1;
                                })
                                .then(ClientCommandManager.literal("status").executes(context -> {
                                    sendChunkPipelineStatus(context.getSource()::sendFeedback);
                                    return 1;
                                }))
                                .then(ClientCommandManager.literal("on").executes(context -> {
                                    ChunkPipelineDiagnostics.INSTANCE.setEnabled(true);
                                    context.getSource().sendFeedback(Text.literal(
                                            "[Project FPS Legacy] Telemetria do pipeline de chunks ativada."
                                    ));
                                    return 1;
                                }))
                                .then(ClientCommandManager.literal("off").executes(context -> {
                                    ChunkPipelineDiagnostics.INSTANCE.setEnabled(false);
                                    context.getSource().sendFeedback(Text.literal(
                                            "[Project FPS Legacy] Telemetria do pipeline de chunks desativada."
                                    ));
                                    return 1;
                                }))
                                .then(ClientCommandManager.literal("reset").executes(context -> {
                                    ChunkPipelineDiagnostics.INSTANCE.reset();
                                    context.getSource().sendFeedback(Text.literal(
                                            "[Project FPS Legacy] Contadores do pipeline de chunks zerados."
                                    ));
                                    return 1;
                                }))
                                .then(ClientCommandManager.literal("adaptive")
                                        .executes(context -> {
                                            sendAdaptiveChunkStatus(context.getSource()::sendFeedback);
                                            return 1;
                                        })
                                        .then(ClientCommandManager.literal("status").executes(context -> {
                                            sendAdaptiveChunkStatus(context.getSource()::sendFeedback);
                                            return 1;
                                        }))
                                        .then(ClientCommandManager.literal("on").executes(context -> {
                                            ChunkPipelineDiagnostics.INSTANCE.setAdaptiveDispatchEnabled(true);
                                            context.getSource().sendFeedback(Text.literal(
                                                    "[Project FPS Legacy] Controle adaptativo de chunks ativado."
                                            ));
                                            return 1;
                                        }))
                                        .then(ClientCommandManager.literal("off").executes(context -> {
                                            ChunkPipelineDiagnostics.INSTANCE.setAdaptiveDispatchEnabled(false);
                                            context.getSource().sendFeedback(Text.literal(
                                                    "[Project FPS Legacy] Controle adaptativo desativado; concorrência vanilla liberada."
                                            ));
                                            return 1;
                                        }))))
                        .then(ClientCommandManager.literal("help").executes(context -> {
                            context.getSource().sendFeedback(Text.literal("/fpslegacy status — métricas gerais"));
                            context.getSource().sendFeedback(Text.literal("/fpslegacy reset — zera as amostras"));
                            context.getSource().sendFeedback(Text.literal("/fpslegacy scheduler status — mostra o Scheduler"));
                            context.getSource().sendFeedback(Text.literal("/fpslegacy visibility on|off|status|reset — telemetria de frustum"));
                            context.getSource().sendFeedback(Text.literal("/fpslegacy visibility-cache on|off|status|reset — cache experimental de decisões do frustum"));
                            context.getSource().sendFeedback(Text.literal("/fpslegacy render on|off|status|reset — perfil de tempos do renderizador"));
                            context.getSource().sendFeedback(Text.literal("/fpslegacy chunks on|off|status|reset — pipeline de chunks"));
                            context.getSource().sendFeedback(Text.literal("/fpslegacy chunks adaptive on|off|status — controle adaptativo de despacho"));
                            context.getSource().sendFeedback(Text.literal("/fpslegacy help — mostra os comandos disponíveis"));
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
        sendVisibilityStatus(feedback);
        sendFrustumCacheStatus(feedback);
        sendWorldRenderStatus(feedback);
        sendChunkPipelineStatus(feedback);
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
        feedback.accept(Text.literal("§7Nenhum sistema de gameplay envia tarefas ao Scheduler nesta fase."));
    }

    private static void sendVisibilityStatus(java.util.function.Consumer<Text> feedback) {
        VisibilityDiagnostics.Snapshot snapshot = VisibilityDiagnostics.INSTANCE.snapshot();
        feedback.accept(Text.literal("§6[Project FPS Legacy] Legacy Smart Visibility — telemetria"));
        if (!snapshot.enabled()) {
            feedback.accept(Text.literal("§7Desativada. Use /fpslegacy visibility on para medir o frustum vanilla."));
            return;
        }

        VisibilityMetrics metrics = snapshot.metrics();
        if (metrics.sampleCount() == 0) {
            feedback.accept(Text.literal("§fAtiva; aguardando quadros renderizados para coletar amostras."));
            return;
        }

        feedback.accept(Text.literal(String.format(java.util.Locale.ROOT,
                "§fQuadros: %d | Testes Frustum/quadro: %.1f (máximo: %d)",
                metrics.sampleCount(), metrics.averageQueriesPerFrame(), metrics.maximumQueriesPerFrame())));
        feedback.accept(Text.literal(String.format(java.util.Locale.ROOT,
                "§fVisíveis: %.1f/quadro | Fora do frustum: %.1f/quadro | Rejeição vanilla: %.1f%%",
                metrics.averageVisiblePerFrame(), metrics.averageCulledPerFrame(), metrics.cullingRatePercent())));
        feedback.accept(Text.literal("§7Conta somente respostas de Frustum.isVisible(Box); não altera renderização."));
    }

    private static void sendWorldRenderStatus(java.util.function.Consumer<Text> feedback) {
        WorldRenderDiagnostics.Snapshot snapshot = WorldRenderDiagnostics.INSTANCE.snapshot();
        feedback.accept(Text.literal("§6[Project FPS Legacy] Perfil do renderizador"));
        if (!snapshot.enabled()) {
            feedback.accept(Text.literal("§7Desativado. Use /fpslegacy render on para medir as fases."));
            return;
        }
        feedback.accept(Text.literal(String.format(java.util.Locale.ROOT,
                "§fQuadros registrados: %d | Tempos em ms: média ativa / P95 / máximo",
                snapshot.recordedFrames())));

        for (PhaseMetrics metric : snapshot.phases()) {
            if (metric.activeFrames() == 0) {
                continue;
            }
            feedback.accept(Text.literal(String.format(java.util.Locale.ROOT,
                    "§f%s: %.3f / %.3f / %.3f ms | %d chamadas",
                    metric.phase().displayName(), metric.averageActiveMs(), metric.p95Ms(),
                    metric.maximumMs(), metric.calls())));
        }
        feedback.accept(Text.literal("§7Tempos de CPU/parede no cliente; não são medições de tempo de GPU."));
    }

    private static void sendChunkPipelineStatus(java.util.function.Consumer<Text> feedback) {
        ChunkPipelineDiagnostics diagnostics = ChunkPipelineDiagnostics.INSTANCE;
        ChunkPipelineDiagnostics.Snapshot snapshot = diagnostics.snapshot();
        feedback.accept(Text.literal("§6[Project FPS Legacy] Pipeline de chunks"));
        sendAdaptiveChunkStatus(feedback);
        if (!snapshot.enabled()) {
            feedback.accept(Text.literal("§7Telemetria desativada. Use /fpslegacy chunks on para ativar."));
            return;
        }

        ChunkPipelineDiagnostics.QueueSnapshot queue = diagnostics.queueSnapshot();
        if (!queue.available()) {
            feedback.accept(Text.literal("§7ChunkBuilder indisponível (entre em um mundo para consultar as filas)."));
        } else {
            feedback.accept(Text.literal(String.format(java.util.Locale.ROOT,
                    "§fFila de tarefas: %d | Aguardando upload: %d | Buffers livres: %d",
                    queue.scheduledTasks(), queue.chunksWaitingForUpload(), queue.freeBufferCount())));
            feedback.accept(Text.literal(String.format(java.util.Locale.ROOT,
                    "§fChunks na estrutura: %.0f | Chunks concluídos: %d",
                    queue.builtChunkCount(), queue.completedChunkCount())));

            var executor = queue.executor();
            if (executor.available()) {
                feedback.accept(Text.literal(String.format(java.util.Locale.ROOT,
                        "§fExecutor vanilla: %s | Trabalhadores ativos: %d | Existentes: %d | Máximo/paralelismo: %d",
                        executor.executorType(), executor.activeWorkers(), executor.currentWorkers(),
                        executor.maximumWorkers())));
                if (executor.queuedTasks() >= 0) {
                    feedback.accept(Text.literal(String.format(java.util.Locale.ROOT,
                            "§fTarefas no executor: %d | Concluídas: %s | Steals: %s",
                            executor.queuedTasks(),
                            executor.completedTasks() >= 0 ? Long.toString(executor.completedTasks()) : "N/D",
                            executor.stealCount() >= 0 ? Long.toString(executor.stealCount()) : "N/D")));
                }
            } else {
                feedback.accept(Text.literal("§7Executor vanilla indisponível."));
            }
        }

        for (var metric : snapshot.phases()) {
            if (metric.calls() == 0L) {
                continue;
            }
            feedback.accept(Text.literal(String.format(java.util.Locale.ROOT,
                    "§f%s: %d chamadas | média %.3f ms | máximo %.3f ms",
                    metric.phase().displayName(), metric.calls(), metric.averageMs(), metric.maximumMs())));
        }
        feedback.accept(Text.literal("§7Tempos CPU/parede por thread; upload não é medição de execução da GPU."));
    }


    private static void sendAdaptiveChunkStatus(java.util.function.Consumer<Text> feedback) {
        var state = ChunkPipelineDiagnostics.INSTANCE.adaptiveSnapshot();
        feedback.accept(Text.literal("§6[Project FPS Legacy] Controle adaptativo de chunks"));
        if (!state.enabled()) {
            feedback.accept(Text.literal("§7Desativado; o Minecraft usa a concorrência vanilla sem back-pressure."));
            return;
        }
        if (!state.available()) {
            feedback.accept(Text.literal("§7Aguardando executor vanilla de chunks com paralelismo conhecido."));
            return;
        }
        feedback.accept(Text.literal(String.format(java.util.Locale.ROOT,
                "§fWorkers-alvo: %d/%d | Ativos: %d | Fila do executor: %d",
                state.targetConcurrentTasks(), state.maximumWorkers(),
                state.activeWorkers(), state.queuedExecutorTasks())));
        feedback.accept(Text.literal(String.format(java.util.Locale.ROOT,
                "§fFila de chunks: %d | Uploads pendentes: %d | Buffers livres: %d",
                state.pendingChunkTasks(), state.pendingUploads(), state.freeBuffers())));
        feedback.accept(Text.literal(String.format(java.util.Locale.ROOT,
                "§fFrametime EMA: %.1f ms | Upload pressionado: %s | Despachos adiados: %d",
                state.smoothedFrameTimeMs(), state.uploadPressure() ? "sim" : "não",
                state.deferredDispatches())));
        feedback.accept(Text.literal("§7Não cancela nem reordena chunks; preserva tarefas na fila vanilla."));
        feedback.accept(Text.literal("§7Não cancela nem reordena chunks; apenas adia novos despachos até haver capacidade."));
    }


    private static void sendFrustumCacheStatus(java.util.function.Consumer<Text> feedback) {
        var snapshot = FrameFrustumCache.INSTANCE.snapshot();
        feedback.accept(Text.literal("§6[Project FPS Legacy] Cache experimental de frustum"));
        if (!snapshot.enabled()) {
            feedback.accept(Text.literal("§7Desativado por padrão; use /fpslegacy visibility-cache on para avaliar."));
            return;
        }
        feedback.accept(Text.literal(String.format(java.util.Locale.ROOT,
                "§fAcertos: %d | Falhas: %d | Taxa de acerto: %.2f%%",
                snapshot.hits(), snapshot.misses(), snapshot.hitRatePercent())));
        feedback.accept(Text.literal(String.format(java.util.Locale.ROOT,
                "§fColisões: %d | Invalidações: %d | Entradas: %d/%d",
                snapshot.collisions(), snapshot.invalidations(), snapshot.entries(), 256)));
        feedback.accept(Text.literal("§7Somente pares Frustum+Box idênticos no mesmo WorldRenderer.render; invalida ao mover o frustum."));
    }

}
