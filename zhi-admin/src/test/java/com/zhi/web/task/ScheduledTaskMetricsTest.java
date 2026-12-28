package com.zhi.web.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

/**
 * 定时任务指标记录器测试。
 */
class ScheduledTaskMetricsTest
{
    @Test
    @DisplayName("成功与失败分别记录，并按任务名打标")
    void recordsOutcomeAndTaskTags()
    {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        ScheduledTaskMetrics metrics = new ScheduledTaskMetrics(registry);

        long start = metrics.start();
        metrics.record("articlePublish", start, true);
        metrics.record("articlePublish", metrics.start(), false);

        Timer success = registry.find(ScheduledTaskMetrics.METRIC_NAME)
            .tag("task", "articlePublish").tag("outcome", "success").timer();
        Timer failure = registry.find(ScheduledTaskMetrics.METRIC_NAME)
            .tag("task", "articlePublish").tag("outcome", "failure").timer();

        assertNotNull(success);
        assertNotNull(failure);
        assertEquals(1, success.count());
        assertEquals(1, failure.count());
        assertEquals(2, registry.get(ScheduledTaskMetrics.METRIC_NAME).timers().size());
    }

    @Test
    @DisplayName("不同任务名互不混淆")
    void separatesTasksByName()
    {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        ScheduledTaskMetrics metrics = new ScheduledTaskMetrics(registry);

        metrics.record("email.codeClean", metrics.start(), true);
        metrics.record("email.retry", metrics.start(), true);

        assertEquals(1, registry.find(ScheduledTaskMetrics.METRIC_NAME)
            .tag("task", "email.codeClean").timer().count());
        assertEquals(1, registry.find(ScheduledTaskMetrics.METRIC_NAME)
            .tag("task", "email.retry").timer().count());
    }
}
