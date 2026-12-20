package top.lingyuzhao.tools.api.coopExecl.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 数据行。cells 为 {@code colId -> value} 映射。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public class Row {

    private String id;
    private Map<String, Object> cells = new LinkedHashMap<>();

    public Row() {}

    public Row(String id, Map<String, Object> cells) {
        this.id = id;
        if (cells != null) this.cells = new LinkedHashMap<>(cells);
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public Map<String, Object> getCells() { return cells; }
    public void setCells(Map<String, Object> cells) {
        this.cells = cells != null ? cells : new LinkedHashMap<>();
    }

    /** 读取某个单元格值 */
    public Object cell(String colId) {
        return cells.get(colId);
    }
}