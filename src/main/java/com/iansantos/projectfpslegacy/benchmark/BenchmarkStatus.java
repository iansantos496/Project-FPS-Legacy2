package com.iansantos.projectfpslegacy.benchmark;

/** Small immutable status view for the diagnostics HUD. */
public record BenchmarkStatus(
        State state,
        int capturedFrames,
        int droppedFrames,
        int secondsRemaining,
        String outputPath,
        String error
) {
    public enum State {
        IDLE,
        WARMUP,
        RECORDING,
        SAVING,
        SAVED,
        FAILED,
        CANCELLED
    }

    public String hudLabel() {
        return switch (state) {
            case IDLE -> "INATIVO (F6 inicia)";
            case WARMUP -> "AQUECIMENTO " + secondsRemaining + "s";
            case RECORDING -> "GRAVANDO " + secondsRemaining + "s";
            case SAVING -> "SALVANDO CSV";
            case SAVED -> "CSV SALVO";
            case FAILED -> "ERRO AO SALVAR";
            case CANCELLED -> "CANCELADO (F6 reinicia)";
        };
    }

    public static BenchmarkStatus idle() {
        return new BenchmarkStatus(State.IDLE, 0, 0, 0, "", "");
    }
}
