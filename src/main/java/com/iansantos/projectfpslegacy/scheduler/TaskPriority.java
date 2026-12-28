package com.iansantos.projectfpslegacy.scheduler;

/**
 * Priority among Project FPS Legacy background tasks.
 * This priority only orders this mod's own queue; it does not preempt Minecraft.
 */
public enum TaskPriority {
    HIGH(0),
    NORMAL(1),
    LOW(2);

    private final int order;

    TaskPriority(int order) {
        this.order = order;
    }

    int order() {
        return order;
    }
}
