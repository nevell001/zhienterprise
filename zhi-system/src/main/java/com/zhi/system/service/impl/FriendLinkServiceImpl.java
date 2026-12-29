package com.zhi.system.service.impl;

import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.zhi.common.exception.ServiceException;
import com.zhi.common.utils.SecurityUtils;
import com.zhi.common.utils.SiteSwitchUtils;
import com.zhi.system.domain.FriendLink;
import com.zhi.system.mapper.FriendLinkMapper;
import com.zhi.system.service.ICaptchaService;
import com.zhi.system.service.IFriendLinkService;
import com.zhi.system.service.ISettingService;

/**
 * 友情链接Service业务层处理
 * 
 * @author nevell
 * @date 2025-09-08
 */
@Service
public class FriendLinkServiceImpl  implements IFriendLinkService
{
    /** 游客申请的 create_by 标记（与后台录入的记录区分开） */
    private static final String ANONYMOUS_APPLY_AUTHOR = "游客申请";

    @Autowired
    private FriendLinkMapper friendLinkMapper;

    @Autowired
    private ISettingService settingService;

    @Autowired
    private ICaptchaService captchaService;

    /**
     * 查询友情链接列表
     * 
     * @param friendLink 友情链接
     * @return 友情链接集合
     */
    @Override
    public List<FriendLink> selectFriendLinkList(FriendLink friendLink)
    {
        return friendLinkMapper.selectFriendLinkList(friendLink);
    }

    /**
     * 查询前台展示的友情链接列表
     * 
     * @return 友情链接集合
     */
    @Override
    public List<FriendLink> selectFrontFriendLinkList()
    {
        return friendLinkMapper.selectFrontFriendLinkList();
    }

    /**
     * 通过ID查询单条数据
     * 
     * @param id 友链ID
     * @return 实例对象
     */
    @Override
    public FriendLink selectFriendLinkById(Long id)
    {
        return friendLinkMapper.selectFriendLinkById(id);
    }

    /**
     * 新增友情链接
     * 
     * @param friendLink 友情链接
     * @return 结果
     */
    @Override
    public int insertFriendLink(FriendLink friendLink)
    {
        friendLink.setCreateBy(SecurityUtils.getUsername());
        return friendLinkMapper.insertFriendLink(friendLink);
    }

    /**
     * 修改友情链接
     * 
     * @param friendLink 友情链接
     * @return 结果
     */
    @Override
    public int updateFriendLink(FriendLink friendLink)
    {
        friendLink.setUpdateBy(SecurityUtils.getUsername());
        return friendLinkMapper.updateFriendLink(friendLink);
    }

    /**
     * 通过主键删除数据
     * 
     * @param id 友链ID
     * @return 影响行数
     */
    @Override
    public int deleteFriendLinkById(Long id)
    {
        return friendLinkMapper.deleteFriendLinkById(id);
    }

    /**
     * 批量删除友情链接
     * 
     * @param ids 需要删除的数据ID
     * @return 影响行数
     */
    @Override
    public int deleteFriendLinkByIds(Long[] ids)
    {
        return friendLinkMapper.deleteFriendLinkByIds(ids);
    }

    /**
     * 受理前台游客的友链申请。
     *
     * <p>原先这段规则写在 {@code /system/friendLink} 管理控制器的方法里，于是公开接口只能挂在
     * 管理命名空间下、还要在 SecurityConfig 里额外硬编码 permitAll。</p>
     *
     * <p>另一处必须注意：不能复用 {@link #insertFriendLink(FriendLink)} —— 它会用
     * {@code SecurityUtils.getUsername()} 覆写 {@code create_by}，而匿名请求没有登录用户，
     * 该方法会抛 {@code ServiceException(401)}，导致「开启了友链申请却根本提交不了」。
     * dev 库该开关目前是 false，所以这个缺陷一直没暴露。</p>
     */
    @Override
    public int applyFromFront(FriendLink friendLink)
    {
        if (friendLink == null)
        {
            throw new ServiceException("申请内容不能为空");
        }
        String name = friendLink.getName();
        String url = friendLink.getUrl();
        if (name == null || name.trim().isEmpty())
        {
            throw new ServiceException("网站名称不能为空");
        }
        if (name.trim().length() > 64)
        {
            throw new ServiceException("网站名称不能超过64个字符");
        }
        if (url == null || url.trim().isEmpty())
        {
            throw new ServiceException("网站地址不能为空");
        }
        if (url.trim().length() > 255)
        {
            throw new ServiceException("网站地址不能超过255个字符");
        }
        if (friendLink.getEmail() != null && friendLink.getEmail().length() > 100)
        {
            throw new ServiceException("邮箱长度不能超过100个字符");
        }

        // 前台是否开放友链申请（后台开关，默认开放）
        if (SiteSwitchUtils.isOff(settingService.selectSettingValueByKey("friend_link_apply_enabled")))
        {
            throw new ServiceException("本站暂未开放友链申请");
        }

        // 图形验证码：仅在验证码启用时校验（与登录/注册同一开关）
        captchaService.validate(friendLink.getCode(), friendLink.getUuid());

        // 主键、状态、软删标记一律服务端决定，不接受请求体传入
        friendLink.setId(null);
        friendLink.setName(name.trim());
        friendLink.setUrl(url.trim());
        if (friendLink.getDescription() != null && friendLink.getDescription().length() > 255)
        {
            friendLink.setDescription(friendLink.getDescription().substring(0, 255));
        }
        if (friendLink.getLogo() != null && friendLink.getLogo().length() > 255)
        {
            friendLink.setLogo(friendLink.getLogo().substring(0, 255));
        }
        friendLink.setStatus("2"); // 待审核
        friendLink.setDelFlag("0");
        if (friendLink.getSort() == null)
        {
            friendLink.setSort(0);
        }
        friendLink.setCreateBy(ANONYMOUS_APPLY_AUTHOR);
        return friendLinkMapper.insertFriendLink(friendLink);
    }
}
