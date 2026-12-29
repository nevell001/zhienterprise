package com.zhi.system.mapper;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * char 列比较字面量的契约守卫（Mapper ↔ DDL）。
 *
 * <p>同一套软删/状态语义在库里类型并不统一：{@code zhi_article.del_flag}、
 * {@code zhi_category.del_flag}、{@code sys_dept.status} 是 {@code char(1)}，
 * 而 {@code zhi_tag.del_flag}、{@code zhi_page.del_flag} 等是 {@code tinyint}。
 * 对 char 列写 {@code del_flag = 0} 有两个后果：</p>
 * <ol>
 *   <li>MySQL 走隐式类型转换，该谓词无法使用索引（软删过滤出现在几乎每条内容查询里）；</li>
 *   <li>{@code '' = 0}、{@code 'x' = 0} 在 MySQL 里都成立 —— 一旦有脏值行，会被当成「未删除」漏出来。</li>
 * </ol>
 *
 * <p>所以规则是：<b>char 列一律用带引号的字符串字面量，tinyint 列保持数字</b>。
 * 列类型只在 DDL 里定义、约束却写在几十个 XML 里，靠人记必然漂移，因此这里从
 * {@code sql/00_init_database.sql} 反推列类型，再扫描全部映射文件。</p>
 */
class DelFlagComparisonContractTest
{
    private static final Path SQL = Path.of("..", "sql", "00_init_database.sql");
    private static final Path MAPPERS = Path.of("src", "main", "resources", "mapper");

    private static final Pattern CREATE_TABLE = Pattern.compile(
        "CREATE\\s+TABLE\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?`?(\\w+)`?\\s*\\((.*?)\\)\\s*(?:ENGINE|DEFAULT\\s+CHAR)",
        Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    /** 所有列定义行（用于判断某表的 del_flag/status 各自是什么类型） */
    private static final Pattern COLUMN_LINE = Pattern.compile(
        "^\\s*`?(del_flag|status)`?\\s+(\\w+)", Pattern.CASE_INSENSITIVE | Pattern.MULTILINE);

    /** FROM/JOIN 后面的 `表 [AS] 别名` */
    private static final Pattern ALIAS = Pattern.compile(
        "(?i)\\b(?:from|join)\\s+`?([a-z][a-z0-9_]*)`?(?:\\s+(?:as\\s+)?([a-z][a-z0-9_]*))?");

    private static final Set<String> NOT_ALIASES = Set.of("on", "where", "set", "values", "select", "inner",
        "left", "right", "join", "using", "group", "order", "limit", "having", "and", "or", "as");

    @Test
    @DisplayName("char 类型的 del_flag/status 不得与未加引号的数字比较")
    void charTypedFlagsAreAlwaysQuoted() throws IOException
    {
        assertFalse(FLAG_TYPES.isEmpty(), "未能从 DDL 解析出 del_flag/status 列类型");

        List<String> violations = new ArrayList<>();
        try (Stream<Path> files = Files.walk(MAPPERS))
        {
            for (Path file : files.filter(p -> p.toString().endsWith(".xml")).toList())
            {
                String source = Files.readString(file);
                Map<String, String> aliasToTable = aliases(source);
                Set<String> tables = referencedTables(source);

                // 1) 带别名的比较：按别名定位到表，逐列判定类型（del_flag 与 status 类型可以不同）
                for (String[] g : groups(
                        "(?i)\\b([a-z][a-z0-9_]*)\\.(del_flag|status)\\s*=\\s*(\\d+)", source))
                {
                    String alias = g[1].toLowerCase(Locale.ROOT);
                    String column = g[2].toLowerCase(Locale.ROOT);
                    String table = aliasToTable.get(alias);
                    if (table != null && isChar(table, column))
                    {
                        violations.add(file.getFileName() + ": " + g[0] + "（" + table + "."
                            + column + " 是 char 列）");
                    }
                }

                // 2) 不带别名的比较：该列在本文件涉及的所有表上都是 char 时，同样必须加引号；
                //    列类型不一致（例如 status 在 sys_* 是 char、在 zhi_* 是 tinyint）则跳过，避免误判
                for (String[] g : groups("(?i)\\b(del_flag|status)\\s*=\\s*(\\d+)", source))
                {
                    String column = g[1].toLowerCase(Locale.ROOT);
                    // 只看确实拥有这一列的表：zhi_article_tag 之类没有 del_flag 的关联表不该让规则整体失效，
                    // 但只要有任一表把该列建成 tinyint，裸写就存在歧义，此时不强判
                    List<String> owners = tables.stream().filter(t -> hasColumn(t, column)).toList();
                    boolean allChar = !owners.isEmpty() && owners.stream().allMatch(t -> isChar(t, column));
                    if (allChar)
                    {
                        violations.add(file.getFileName() + ": " + g[0]
                            + "（本文件涉及的所有表的 " + column + " 都是 char 列）");
                    }
                }
            }
        }

        assertTrue(violations.isEmpty(),
            "以下映射对 char 列做了数值比较，会触发隐式转换（索引失效）并让 ''=0 这类脏值漏出：\n  "
                + String.join("\n  ", violations));
    }

    @Test
    @DisplayName("tinyint 标记列保持数字比较（回归：不要一刀切加引号）")
    void tinyintFlagsStillUseNumericLiterals() throws IOException
    {
        String tags = Files.readString(MAPPERS.resolve("system").resolve("TagMapper.xml"));

        // 前提：类型判定本身正确（zhi_article char / zhi_tag tinyint）
        assertTrue(isChar("zhi_article", "del_flag"), "zhi_article.del_flag 应为 char，否则本守卫无意义");
        assertFalse(isChar("zhi_tag", "del_flag"), "zhi_tag.del_flag 应为 tinyint");
        assertFalse(isChar("zhi_article", "status"), "zhi_article.status 是 tinyint，不该被要求加引号");

        // zhi_tag 的别名比较必须仍是数字形式：给它加引号属于反向误修
        assertTrue(tags.contains("bt.del_flag = 0"),
            "zhi_tag（tinyint）应保留数字字面量比较，避免一刀切改错方向");
        assertFalse(tags.contains("ba.del_flag = 0"),
            "zhi_article（char）的别名比较必须已改成带引号的字符串");
    }

    /** DDL 解析结果缓存：{@code 表.列 -> 类型}，供 isChar() 在 lambda 中无异常调用 */
    private static final Map<String, String> FLAG_TYPES = loadFlagTypes();

    private static Map<String, String> loadFlagTypes()
    {
        Map<String, String> types = new LinkedHashMap<>();
        Matcher tables;
        try
        {
            tables = CREATE_TABLE.matcher(Files.readString(SQL));
        }
        catch (IOException e)
        {
            throw new IllegalStateException("无法读取 sql/00_init_database.sql，DDL 契约测试无法执行", e);
        }
        while (tables.find())
        {
            Matcher columns = COLUMN_LINE.matcher(tables.group(2));
            while (columns.find())
            {
                types.put(tables.group(1).toLowerCase(Locale.ROOT) + "." + columns.group(1).toLowerCase(Locale.ROOT),
                    columns.group(2).toLowerCase(Locale.ROOT));
            }
        }
        return types;
    }

    /** 该表是否定义了这一标记列 */
    private boolean hasColumn(String table, String column)
    {
        return FLAG_TYPES.containsKey(table.toLowerCase(Locale.ROOT) + "." + column);
    }

    /** 某表某标记列是否为 char 类型（列不存在时返回 false，不误报） */
    private boolean isChar(String table, String column)
    {
        return "char".equals(FLAG_TYPES.get(table.toLowerCase(Locale.ROOT) + "." + column));
    }

    private Set<String> referencedTables(String source)
    {
        Set<String> tables = new LinkedHashSet<>();
        for (String[] g : groups("(?i)\\b(?:from|join|update|into)\\s+`?(zhi_[a-z0-9_]+|sys_[a-z0-9_]+)`?", source))
        {
            tables.add(g[1].toLowerCase(Locale.ROOT));
        }
        return tables;
    }

    private Map<String, String> aliases(String source)
    {
        Map<String, String> aliasToTable = new LinkedHashMap<>();
        for (String[] g : groups(
                "(?i)\\b(?:from|join)\\s+`?([a-z][a-z0-9_]*)`?(?:\\s+(?:as\\s+)?([a-z][a-z0-9_]*))?", source))
        {
            String table = g[1].toLowerCase(Locale.ROOT);
            String alias = g[2] == null ? null : g[2].toLowerCase(Locale.ROOT);
            if (alias == null || NOT_ALIASES.contains(alias) || alias.equals(table))
            {
                continue;
            }
            aliasToTable.putIfAbsent(alias, table);
        }
        return aliasToTable;
    }

    /**
     * 一次性把捕获组拷出来。
     *
     * <p>不能直接返回 {@code List<Matcher>}：调用方再次 {@code group()} 时，
     * 该 Matcher 已被 {@code find()} 循环推进到末尾，会抛 "No match found"。</p>
     */
    private List<String[]> groups(String regex, String source)
    {
        List<String[]> out = new ArrayList<>();
        Matcher matcher = Pattern.compile(regex).matcher(source);
        while (matcher.find())
        {
            String[] groups = new String[matcher.groupCount() + 1];
            for (int i = 0; i <= matcher.groupCount(); i++)
            {
                groups[i] = matcher.group(i);
            }
            out.add(groups);
        }
        return out;
    }
}
