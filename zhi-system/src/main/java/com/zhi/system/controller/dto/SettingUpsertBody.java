package com.zhi.system.controller.dto;

/**
 * 站点设置写接口请求体（字段白名单）。
 *
 * <p>只接受 id / settingKey / settingValue / description；{@code delFlag} 在 Setting 实体上
 * 存在但 zhi_setting 表并无该列（历史幻影字段），不应由客户端提交。</p>
 */
public class SettingUpsertBody
{
    private Long id;
    private String settingKey;
    private String settingValue;
    private String description;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getSettingKey() { return settingKey; }
    public void setSettingKey(String settingKey) { this.settingKey = settingKey; }
    public String getSettingValue() { return settingValue; }
    public void setSettingValue(String settingValue) { this.settingValue = settingValue; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
}
