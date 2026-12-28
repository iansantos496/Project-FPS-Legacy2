package com.iansantos.projectfpslegacy.benchmark;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BenchmarkEnvironmentTest {
    @Test
    void storesOnlyTechnicalEnvironmentAndWorldPositionMetadata() {
        BenchmarkEnvironment environment = new BenchmarkEnvironment(
                "Windows 10",
                "10.0",
                "amd64",
                "21.0.1",
                "Eclipse Adoptium, Inc.",
                4,
                4_294_967_296L,
                1440,
                900,
                "minecraft:overworld",
                120,
                64,
                -45
        );

        assertEquals("Windows 10", environment.operatingSystem());
        assertEquals(4, environment.availableProcessors());
        assertEquals(1440, environment.framebufferWidth());
        assertEquals("minecraft:overworld", environment.dimension());
        assertEquals(-45, environment.playerBlockZ());
    }
}
