package top.lingyuzhao.tools.api.coopExecl;

import top.lingyuzhao.tools.api.coopExecl.model.Column;
import top.lingyuzhao.tools.api.coopExecl.model.NestedConfig;
import top.lingyuzhao.tools.api.coopExecl.model.Row;
import top.lingyuzhao.tools.api.coopExecl.model.TableData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * 客户端本地状态，负责按服务端广播增量更新 TableData。
 *
 * <p><b>线程安全</b>：所有读写使用 ReadWriteLock。
 * <p><b>约定</b>：{@link #get()} 返回内部对象引用，调用方不得直接修改。
 */
public class TableState {

    private final ReadWriteLock lock = new ReentrantReadWriteLock();
    private volatile TableData data = new TableData();

    // ---------- 读 ----------

    public TableData get() {
        lock.readLock().lock();
        try { return data; }
        finally { lock.readLock().unlock(); }
    }

    // ---------- 写 ----------

    /** 全量替换（init-v3 / refresh-v3 后调用） */
    public void replace(TableData newData) {
        lock.writeLock().lock();
        try {
            this.data = newData != null ? newData : new TableData();
        } finally { lock.writeLock().unlock(); }
    }

    /** 应用 cellSet 增量 */
    public void applyCellSet(int level, String rowId, String colId, Object value,
                             String parentColId, String bindKey) {
        lock.writeLock().lock();
        try {
            Row row = locateRow(level, rowId, parentColId, bindKey);
            if (row != null) row.getCells().put(colId, value);
        } finally { lock.writeLock().unlock(); }
    }

    /** 应用 rowAdd 增量 */
    public void applyRowAdd(int level, String rowId, Map<String, Object> cells,
                            String parentColId, String bindKey) {
        lock.writeLock().lock();
        try {
            Row row = new Row();
            row.setId(rowId);
            if (cells != null) row.setCells(new LinkedHashMap<>(cells));

            if (level == 0) {
                data.getRows().add(row);
            } else {
                List<Row> list = locateNestedRows(parentColId, bindKey, true);
                if (list != null) list.add(row);
            }
        } finally { lock.writeLock().unlock(); }
    }

    /** 应用 rowDel 增量 */
    public void applyRowDel(int level, String rowId, String parentColId, String bindKey) {
        lock.writeLock().lock();
        try {
            if (level == 0) {
                data.getRows().removeIf(r -> rowId.equals(r.getId()));
            } else {
                List<Row> list = locateNestedRows(parentColId, bindKey, false);
                if (list != null) list.removeIf(r -> rowId.equals(r.getId()));
            }
        } finally { lock.writeLock().unlock(); }
    }

    /** 应用 colAdd 增量 */
    public void applyColAdd(int level, String colId, String name, String colType,
                            Integer toIndex, String parentColId) {
        lock.writeLock().lock();
        try {
            Column col = new Column(colId, name, colType);
            if (level == 0) {
                List<Column> cols = data.getColumns();
                int idx = toIndex != null && toIndex >= 0 && toIndex <= cols.size()
                        ? toIndex : cols.size();
                cols.add(idx, col);
            } else {
                Column parent = data.findColumn(parentColId);
                if (parent != null && parent.getNested() != null) {
                    List<Column> cols = parent.getNested().getColumns();
                    int idx = toIndex != null && toIndex >= 0 && toIndex <= cols.size()
                            ? toIndex : cols.size();
                    cols.add(idx, col);
                }
            }
        } finally { lock.writeLock().unlock(); }
    }

    /** 应用 colMove 增量 */
    public void applyColMove(String colId, int toIndex) {
        lock.writeLock().lock();
        try {
            List<Column> cols = data.getColumns();
            int from = -1;
            for (int i = 0; i < cols.size(); i++) {
                if (colId.equals(cols.get(i).getId())) { from = i; break; }
            }
            if (from < 0) return;
            Column col = cols.remove(from);
            int idx = Math.max(0, Math.min(toIndex, cols.size()));
            cols.add(idx, col);
        } finally { lock.writeLock().unlock(); }
    }

    /** 应用 rename 增量 */
    public void applyRename(String newName) {
        lock.writeLock().lock();
        try {
            data.setName(newName);
        } finally { lock.writeLock().unlock(); }
    }

    /** 应用 colSetEnumOptions 增量 */
    public void applyEnumOptions(int level, String colId, String parentColId, List<String> options) {
        lock.writeLock().lock();
        try {
            if (level == 0) {
                Column col = data.findColumn(colId);
                if (col != null) col.setEnumOptions(new ArrayList<>(options));
            } else {
                Column parent = data.findColumn(parentColId);
                if (parent != null && parent.getNested() != null) {
                    for (Column c : parent.getNested().getColumns()) {
                        if (colId.equals(c.getId())) {
                            c.setEnumOptions(new ArrayList<>(options));
                            break;
                        }
                    }
                }
            }
        } finally { lock.writeLock().unlock(); }
    }

    // ---------- 内部辅助 ----------

    private Row locateRow(int level, String rowId, String parentColId, String bindKey) {
        if (level == 0) return data.findRow(rowId);
        List<Row> list = locateNestedRows(parentColId, bindKey, false);
        if (list != null) {
            for (Row r : list) {
                if (rowId.equals(r.getId())) return r;
            }
        }
        return null;
    }

    private List<Row> locateNestedRows(String parentColId, String bindKey, boolean create) {
        if (parentColId == null || bindKey == null) return null;
        Column parent = data.findColumn(parentColId);
        if (parent == null || parent.getNested() == null) return null;
        NestedConfig nested = parent.getNested();
        List<Row> rows = nested.getData().get(bindKey);
        if (rows == null && create) {
            rows = new ArrayList<>();
            nested.getData().put(bindKey, rows);
        }
        return rows;
    }
}