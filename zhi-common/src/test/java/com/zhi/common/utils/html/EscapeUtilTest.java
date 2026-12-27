package com.zhi.common.utils.html;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * EscapeUtil 转义工具类测试
 *
 * @author ruoyi
 */
public class EscapeUtilTest {

    @Test
    public void testEscape() {
        // 测试转义HTML特殊字符
        assertEquals("", EscapeUtil.escape(null));
        assertEquals("", EscapeUtil.escape(""));
        assertNotNull(EscapeUtil.escape("<"));
        assertNotNull(EscapeUtil.escape(">"));
        assertNotNull(EscapeUtil.escape("&"));
        assertNotNull(EscapeUtil.escape("\""));
        assertNotNull(EscapeUtil.escape("'"));
    }

    @Test
    public void testUnescape() {
        // 测试反转义HTML特殊字符
        assertNull(EscapeUtil.unescape(null));
        assertEquals("", EscapeUtil.unescape(""));
        assertEquals("<", EscapeUtil.unescape("%3c"));
        assertEquals(">", EscapeUtil.unescape("%3e"));
        assertEquals("&", EscapeUtil.unescape("%26"));
        assertEquals("\"", EscapeUtil.unescape("%22"));
        assertEquals("'", EscapeUtil.unescape("%27"));
    }

    @Test
    public void testEscapeRoundTrip() {
        // 测试转义和反转义的往返
        String original = "Hello";
        String escaped = EscapeUtil.escape(original);
        String unescaped = EscapeUtil.unescape(escaped);
        assertEquals(original, unescaped);
    }

    @Test
    public void testUnescapeWithUnicode() {
        // 测试Unicode字符反转义
        assertEquals("中", EscapeUtil.unescape("%u4e2d"));
        assertEquals("中文", EscapeUtil.unescape("%u4e2d%u6587"));
    }

    @Test
    public void testEscapeWithNumbers() {
        // 测试数字转义
        String result = EscapeUtil.escape("123");
        assertNotNull(result);
    }

    @Test
    public void testEscapeConsistency() {
        // 测试转义一致性
        String input = "test_string";
        String escaped1 = EscapeUtil.escape(input);
        String escaped2 = EscapeUtil.escape(input);
        assertEquals(escaped1, escaped2);
    }

    @Test
    public void testUnescapeConsistency() {
        // 测试反转义一致性
        String input = "%3ctest%3e";
        String unescaped1 = EscapeUtil.unescape(input);
        String unescaped2 = EscapeUtil.unescape(input);
        assertEquals(unescaped1, unescaped2);
    }

    @Test
    public void testClean() {
        // 测试清除HTML标签（只测试基本功能）
        String result = EscapeUtil.clean("<p>Hello</p>");
        assertNotNull(result);
    }

    @Test
    public void testCleanDoesNotIntroduceBackslashesInAttributes() {
        // 回归：HTMLFilter 重建属性时不得把 src="..." 输出成 src=\"..."（反斜杠引号）导致图片裂图
        String input = "<a href=\"https://img.example.com/a.png\"><img src=\"https://img.example.com/b.png\"/></a>";
        String cleaned = EscapeUtil.clean(input);
        assertNotNull(cleaned);
        // 反斜杠会打断超链接解析，必须没有反斜杠引号
        assertFalse(cleaned.contains("\\\""));
        assertTrue(cleaned.contains("src=\"https://img.example.com/b.png\""));
        assertTrue(cleaned.contains("href=\"https://img.example.com/a.png\""));
    }

    @Test
    public void testStripTagsRemovesCompleteTags() {
        assertEquals("Hello", EscapeUtil.stripTags("<p>Hello</p>"));
        assertEquals("alert(1)", EscapeUtil.stripTags("<script>alert(1)</script>"));
        assertEquals("链接文字", EscapeUtil.stripTags("<a href=\"javascript:evil()\">链接文字</a>"));
        assertEquals("文本", EscapeUtil.stripTags("<img src=x onerror=alert(1)>文本"));
        assertEquals("文本", EscapeUtil.stripTags("  文本  "));
        assertNull(EscapeUtil.stripTags(null));
        assertEquals("", EscapeUtil.stripTags(""));
    }

    @Test
    public void testStripTagsKeepsPlainTextIntact() {
        // 回归：孤立 < 与普通比较/符号不得被转义或删除（前台文本插值直接展示）
        assertEquals("x<y", EscapeUtil.stripTags("x<y"));
        assertEquals("I <3 u", EscapeUtil.stripTags("I <3 u"));
        assertEquals("1 < 2 && 3 > 2", EscapeUtil.stripTags("1 < 2 && 3 > 2"));
        assertEquals("a < b", EscapeUtil.stripTags("a < b"));
    }

    @Test
    public void testStripTagsIsIdempotent() {
        String once = EscapeUtil.stripTags("<b>加粗</b> x<y");
        assertEquals(once, EscapeUtil.stripTags(once));
    }
}
