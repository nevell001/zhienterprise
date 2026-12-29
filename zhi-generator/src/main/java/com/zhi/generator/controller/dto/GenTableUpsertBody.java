package com.zhi.generator.controller.dto;

import java.util.List;
import java.util.Map;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

/**
 * 修改代码生成配置的请求体（字段白名单）。
 *
 * <p>params 是树表/上级菜单等扩展配置的载体（服务层会序列化为 options），属于接口
 * 业务必需字段；pkColumn/subTable/options 等查询结果或派生字段不接收。</p>
 */
public class GenTableUpsertBody
{
    private Long tableId;
    @NotBlank(message = "表名称不能为空")
    private String tableName;
    @NotBlank(message = "表描述不能为空")
    private String tableComment;
    private String subTableName;
    private String subTableFkName;
    @NotBlank(message = "实体类名称不能为空")
    private String className;
    private String tplCategory;
    private String tplWebType;
    @NotBlank(message = "生成包路径不能为空")
    private String packageName;
    @NotBlank(message = "生成模块名不能为空")
    private String moduleName;
    @NotBlank(message = "生成业务名不能为空")
    private String businessName;
    @NotBlank(message = "生成功能名不能为空")
    private String functionName;
    @NotBlank(message = "作者不能为空")
    private String functionAuthor;
    private String genType;
    private String genPath;
    @Valid
    private List<GenTableColumnUpsertBody> columns;
    private Map<String, Object> params;
    private String treeCode;
    private String treeParentCode;
    private String treeName;
    private Long parentMenuId;
    private String parentMenuName;
    private String remark;

    public Long getTableId() { return tableId; }
    public void setTableId(Long tableId) { this.tableId = tableId; }
    public String getTableName() { return tableName; }
    public void setTableName(String tableName) { this.tableName = tableName; }
    public String getTableComment() { return tableComment; }
    public void setTableComment(String tableComment) { this.tableComment = tableComment; }
    public String getSubTableName() { return subTableName; }
    public void setSubTableName(String subTableName) { this.subTableName = subTableName; }
    public String getSubTableFkName() { return subTableFkName; }
    public void setSubTableFkName(String subTableFkName) { this.subTableFkName = subTableFkName; }
    public String getClassName() { return className; }
    public void setClassName(String className) { this.className = className; }
    public String getTplCategory() { return tplCategory; }
    public void setTplCategory(String tplCategory) { this.tplCategory = tplCategory; }
    public String getTplWebType() { return tplWebType; }
    public void setTplWebType(String tplWebType) { this.tplWebType = tplWebType; }
    public String getPackageName() { return packageName; }
    public void setPackageName(String packageName) { this.packageName = packageName; }
    public String getModuleName() { return moduleName; }
    public void setModuleName(String moduleName) { this.moduleName = moduleName; }
    public String getBusinessName() { return businessName; }
    public void setBusinessName(String businessName) { this.businessName = businessName; }
    public String getFunctionName() { return functionName; }
    public void setFunctionName(String functionName) { this.functionName = functionName; }
    public String getFunctionAuthor() { return functionAuthor; }
    public void setFunctionAuthor(String functionAuthor) { this.functionAuthor = functionAuthor; }
    public String getGenType() { return genType; }
    public void setGenType(String genType) { this.genType = genType; }
    public String getGenPath() { return genPath; }
    public void setGenPath(String genPath) { this.genPath = genPath; }
    public List<GenTableColumnUpsertBody> getColumns() { return columns; }
    public void setColumns(List<GenTableColumnUpsertBody> columns) { this.columns = columns; }
    public Map<String, Object> getParams() { return params; }
    public void setParams(Map<String, Object> params) { this.params = params; }
    public String getTreeCode() { return treeCode; }
    public void setTreeCode(String treeCode) { this.treeCode = treeCode; }
    public String getTreeParentCode() { return treeParentCode; }
    public void setTreeParentCode(String treeParentCode) { this.treeParentCode = treeParentCode; }
    public String getTreeName() { return treeName; }
    public void setTreeName(String treeName) { this.treeName = treeName; }
    public Long getParentMenuId() { return parentMenuId; }
    public void setParentMenuId(Long parentMenuId) { this.parentMenuId = parentMenuId; }
    public String getParentMenuName() { return parentMenuName; }
    public void setParentMenuName(String parentMenuName) { this.parentMenuName = parentMenuName; }
    public String getRemark() { return remark; }
    public void setRemark(String remark) { this.remark = remark; }
}
