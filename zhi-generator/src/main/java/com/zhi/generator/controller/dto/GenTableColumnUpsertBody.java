package com.zhi.generator.controller.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 代码生成字段配置的请求体（字段白名单）。
 *
 * <p>只保留编辑页可修改、且 GenTableColumnMapper.updateGenTableColumn 会落库的字段。</p>
 */
public class GenTableColumnUpsertBody
{
    private Long columnId;
    private String columnName;
    private String columnComment;
    private String columnType;
    private String javaType;
    @NotBlank(message = "Java属性不能为空")
    private String javaField;
    private String isPk;
    private String isIncrement;
    private String isRequired;
    private String isInsert;
    private String isEdit;
    private String isList;
    private String isQuery;
    private String queryType;
    private String htmlType;
    private String dictType;
    private Integer sort;

    public Long getColumnId() { return columnId; }
    public void setColumnId(Long columnId) { this.columnId = columnId; }
    public String getColumnName() { return columnName; }
    public void setColumnName(String columnName) { this.columnName = columnName; }
    public String getColumnComment() { return columnComment; }
    public void setColumnComment(String columnComment) { this.columnComment = columnComment; }
    public String getColumnType() { return columnType; }
    public void setColumnType(String columnType) { this.columnType = columnType; }
    public String getJavaType() { return javaType; }
    public void setJavaType(String javaType) { this.javaType = javaType; }
    public String getJavaField() { return javaField; }
    public void setJavaField(String javaField) { this.javaField = javaField; }
    public String getIsPk() { return isPk; }
    public void setIsPk(String isPk) { this.isPk = isPk; }
    public String getIsIncrement() { return isIncrement; }
    public void setIsIncrement(String isIncrement) { this.isIncrement = isIncrement; }
    public String getIsRequired() { return isRequired; }
    public void setIsRequired(String isRequired) { this.isRequired = isRequired; }
    public String getIsInsert() { return isInsert; }
    public void setIsInsert(String isInsert) { this.isInsert = isInsert; }
    public String getIsEdit() { return isEdit; }
    public void setIsEdit(String isEdit) { this.isEdit = isEdit; }
    public String getIsList() { return isList; }
    public void setIsList(String isList) { this.isList = isList; }
    public String getIsQuery() { return isQuery; }
    public void setIsQuery(String isQuery) { this.isQuery = isQuery; }
    public String getQueryType() { return queryType; }
    public void setQueryType(String queryType) { this.queryType = queryType; }
    public String getHtmlType() { return htmlType; }
    public void setHtmlType(String htmlType) { this.htmlType = htmlType; }
    public String getDictType() { return dictType; }
    public void setDictType(String dictType) { this.dictType = dictType; }
    public Integer getSort() { return sort; }
    public void setSort(Integer sort) { this.sort = sort; }
}
