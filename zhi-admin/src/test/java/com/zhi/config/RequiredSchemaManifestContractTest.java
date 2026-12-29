package com.zhi.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 启动期结构清单与 {@code sql/00_init_database.sql} 的对账契约。
 *
 * <p>{@link DatabaseSchemaValidator} 在启动时按 {@code db/required-schema.txt} 检查库结构，
 * 而那份清单是手工维护的副本 —— 加了一张表或一个迁移列却忘了同步清单，自检就会「带着缺项通过」；
 * 反过来，清单里写了脚本根本不创建的项，会让所有存量库在下次升级时集体启动失败。
 * 两种漂移都不会有任何测试报警，只能在生产暴露。</p>
 *
 * <p>本测试把两份真相钉在一起：清单必须与脚本创建的表集合完全一致，且清单里的每一列
 * 都能在脚本中找到（建表时内联定义，或由 {@code ALTER TABLE ... ADD COLUMN} 补上）。
 * 放在 {@code mvn verify} 里，GitHub Actions 与 Gitee Go 两侧同口径生效。</p>
 */
class RequiredSchemaManifestContractTest
{
    private static final Path SQL = Path.of("..", "sql", "00_init_database.sql");
    private static final Path MANIFEST = Path.of("src", "main", "resources",
        DatabaseSchemaValidator.REQUIRED_SCHEMA_RESOURCE);

    /** CREATE TABLE 语句块：表名 + 括号内的列定义 */
    private static final Pattern CREATE_TABLE = Pattern.compile(
        "CREATE\\s+TABLE\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?`?(\\w+)`?\\s*\\((.*?)\\)\\s*(?:ENGINE|DEFAULT\\s+CHAR)",
        Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    /** 建表块里的列定义行（排除 KEY / PRIMARY / CONSTRAINT 等） */
    private static final Pattern COLUMN_DEFINITION = Pattern.compile("^\\s*`?(\\w+)`?\\s+\\w", Pattern.CASE_INSENSITIVE);

    private static final Pattern NON_COLUMN_LINE = Pattern.compile(
        "^\\s*(PRIMARY|UNIQUE|KEY|INDEX|CONSTRAINT|FOREIGN|CHECK|FULLTEXT|SPATIAL)\\b", Pattern.CASE_INSENSITIVE);

    /** 迁移用的加列语句：ALTER TABLE `t` ... ADD COLUMN `c` ...（脚本里以字符串形式包在 PREPARE 中） */
    private static final Pattern ALTER_TABLE = Pattern.compile(
        "ALTER\\s+TABLE\\s+`?(\\w+)`?([\\s\\S]{0,4000}?)(?:'\\s*,|'\\s*\\)|;)", Pattern.CASE_INSENSITIVE);

    private static final Pattern ADD_COLUMN = Pattern.compile(
        "ADD\\s+COLUMN\\s+`?(\\w+)`?", Pattern.CASE_INSENSITIVE);

    @Test
    @DisplayName("清单里的表集合必须与脚本创建的表集合完全一致")
    void manifestTablesMatchSqlCreateTables() throws IOException
    {
        Set<String> manifestTables = manifestTables();
        Set<String> sqlTables = sqlTables();

        assertFalse(sqlTables.isEmpty(), "未能从 sql/00_init_database.sql 解析出任何建表语句");
        assertFalse(manifestTables.isEmpty(), "结构清单为空，启动自检等于没有生效");

        List<String> missingInManifest = new ArrayList<>();
        for (String table : sqlTables)
        {
            if (!containsIgnoreCase(manifestTables, table))
            {
                missingInManifest.add(table);
            }
        }
        List<String> missingInSql = new ArrayList<>();
        for (String table : manifestTables)
        {
            if (!containsIgnoreCase(sqlTables, table))
            {
                missingInSql.add(table);
            }
        }

        assertTrue(missingInManifest.isEmpty(),
            "以下表会被脚本创建，但不在 db/required-schema.txt 中，启动自检漏保护：" + missingInManifest);
        assertTrue(missingInSql.isEmpty(),
            "以下表写在清单里，但脚本并不会创建，存量库升级后会集体启动失败：" + missingInSql);
    }

    @Test
    @DisplayName("清单里的每个列都能在脚本中找到")
    void manifestColumnsExistInSql() throws IOException
    {
        Set<String> sqlTables = sqlTables();
        List<String> unresolved = new ArrayList<>();

        for (String line : manifestLines())
        {
            if (!line.startsWith("column."))
            {
                continue;
            }
            String path = line.substring("column.".length());
            int dot = path.indexOf('.');
            String table = path.substring(0, dot);
            String column = path.substring(dot + 1);

            boolean defined = definedByCreateTable(sqlTables, table, column)
                || addedByAlter(columnOccurrences(table), column);
            if (!defined)
            {
                unresolved.add(table + "." + column);
            }
        }

        assertTrue(unresolved.isEmpty(),
            "以下清单列在 sql/00_init_database.sql 中既不是建表列、也没有 ADD COLUMN：" + unresolved);
    }

    @Test
    @DisplayName("清单条目格式合法（只允许 table.<表> 与 column.<表>.<列>）")
    void manifestEntriesAreWellFormed() throws IOException
    {
        for (String line : manifestLines())
        {
            boolean tableEntry = line.startsWith("table.") && line.substring(6).matches("\\w+");
            boolean columnEntry = line.startsWith("column.") && line.substring(7).matches("\\w+\\.\\w+");
            assertTrue(tableEntry || columnEntry, "非法的清单项：" + line);
        }
    }

    private List<String> manifestLines() throws IOException
    {
        List<String> lines = new ArrayList<>();
        for (String raw : Files.readAllLines(MANIFEST))
        {
            String item = raw.trim();
            if (!item.isEmpty() && !item.startsWith("#"))
            {
                lines.add(item);
            }
        }
        return lines;
    }

    private Set<String> manifestTables() throws IOException
    {
        Set<String> tables = new LinkedHashSet<>();
        for (String line : manifestLines())
        {
            if (line.startsWith("table."))
            {
                tables.add(line.substring("table.".length()));
            }
        }
        return tables;
    }

    private String sql() throws IOException
    {
        return Files.readString(SQL);
    }

    private Set<String> sqlTables() throws IOException
    {
        Set<String> tables = new LinkedHashSet<>();
        Matcher matcher = CREATE_TABLE.matcher(sql());
        while (matcher.find())
        {
            tables.add(matcher.group(1));
        }
        return tables;
    }

    /** 该表的建块里是否直接定义了这一列 */
    private boolean definedByCreateTable(Set<String> sqlTables, String table, String column) throws IOException
    {
        Matcher matcher = CREATE_TABLE.matcher(sql());
        while (matcher.find())
        {
            if (!matcher.group(1).equalsIgnoreCase(table))
            {
                continue;
            }
            for (String definition : matcher.group(2).split("\\R"))
            {
                if (NON_COLUMN_LINE.matcher(definition).find())
                {
                    continue;
                }
                Matcher columnMatcher = COLUMN_DEFINITION.matcher(definition.trim());
                if (columnMatcher.find() && columnMatcher.group(1).equalsIgnoreCase(column))
                {
                    return true;
                }
            }
        }
        return false;
    }

    /** 脚本里针对该表的所有 ADD COLUMN 名称 */
    private Set<String> columnOccurrences(String table) throws IOException
    {
        Set<String> columns = new LinkedHashSet<>();
        Matcher alter = ALTER_TABLE.matcher(sql());
        while (alter.find())
        {
            if (!alter.group(1).equalsIgnoreCase(table))
            {
                continue;
            }
            Matcher add = ADD_COLUMN.matcher(alter.group(2));
            while (add.find())
            {
                columns.add(add.group(1));
            }
        }
        return columns;
    }

    private boolean addedByAlter(Set<String> alteredColumns, String column)
    {
        return containsIgnoreCase(alteredColumns, column);
    }

    private boolean containsIgnoreCase(Set<String> values, String candidate)
    {
        for (String value : values)
        {
            if (value.equalsIgnoreCase(candidate))
            {
                return true;
            }
        }
        return false;
    }
}
