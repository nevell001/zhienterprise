package com.zhi.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.zhi.system.domain.ArticleRevision;
import com.zhi.system.domain.MediaReference;
import com.zhi.system.domain.MediaReferenceSource;

/**
 * 文章修订历史Mapper接口
 *
 * @author nevell
 */
public interface ArticleRevisionMapper
{
    /** 版本列表（不含正文等大字段） */
    List<ArticleRevision> selectRevisionList(@Param("articleId") Long articleId);

    /** 单个版本详情（含全部内容字段） */
    ArticleRevision selectRevisionById(Long id);

    /** 最新版本（用于判断内容是否变化，含全部内容字段） */
    ArticleRevision selectLatestRevision(@Param("articleId") Long articleId);

    int insertRevision(ArticleRevision revision);

    /** 删除指定版本号及更早的版本 */
    int deleteRevisionsUpTo(@Param("articleId") Long articleId, @Param("revisionNo") Integer revisionNo);

    /** 彻底删除文章时清理其全部修订历史 */
    int deleteRevisionsByArticleIds(Long[] articleIds);

    /** 查询存在修订历史的文章 ID（每日保留策略清理用） */
    List<Long> selectArticleIdsWithRevisions();

    /** 某篇文章全部修订快照的近似存储字节数（用于 20MB 总量上限清理） */
    long selectRevisionStorageBytes(@Param("articleId") Long articleId);

    /** 单个文件是否被某条修订历史引用（单文件检查用） */
    List<MediaReference> selectMediaReferences(@Param("keyword") String keyword);

    /**
     * 媒体引用扫描：按 id 倒序分批读取修订快照文本，供一次扫描多个文件名
     */
    List<MediaReferenceSource> selectMediaReferenceSources(@Param("maxId") Long maxId,
            @Param("limit") int limit);
}
