package com.zhi.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.zhi.common.constant.UserConstants;
import com.zhi.common.core.domain.entity.SysUser;
import com.zhi.common.utils.PasswordPolicy;
import com.zhi.common.utils.SecurityUtils;
import com.zhi.common.utils.StringUtils;
import com.zhi.system.service.ISysUserService;

/**
 * 首次启动时用环境变量初始化管理员口令。
 *
 * <p>SQL 种子不再写入可用的默认口令（{@code admin} 账户为锁定占位值）。仅当管理员
 * 仍处于该占位状态时读取 {@code INIT_ADMIN_PASSWORD}：校验强度后写成 BCrypt 哈希；
 * 未设置或不符合策略时不会保留任何可用的默认口令。已有管理员口令的库不受影响。</p>
 */
@Component
public class AdminInitialPasswordInitializer implements InitializingBean
{
    private static final Logger log = LoggerFactory.getLogger(AdminInitialPasswordInitializer.class);

    private final ISysUserService userService;
    private final String initialAdminPassword;

    public AdminInitialPasswordInitializer(ISysUserService userService,
        @Value("${INIT_ADMIN_PASSWORD:}") String initialAdminPassword)
    {
        this.userService = userService;
        this.initialAdminPassword = initialAdminPassword;
    }

    @Override
    public void afterPropertiesSet()
    {
        SysUser admin = userService.selectUserById(1L);
        if (admin == null)
        {
            log.warn("未找到管理员账号（user_id=1），跳过 INIT_ADMIN_PASSWORD 初始化");
            return;
        }
        String password = admin.getPassword();
        boolean locked = StringUtils.isEmpty(password)
            || UserConstants.INITIAL_ADMIN_PASSWORD_PLACEHOLDER.equals(password);
        if (!locked)
        {
            if (StringUtils.isNotEmpty(initialAdminPassword))
            {
                log.warn("INIT_ADMIN_PASSWORD 已设置，但管理员口令已初始化，本次忽略；建议从部署环境中移除该变量");
            }
            return;
        }
        if (StringUtils.isEmpty(initialAdminPassword))
        {
            log.error("管理员账号仍为锁定初始状态，且未设置 INIT_ADMIN_PASSWORD；admin 无法登录。"
                + "请在部署环境中设置符合策略的初始口令后重启");
            return;
        }
        String policyError = PasswordPolicy.check(initialAdminPassword);
        if (policyError != null)
        {
            throw new IllegalStateException("INIT_ADMIN_PASSWORD 不符合密码策略：" + policyError);
        }
        String encoded = SecurityUtils.encryptPassword(initialAdminPassword);
        if (userService.resetUserPwd(admin.getUserId(), encoded) <= 0)
        {
            throw new IllegalStateException("初始化管理员口令失败：更新 sys_user 未生效");
        }
        log.info("已根据 INIT_ADMIN_PASSWORD 初始化管理员口令；请从部署环境中移除该变量并妥善保存口令");
    }
}
