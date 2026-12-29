package com.zhi.system.controller;

import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.zhi.common.annotation.Log;
import com.zhi.common.core.controller.BaseController;
import com.zhi.common.core.domain.AjaxResult;
import com.zhi.common.enums.BusinessType;
import com.zhi.common.cache.annotation.SiteCacheEvict;
import com.zhi.common.constant.CacheConstants;
import com.zhi.system.domain.FriendLink;
import com.zhi.system.controller.dto.FriendLinkUpsertBody;
import com.zhi.system.service.IFriendLinkService;
import com.zhi.common.utils.poi.ExcelUtil;
import com.zhi.common.core.page.TableDataInfo;

/**
 * 友情链接Controller
 * 
 * @author nevell
 * @date 2025-09-08
 */
@RestController
@RequestMapping("/system/friendLink")
public class FriendLinkController extends BaseController
{
    @Autowired
    private IFriendLinkService friendLinkService;

    /**
     * 查询友情链接列表
     */
    @PreAuthorize("@ss.hasPermi('zhi:friendLink:list')")
    @GetMapping("/list")
    public TableDataInfo list(FriendLink friendLink)
    {
        startPage();
        List<FriendLink> list = friendLinkService.selectFriendLinkList(friendLink);
        return getDataTable(list);
    }

    /**
     * 审核友情链接申请。
     *
     * <p>status 与 zhi_friend_link 全栈语义一致：<b>0=通过/正常（前台展示）</b>，
     * 1=拒绝/停用，2=待审核（提交申请时写入）。前台列表查询的是 status='0'，
     * 所以"通过"必须传 0、"拒绝"必须传 1。</p>
     */
    @PreAuthorize("@ss.hasPermi('zhi:friendLink:edit')")
    @Log(title = "友情链接", businessType = BusinessType.UPDATE)
    @SiteCacheEvict(value = CacheConstants.FRIEND_LINK_LIST)
    @PutMapping("/audit/{id}/{status}")
    public AjaxResult audit(@PathVariable("id") Long id, @PathVariable("status") Integer status)
    {
        if (id == null || status == null || (status != 0 && status != 1))
        {
            return error("参数不合法");
        }
        FriendLink link = new FriendLink();
        link.setId(id);
        link.setStatus(status.toString());
        return toAjax(friendLinkService.updateFriendLink(link));
    }

    /**
     * 导出友情链接列表
     */
    @PreAuthorize("@ss.hasPermi('zhi:friendLink:export')")
    @Log(title = "友情链接", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, FriendLink friendLink)
    {
        List<FriendLink> list = friendLinkService.selectFriendLinkList(friendLink);
        ExcelUtil<FriendLink> util = new ExcelUtil<FriendLink>(FriendLink.class);
        util.exportExcel(response, list, "友情链接数据");
    }

    /**
     * 获取友情链接详细信息
     */
    @PreAuthorize("@ss.hasPermi('zhi:friendLink:query')")
    @GetMapping(value = "/{id}")
    public AjaxResult getInfo(@PathVariable("id") Long id)
    {
        return success(friendLinkService.selectFriendLinkById(id));
    }

    /**
     * 新增友情链接
     */
    @PreAuthorize("@ss.hasPermi('zhi:friendLink:add')")
    @Log(title = "友情链接", businessType = BusinessType.INSERT)
    @SiteCacheEvict(value = CacheConstants.FRIEND_LINK_LIST)
    @PostMapping
    public AjaxResult add(@RequestBody FriendLinkUpsertBody body)
    {
        FriendLink friendLink = toFriendLink(body);
        return toAjax(friendLinkService.insertFriendLink(friendLink));
    }

    /**
     * 修改友情链接
     */
    @PreAuthorize("@ss.hasPermi('zhi:friendLink:edit')")
    @Log(title = "友情链接", businessType = BusinessType.UPDATE)
    @SiteCacheEvict(value = CacheConstants.FRIEND_LINK_LIST)
    @PutMapping
    public AjaxResult edit(@RequestBody FriendLinkUpsertBody body)
    {
        FriendLink friendLink = toFriendLink(body);
        return toAjax(friendLinkService.updateFriendLink(friendLink));
    }

    /**
     * 删除友情链接
     */
    @PreAuthorize("@ss.hasPermi('zhi:friendLink:remove')")
    @Log(title = "友情链接", businessType = BusinessType.DELETE)
    @SiteCacheEvict(value = CacheConstants.FRIEND_LINK_LIST)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable("ids") Long[] ids)
    {
        return toAjax(friendLinkService.deleteFriendLinkByIds(ids));
    }

    /** 白名单 DTO → FriendLink */
    private FriendLink toFriendLink(FriendLinkUpsertBody body)
    {
        FriendLink friendLink = new FriendLink();
        friendLink.setId(body.getId());
        friendLink.setName(body.getName());
        friendLink.setUrl(body.getUrl());
        friendLink.setLogo(body.getLogo());
        friendLink.setDescription(body.getDescription());
        friendLink.setSort(body.getSort());
        friendLink.setStatus(body.getStatus());
        return friendLink;
    }
}
