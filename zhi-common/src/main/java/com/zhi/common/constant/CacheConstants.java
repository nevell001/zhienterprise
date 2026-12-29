package com.zhi.common.constant;

/**
 * 缓存的key 常量
 * 
 * @author ruoyi
 */
public class CacheConstants
{
    /**
     * 登录用户 redis key
     */
    public static final String LOGIN_TOKEN_KEY = "login_tokens:";

    /**
     * 验证码 redis key
     */
    public static final String CAPTCHA_CODE_KEY = "captcha_codes:";

    /**
     * 参数管理 cache key
     */
    public static final String SYS_CONFIG_KEY = "sys_config:";

    /**
     * 字典管理 cache key
     */
    public static final String SYS_DICT_KEY = "sys_dict:";

    /**
     * 防重提交 redis key
     */
    public static final String REPEAT_SUBMIT_KEY = "repeat_submit:";

    /**
     * 限流 redis key
     */
    public static final String RATE_LIMIT_KEY = "rate_limit:";

    /**
     * 登录账户密码错误次数 redis key
     */
    public static final String PWD_ERR_CNT_KEY = "pwd_err_cnt:";

    /**
     * 友情链接列表 redis key
     */
    public static final String FRIEND_LINK_LIST = "zhi:friend_link:list";

    /**
     * 博客公开设置聚合缓存键（前台 /common/site/setting 使用，任何设置写入都必须清除）
     */
    public static final String SETTINGS_ALL = "zhi:settings:all";

    /**
     * 单个设置按键读取的缓存前缀（{@code zhi:setting:<key>}）。
     *
     * <p>与 {@link #SETTINGS_ALL} 的分工：后者服务前台聚合接口 {@code /common/site/setting}，
     * 前者服务服务端内部的「按开关决定行为」读取（评论是否开启、是否需要审核、友链/搜索/
     * 咨询表单是否展示……）。这类读取散布在最热的前台路径上，必须有缓存；
     * 任何设置写入都要同时清除这两类键。</p>
     */
    public static final String SETTING_VALUE_PREFIX = "zhi:setting:";
}
