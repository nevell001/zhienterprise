package com.zhi.system.service.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.zhi.common.cache.UnifiedCacheManager;
import com.zhi.common.constant.CacheConstants;
import com.zhi.common.utils.SecurityUtils;
import com.zhi.common.utils.StringUtils;
import com.zhi.system.domain.Setting;
import com.zhi.system.mapper.SettingMapper;
import com.zhi.system.service.ISettingService;

/**
 * 博客设置Service业务层处理
 * 
 * @author nevell
 * @date 2025-09-08
 */
@Service
public class SettingServiceImpl implements ISettingService
{
    /**
     * 按键读取的缓存时长（秒）。
     *
     * <p>站点开关（评论、审核、友链、搜索、访客咨询）的读取散布在最热的前台路径上：
     * 一次文章详情至少 1 次、一次评论提交至少 2 次点查。直连数据库会让高 PV 下把连接池
     * 占满在配置读取上。60 秒是「后台改完最迟一分钟全网生效」与「挡住绝大多数重复点查」
     * 之间的折中；写入路径会主动清除，正常操作立即生效。</p>
     */
    private static final long VALUE_CACHE_TTL_SECONDS = 60L;

    @Autowired
    private SettingMapper settingMapper;

    @Autowired
    private UnifiedCacheManager unifiedCacheManager;

    /**
     * 查询博客设置列表
     * 
     * @param setting 博客设置
     * @return 博客设置集合
     */
    @Override
    public List<Setting> selectSettingList(Setting setting)
    {
        return settingMapper.selectSettingList(setting);
    }

    /**
     * 通过设置键查询设置值
     * 
     * @param settingKey 设置键
     * @return 设置值
     */
    @Override
    public String selectSettingValueByKey(String settingKey)
    {
        if (StringUtils.isEmpty(settingKey))
        {
            return null;
        }
        String cacheKey = CacheConstants.SETTING_VALUE_PREFIX + settingKey;
        String cached = unifiedCacheManager.get(cacheKey, String.class);
        if (cached != null)
        {
            return cached;
        }
        String value = settingMapper.selectSettingValueByKey(settingKey);
        // 只缓存真实查到的值（空串也算，例如 site_logo="" 表示「未设置」）；
        // 键不存在时不写占位，免得把「这条设置还没建」固化一分钟
        if (value != null)
        {
            unifiedCacheManager.set(cacheKey, value, VALUE_CACHE_TTL_SECONDS, TimeUnit.SECONDS);
        }
        return value;
    }

    /**
     * 通过ID查询单条数据
     * 
     * @param id 主键ID
     * @return 实例对象
     */
    @Override
    public Setting selectSettingById(Long id)
    {
        return settingMapper.selectSettingById(id);
    }

    /**
     * 新增博客设置
     * 
     * @param setting 博客设置
     * @return 结果
     */
    @Override
    public int insertSetting(Setting setting)
    {
        setting.setCreateBy(SecurityUtils.getUsername());
        int result = settingMapper.insertSetting(setting);
        evictValueCache(setting.getSettingKey());
        return result;
    }

    /**
     * 修改博客设置
     * 
     * @param setting 博客设置
     * @return 结果
     */
    @Override
    public int updateSetting(Setting setting)
    {
        setting.setUpdateBy(SecurityUtils.getUsername());
        int result = settingMapper.updateSetting(setting);
        evictValueCache(setting.getSettingKey());
        return result;
    }

    /**
     * 通过设置键修改设置值（如果不存在则创建）
     * 
     * @param settingKey 设置键
     * @param settingValue 设置值
     * @return 结果
     */
    @Override
    public int updateSettingValueByKey(String settingKey, String settingValue)
    {
        int result = settingMapper.updateSettingValueByKey(settingKey, settingValue);
        // 如果更新失败（记录不存在），则创建新记录
        if (result == 0) {
            Setting newSetting = new Setting();
            newSetting.setSettingKey(settingKey);
            newSetting.setSettingValue(settingValue);
            newSetting.setDescription("系统自动创建的设置项");
            result = settingMapper.insertSetting(newSetting);
        }
        evictValueCache(settingKey);
        return result;
    }

    /**
     * 通过主键删除数据
     * 
     * @param id 主键ID
     * @return 影响行数
     */
    @Override
    public int deleteSettingById(Long id)
    {
        // 先取键名：删除后无法再查到，缓存里的旧值会一直活到 TTL 结束
        Setting existing = settingMapper.selectSettingById(id);
        int result = settingMapper.deleteSettingById(id);
        if (existing != null)
        {
            evictValueCache(existing.getSettingKey());
        }
        return result;
    }

    /**
     * 批量删除博客设置
     * 
     * @param ids 需要删除的数据ID
     * @return 影响行数
     */
    @Override
    public int deleteSettingByIds(Long[] ids)
    {
        List<String> keys = new ArrayList<>();
        if (ids != null)
        {
            for (Long id : ids)
            {
                Setting existing = settingMapper.selectSettingById(id);
                if (existing != null && StringUtils.isNotEmpty(existing.getSettingKey()))
                {
                    keys.add(existing.getSettingKey());
                }
            }
        }
        int result = settingMapper.deleteSettingByIds(ids);
        for (String key : keys)
        {
            evictValueCache(key);
        }
        return result;
    }

    /**
     * 清除单个设置项的按键缓存。
     *
     * <p>聚合缓存 {@link CacheConstants#SETTINGS_ALL} 由控制层的 {@code @SiteCacheEvict} 负责，
     * 这里只清本服务新增的按键缓存；两者必须一起失效，否则会出现「后台改了开关、
     * 前台某处仍按旧值判断」的分裂状态。</p>
     */
    private void evictValueCache(String settingKey)
    {
        if (StringUtils.isNotEmpty(settingKey))
        {
            unifiedCacheManager.delete(CacheConstants.SETTING_VALUE_PREFIX + settingKey);
        }
    }
}