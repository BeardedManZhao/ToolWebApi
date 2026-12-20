package top.lingyuzhao.tools.api.coopExecl.event;

import top.lingyuzhao.tools.api.coopExecl.model.TableData;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 所有事件 POJO 的集中定义。全部为不可变对象。
 */
public final class Events {

    private Events() {}

    /** 表格全量数据加载完成 */
    public static final class TableLoadedEvent {
        public final TableData data;
        public final boolean fromRefresh; // true 表示由 refresh-v3 触发
        public TableLoadedEvent(TableData data, boolean fromRefresh) {
            this.data = data;
            this.fromRefresh = fromRefresh;
        }
    }

    /** 单元格更新 */
    public static final class CellSetEvent {
        public final int level;
        public final String rowId;
        public final String colId;
        public final Object value;
        public final String parentColId;
        public final String bindKey;
        public final String by;
        public CellSetEvent(int level, String rowId, String colId, Object value,
                            String parentColId, String bindKey, String by) {
            this.level = level;
            this.rowId = rowId;
            this.colId = colId;
            this.value = value;
            this.parentColId = parentColId;
            this.bindKey = bindKey;
            this.by = by;
        }
        public boolean isNested() { return level == 1; }
    }

    /** 行新增 */
    public static final class RowAddEvent {
        public final int level;
        public final String rowId;
        public final Map<String, Object> cells;
        public final String parentColId;
        public final String bindKey;
        public final String by;
        public RowAddEvent(int level, String rowId, Map<String, Object> cells,
                           String parentColId, String bindKey, String by) {
            this.level = level;
            this.rowId = rowId;
            this.cells = cells != null ? cells : Collections.emptyMap();
            this.parentColId = parentColId;
            this.bindKey = bindKey;
            this.by = by;
        }
    }

    /** 行删除 */
    public static final class RowDelEvent {
        public final int level;
        public final String rowId;
        public final String parentColId;
        public final String bindKey;
        public final String by;
        public RowDelEvent(int level, String rowId, String parentColId, String bindKey, String by) {
            this.level = level;
            this.rowId = rowId;
            this.parentColId = parentColId;
            this.bindKey = bindKey;
            this.by = by;
        }
    }

    /** 列新增 */
    public static final class ColAddEvent {
        public final int level;
        public final String colId;
        public final String name;
        public final String colType;
        public final Integer toIndex;
        public final String parentColId;
        public final String by;
        public ColAddEvent(int level, String colId, String name, String colType,
                           Integer toIndex, String parentColId, String by) {
            this.level = level;
            this.colId = colId;
            this.name = name;
            this.colType = colType;
            this.toIndex = toIndex;
            this.parentColId = parentColId;
            this.by = by;
        }
    }

    /** 列移动 */
    public static final class ColMoveEvent {
        public final String colId;
        public final int toIndex;
        public final String by;
        public ColMoveEvent(String colId, int toIndex, String by) {
            this.colId = colId;
            this.toIndex = toIndex;
            this.by = by;
        }
    }

    /** 表名修改 */
    public static final class RenameEvent {
        public final String name;
        public final String by;
        public RenameEvent(String name, String by) {
            this.name = name;
            this.by = by;
        }
    }

    /** 枚举选项更新 */
    public static final class EnumOptionsEvent {
        public final int level;
        public final String colId;
        public final String parentColId;
        public final List<String> enumOptions;
        public final String by;
        public EnumOptionsEvent(int level, String colId, String parentColId,
                                List<String> enumOptions, String by) {
            this.level = level;
            this.colId = colId;
            this.parentColId = parentColId;
            this.enumOptions = enumOptions != null ? enumOptions : Collections.emptyList();
            this.by = by;
        }
    }

    /** 在线用户列表 */
    public static final class PresenceEvent {
        public final List<UserInfo> users;
        public PresenceEvent(List<UserInfo> users) {
            this.users = users != null ? users : Collections.emptyList();
        }
    }

    /** 用户信息 */
    public static final class UserInfo {
        public final String name;
        public final String sessionId;
        public UserInfo(String name, String sessionId) {
            this.name = name;
            this.sessionId = sessionId;
        }
    }

    /** 光标激活通知 */
    public static final class ActivateEvent {
        public final String userName;
        public final int level;
        public final String rowId;
        public final String colId;
        public final String parentColId;
        public final String bindKey;
        public ActivateEvent(String userName, int level, String rowId, String colId,
                             String parentColId, String bindKey) {
            this.userName = userName;
            this.level = level;
            this.rowId = rowId;
            this.colId = colId;
            this.parentColId = parentColId;
            this.bindKey = bindKey;
        }
    }

    /** 服务端错误 */
    public static final class ErrorEvent {
        public final String msg;
        public final String code;
        public ErrorEvent(String msg, String code) {
            this.msg = msg;
            this.code = code;
        }
        @Override public String toString() {
            return "ErrorEvent{code='" + code + "', msg='" + msg + "'}";
        }
    }

    /** 连接状态变化 */
    public static final class ConnectionEvent {
        public final Status status;
        public final String detail;
        public ConnectionEvent(Status status, String detail) {
            this.status = status;
            this.detail = detail;
        }
        public enum Status { CONNECTED, DISCONNECTED, RECONNECTING, RECONNECTED }
    }
}