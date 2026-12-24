package com.suaoficina.config;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class AsyncConfigTest {
    @Test
    void executorHasBoundedCapacityAndDiscardsRejectedTasks() {
        var executor = new AsyncConfig().applicationTaskExecutor();
        executor.initialize();
        try {
            assertThat(executor.getCorePoolSize()).isEqualTo(2);
            assertThat(executor.getMaxPoolSize()).isEqualTo(4);
            assertThat(executor.getThreadPoolExecutor().getQueue().remainingCapacity()).isEqualTo(100);
            executor.getThreadPoolExecutor().shutdown();
            assertThatCode(() -> executor.execute(() -> {
                throw new AssertionError();
            })).doesNotThrowAnyException();
        } finally {
            executor.shutdown();
        }
    }
}
