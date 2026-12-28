package com.zhi.web.task;

import java.util.concurrent.TimeUnit;

import org.springframework.stereotype.Component;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

/**
 * 定时任务可观测指标。
 *
 * <p>每次执行记录一个 Timer：指标名 {@code zhi.scheduled.task}，标签 {@code task}
 * 为任务名、{@code outcome} 为 {@code success}/{@code failure}。Actuator 暴露为
 * {@code zhi_scheduled_task_seconds_count} 等，可据此配置失败告警与耗时看板。</p>
 */
@Component
public class ScheduledTaskMetrics
{
    /** 指标名 */
    public static final String METRIC_NAME = "zhi.scheduled.task";

    /** 记录器 */
    private final MeterRegistry meterRegistry;

    public ScheduledTaskMetrics(MeterRegistry meterRegistry)
    {
        this.meterRegistry = meterRegistry;
    }

    /**
     * 开始计时
     *
     * @return 纳秒时间戳，传给 {@link #record(String, long, boolean)}
     */
    public long start()
    {
        return System.nanoTime();
    }

    /**
     * 记录一次任务执行结果
     *
     * @param task 任务名（如 articlePublish）
     * @param startNanos {@link #start()} 的返回值
     * @param success 本次执行是否成功
     */
    public void record(String task, long startNanos, boolean success)
    {
        Timer.builder(METRIC_NAME)
            .description("定时任务执行耗时（按任务与结果标记）")
            .tag("task", task)
            .tag("outcome", success ? "success" : "failure")
            .register(meterRegistry)
            .record(System.nanoTime() - startNanos, TimeUnit.NANOSECONDS);
    }
}
