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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.zhi.common.annotation.Log;
import com.zhi.common.annotation.RepeatSubmit;
import com.zhi.common.core.controller.BaseController;
import com.zhi.common.core.domain.AjaxResult;
import com.zhi.common.enums.BusinessType;
import com.zhi.common.core.page.TableDataInfo;
import com.zhi.common.utils.poi.ExcelUtil;
import com.zhi.system.domain.Page;
import com.zhi.system.service.IPageService;

/**
 * 自定义页面Controller（后台管理）
 * 
 * @author nevell
 * @date 2026-09-10
 */
@RestController
@RequestMapping("/system/page")
public class PageController extends BaseController
{
    @Autowired
    private IPageService pageService;

    /**
     * 查询页面列表
     */
    @PreAuthorize("@ss.hasPermi('zhi:page:list')")
    @GetMapping("/list")
    public TableDataInfo list(Page page)
    {
        startPage();
        List<Page> list = pageService.selectPageList(page);
        return getDataTable(list);
    }

    /**
     * 导出页面列表
     */
    @PreAuthorize("@ss.hasPermi('zhi:page:export')")
    @Log(title = "页面管理", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, Page page)
    {
        List<Page> list = pageService.selectPageList(page);
        ExcelUtil<Page> util = new ExcelUtil<Page>(Page.class);
        util.exportExcel(response, list, "自定义页面数据");
    }

    /**
     * 获取页面详细信息
     */
    @PreAuthorize("@ss.hasPermi('zhi:page:query')")
    @GetMapping(value = "/{id}")
    public AjaxResult getInfo(@PathVariable("id") Long id)
    {
        return success(pageService.selectPageById(id));
    }

    /**
     * 预览页面（草稿 / 定时 / 已发布均可，含回收站拒绝）
     */
    @PreAuthorize("@ss.hasPermi('zhi:page:query')")
    @GetMapping(value = "/preview/{id}")
    public AjaxResult preview(@PathVariable("id") Long id)
    {
        Page page = pageService.selectPageById(id);
        if (page == null)
        {
            return error("页面不存在或已删除");
        }
        if (page.getViewCount() == null)
        {
            page.setViewCount(0L);
        }
        return success(page);
    }

    /**
     * 新增页面
     */
    @PreAuthorize("@ss.hasPermi('zhi:page:add')")
    @Log(title = "页面管理", businessType = BusinessType.INSERT)
    @RepeatSubmit
    @PostMapping
    public AjaxResult add(@RequestBody com.zhi.system.controller.dto.PageUpsertBody body)
    {
        return toAjax(pageService.insertPage(toPage(body)));
    }

    /**
     * 修改页面
     */
    @PreAuthorize("@ss.hasPermi('zhi:page:edit')")
    @Log(title = "页面管理", businessType = BusinessType.UPDATE)
    @RepeatSubmit
    @PutMapping
    public AjaxResult edit(@RequestBody com.zhi.system.controller.dto.PageUpsertBody body)
    {
        return toAjax(pageService.updatePage(toPage(body)));
    }

    /** DTO → 实体映射：只接受白名单字段，delFlag/viewCount/deletedSlug 等服务端字段不在 DTO 中 */
    private Page toPage(com.zhi.system.controller.dto.PageUpsertBody body)
    {
        Page page = new Page();
        page.setId(body.getId());
        page.setTitle(body.getTitle());
        page.setSlug(body.getSlug());
        page.setSummary(body.getSummary());
        page.setContent(body.getContent());
        page.setStatus(body.getStatus());
        page.setPublishTime(body.getPublishTime());
        page.setShowInNav(body.getShowInNav());
        page.setSort(body.getSort());
        page.setSeoTitle(body.getSeoTitle());
        page.setSeoKeywords(body.getSeoKeywords());
        page.setSeoDescription(body.getSeoDescription());
        page.setPageType(body.getPageType());
        page.setSections(body.getSections());
        return page;
    }

    /**
     * 发布/下架页面（status：0草稿 1已发布）
     */
    @PreAuthorize("@ss.hasPermi('zhi:page:edit')")
    @Log(title = "页面管理", businessType = BusinessType.UPDATE)
    @PutMapping("/changeStatus/{id}/{status}")
    public AjaxResult changeStatus(@PathVariable("id") Long id, @PathVariable("status") String status)
    {
        return toAjax(pageService.changePageStatus(id, status));
    }

    /**
     * 设置页面定时发布
     */
    @PreAuthorize("@ss.hasPermi('zhi:page:edit')")
    @Log(title = "页面管理", businessType = BusinessType.UPDATE)
    @PutMapping("/schedule/{id}")
    public AjaxResult schedule(@PathVariable("id") Long id,
        @RequestParam("publishTime") String publishTime)
    {
        return toAjax(pageService.schedulePage(id, publishTime));
    }

    /**
     * 从回收站恢复页面
     */
    @PreAuthorize("@ss.hasPermi('zhi:page:edit')")
    @Log(title = "页面管理", businessType = BusinessType.UPDATE)
    @PutMapping("/restore/{ids}")
    public AjaxResult restore(@PathVariable("ids") Long[] ids)
    {
        return toAjax(pageService.restorePageByIds(ids));
    }

    /**
     * 彻底删除回收站中的页面
     */
    @PreAuthorize("@ss.hasPermi('zhi:page:remove')")
    @Log(title = "页面管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/purge/{ids}")
    public AjaxResult purge(@PathVariable("ids") Long[] ids)
    {
        return toAjax(pageService.purgePageByIds(ids));
    }

    /**
     * 删除页面
     */
    @PreAuthorize("@ss.hasPermi('zhi:page:remove')")
    @Log(title = "页面管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable("ids") Long[] ids)
    {
        return toAjax(pageService.deletePageByIds(ids));
    }
}
