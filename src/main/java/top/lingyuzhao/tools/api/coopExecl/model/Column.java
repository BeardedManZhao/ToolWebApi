package top.lingyuzhao.tools.api.coopExecl.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;

/**
 * 列定义。
 * <p>type 取值: {@code text | number | date | link | image | enum | label}
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public class Column {

    /** 列唯一 ID */
    private String id;

    /** 列标题 */
    private String name;

    /** 列类型 */
    private String type = "text";

    /** 嵌套配置，null 表示普通列 */
    private NestedConfig nested;

    /** 枚举选项，仅 type=enum 有效 */
    private List<String> enumOptions;

    public Column() {}

    public Column(String id, String name, String type) {
        this.id = id;
        this.name = name;
        this.type = type;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public NestedConfig getNested() { return nested; }
    public void setNested(NestedConfig nested) { this.nested = nested; }

    public List<String> getEnumOptions() { return enumOptions; }
    public void setEnumOptions(List<String> enumOptions) {
        this.enumOptions = enumOptions != null ? enumOptions : new ArrayList<>();
    }

    /** 是否为嵌套列 */
    public boolean isNested() { return nested != null; }
}