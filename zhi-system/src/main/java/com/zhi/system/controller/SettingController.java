package com.zhi.system.controller;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Autowired;
import com.zhi.system.domain.SysConfig;
import com.zhi.system.service.IEmailService;
import com.zhi.system.service.ISysConfigService;
import com.zhi.common.cache.UnifiedCacheManager;
import com.zhi.common.utils.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.zhi.common.annotation.Log;
import com.zhi.common.cache.annotation.SiteCacheEvict;
import com.zhi.common.constant.CacheConstants;
import com.zhi.common.core.controller.BaseController;
import com.zhi.common.core.domain.AjaxResult;
import com.zhi.common.enums.BusinessType;
import com.zhi.common.exception.ServiceException;
import com.zhi.system.domain.Setting;
import com.zhi.system.domain.MailConfigForm;
import com.zhi.system.service.ISettingService;
import com.zhi.system.service.MailConfigService;
import com.zhi.common.core.page.TableDataInfo;

/**
 * 博客设置Controller
 * 
 * @author nevell
 * @date 2025-09-08
 */
@RestController
@RequestMapping("/system/setting")
public class SettingController extends BaseController
{
    /** 栏目名称设置键（导航/首页/业务页共用，属于短标题文本） */
    private static final String BUSINESS_LABEL_KEY = "business_label";

    /** 栏目名称最大长度（与前端输入框 maxlength 一致） */
    private static final int MAX_BUSINESS_LABEL_LENGTH = 20;

    /** 统计代码：可能远超 sys_config.config_value(1000)，只存 zhi_setting 的 longtext */
    private static final String CUSTOM_JS_KEY = "custom_js";

    /**
     * 邮件模板键前缀（mail_template_verify_code 等）。
     *
     * <p>它们和 SMTP 连接配置一样以 mail_ 开头，但属于普通的长文本站点设置，
     * 必须允许走通用设置保存路径；只有真正的 SMTP 配置键才应被拒绝并强制走
     * 邮件服务专用接口（避免密码被镜像进 sys_config）。</p>
     */
    private static final String MAIL_TEMPLATE_PREFIX = "mail_template_";

    /** 注册开关的参数键与取值：两个注册入口都按"仅字面 true 开启"判定 */
    private static final String REGISTER_USER_CONFIG_KEY = "sys.account.registerUser";

    private static final String REGISTER_VALUE = "true";

    @Autowired
    private ISettingService settingService;

    @Autowired
    private ISysConfigService configService;

    @Autowired
    private UnifiedCacheManager unifiedCacheManager;

    @Autowired
    private MailConfigService mailConfigService;

    @Autowired
    private IEmailService emailService;

    /**
     * 查询博客设置列表
     */
    @PreAuthorize("@ss.hasPermi('zhi:setting:list')")
    @GetMapping("/list")
    public TableDataInfo list(Setting setting)
    {
        startPage();
        List<Setting> list = settingService.selectSettingList(setting);
        list.forEach(this::maskMailPassword);
        return getDataTable(list);
    }

    /**
     * 通过设置键查询设置值
     */
    @PreAuthorize("@ss.hasPermi('zhi:setting:query')")
    @GetMapping("/value/{settingKey}")
    public AjaxResult getSettingValueByKey(@PathVariable("settingKey") String settingKey)
    {
        String value = settingService.selectSettingValueByKey(settingKey);
        if (MailConfigService.KEY_PASSWORD.equals(settingKey))
        {
            value = (value == null || value.isEmpty()) ? "" : MailConfigService.PASSWORD_MASK;
        }
        // 显式调用 AjaxResult.success(Object)：success(String) 重载会把值当作 msg 返回，前端读 data 拿到 undefined
        return AjaxResult.success((Object) value);
    }

    /**
     * 获取博客设置详细信息
     */
    @PreAuthorize("@ss.hasPermi('zhi:setting:query')")
    @GetMapping(value = "/{id}")
    public AjaxResult getInfo(@PathVariable("id") Long id)
    {
        Setting setting = settingService.selectSettingById(id);
        maskMailPassword(setting);
        return success(setting);
    }

    /** 管理端读取博客设置时，SMTP 密码永不返回明文 */
    private void maskMailPassword(Setting setting)
    {
        if (setting != null && MailConfigService.KEY_PASSWORD.equals(setting.getSettingKey()))
        {
            String raw = setting.getSettingValue();
            setting.setSettingValue((raw == null || raw.isEmpty()) ? "" : MailConfigService.PASSWORD_MASK);
        }
    }

    /**
     * 新增博客设置
     */
    @PreAuthorize("@ss.hasPermi('zhi:setting:add')")
    @SiteCacheEvict(value = CacheConstants.SETTINGS_ALL)
    @Log(title = "站点设置", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody com.zhi.system.controller.dto.SettingUpsertBody body)
    {
        return toAjax(settingService.insertSetting(toSetting(body)));
    }

    /**
     * 修改博客设置
     */
    @PreAuthorize("@ss.hasPermi('zhi:setting:edit')")
    @SiteCacheEvict(value = CacheConstants.SETTINGS_ALL)
    @Log(title = "站点设置", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody com.zhi.system.controller.dto.SettingUpsertBody body)
    {
        return toAjax(settingService.updateSetting(toSetting(body)));
    }

    /**
     * 通过设置键修改设置值
     *
     * <p>加 {@code @Transactional} 的原因：本方法一次性写两张表 —— `zhi_setting` 与
     * `sys_config` 镜像。二者非原子时，若镜像同步失败，会出现"设置已保存但前台读的是旧值"
     * 的不一致状态（前台公开设置以 sys_config 为主数据源）。事务保证要么都成功、要么都回滚。</p>
     *
     * <p>注意：事务必须加在**这两个 public 入口**上，而不是私有方法 {@code applySettingUpdateByKey}
     * —— Spring AOP 的同类内部调用不走代理，私有方法上的 {@code @Transactional} 不会生效。</p>
     */
    @PreAuthorize("@ss.hasPermi('zhi:setting:edit')")
    @Transactional(rollbackFor = Exception.class)
    @SiteCacheEvict(value = CacheConstants.SETTINGS_ALL)
    @Log(title = "站点设置", businessType = BusinessType.UPDATE)
    @PutMapping("/updateByKey")
    public AjaxResult updateByKey(@RequestBody com.zhi.system.controller.dto.SettingUpsertBody body)
    {
        return applySettingUpdateByKey(toSetting(body));
    }

    /**
     * 通过设置键修改设置值 (POST方法支持)
     */
    @PreAuthorize("@ss.hasPermi('zhi:setting:edit')")
    @Transactional(rollbackFor = Exception.class)
    @SiteCacheEvict(value = CacheConstants.SETTINGS_ALL)
    @Log(title = "站点设置", businessType = BusinessType.UPDATE)
    @PostMapping("/updateByKey")
    public AjaxResult updateByKeyPost(@RequestBody com.zhi.system.controller.dto.SettingUpsertBody body)
    {
        return applySettingUpdateByKey(toSetting(body));
    }

    /** 白名单 DTO → Setting 实体：delFlag 不接受客户端传入 */
    private Setting toSetting(com.zhi.system.controller.dto.SettingUpsertBody body)
    {
        Setting setting = new Setting();
        setting.setId(body.getId());
        setting.setSettingKey(body.getSettingKey());
        setting.setSettingValue(body.getSettingValue());
        setting.setDescription(body.getDescription());
        return setting;
    }

    /**
     * 修改单个设置值，并同步到 sys_config 表。
     *
     * <p>前台公开设置 {@code GET /api/setting}（FrontController）以 sys_config 为**主数据源**，
     * 仅在 sys_config 为空时才回退 zhi_setting。因此这里的镜像同步失败会让改动"看似成功、前台却不生效"。
     * 之前把同步异常吞掉后仍返回 success，正是这个假成功；现在如实返回错误，让管理端提示用户重试。</p>
     */
    private AjaxResult applySettingUpdateByKey(Setting setting)
    {
        String settingKey = setting.getSettingKey();
        boolean mailTemplateKey = settingKey != null && settingKey.startsWith(MAIL_TEMPLATE_PREFIX);
        // 真正的 SMTP 配置键走专用接口：它需要热更新 sender，且绝不能被镜像进 sys_config（含密码）。
        // 邮件模板（mail_template_*）是普通站点设置文本，不在拦截范围内。
        if (settingKey != null && settingKey.startsWith("mail_") && !mailTemplateKey)
        {
            return AjaxResult.error("邮件配置请使用邮件服务专用设置入口");
        }
        // 统计/第三方脚本必须走带独立权限的专用入口（zhi:setting:customjs，默认仅超管），
        // 避免普通内容管理员的 zhi:setting:edit 就能写入可执行脚本（存储型 XSS）
        if (CUSTOM_JS_KEY.equals(settingKey))
        {
            return AjaxResult.error("统计代码请使用专用设置入口");
        }

        // 栏目名称是导航/首页/业务页的短标题：统一去首尾空白并限制长度。
        // 后端必须自校验——前端 maxlength 可被直接调接口绕过，超长值会把导航与标题撑坏。
        String settingValue = setting.getSettingValue();
        if (BUSINESS_LABEL_KEY.equals(settingKey))
        {
            settingValue = settingValue == null ? null : settingValue.trim();
            if (settingValue != null && settingValue.length() > MAX_BUSINESS_LABEL_LENGTH)
            {
                return AjaxResult.error("栏目名称长度不能超过" + MAX_BUSINESS_LABEL_LENGTH + "个字符");
            }
            setting.setSettingValue(settingValue);
        }

        int result = settingService.updateSettingValueByKey(settingKey, settingValue);
        if (result <= 0)
        {
            return toAjax(result);
        }

        if (mailTemplateKey)
        {
            // 邮件模板是只由邮件渲染读取的站点设置文本，不需要出现在公开配置里。
            // 只存 zhi_setting，不镜像 sys_config。清空时同步清掉历史镜像，防止旧值复活。
            if (StringUtils.isEmpty(settingValue))
            {
                SysConfig query = new SysConfig();
                query.setConfigKey(settingKey);
                boolean mirrored = configService.selectConfigList(query).stream()
                    .anyMatch(c -> settingKey.equals(c.getConfigKey()));
                if (mirrored)
                {
                    configService.updateConfigValueByKey(settingKey, "");
                }
            }
            unifiedCacheManager.delete("sys_config:" + settingKey);
            return toAjax(result);
        }

        // 同步 sys_config 表（前台设置的真实读取源）
        try
        {
            SysConfig query = new SysConfig();
            query.setConfigKey(settingKey);
            SysConfig existingConfig = configService.selectConfigList(query).stream()
                .filter(c -> settingKey.equals(c.getConfigKey()))
                .findFirst()
                .orElse(null);

            if (StringUtils.isEmpty(settingValue))
            {
                // 清空设置：updateConfig 的 mapper 对空值直接跳过（config_value = '' 写不进去），
                // 旧值留在 sys_config 会被前台读取的回退逻辑当作新值“复活”；而镜像行 configType='Y'
                // 又受内置参数删除守卫保护删不掉，因此用无条件写值的专用 statement 把镜像置空
                if (existingConfig != null)
                {
                    configService.updateConfigValueByKey(settingKey, "");
                    logger.info("已清空 sys_config 表中的设置镜像: {}", settingKey);
                }
            }
            else if (existingConfig != null)
            {
                existingConfig.setConfigValue(settingValue);
                configService.updateConfig(existingConfig);
                logger.info("已同步更新 sys_config 表中的 {}: {}", settingKey, settingValue);
            }
            else
            {
                SysConfig config = new SysConfig();
                config.setConfigKey(settingKey);
                config.setConfigName("站点设置 - " + settingKey);
                config.setConfigValue(settingValue);
                config.setConfigType("Y");
                configService.insertConfig(config);
                logger.info("已在 sys_config 表中创建 {}: {}", settingKey, settingValue);
            }

            // 清除缓存
            unifiedCacheManager.delete("sys_config:" + settingKey);
            logger.info("已清除缓存: sys_config:{}", settingKey);
        }
        catch (Exception e)
        {
            logger.error("同步更新 sys_config 表失败: {}", settingKey, e);
            // 必须**抛出**而非返回错误对象：调用方带 @Transactional，只有异常逃逸出事务边界
            // 才会回滚已写入的 zhi_setting。若在此吞掉异常，事务会照常提交 —— 那就保留了
            // "zhi_setting 已改、sys_config 未同步"的不一致状态，正是本次要修的问题。
            // 用 ServiceException：GlobalExceptionHandler 会把它面向用户的 message 回传
            // （RuntimeException 兜底已被改为固定文案，用它会丢失可操作的提示）。
            ServiceException ex = new ServiceException(
                "站点设置同步到公开配置失败（已回滚，前台不会生效），请重试");
            ex.initCause(e);
            throw ex;
        }

        return toAjax(result);
    }

    /**
     * 保存统计/第三方脚本（独立权限）。
     *
     * <p>脚本会在前台被重建为 &lt;script&gt; 执行，因此不能复用普通站点设置的
     * {@code zhi:setting:edit} 权限；只有被显式授予 {@code zhi:setting:customjs}
     * 的角色（默认仅超管）可以写入。该键以 Base64 存储且可能超过 sys_config 的
     * 1000 字符上限，只写 zhi_setting，不镜像 sys_config。</p>
     */
    @PreAuthorize("@ss.hasPermi('zhi:setting:customjs')")
    @Log(title = "站点设置", businessType = BusinessType.UPDATE)
    @SiteCacheEvict(value = CacheConstants.SETTINGS_ALL)
    @PostMapping("/custom-js")
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult updateCustomJs(@RequestBody com.zhi.system.controller.dto.SettingUpsertBody body)
    {
        String settingValue = body.getSettingValue();
        int result = settingService.updateSettingValueByKey(CUSTOM_JS_KEY, settingValue);
        if (result <= 0)
        {
            return toAjax(result);
        }
        // 清空时同步清掉历史镜像，防止旧脚本从 sys_config 复活
        if (StringUtils.isEmpty(settingValue))
        {
            SysConfig query = new SysConfig();
            query.setConfigKey(CUSTOM_JS_KEY);
            boolean mirrored = configService.selectConfigList(query).stream()
                .anyMatch(c -> CUSTOM_JS_KEY.equals(c.getConfigKey()));
            if (mirrored)
            {
                configService.updateConfigValueByKey(CUSTOM_JS_KEY, "");
            }
        }
        unifiedCacheManager.delete("sys_config:" + CUSTOM_JS_KEY);
        return toAjax(result);
    }

    /**
     * 用户注册开关的生效值。
     *
     * <p>该开关只存在于 sys_config（前台注册 AuthController 与后台自助注册 SysRegisterController
     * 都读它），而本页其余设置读的是 zhi_setting，所以这里直接返回注册入口实际读到的值，
     * 避免卡片显示与真实拦截行为不一致。判定口径与两个注册入口相同：仅字面 "true" 为开启。</p>
     */
    @PreAuthorize("@ss.hasPermi('zhi:setting:query')")
    @GetMapping("/registration")
    public AjaxResult getRegistrationSwitch()
    {
        return success(REGISTER_VALUE.equals(configService.selectConfigByKey(REGISTER_USER_CONFIG_KEY)));
    }

    /**
     * 获取邮件（SMTP）服务配置（脱敏：不返回密码明文，仅返回是否已配置）
     *
     * <p>额外带上 dev-print-code 状态：该开关为真时验证码只打印到日志、不会真实发信，
     * 否则"测试连接成功却收不到信"在管理端无从判断。</p>
     */
    @PreAuthorize("@ss.hasPermi('zhi:setting:query')")
    @GetMapping("/mail")
    public AjaxResult getMailConfig()
    {
        Map<String, Object> view = new LinkedHashMap<>(mailConfigService.getMaskedView());
        view.put("devPrintCode", emailService.isDevPrintCodeEnabled());
        return success(view);
    }

    /**
     * 保存邮件（SMTP）配置：写 zhi_setting 并热更新到活的邮件发送器（不重启、不进 sys_config）。
     * 提交空密码表示保留原密码。
     */
    @PreAuthorize("@ss.hasPermi('zhi:setting:edit')")
    @Log(title = "邮件服务配置", businessType = BusinessType.UPDATE)
    @PostMapping("/mail")
    public AjaxResult saveMailConfig(@RequestBody MailConfigForm form)
    {
        return success(mailConfigService.save(form));
    }

    /**
     * 测试邮件配置能否连接 SMTP 服务器。传入当前表单则测表单值（密码留空沿用已存密码），
     * 不传则测已保存的配置。
     */
    @PreAuthorize("@ss.hasPermi('zhi:setting:edit')")
    @PostMapping("/mail/test")
    public AjaxResult testMailConfig(@RequestBody(required = false) MailConfigForm form)
    {
        String reason = mailConfigService.testConnection(form);
        return reason == null ? success("连接成功") : error("连接失败：" + reason);
    }

    /**
     * 删除博客设置
     */
    @PreAuthorize("@ss.hasPermi('zhi:setting:remove')")
    @SiteCacheEvict(value = CacheConstants.SETTINGS_ALL)
    @Log(title = "站点设置", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable("ids") Long[] ids)
    {
        return toAjax(settingService.deleteSettingByIds(ids));
    }
}
