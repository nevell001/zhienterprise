package com.zhi.system.service;

import com.zhi.system.domain.vo.StatsOverviewVo;

/**
 * 数据概览统计服务。
 *
 * <p>同一份「站点内容计数」此前有三处实现：后台 {@code /system-stats/overview}、
 * 前台 {@code /api/stats/overview}、以及 {@code /statistics} 下的各类明细。
 * 两份概览不仅重复，口径还各自漂移（一个用 {@code selectCategoryList(...).size()} 把全表读进内存数数，
 * 另一个用 {@code selectCategoryCount}），改一处忘另一处就会让后台首页与前台首页显示不同数字。</p>
 */
public interface IStatsOverviewService
{
    /**
     * 后台概览：包含账号规模，文章/评论按未删除全量口径统计。
     *
     * @return 概览数据
     */
    StatsOverviewVo adminOverview();

    /**
     * 前台公开概览：只统计已发布内容，且不下发账号数量。
     *
     * @return 概览数据（{@code userCount} 为 null）
     */
    StatsOverviewVo publicOverview();
}
