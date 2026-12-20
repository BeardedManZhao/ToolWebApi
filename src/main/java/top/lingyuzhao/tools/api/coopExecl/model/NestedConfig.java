package top.lingyuzhao.tools.api.coopExecl.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 嵌套列配置。绑定父表字段值作为分组键，子表数据按 bindKey 存储。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public class NestedConfig {

    /** 子表显示名称 */
    private String name;

    /** 绑定的父表字段 ID 列表 */
    private List<String> bindFields = new ArrayList<>();

    /** 子表列定义 */
    private List<Column> columns = new ArrayList<>();

    /** 子表数据: bindKey -> rows */
    private Map<String, List<Row>> data = new LinkedHashMap<>();

    public NestedConfig() {}

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public List<String> getBindFields() { return bindFields; }
    public void setBindFields(List<String> bindFields) {
        this.bindFields = bindFields != null ? bindFields : new ArrayList<>();
    }

    public List<Column> getColumns() { return columns; }
    public void setColumns(List<Column> columns) {
        this.columns = columns != null ? columns : new ArrayList<>();
    }

    public Map<String, List<Row>> getData() { return data; }
    public void setData(Map<String, List<Row>> data) {
        this.data = data != null ? data : new LinkedHashMap<>();
    }
}