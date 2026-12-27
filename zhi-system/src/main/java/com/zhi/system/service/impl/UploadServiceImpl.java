package com.zhi.system.service.impl;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.zhi.common.config.RuoYiConfig;
import com.zhi.common.exception.ServiceException;
import com.zhi.common.utils.SecurityUtils;
import com.zhi.common.utils.StringUtils;
import com.zhi.common.utils.file.FileUtils;
import com.zhi.system.domain.MediaReference;
import com.zhi.system.domain.MediaReferenceSource;
import com.zhi.system.domain.Upload;
import com.zhi.system.mapper.ArticleMapper;
import com.zhi.system.mapper.ArticleRevisionMapper;
import com.zhi.system.mapper.FriendLinkMapper;
import com.zhi.system.mapper.PageMapper;
import com.zhi.system.mapper.SettingMapper;
import com.zhi.system.mapper.SysUserMapper;
import com.zhi.system.mapper.UploadMapper;
import com.zhi.system.service.IUploadService;

/**
 * 博客上传记录Service实现
 *
 * @author nevell
 * @date 2026-09-05
 */
@Service
public class UploadServiceImpl implements IUploadService
{
    private static final Logger log = LoggerFactory.getLogger(UploadServiceImpl.class);

    @Autowired
    private UploadMapper uploadMapper;

    @Autowired
    private ArticleMapper articleMapper;

    @Autowired
    private PageMapper pageMapper;

    @Autowired
    private SettingMapper settingMapper;

    @Autowired
    private FriendLinkMapper friendLinkMapper;

    @Autowired
    private SysUserMapper sysUserMapper;

    @Autowired
    private ArticleRevisionMapper articleRevisionMapper;

    /** 每批从内容表读取的行数：有界内存，同时把查询次数从「每个文件 × 5 张表」降到「每张表 × 批次数」 */
    private static final int SOURCE_BATCH_SIZE = 200;

    /** 每个正则批量包含的文件名数量，避免一次性编译过大的表达式 */
    private static final int PATTERN_NAME_BATCH_SIZE = 200;

    /** 每个文件最多保留的引用明细条数（与旧接口每张表 LIMIT 100 的展示口径一致，仅用于展示/阻断） */
    private static final int MAX_REFERENCES_PER_FILE = 100;

    @Override
    public int recordUpload(Upload file)
    {
        if (file == null || StringUtils.isEmpty(file.getFileName()))
        {
            return 0;
        }
        try
        {
            file.setCreateBy(SecurityUtils.getUsername());
        }
        catch (Exception e)
        {
            // 匿名场景下取不到用户名，忽略
            file.setCreateBy("anonymous");
        }
        if (file.getFileSize() == null)
        {
            file.setFileSize(0L);
        }
        if (StringUtils.isEmpty(file.getUploadType()))
        {
            file.setUploadType("upload");
        }
        return uploadMapper.insertUpload(file);
    }

    @Override
    public List<Upload> selectUploadList(Upload upload)
    {
        return uploadMapper.selectUploadList(upload);
    }

    @Override
    public List<MediaReference> selectReferences(Long id)
    {
        Upload record = uploadMapper.selectUploadById(id);
        if (record == null)
        {
            return new ArrayList<>();
        }
        return selectReferences(record);
    }

    @Override
    @Transactional
    public int deleteUploads(Long[] ids)
    {
        if (ids == null || ids.length == 0)
        {
            return 0;
        }
        List<Upload> records = new ArrayList<>();
        for (Long id : ids)
        {
            Upload record = uploadMapper.selectUploadById(id);
            if (record != null)
            {
                records.add(record);
            }
        }
        if (records.isEmpty())
        {
            return 0;
        }

        // 一次批量扫描所有候选文件名：不再对每个文件分别做 5 张表的全表 LIKE
        Set<String> keywords = new HashSet<>();
        for (Upload record : records)
        {
            String keyword = referenceKeyword(record);
            if (!keyword.isEmpty())
            {
                keywords.add(keyword);
            }
        }
        Map<String, List<MediaReference>> referencesByKeyword = scanReferences(keywords);

        List<String> blocked = new ArrayList<>();
        for (Upload record : records)
        {
            String keyword = referenceKeyword(record);
            List<MediaReference> references = keyword.isEmpty()
                ? null : referencesByKeyword.get(keyword);
            if (references != null && !references.isEmpty())
            {
                blocked.add("「" + record.getFileName() + "」被" + describe(references) + "引用");
            }
        }
        if (!blocked.isEmpty())
        {
            // 先全量校验再删除，避免一批里删掉一半、另一半被引用而中断
            throw new ServiceException("以下文件正在被引用，无法删除：" + String.join("；", blocked));
        }

        int total = 0;
        for (Upload record : records)
        {
            total += uploadMapper.deleteUploadById(record.getId());
        }
        // 物理文件延后到事务提交之后再删，避免数据库回滚但文件已经丢失
        deletePhysicalFilesAfterCommit(records);
        return total;
    }

    private List<MediaReference> selectReferences(Upload record)
    {
        String keyword = referenceKeyword(record);
        if (StringUtils.isEmpty(keyword))
        {
            return new ArrayList<>();
        }
        List<MediaReference> references = new ArrayList<>();
        references.addAll(articleMapper.selectMediaReferences(keyword));
        // 历史版本可能仍引用旧图片（当前正文/封面已替换），删除媒体前必须一并检查
        references.addAll(articleRevisionMapper.selectMediaReferences(keyword));
        references.addAll(pageMapper.selectMediaReferences(keyword));
        references.addAll(settingMapper.selectMediaReferences(keyword));
        references.addAll(friendLinkMapper.selectMediaReferences(keyword));
        references.addAll(sysUserMapper.selectMediaReferences(keyword));
        return references;
    }

    /** 参与引用匹配的文件名：优先文件名，缺失时回退 URL 最后一段 */
    private String referenceKeyword(Upload record)
    {
        if (record == null)
        {
            return "";
        }
        String keyword = StringUtils.isNotEmpty(record.getFileName())
            ? record.getFileName() : FileUtils.getName(record.getUrl());
        return keyword == null ? "" : keyword;
    }

    /**
     * 批量扫描所有内容来源，得到每个候选文件名命中的引用位置。
     *
     * <p>内存中按文件名批量构造正则做一次文本扫描，数据库按主键分批读取（每批 200 行），
     * 总查询次数 = 每张来源表的批次数，而不是「文件数 × 来源表数」。
     * 全部候选文件名都命中后提前结束。</p>
     */
    private Map<String, List<MediaReference>> scanReferences(Set<String> keywords)
    {
        Map<String, List<MediaReference>> found = new HashMap<>();
        if (keywords == null || keywords.isEmpty())
        {
            return found;
        }
        List<String> names = new ArrayList<>(keywords);
        // 长文件名优先，尽量避免较短文件名抢先匹配到更长文件名内部
        names.sort((a, b) -> Integer.compare(b.length(), a.length()));
        List<Pattern> patterns = new ArrayList<>();
        for (int i = 0; i < names.size(); i += PATTERN_NAME_BATCH_SIZE)
        {
            String regex = names.subList(i, Math.min(i + PATTERN_NAME_BATCH_SIZE, names.size()))
                .stream().map(Pattern::quote).collect(Collectors.joining("|"));
            patterns.add(Pattern.compile(regex));
        }
        Set<String> remaining = new HashSet<>(keywords);
        scanSource(found, remaining, patterns, keywords,
            (maxId, limit) -> articleMapper.selectMediaReferenceSources(maxId, limit));
        scanSource(found, remaining, patterns, keywords,
            (maxId, limit) -> articleRevisionMapper.selectMediaReferenceSources(maxId, limit));
        scanSource(found, remaining, patterns, keywords,
            (maxId, limit) -> pageMapper.selectMediaReferenceSources(maxId, limit));
        scanSource(found, remaining, patterns, keywords,
            (maxId, limit) -> settingMapper.selectMediaReferenceSources(maxId, limit));
        scanSource(found, remaining, patterns, keywords,
            (maxId, limit) -> friendLinkMapper.selectMediaReferenceSources(maxId, limit));
        scanSource(found, remaining, patterns, keywords,
            (maxId, limit) -> sysUserMapper.selectMediaReferenceSources(maxId, limit));
        return found;
    }

    private void scanSource(Map<String, List<MediaReference>> found, Set<String> remaining,
            List<Pattern> patterns, Set<String> keywords, SourceFetcher fetcher)
    {
        Long maxId = null;
        while (!remaining.isEmpty())
        {
            List<MediaReferenceSource> batch = fetcher.fetch(maxId, SOURCE_BATCH_SIZE);
            if (batch == null || batch.isEmpty())
            {
                return;
            }
            for (MediaReferenceSource source : batch)
            {
                if (source != null)
                {
                    scanText(found, remaining, patterns, keywords, source);
                }
            }
            if (batch.size() < SOURCE_BATCH_SIZE)
            {
                return;
            }
            Long lastId = batch.get(batch.size() - 1).getReferenceId();
            if (lastId == null || maxId != null && lastId >= maxId)
            {
                // 主键未按预期递减时停止，避免死循环
                return;
            }
            maxId = lastId;
        }
    }

    private void scanText(Map<String, List<MediaReference>> found, Set<String> remaining,
            List<Pattern> patterns, Set<String> keywords, MediaReferenceSource source)
    {
        String text = source.getText();
        if (StringUtils.isEmpty(text))
        {
            return;
        }
        Set<String> matchedInThisSource = new HashSet<>();
        for (Pattern pattern : patterns)
        {
            Matcher matcher = pattern.matcher(text);
            while (matcher.find())
            {
                String name = matcher.group();
                if (!keywords.contains(name) || !matchedInThisSource.add(name))
                {
                    continue;
                }
                remaining.remove(name);
                List<MediaReference> references = found.computeIfAbsent(name, k -> new ArrayList<>());
                if (references.size() < MAX_REFERENCES_PER_FILE)
                {
                    MediaReference reference = new MediaReference();
                    reference.setReferenceType(source.getReferenceType());
                    reference.setReferenceId(source.getReferenceId());
                    reference.setReferenceTitle(source.getReferenceTitle());
                    references.add(reference);
                }
            }
        }
    }

    @FunctionalInterface
    private interface SourceFetcher
    {
        List<MediaReferenceSource> fetch(Long maxId, int limit);
    }

    private String describe(List<MediaReference> references)
    {
        String summary = references.stream()
            .limit(3)
            .map(reference -> typeLabel(reference.getReferenceType()) + "「"
                + reference.getReferenceTitle() + "」")
            .collect(Collectors.joining("、"));
        return references.size() > 3 ? summary + "等 " + references.size() + " 处" : summary;
    }

    private String typeLabel(String type)
    {
        if ("article".equals(type))
        {
            return "内容";
        }
        if ("page".equals(type))
        {
            return "页面";
        }
        if ("setting".equals(type))
        {
            return "站点设置";
        }
        if ("friend_link".equals(type))
        {
            return "友链";
        }
        if ("user".equals(type))
        {
            return "用户头像";
        }
        if ("article_revision".equals(type))
        {
            return "历史版本";
        }
        return "其他";
    }

    private void deletePhysicalFilesAfterCommit(List<Upload> records)
    {
        if (!TransactionSynchronizationManager.isSynchronizationActive())
        {
            for (Upload record : records)
            {
                deletePhysicalFile(record);
            }
            return;
        }
        List<Upload> snapshot = new ArrayList<>(records);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization()
        {
            @Override
            public void afterCommit()
            {
                for (Upload record : snapshot)
                {
                    deletePhysicalFile(record);
                }
            }
        });
    }

    private void deletePhysicalFile(Upload record)
    {
        if (StringUtils.isEmpty(record.getUrl()))
        {
            return;
        }
        try
        {
            // url 形如 /profile/upload/xxx
            String filePath = RuoYiConfig.getProfile() + FileUtils.stripPrefix(record.getUrl());
            FileUtils.deleteFile(filePath);
        }
        catch (Exception e)
        {
            log.warn("删除上传物理文件失败: url={}, error={}", record.getUrl(), e.getMessage());
        }
    }

    @Override
    public List<Upload> selectUnreferencedUploads()
    {
        List<Upload> all = uploadMapper.selectUploadAll();
        if (all == null || all.isEmpty())
        {
            return new ArrayList<>();
        }
        Set<String> keywords = new HashSet<>();
        for (Upload record : all)
        {
            String keyword = referenceKeyword(record);
            if (!keyword.isEmpty())
            {
                keywords.add(keyword);
            }
        }
        Map<String, List<MediaReference>> referencesByKeyword = scanReferences(keywords);
        List<Upload> unreferenced = new ArrayList<>();
        for (Upload record : all)
        {
            String keyword = referenceKeyword(record);
            if (keyword.isEmpty() || !referencesByKeyword.containsKey(keyword))
            {
                unreferenced.add(record);
            }
        }
        return unreferenced;
    }
}
