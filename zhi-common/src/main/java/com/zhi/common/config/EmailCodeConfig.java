package com.zhi.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 邮件验证码配置类
 *
 * @author nevell
 * @date 2025-01-26
 */
@Component
@ConfigurationProperties(prefix = "email-code")
public class EmailCodeConfig
{
    /** 验证码有效期（分钟） */
    private int expireMinutes = 5;

    /** 验证码长度 */
    private int codeLength = 6;

    /** 邮箱发送频率限制（秒） */
    private int rateLimitSeconds = 60;

    /** IP频率限制（每小时最大发送次数） */
    private int ipRateLimit = 10;

    /**
     * 开发环境是否在控制台打印验证码。
     *
     * <p>默认必须 false：这个字段一旦被漏配（例如激活了一个没有 {@code application-prod.yml}
     * 对应文件的环境名），true 会把邮箱验证码原样打进日志，而验证码就是找回密码的唯一凭据。</p>
     */
    private boolean devPrintCode = false;

    /** 验证码最大错误次数（达到后锁定，防止爆破） */
    private int maxVerifyAttempts = 5;

    /** 错误尝试锁定时间（分钟），默认与验证码有效期一致 */
    private int verifyLockMinutes = 5;

    public int getExpireMinutes()
    {
        return expireMinutes;
    }

    public void setExpireMinutes(int expireMinutes)
    {
        this.expireMinutes = expireMinutes;
    }

    public int getCodeLength()
    {
        return codeLength;
    }

    public void setCodeLength(int codeLength)
    {
        this.codeLength = codeLength;
    }

    public int getRateLimitSeconds()
    {
        return rateLimitSeconds;
    }

    public void setRateLimitSeconds(int rateLimitSeconds)
    {
        this.rateLimitSeconds = rateLimitSeconds;
    }

    public int getIpRateLimit()
    {
        return ipRateLimit;
    }

    public void setIpRateLimit(int ipRateLimit)
    {
        this.ipRateLimit = ipRateLimit;
    }

    public boolean isDevPrintCode()
    {
        return devPrintCode;
    }

    public void setDevPrintCode(boolean devPrintCode)
    {
        this.devPrintCode = devPrintCode;
    }

    public int getMaxVerifyAttempts()
    {
        return maxVerifyAttempts;
    }

    public void setMaxVerifyAttempts(int maxVerifyAttempts)
    {
        this.maxVerifyAttempts = maxVerifyAttempts;
    }

    public int getVerifyLockMinutes()
    {
        return verifyLockMinutes;
    }

    public void setVerifyLockMinutes(int verifyLockMinutes)
    {
        this.verifyLockMinutes = verifyLockMinutes;
    }
}
