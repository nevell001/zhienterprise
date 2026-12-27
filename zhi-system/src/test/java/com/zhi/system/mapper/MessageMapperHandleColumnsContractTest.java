package com.zhi.system.mapper;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 留言管理读取契约：resultMap 映射了线索处理字段，管理端 select 片段必须同时选出这些列，
 * 否则「线索跟进」写入成功但列表/详情永远读回空值（写入与读取共用同一 resultMap，缺列不会报错）。
 */
class MessageMapperHandleColumnsContractTest
{
    private static final Path MAPPER = Path.of("src/main/resources/mapper/system/MessageMapper.xml");

    private static final Pattern SELECT_MESSAGE_VO = Pattern.compile(
        "(?s)<sql id=\"selectMessageVo\">(.*?)</sql>");

    @Test
    void adminSelectIncludesHandleColumns() throws IOException
    {
        String xml = Files.readString(MAPPER);
        Matcher matcher = SELECT_MESSAGE_VO.matcher(xml);
        assertTrue(matcher.find(), "未找到 selectMessageVo 片段");
        String fragment = matcher.group(1);
        for (String column : new String[] { "handle_status", "handle_note", "handle_by", "handle_time" })
        {
            assertTrue(fragment.contains(column),
                "selectMessageVo 缺少 " + column + "，后台留言线索字段将永远读不回");
        }
    }
}
