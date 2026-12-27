package com.zhi.web.controller.site;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.zhi.common.annotation.Anonymous;
import com.zhi.common.core.controller.BaseController;
import com.zhi.common.core.page.TableDataInfo;
import com.zhi.system.domain.Article;
import com.zhi.system.service.IArticleService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * 文章前台访问控制器
 * 提供前台文章匿名访问接口
 *
 * @author nevell
 * @date 2025-12-18
 */
@Tag(name = "文章管理（前台）")
@Anonymous
@RestController("frontArticleController")
@RequestMapping("/common/site/article")
public class ArticleController extends BaseController {

    @Autowired
    private IArticleService articleService;
}