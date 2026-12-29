package com.zhi.system.service;

import java.util.List;
import com.zhi.system.domain.FriendLink;

/**
 * 友情链接Service接口
 * 
 * @author nevell
 * @date 2025-09-08
 */
public interface IFriendLinkService 
{
    /**
     * 查询友情链接列表
     * 
     * @param friendLink 友情链接
     * @return 友情链接集合
     */
    public List<FriendLink> selectFriendLinkList(FriendLink friendLink);

    /**
     * 查询前台展示的友情链接列表
     * 
     * @return 友情链接集合
     */
    public List<FriendLink> selectFrontFriendLinkList();

    /**
     * 通过ID查询单条数据
     * 
     * @param id 友链ID
     * @return 实例对象
     */
    public FriendLink selectFriendLinkById(Long id);

    /**
     * 新增友情链接
     * 
     * @param friendLink 友情链接
     * @return 结果
     */
    public int insertFriendLink(FriendLink friendLink);

    /**
     * 受理前台游客的友链申请。
     *
     * <p>「谁能申请、申请要满足什么」是业务不变式，属于服务层；此前写在 {@code /system/friendLink}
     * 管理控制器的方法上，导致公开接口只能长在管理命名空间里，并需要在 {@code SecurityConfig}
     * 额外硬编码 permitAll。</p>
     *
     * @param friendLink 申请内容（含 code/uuid 验证码字段）
     * @return 影响行数
     * @throws com.zhi.common.exception.ServiceException 校验不通过或站点未开放申请时，携带用户可读文案
     */
    public int applyFromFront(FriendLink friendLink);

    /**
     * 修改友情链接
     * 
     * @param friendLink 友情链接
     * @return 结果
     */
    public int updateFriendLink(FriendLink friendLink);

    /**
     * 通过主键删除数据
     * 
     * @param id 友链ID
     * @return 影响行数
     */
    public int deleteFriendLinkById(Long id);

    /**
     * 批量删除友情链接
     * 
     * @param ids 需要删除的数据ID
     * @return 影响行数
     */
    public int deleteFriendLinkByIds(Long[] ids);
}
