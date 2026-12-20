package top.lingyuzhao.tools.api.coopExecl.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;

/**
 * 表格数据结构 —— 对应协议中的 TableData JSON。
 * <p>包含表名、列定义以及行数据，是 HTTP 与 WebSocket 共用模型。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public class TableData {

    /** 表名 */
    private String name = "";

    /** 列定义数组 */
    private List<Column> columns = new ArrayList<>();

    /** 数据行数组 */
    private List<Row> rows = new ArrayList<>();

    public TableData() {}

    public TableData(String name, List<Column> columns, List<Row> rows) {
        this.name = name != null ? name : "";
        this.columns = columns != null ? columns : new ArrayList<>();
        this.rows = rows != null ? rows : new ArrayList<>();
    }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public List<Column> getColumns() { return columns; }
    public void setColumns(List<Column> columns) {
        this.columns = columns != null ? columns : new ArrayList<>();
    }

    public List<Row> getRows() { return rows; }
    public void setRows(List<Row> rows) {
        this.rows = rows != null ? rows : new ArrayList<>();
    }

    /** 按 ID 查找列，返回 null 表示不存在 */
    public Column findColumn(String colId) {
        if (colId == null) return null;
        for (Column c : columns) {
            if (colId.equals(c.getId())) return c;
        }
        return null;
    }

    /** 按 ID 查找行，返回 null 表示不存在 */
    public Row findRow(String rowId) {
        if (rowId == null) return null;
        for (Row r : rows) {
            if (rowId.equals(r.getId())) return r;
        }
        return null;
    }

    public int indexOfColumn(String colId) {
        for (int i = 0; i < columns.size(); i++) {
            if (colId.equals(columns.get(i).getId())) return i;
        }
        return -1;
    }

    public int indexOfRow(String rowId) {
        for (int i = 0; i < rows.size(); i++) {
            if (rowId.equals(rows.get(i).getId())) return i;
        }
        return -1;
    }

    @Override
    public String toString() {
        return "TableData{name='" + name + "', cols=" + columns.size()
                + ", rows=" + rows.size() + "}";
    }
}