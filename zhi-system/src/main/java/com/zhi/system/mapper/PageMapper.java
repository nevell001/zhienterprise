package com.zhi.system.mapper;

import java.util.Date;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.zhi.system.domain.MediaReference;
import com.zhi.system.domain.MediaReferenceSource;
import com.zhi.system.domain.Page;

/**
 * 自定义页面Mapper接口
 * 
 * @author nevell
 * @date 2026-09-10
 */
public interface PageMapper 
{
    /**
     * 查询页面列表
     * 
     * @param page 页面
     * @return 页面集合
     */
    public List<Page> selectPageList(Page page);

    /**
     * 查询已发布页面列表（前台用）
     * 
     * @return 页面集合
     */
    public List<Page> selectPublishedPageList();

    /**
     * 通过ID查询单条数据
     * 
     * @param id 页面ID
     * @return 实例对象
     */
    public Page selectPageById(Long id);

    /**
     * 通过ID查询单条数据（含回收站）
     *
     * @param id 页面ID
     * @return 实例对象
     */
    public Page selectPageByIdIncludingDeleted(Long id);

    /**
     * 通过别名查询已发布页面
     * 
     * @param slug 页面别名
     * @return 实例对象
     */
    public Page selectPageBySlug(String slug);

    /**
     * 校验别名是否唯一
     * 
     * @param slug 页面别名
     * @return 已存在的页面（不存在返回 null）
     */
    public Page checkSlugUnique(String slug);

    /**
     * 新增页面
     * 
     * @param page 页面
     * @return 结果
     */
    public int insertPage(Page page);

    /**
     * 修改页面
     * 
     * @param page 页面
     * @return 结果
     */
    public int updatePage(Page page);

    /**
     * 增加浏览次数
     * 
     * @param id 页面ID
     * @return 结果
     */
    public int increaseViewCount(Long id);

    /**
     * 通过主键删除数据
     * 
     * @param id 页面ID
     * @return 影响行数
     */
    public int deletePageById(Long id);

    /**
     * 批量删除页面
     * 
     * @param ids 需要删除的数据ID
     * @return 影响行数
     */
    public int deletePageByIds(Long[] ids);

    /**
     * 从回收站恢复页面
     *
     * @param ids 页面ID
     * @return 影响行数
     */
    public int restorePageByIds(Long[] ids);

    /**
     * 彻底删除回收站中的页面
     *
     * @param ids 页面ID
     * @return 影响行数
     */
    public int purgePageByIds(Long[] ids);

    /**
     * 设置页面定时发布
     *
     * @param id 页面ID
     * @param publishTime 发布时间
     * @return 影响行数
     */
    public int schedulePage(@Param("id") Long id, @Param("publishTime") Date publishTime);

    /**
     * 定时发布：将已到发布时间的定时页面置为已发布
     *
     * @return 发布的页面数量
     */
    public int publishScheduledPages();

    /**
     * 查询引用了指定文件名的自定义页面（媒体库删除前检查，含已删除页面）
     *
     * @param keyword 文件名
     * @return 引用位置
     */
    public List<MediaReference> selectMediaReferences(@Param("keyword") String keyword);

    /**
     * 媒体引用扫描：按 id 倒序分批读取内容文本，供一次扫描多个文件名
     */
    public List<MediaReferenceSource> selectMediaReferenceSources(@Param("maxId") Long maxId,
            @Param("limit") int limit);
}
