package com.zhi.framework.web.service;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.zhi.common.core.domain.entity.SysUser;
import com.zhi.system.mapper.SysUserMapper;

/**
 * 授权快照吊销服务。
 *
 * <p>登录用户的权限集合是登录时算好写进 Redis {@code login_tokens:*} 的快照，
 * 而且 {@code TokenService.verifyToken} 每次请求都会续期 TTL —— 意味着只要用户保持活跃，
 * 旧快照可以无限期有效。因此「改角色 / 收权限」如果只写数据库，对**当前在线用户完全无效**，
 * 收权后仍能继续读到自己已被取消的数据，只有等对方登出或改密才生效。</p>
 *
 * <p>本服务把「权限变了」这个事实翻译成「快照作废」。超管（{@code user_id=1}）不吊销：
 * 其权限是 {@code *:*:*} 且与角色无关，踢下线只是无谓打扰；操作者本人默认也不由其自己踢，
 * 控制器会另行刷新本人会话（改完立刻生效，无需重登）。</p>
 */
@Component
public class SessionRevocationService
{
    private static final Logger log = LoggerFactory.getLogger(SessionRevocationService.class);

    @Autowired
    private SysUserMapper userMapper;

    @Autowired
    private TokenService tokenService;

    /**
     * 吊销持有指定角色的全部在线会话。
     *
     * @param operatorUserId 当前操作者，可为 null；其会话由控制器自行刷新，不在此处踢掉
     * @param roleIds 发生变更的角色ID
     * @return 被吊销的会话数
     */
    public int revokeByRoleIds(Long operatorUserId, Long... roleIds)
    {
        if (roleIds == null || roleIds.length == 0)
        {
            return 0;
        }
        List<Long> userIds = userMapper.selectUserIdsByRoleIds(roleIds);
        if (userIds == null || userIds.isEmpty())
        {
            return 0;
        }
        Set<Long> targets = new LinkedHashSet<>(userIds);
        targets.remove(operatorUserId);
        targets.removeIf(SysUser::isAdmin);
        return revoke(targets);
    }

    /**
     * 吊销指定用户的在线会话（用于「角色-用户」单个授权调整）。
     *
     * @param userIds 受影响的用户ID
     * @return 被吊销的会话数
     */
    public int revokeByUserIds(Collection<Long> userIds)
    {
        if (userIds == null || userIds.isEmpty())
        {
            return 0;
        }
        Set<Long> targets = new LinkedHashSet<>(userIds);
        targets.remove(null);
        targets.removeIf(SysUser::isAdmin);
        return revoke(targets);
    }

    private int revoke(Set<Long> userIds)
    {
        if (userIds.isEmpty())
        {
            return 0;
        }
        int revoked = 0;
        for (Long userId : userIds)
        {
            revoked += tokenService.deleteLoginUserByUserId(userId);
        }
        log.info("权限变更已吊销 {} 个在线会话，涉及用户 {}", revoked, userIds);
        return revoked;
    }
}
