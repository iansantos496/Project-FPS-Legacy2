package com.iansantos.projectfpslegacy.diagnostics;

import com.sun.management.OperatingSystemMXBean;

import java.lang.management.BufferPoolMXBean;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryUsage;
import java.lang.management.ThreadMXBean;
import java.util.Locale;

public record MemorySnapshot(
        double heapUsedMiB,
        double heapCommittedMiB,
        double heapMaxMiB,
        double nonHeapUsedMiB,
        long directBufferUsedBytes,
        long directBufferCount,
        long gcCollectionCount,
        long gcCollectionTimeMs,
        double processCpuLoad,
        double systemCpuLoad,
        int threadCount
) {
    private static final double BYTES_PER_MIB = 1024.0 * 1024.0;

    public static MemorySnapshot capture() {
        MemoryMXBean memoryBean = ManagementFactory.getMemoryMXBean();
        MemoryUsage heap = memoryBean.getHeapMemoryUsage();
        MemoryUsage nonHeap = memoryBean.getNonHeapMemoryUsage();

        long directUsed = -1L;
        long directCount = -1L;
        for (BufferPoolMXBean pool : ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class)) {
            if ("direct".equalsIgnoreCase(pool.getName())) {
                directUsed = pool.getMemoryUsed();
                directCount = pool.getCount();
                break;
            }
        }

        long gcCount = 0L;
        long gcTime = 0L;
        for (GarbageCollectorMXBean collector : ManagementFactory.getGarbageCollectorMXBeans()) {
            if (collector.getCollectionCount() >= 0L) {
                gcCount += collector.getCollectionCount();
            }
            if (collector.getCollectionTime() >= 0L) {
                gcTime += collector.getCollectionTime();
            }
        }

        double processCpu = -1.0;
        double systemCpu = -1.0;
        java.lang.management.OperatingSystemMXBean operatingSystem = ManagementFactory.getOperatingSystemMXBean();
        if (operatingSystem instanceof OperatingSystemMXBean sunBean) {
            processCpu = normalizeCpuLoad(sunBean.getProcessCpuLoad());
            systemCpu = normalizeCpuLoad(sunBean.getCpuLoad());
        }

        ThreadMXBean threadBean = ManagementFactory.getThreadMXBean();
        return new MemorySnapshot(
                toMiB(heap.getUsed()),
                toMiB(heap.getCommitted()),
                toMiB(heap.getMax()),
                toMiB(nonHeap.getUsed()),
                directUsed,
                directCount,
                gcCount,
                gcTime,
                processCpu,
                systemCpu,
                threadBean.getThreadCount()
        );
    }

    public double directBufferUsedMiB() {
        return toMiB(directBufferUsedBytes);
    }

    public String directBufferUsedMiBText() {
        return directBufferUsedBytes < 0L
                ? "N/D"
                : String.format(Locale.ROOT, "%.1f MiB", directBufferUsedMiB());
    }

    public String heapMaxMiBText() {
        return heapMaxMiB < 0.0 ? "N/D" : String.format(Locale.ROOT, "%.1f MiB", heapMaxMiB);
    }

    public String heapUsedMiBText() {
        return heapUsedMiB < 0.0 ? "N/D" : String.format(Locale.ROOT, "%.1f MiB", heapUsedMiB);
    }

    public String nonHeapUsedMiBText() {
        return nonHeapUsedMiB < 0.0 ? "N/D" : String.format(Locale.ROOT, "%.1f MiB", nonHeapUsedMiB);
    }

    public String processCpuLoadText() {
        return processCpuLoad < 0.0 ? "N/D" : String.format(Locale.ROOT, "%.1f%%", processCpuLoad * 100.0);
    }

    public String systemCpuLoadText() {
        return systemCpuLoad < 0.0 ? "N/D" : String.format(Locale.ROOT, "%.1f%%", systemCpuLoad * 100.0);
    }

    private static double normalizeCpuLoad(double load) {
        return load < 0.0 || Double.isNaN(load) ? -1.0 : Math.min(1.0, load);
    }

    private static double toMiB(long bytes) {
        return bytes < 0L ? -1.0 : bytes / BYTES_PER_MIB;
    }
}
