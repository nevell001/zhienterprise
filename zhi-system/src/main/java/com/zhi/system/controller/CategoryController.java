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
import com.zhi.system.domain.Category;
import com.zhi.system.service.ICategoryService;
import com.zhi.common.utils.poi.ExcelUtil;
import com.zhi.common.core.page.TableDataInfo;

/**
 * 文章分类Controller
 * 
 * @author nevell
 * @date 2025-07-18
 */
@RestController
@RequestMapping("/system/category")
public class CategoryController extends BaseController
{
    @Autowired
    private ICategoryService categoryService;

    /**
     * 查询文章分类列表
     */
    @PreAuthorize("@ss.hasPermi('zhi:category:list')")
    @GetMapping("/list")
    public TableDataInfo list(Category category)
    {
        if (category.getDelFlag() == null) {
            category.setDelFlag("0");
        }
        startPage();
        // 使用前台查询方法，获取实时统计的文章数量（与前台显示一致）
        List<Category> list = categoryService.selectCategoryListForFront(category);
        return getDataTable(list);
    }

    /**
     * 导出文章分类列表
     */
    @PreAuthorize("@ss.hasPermi('zhi:category:export')")
    @Log(title = "文章分类", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, Category category)
    {
        if (category.getDelFlag() == null) {
            category.setDelFlag("0");
        }
        // 使用前台查询方法，获取实时统计的文章数量（与前台显示一致）
        List<Category> list = categoryService.selectCategoryListForFront(category);
        ExcelUtil<Category> util = new ExcelUtil<Category>(Category.class);
        util.exportExcel(response, list, "文章分类数据");
    }

    /**
     * 获取文章分类详细信息
     */
    @PreAuthorize("@ss.hasPermi('zhi:category:query')")
    @GetMapping(value = "/{id}")
    public AjaxResult getInfo(@PathVariable("id") Long id)
    {
        return success(categoryService.selectCategoryById(id));
    }

    /**
     * 新增文章分类
     */
    @PreAuthorize("@ss.hasPermi('zhi:category:add')")
    @Log(title = "文章分类", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@RequestBody com.zhi.system.controller.dto.CategoryUpsertBody body)
    {
        return toAjax(categoryService.insertCategory(toCategory(body)));
    }

    /**
     * 修改文章分类
     */
    @PreAuthorize("@ss.hasPermi('zhi:category:edit')")
    @Log(title = "文章分类", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@RequestBody com.zhi.system.controller.dto.CategoryUpsertBody body)
    {
        return toAjax(categoryService.updateCategory(toCategory(body)));
    }

    /** DTO → 实体映射：只接受白名单字段，id/name/alias/description/parentId/sort/status */
    private Category toCategory(com.zhi.system.controller.dto.CategoryUpsertBody body)
    {
        Category category = new Category();
        category.setId(body.getId());
        category.setName(body.getName());
        category.setAlias(body.getAlias());
        category.setDescription(body.getDescription());
        category.setParentId(body.getParentId());
        category.setSortOrder(body.getSortOrder());
        category.setSort(body.getSort());
        category.setStatus(body.getStatus());
        return category;
    }

    /**
     * 删除文章分类
     */
    @PreAuthorize("@ss.hasPermi('zhi:category:remove')")
    @Log(title = "文章分类", businessType = BusinessType.DELETE)
	@DeleteMapping("/{ids}")
    public AjaxResult remove(@PathVariable("ids") Long[] ids)
    {
        return toAjax(categoryService.deleteCategoryByIds(ids));
    }
}
