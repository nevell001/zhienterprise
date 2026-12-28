package com.zhi.config;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 启动期 schema 自检：缺表/缺迁移列时必须给出具体缺失项并阻止启动。
 */
@ExtendWith(MockitoExtension.class)
class DatabaseSchemaValidatorTest
{
    @Mock
    private DataSource dataSource;

    @Mock
    private Connection connection;

    @Mock
    private DatabaseMetaData meta;

    private Set<String> allTables;
    private Set<String> allColumns;

    @BeforeEach
    void setUp() throws Exception
    {
        allTables = new HashSet<>();
        allColumns = new HashSet<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
            getClass().getClassLoader().getResourceAsStream("db/required-schema.txt"), StandardCharsets.UTF_8)))
        {
            String line;
            while ((line = reader.readLine()) != null)
            {
                String item = line.trim();
                if (item.startsWith("table."))
                {
                    allTables.add(item.substring("table.".length()));
                }
                else if (item.startsWith("column."))
                {
                    allColumns.add(item.substring("column.".length()));
                }
            }
        }
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getCatalog()).thenReturn("test_db");
        when(connection.getMetaData()).thenReturn(meta);
    }

    private void stubSchema(Set<String> tables, Set<String> columns) throws Exception
    {
        when(meta.getTables(any(), any(), anyString(), any(String[].class))).thenAnswer(invocation -> {
            String table = invocation.getArgument(2);
            ResultSet rs = mock(ResultSet.class);
            when(rs.next()).thenReturn(tables.contains(table));
            return rs;
        });
        when(meta.getColumns(any(), any(), anyString(), anyString())).thenAnswer(invocation -> {
            String table = invocation.getArgument(2);
            String column = invocation.getArgument(3);
            ResultSet rs = mock(ResultSet.class);
            when(rs.next()).thenReturn(columns.contains(table + "." + column));
            return rs;
        });
    }

    @Test
    @DisplayName("核心表和迁移列齐全时通过")
    void passesWhenSchemaIsComplete() throws Exception
    {
        stubSchema(allTables, allColumns);

        assertDoesNotThrow(() -> new DatabaseSchemaValidator(dataSource).afterPropertiesSet());
    }

    @Test
    @DisplayName("缺少表时明确指出表名并阻止启动")
    void failsWithMissingTable() throws Exception
    {
        Set<String> tables = new HashSet<>(allTables);
        tables.remove("zhi_article_revision");
        stubSchema(tables, allColumns);

        IllegalStateException error = assertThrows(IllegalStateException.class,
            () -> new DatabaseSchemaValidator(dataSource).afterPropertiesSet());
        assertTrue(error.getMessage().contains("table zhi_article_revision"), error.getMessage());
        assertTrue(error.getMessage().contains("sql/00_init_database.sql"), error.getMessage());
    }

    @Test
    @DisplayName("缺少迁移新增列时明确指出 table.column 并阻止启动")
    void failsWithMissingMigrationColumn() throws Exception
    {
        Set<String> columns = new HashSet<>(allColumns);
        columns.remove("zhi_article_revision.tag_ids");
        stubSchema(allTables, columns);

        IllegalStateException error = assertThrows(IllegalStateException.class,
            () -> new DatabaseSchemaValidator(dataSource).afterPropertiesSet());
        assertTrue(error.getMessage().contains("column zhi_article_revision.tag_ids"), error.getMessage());
        assertTrue(error.getMessage().contains("sql/00_init_database.sql"), error.getMessage());
    }
}
