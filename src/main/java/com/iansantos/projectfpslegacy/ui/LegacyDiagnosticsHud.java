package com.iansantos.projectfpslegacy.ui;

import com.iansantos.projectfpslegacy.ProjectFpsLegacyClient;
import com.iansantos.projectfpslegacy.benchmark.LegacyBenchmarkService;
import com.iansantos.projectfpslegacy.diagnostics.ChunkPipelineDiagnostics;
import com.iansantos.projectfpslegacy.diagnostics.DiagnosticsService;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;

import java.util.List;

/**
 * Optional lightweight diagnostics overlay.
 *
 * <p>The HUD is hidden by default. Expensive diagnostic snapshots are refreshed
 * at most once per second on the client tick thread. Rendering only reads an
 * immutable, preformatted snapshot and uses a fixed-size panel.</p>
 */
public final class LegacyDiagnosticsHud {
    private static final long REFRESH_INTERVAL_NANOS = 1_000_000_000L;
    private static final int PANEL_X = 7;
    private static final int PANEL_Y = 7;
    private static final int PANEL_PADDING = 6;
    private static final int LINE_HEIGHT = 10;
    private static final int PANEL_WIDTH = 260;

    private static volatile boolean visible;
    private static volatile LegacyHudSnapshot latestSnapshot =
            new LegacyHudSnapshot(List.of("PROJECT FPS LEGACY", "Pressione F7 para exibir."));
    private static KeyBinding toggleHudKey;
    private static KeyBinding toggleBenchmarkKey;
    private static long lastRefreshNanos;

    private LegacyDiagnosticsHud() {
    }

    public static void register() {
        KeyBinding.Category category = KeyBinding.Category.create(
                Identifier.of(ProjectFpsLegacyClient.MOD_ID, "controls")
        );

        toggleHudKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.projectfpslegacy.toggle_hud",
                InputUtil.Type.KEYSYM,
                InputUtil.GLFW_KEY_F7,
                category
        ));
        toggleBenchmarkKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.projectfpslegacy.toggle_benchmark",
                InputUtil.Type.KEYSYM,
                InputUtil.GLFW_KEY_F6,
                category
        ));

        HudElementRegistry.attachElementBefore(
                VanillaHudElements.CHAT,
                Identifier.of(ProjectFpsLegacyClient.MOD_ID, "diagnostics_hud"),
                LegacyDiagnosticsHud::render
        );

        ClientTickEvents.END_CLIENT_TICK.register(LegacyDiagnosticsHud::onClientTick);
    }

    private static void onClientTick(MinecraftClient client) {
        if (toggleHudKey != null) {
            while (toggleHudKey.wasPressed()) {
                visible = !visible;
                if (visible) {
                    lastRefreshNanos = 0L;
                }
            }
        }

        if (toggleBenchmarkKey != null) {
            while (toggleBenchmarkKey.wasPressed()) {
                LegacyBenchmarkService.INSTANCE.toggle(client);
            }
        }

        LegacyBenchmarkService.INSTANCE.tick(client);

        if (!visible || client.player == null || client.world == null) {
            return;
        }

        long now = System.nanoTime();
        if (lastRefreshNanos != 0L && now - lastRefreshNanos < REFRESH_INTERVAL_NANOS) {
            return;
        }

        // Report creation aggregates rolling metrics and queries JVM MXBeans.
        // Keep that work out of the per-frame HUD rendering callback.
        DiagnosticsService.Report report = DiagnosticsService.INSTANCE.createReport();
        var adaptive = ChunkPipelineDiagnostics.INSTANCE.adaptiveSnapshot();
        var benchmark = LegacyBenchmarkService.INSTANCE.snapshot();
        latestSnapshot = LegacyHudSnapshot.from(report, adaptive, benchmark);
        lastRefreshNanos = now;
    }

    private static void render(DrawContext context, RenderTickCounter tickCounter) {
        if (!visible) {
            return;
        }

        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null) {
            return;
        }

        List<String> lines = latestSnapshot.lines();
        if (lines.isEmpty()) {
            return;
        }

        int panelHeight = lines.size() * LINE_HEIGHT + PANEL_PADDING * 2;

        context.fill(
                PANEL_X,
                PANEL_Y,
                PANEL_X + PANEL_WIDTH,
                PANEL_Y + panelHeight,
                0xA9000000
        );
        context.fill(
                PANEL_X,
                PANEL_Y,
                PANEL_X + PANEL_WIDTH,
                PANEL_Y + 13,
                0xE51C2733
        );

        for (int i = 0; i < lines.size(); i++) {
            int color = i == 0 ? 0xFFFFD36A : 0xFFE8EDF2;
            context.drawTextWithShadow(
                    client.textRenderer,
                    lines.get(i),
                    PANEL_X + PANEL_PADDING,
                    PANEL_Y + PANEL_PADDING + i * LINE_HEIGHT,
                    color
            );
        }
    }
}
