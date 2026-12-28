package com.zhi.config;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 启动期数据库结构自检。
 *
 * <p>只校验核心表和迁移新增列，缺失时列出具体项并阻止启动；不会自动改库，
 * 升级前仍须执行 {@code sql/00_init_database.sql}。这样缺少迁移时会立即失败，
 * 而不是等到某个业务接口在运行期才返回“系统繁忙”。</p>
 */
@Component
@ConditionalOnProperty(prefix = "app.schema-check", name = "enabled", havingValue = "true", matchIfMissing = true)
public class DatabaseSchemaValidator implements InitializingBean
{
    private static final Logger log = LoggerFactory.getLogger(DatabaseSchemaValidator.class);

    static final String REQUIRED_SCHEMA_RESOURCE = "db/required-schema.txt";
    private static final String TABLE_PREFIX = "table.";
    private static final String COLUMN_PREFIX = "column.";

    private final DataSource dataSource;
    private final String manifestResource;

    @Autowired
    public DatabaseSchemaValidator(DataSource dataSource)
    {
        this(dataSource, REQUIRED_SCHEMA_RESOURCE);
    }

    DatabaseSchemaValidator(DataSource dataSource, String manifestResource)
    {
        this.dataSource = dataSource;
        this.manifestResource = manifestResource;
    }

    @Override
    public void afterPropertiesSet()
    {
        Requirements requirements;
        try
        {
            requirements = loadRequirements();
        }
        catch (IOException e)
        {
            throw new IllegalStateException("数据库结构自检失败：无法读取结构清单", e);
        }
        List<String> missing;
        try
        {
            missing = findMissing(requirements);
        }
        catch (SQLException e)
        {
            throw new IllegalStateException("数据库结构自检失败：无法读取数据库元数据", e);
        }
        if (!missing.isEmpty())
        {
            String detail = String.join(", ", missing);
            log.error("数据库结构自检失败，缺少 {} 项：{}", missing.size(), detail);
            throw new IllegalStateException(
                "数据库结构不完整，缺少：" + detail + "。请先执行 sql/00_init_database.sql 后重启");
        }
        log.info("数据库结构自检通过：{} 张核心表、{} 个迁移列",
            requirements.tables.size(), requirements.columnCount());
    }

    private List<String> findMissing(Requirements requirements) throws SQLException
    {
        List<String> missing = new ArrayList<>();
        try (Connection connection = dataSource.getConnection())
        {
            DatabaseMetaData meta = connection.getMetaData();
            String catalog = connection.getCatalog();
            Set<String> existingTables = new LinkedHashSet<>();
            for (String table : requirements.tables)
            {
                if (tableExists(meta, catalog, table))
                {
                    existingTables.add(table);
                }
                else
                {
                    missing.add("table " + table);
                }
            }
            for (Map.Entry<String, List<String>> entry : requirements.columns.entrySet())
            {
                if (!existingTables.contains(entry.getKey()))
                {
                    continue;
                }
                for (String column : entry.getValue())
                {
                    if (!columnExists(meta, catalog, entry.getKey(), column))
                    {
                        missing.add("column " + entry.getKey() + "." + column);
                    }
                }
            }
        }
        return missing;
    }

    private boolean tableExists(DatabaseMetaData meta, String catalog, String table) throws SQLException
    {
        try (ResultSet rs = meta.getTables(catalog, null, table, new String[] { "TABLE", "BASE TABLE" }))
        {
            return rs.next();
        }
    }

    private boolean columnExists(DatabaseMetaData meta, String catalog, String table, String column)
        throws SQLException
    {
        try (ResultSet rs = meta.getColumns(catalog, null, table, column))
        {
            return rs.next();
        }
    }

    private Requirements loadRequirements() throws IOException
    {
        Set<String> tables = new LinkedHashSet<>();
        Map<String, List<String>> columns = new LinkedHashMap<>();
        ClassLoader classLoader = getClass().getClassLoader();
        try (InputStream in = classLoader.getResourceAsStream(manifestResource))
        {
            if (in == null)
            {
                throw new IllegalStateException("缺少数据库结构清单：" + manifestResource);
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)))
            {
                String line;
                while ((line = reader.readLine()) != null)
                {
                    String item = line.trim();
                    if (item.isEmpty() || item.startsWith("#"))
                    {
                        continue;
                    }
                    if (item.startsWith(TABLE_PREFIX))
                    {
                        tables.add(item.substring(TABLE_PREFIX.length()));
                    }
                    else if (item.startsWith(COLUMN_PREFIX))
                    {
                        String path = item.substring(COLUMN_PREFIX.length());
                        int dot = path.indexOf('.');
                        if (dot <= 0 || dot == path.length() - 1)
                        {
                            throw new IllegalStateException("无效的数据库结构清单项：" + item);
                        }
                        String table = path.substring(0, dot);
                        String column = path.substring(dot + 1);
                        columns.computeIfAbsent(table, key -> new ArrayList<>()).add(column);
                    }
                    else
                    {
                        throw new IllegalStateException("无效的数据库结构清单项：" + item);
                    }
                }
            }
        }
        return new Requirements(tables, columns);
    }

    private static final class Requirements
    {
        final Set<String> tables;
        final Map<String, List<String>> columns;

        Requirements(Set<String> tables, Map<String, List<String>> columns)
        {
            this.tables = tables;
            this.columns = columns;
        }

        int columnCount()
        {
            int count = 0;
            for (List<String> cols : columns.values())
            {
                count += cols.size();
            }
            return count;
        }
    }
}
