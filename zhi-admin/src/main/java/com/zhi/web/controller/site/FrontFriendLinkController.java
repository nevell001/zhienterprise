package com.zhi.web.controller.site;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.zhi.common.annotation.Anonymous;
import com.zhi.common.annotation.RateLimiter;
import com.zhi.common.core.controller.BaseController;
import com.zhi.common.core.domain.AjaxResult;
import com.zhi.common.enums.LimitType;
import com.zhi.common.utils.SiteSwitchUtils;
import com.zhi.system.domain.FriendLink;
import com.zhi.system.service.IFriendLinkService;
import com.zhi.system.service.ISettingService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * 友情链接前台接口。
 *
 * <p>这两个端点原先长在 {@code zhi-system} 的 {@code /system/friendLink} 管理控制器里
 * （{@code /front/list}、{@code /apply}），为此还要在 {@code SecurityConfig} 里硬编码
 * {@code /system/friendLink/front/**} permitAll。后果是：以后谁在这个管理控制器里再加一个
 * {@code /front/xxx}，它会**自动变成公开接口**，而且不会出现在 {@code @Anonymous} 审查清单里。</p>
 *
 * <p>现在统一：站点公开读写在 {@code /api/**}，放行只靠方法上的 {@code @Anonymous}
 * （由 {@code PermitAllUrlProperties} 扫描注册），不再需要在安全配置里维护第二份允许清单。</p>
 */
@Tag(name = "友情链接（前台）")
@RestController
@RequestMapping("/api/friendlink")
public class FrontFriendLinkController extends BaseController
{
    @Autowired
    private IFriendLinkService friendLinkService;

    @Autowired
    private ISettingService settingService;

    /**
     * 前台展示的友情链接列表。
     *
     * <p>{@code friend_link_enabled} 关闭时返回空数组，由前端整块隐藏——保持与旧
     * {@code /system/friendLink/front/list} 相同的响应形状（{@code AjaxResult.data}，
     * 不是管理端 {@code /list} 的 {@code TableDataInfo}）。</p>
     */
    @Operation(summary = "前台友链列表（开关关闭时返回空）")
    @Anonymous
    @GetMapping("/list")
    public AjaxResult list()
    {
        if (SiteSwitchUtils.isOff(settingService.selectSettingValueByKey("friend_link_enabled")))
        {
            return success(new ArrayList<FriendLink>());
        }
        List<FriendLink> list = friendLinkService.selectFrontFriendLinkList();
        return success(list);
    }

    /**
     * 游客提交友链申请（进入待审核）。
     *
     * <p>校验、开关、图形验证码都在 {@link IFriendLinkService#applyFromFront(FriendLink)}，
     * 失败时抛 {@code ServiceException}，由全局异常处理转成可读文案。</p>
     */
    @Operation(summary = "前台申请友情链接")
    @Anonymous
    @RateLimiter(key = "zhi:friendLink:apply:", time = 60, count = 5, limitType = LimitType.IP)
    @PostMapping("/apply")
    public AjaxResult apply(@RequestBody com.zhi.web.controller.site.dto.FriendLinkApplyBody body)
    {
        FriendLink friendLink = new FriendLink();
        friendLink.setName(body.getName());
        friendLink.setUrl(body.getUrl());
        friendLink.setEmail(body.getEmail());
        friendLink.setDescription(body.getDescription());
        friendLink.setLogo(body.getLogo());
        friendLink.setCode(body.getCode());
        friendLink.setUuid(body.getUuid());
        return toAjax(friendLinkService.applyFromFront(friendLink));
    }
}
