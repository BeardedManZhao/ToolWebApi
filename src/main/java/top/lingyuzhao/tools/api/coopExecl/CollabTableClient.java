package top.lingyuzhao.tools.api.coopExecl;

import top.lingyuzhao.tools.api.coopExecl.event.CollabTableEventListener;
import top.lingyuzhao.tools.api.coopExecl.event.Events;
import top.lingyuzhao.tools.api.coopExecl.utils.JsonUtil;
import top.lingyuzhao.tools.api.coopExecl.http.HttpApiClient;
import top.lingyuzhao.tools.api.coopExecl.model.TableData;
import top.lingyuzhao.tools.api.coopExecl.ws.WebSocketClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

/**
 * CollabTable 客户端门面。
 *
 * <p><b>典型用法</b>:
 * <pre>{@code
 * CollabTableClient client = CollabTableClient.builder()
 *         .serverUrl("http://localhost:8080")
 *         .tableId("my-project")
 *         .userName("Alice")
 *         .addListener(new CollabTableEventListener() {
 *             @Override public void onTableLoaded(TableLoadedEvent e) {
 *                 // 渲染 e.data
 *             }
 *             @Override public void onCellSet(CellSetEvent e) {
 *                 // 应用单元格更新
 *             }
 *         })
 *         .build();
 *
 * client.connect();
 *
 * client.setCell("r_001", "col_name", "新值");
 * client.addRow("r_new", Map.of("col_name", "张三"));
 * client.nested("col_orders", "ORD001").addRow("nr_001", Map.of(...));
 * }</pre>
 *
 * <p><b>线程安全</b>：所有公开方法可跨线程调用。
 */
public class CollabTableClient implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(CollabTableClient.class);

    private final String tableId;
    private final String userName;
    private final String serverUrl;

    private final HttpApiClient http;
    private final HttpClient httpClient;
    private final WebSocketClient ws;
    private final TableState state = new TableState();

    private final List<CollabTableEventListener> listeners = new CopyOnWriteArrayList<>();

    /** 用于串行化 HTTP 数据拉取，避免并发刷新竞争 */
    private final ExecutorService dataExecutor =
            Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "collabtable-data");
                t.setDaemon(true);
                return t;
            });

    private volatile boolean started = false;
    private volatile String currentUser;

    private CollabTableClient(Builder b) {
        if (b.serverUrl.endsWith("/")) {
            b.serverUrl = b.serverUrl.substring(0, b.serverUrl.length() - 1);
        }
        this.serverUrl = b.serverUrl;
        this.tableId = b.tableId;
        this.userName = b.userName;
        this.listeners.addAll(b.listeners);

        this.http = new HttpApiClient(b.serverUrl);
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(10))
                .build();

        String wsUrl = toWsUrl(b.serverUrl) + "/ws/table/v3";
        log.info("load: " + wsUrl);
        this.ws = new WebSocketClient(wsUrl, httpClient, new WsHandlerImpl());
    }

    // ---------- 生命周期 ----------

    /** 建立 WebSocket 连接（异步）。收到 init-v3 后自动拉取数据并触发 onTableLoaded。 */
    public void connect() {
        if (started) {
            log.warn("Client already started");
            return;
        }
        started = true;
        ws.connect();
    }

    /** 关闭客户端，释放所有资源。 */
    @Override
    public void close() {
        ws.close();
        dataExecutor.shutdownNow();
    }

    public boolean isConnected() {
        return ws.isConnected();
    }

    public String getTableId() { return tableId; }
    public String getUserName() { return userName; }
    public String getCurrentUser() { return currentUser; }

    /** 获取当前本地状态（只读，不要修改） */
    public TableData getTableData() { return state.get(); }

    public void addListener(CollabTableEventListener listener) {
        if (listener != null) listeners.add(listener);
    }

    public void removeListener(CollabTableEventListener listener) {
        listeners.remove(listener);
    }

    // ---------- 主表操作 ----------

    /** 设置主表单元格值 */
    public boolean setCell(String rowId, String colId, Object value) {
        Map<String, Object> msg = baseOp("cellSet");
        msg.put("level", 0);
        msg.put("rowId", rowId);
        msg.put("colId", colId);
        msg.put("value", value);
        return ws.send(JsonUtil.toJson(msg));
    }

    /** 添加主表行 */
    public boolean addRow(String rowId, Map<String, Object> cells) {
        Map<String, Object> msg = baseOp("rowAdd");
        msg.put("level", 0);
        msg.put("rowId", rowId);
        msg.put("cells", cells != null ? cells : Collections.emptyMap());
        return ws.send(JsonUtil.toJson(msg));
    }

    /** 删除主表行 */
    public boolean removeRow(String rowId) {
        Map<String, Object> msg = baseOp("rowDel");
        msg.put("level", 0);
        msg.put("rowId", rowId);
        return ws.send(JsonUtil.toJson(msg));
    }

    /** 添加主表列 */
    public boolean addColumn(String colId, String name, String colType, Integer toIndex) {
        Map<String, Object> msg = baseOp("colAdd");
        msg.put("level", 0);
        msg.put("colId", colId);
        msg.put("name", name);
        msg.put("colType", colType != null ? colType : "text");
        if (toIndex != null) msg.put("toIndex", toIndex);
        return ws.send(JsonUtil.toJson(msg));
    }

    public boolean addColumn(String colId, String name, String colType) {
        return addColumn(colId, name, colType, null);
    }

    /** 移动主表列（拖拽排序） */
    public boolean moveColumn(String colId, int toIndex) {
        Map<String, Object> msg = baseOp("colMove");
        msg.put("colId", colId);
        msg.put("toIndex", toIndex);
        return ws.send(JsonUtil.toJson(msg));
    }

    /** 重命名表 */
    public boolean rename(String newName) {
        Map<String, Object> msg = baseOp("rename");
        msg.put("name", newName);
        return ws.send(JsonUtil.toJson(msg));
    }

    /** 更新主表枚举列的选项 */
    public boolean setEnumOptions(String colId, List<String> options) {
        Map<String, Object> msg = new HashMap<>();
        msg.put("type", "colSetEnumOptions");
        msg.put("level", 0);
        msg.put("colId", colId);
        msg.put("enumOptions", options);
        return ws.send(JsonUtil.toJson(msg));
    }

    /** 通知其他用户正在编辑某个单元格（防抖由用户负责） */
    public boolean activate(String rowId, String colId) {
        Map<String, Object> msg = new HashMap<>();
        msg.put("type", "activate");
        msg.put("level", 0);
        msg.put("rowId", rowId);
        msg.put("colId", colId);
        return ws.send(JsonUtil.toJson(msg));
    }

    // ---------- 结构变更操作（触发 refresh-v3） ----------

    /** 删除主表列 */
    public boolean deleteColumn(String colId) {
        return deleteColumn(0, colId, null);
    }

    /** 重命名主表列 */
    public boolean renameColumn(String colId, String newName) {
        Map<String, Object> msg = new HashMap<>();
        msg.put("type", "colRename");
        msg.put("t", "colRename");
        msg.put("level", 0);
        msg.put("colId", colId);
        msg.put("name", newName);
        return ws.send(JsonUtil.toJson(msg));
    }

    /** 修改主表列类型 */
    public boolean setColumnType(String colId, String colType) {
        Map<String, Object> msg = new HashMap<>();
        msg.put("type", "colSetType");
        msg.put("t", "colSetType");
        msg.put("level", 0);
        msg.put("colId", colId);
        msg.put("colType", colType);
        return ws.send(JsonUtil.toJson(msg));
    }

    /**
     * 全量替换表格数据。
     * <p>先通过 HTTP POST 写入，再通过 WS 通知其他客户端刷新。
     * 适合大数据量导入场景（避免 WebSocket 大帧导致断连）。
     */
    public void replaceTable(TableData newData) {
        dataExecutor.submit(() -> {
            try {
                http.replaceTable(tableId, newData);
                // 通知其他客户端刷新
                ws.send("{\"type\":\"replaceTable-v3\"}");
                // 本地也主动更新（服务端也会广播 refresh-v3）
                state.replace(newData);
                fire(l -> l.onTableLoaded(new Events.TableLoadedEvent(newData, true)));
            } catch (Exception e) {
                log.error("replaceTable failed", e);
                fire(l -> l.onException(e));
            }
        });
    }

    /** 生成只读展示页 */
    public CompletableFuture<HttpApiClient.ShowcaseResult> createShowcase() {
        return CompletableFuture.supplyAsync(() -> http.createShowcase(tableId), dataExecutor);
    }

    /** 手动重新拉取全量数据 */
    public CompletableFuture<Void> refresh() {
        return CompletableFuture.runAsync(() -> fetchAndApply(false), dataExecutor);
    }

    // ---------- 嵌套子表 ----------

    /**
     * 返回嵌套子表助手，复用所有子表操作。
     * @param parentColId 父表中嵌套列的 ID
     * @param bindKey     子表分组键（绑定字段值）
     */
    public NestedTable nested(String parentColId, String bindKey) {
        return new NestedTable(parentColId, bindKey);
    }

    /**
     * 嵌套子表操作助手。
     */
    public class NestedTable {
        private final String parentColId;
        private final String bindKey;

        NestedTable(String parentColId, String bindKey) {
            this.parentColId = parentColId;
            this.bindKey = bindKey;
        }

        public boolean setCell(String rowId, String colId, Object value) {
            Map<String, Object> msg = baseOp("cellSet");
            msg.put("level", 1);
            msg.put("rowId", rowId);
            msg.put("colId", colId);
            msg.put("value", value);
            msg.put("parentColId", parentColId);
            msg.put("bindKey", bindKey);
            return ws.send(JsonUtil.toJson(msg));
        }

        public boolean addRow(String rowId, Map<String, Object> cells) {
            Map<String, Object> msg = baseOp("rowAdd");
            msg.put("level", 1);
            msg.put("rowId", rowId);
            msg.put("cells", cells != null ? cells : Collections.emptyMap());
            msg.put("parentColId", parentColId);
            msg.put("bindKey", bindKey);
            return ws.send(JsonUtil.toJson(msg));
        }

        public boolean removeRow(String rowId) {
            Map<String, Object> msg = baseOp("rowDel");
            msg.put("level", 1);
            msg.put("rowId", rowId);
            msg.put("parentColId", parentColId);
            msg.put("bindKey", bindKey);
            return ws.send(JsonUtil.toJson(msg));
        }

        public boolean addColumn(String colId, String name, String colType, Integer toIndex) {
            Map<String, Object> msg = baseOp("colAdd");
            msg.put("level", 1);
            msg.put("colId", colId);
            msg.put("name", name);
            msg.put("colType", colType != null ? colType : "text");
            if (toIndex != null) msg.put("toIndex", toIndex);
            msg.put("parentColId", parentColId);
            return ws.send(JsonUtil.toJson(msg));
        }

        public boolean addColumn(String colId, String name, String colType) {
            return addColumn(colId, name, colType, null);
        }

        public boolean setEnumOptions(String colId, List<String> options) {
            Map<String, Object> msg = new HashMap<>();
            msg.put("type", "colSetEnumOptions");
            msg.put("level", 1);
            msg.put("colId", colId);
            msg.put("enumOptions", options);
            msg.put("parentColId", parentColId);
            return ws.send(JsonUtil.toJson(msg));
        }

        public boolean activate(String rowId, String colId) {
            Map<String, Object> msg = new HashMap<>();
            msg.put("type", "activate");
            msg.put("level", 1);
            msg.put("rowId", rowId);
            msg.put("colId", colId);
            msg.put("parentColId", parentColId);
            msg.put("bindKey", bindKey);
            return ws.send(JsonUtil.toJson(msg));
        }

        public boolean deleteColumn(String colId) {
            return CollabTableClient.this.deleteColumn(1, colId, parentColId);
        }

        public boolean renameColumn(String colId, String newName) {
            Map<String, Object> msg = new HashMap<>();
            msg.put("type", "colRename");
            msg.put("t", "colRename");
            msg.put("level", 1);
            msg.put("colId", colId);
            msg.put("name", newName);
            msg.put("parentColId", parentColId);
            return ws.send(JsonUtil.toJson(msg));
        }

        public boolean setColumnType(String colId, String colType) {
            Map<String, Object> msg = new HashMap<>();
            msg.put("type", "colSetType");
            msg.put("t", "colSetType");
            msg.put("level", 1);
            msg.put("colId", colId);
            msg.put("colType", colType);
            msg.put("parentColId", parentColId);
            return ws.send(JsonUtil.toJson(msg));
        }
    }

    private boolean deleteColumn(int level, String colId, String parentColId) {
        Map<String, Object> msg = new HashMap<>();
        msg.put("type", "colDel");
        msg.put("t", "colDel");
        msg.put("level", level);
        msg.put("colId", colId);
        if (parentColId != null) msg.put("parentColId", parentColId);
        return ws.send(JsonUtil.toJson(msg));
    }

    // ---------- WebSocket 回调 ----------

    private class WsHandlerImpl implements WebSocketClient.Handler {

        @Override
        public void onConnected() {
            // 首次连接 或 重连成功，都重新加入房间
            Map<String, Object> join = new HashMap<>();
            join.put("type", "join");
            join.put("tableId", tableId);
            join.put("userName", userName);
            ws.send(JsonUtil.toJson(join));
            fire(l -> l.onConnectionChange(new Events.ConnectionEvent(
                    Events.ConnectionEvent.Status.CONNECTED, null)));
        }

        @Override
        public void onDisconnected(String reason, int code) {
            fire(l -> l.onConnectionChange(new Events.ConnectionEvent(
                    Events.ConnectionEvent.Status.DISCONNECTED, reason)));
        }

        @Override
        public void onMessage(String rawJson) {
            handleServerMessage(rawJson);
        }

        @Override
        public void onError(Throwable error) {
            fire(l -> l.onException(error));
        }

        @Override
        public void onReconnectScheduled(int attempt, long delayMs) {
            fire(l -> l.onConnectionChange(new Events.ConnectionEvent(
                    Events.ConnectionEvent.Status.RECONNECTING,
                    "attempt=" + attempt + ", delayMs=" + delayMs)));
        }
    }

    // ---------- 消息分发 ----------

    private void handleServerMessage(String rawJson) {
        Map<String, Object> msg;
        try {
            msg = JsonUtil.toMap(rawJson);
        } catch (Exception e) {
            log.error("Failed to parse server message: {}", rawJson, e);
            fire(l -> l.onException(e));
            return;
        }

        String type = str(msg.get("type"));
        if (type == null) {
            log.warn("Message without type: {}", rawJson);
            return;
        }

        try {
            switch (type) {
                case "init-v3":          handleInitV3(msg); break;
                case "refresh-v3":       handleRefreshV3(msg); break;
                case "cellSet":          handleCellSet(msg); break;
                case "rowAdd":           handleRowAdd(msg); break;
                case "rowDel":           handleRowDel(msg); break;
                case "colAdd":           handleColAdd(msg); break;
                case "colMove":          handleColMove(msg); break;
                case "rename":           handleRename(msg); break;
                case "colSetEnumOptions": handleEnumOptions(msg); break;
                case "presence":         handlePresence(msg); break;
                case "activate":         handleActivate(msg); break;
                case "error":            handleError(msg); break;
                case "pong":             /* ignore */ break;
                case "init":             /* 旧协议兼容，忽略 */ break;
                default:
                    log.debug("Unknown server message type: {}", type);
            }
        } catch (Exception e) {
            log.error("Error handling message type={}", type, e);
            fire(l -> l.onException(e));
        }
    }

    private void handleInitV3(Map<String, Object> msg) {
        String you = str(msg.get("you"));
        if (you != null) this.currentUser = you;
        // 异步拉取全量数据
        dataExecutor.submit(() -> fetchAndApply(false));
    }

    private void handleRefreshV3(Map<String, Object> msg) {
        log.debug("Received refresh-v3 from {}", msg.get("by"));
        dataExecutor.submit(() -> fetchAndApply(true));
    }

    private void handleCellSet(Map<String, Object> msg) {
        int level = intVal(msg.get("level"), 0);
        String rowId = str(msg.get("rowId"));
        String colId = str(msg.get("colId"));
        Object value = msg.get("value");
        String parentColId = str(msg.get("parentColId"));
        String bindKey = str(msg.get("bindKey"));
        String by = str(msg.get("by"));

        state.applyCellSet(level, rowId, colId, value, parentColId, bindKey);

        Events.CellSetEvent event = new Events.CellSetEvent(level, rowId, colId, value, parentColId, bindKey, by);
        fire(l -> l.onCellSet(event));
    }

    private void handleRowAdd(Map<String, Object> msg) {
        int level = intVal(msg.get("level"), 0);
        String rowId = str(msg.get("rowId"));
        @SuppressWarnings("unchecked")
        Map<String, Object> cells = (Map<String, Object>) msg.get("cells");
        String parentColId = str(msg.get("parentColId"));
        String bindKey = str(msg.get("bindKey"));
        String by = str(msg.get("by"));

        state.applyRowAdd(level, rowId, cells, parentColId, bindKey);

        Events.RowAddEvent event = new Events.RowAddEvent(level, rowId, cells, parentColId, bindKey, by);
        fire(l -> l.onRowAdd(event));
    }

    private void handleRowDel(Map<String, Object> msg) {
        int level = intVal(msg.get("level"), 0);
        String rowId = str(msg.get("rowId"));
        String parentColId = str(msg.get("parentColId"));
        String bindKey = str(msg.get("bindKey"));
        String by = str(msg.get("by"));

        state.applyRowDel(level, rowId, parentColId, bindKey);

        Events.RowDelEvent event = new Events.RowDelEvent(level, rowId, parentColId, bindKey, by);
        fire(l -> l.onRowDel(event));
    }

    private void handleColAdd(Map<String, Object> msg) {
        int level = intVal(msg.get("level"), 0);
        String colId = str(msg.get("colId"));
        String name = str(msg.get("name"));
        String colType = str(msg.get("colType"));
        Integer toIndex = msg.get("toIndex") != null ? intVal(msg.get("toIndex"), 0) : null;
        String parentColId = str(msg.get("parentColId"));
        String by = str(msg.get("by"));

        state.applyColAdd(level, colId, name, colType, toIndex, parentColId);

        Events.ColAddEvent event = new Events.ColAddEvent(level, colId, name, colType, toIndex, parentColId, by);
        fire(l -> l.onColAdd(event));
    }

    private void handleColMove(Map<String, Object> msg) {
        String colId = str(msg.get("colId"));
        int toIndex = intVal(msg.get("toIndex"), 0);
        String by = str(msg.get("by"));

        state.applyColMove(colId, toIndex);

        Events.ColMoveEvent event = new Events.ColMoveEvent(colId, toIndex, by);
        fire(l -> l.onColMove(event));
    }

    private void handleRename(Map<String, Object> msg) {
        String name = str(msg.get("name"));
        String by = str(msg.get("by"));
        state.applyRename(name);
        fire(l -> l.onRename(new Events.RenameEvent(name, by)));
    }

    @SuppressWarnings("unchecked")
    private void handleEnumOptions(Map<String, Object> msg) {
        int level = intVal(msg.get("level"), 0);
        String colId = str(msg.get("colId"));
        String parentColId = str(msg.get("parentColId"));
        List<String> options = (List<String>) msg.get("enumOptions");
        if (options == null) options = Collections.emptyList();
        String by = str(msg.get("by"));

        state.applyEnumOptions(level, colId, parentColId, options);

        Events.EnumOptionsEvent event = new Events.EnumOptionsEvent(level, colId, parentColId, options, by);
        fire(l -> l.onEnumOptions(event));
    }

    @SuppressWarnings("unchecked")
    private void handlePresence(Map<String, Object> msg) {
        List<Map<String, Object>> rawUsers =
                (List<Map<String, Object>>) msg.get("users");
        List<Events.UserInfo> users = new ArrayList<>();
        if (rawUsers != null) {
            for (Map<String, Object> u : rawUsers) {
                users.add(new Events.UserInfo(str(u.get("name")), str(u.get("sessionId"))));
            }
        }
        Events.PresenceEvent event = new Events.PresenceEvent(users);
        fire(l -> l.onPresence(event));
    }

    private void handleActivate(Map<String, Object> msg) {
        Events.ActivateEvent event = new Events.ActivateEvent(
                str(msg.get("userName")),
                intVal(msg.get("level"), 0),
                str(msg.get("rowId")),
                str(msg.get("colId")),
                str(msg.get("parentColId")),
                str(msg.get("bindKey")));
        fire(l -> l.onActivate(event));
    }

    private void handleError(Map<String, Object> msg) {
        Events.ErrorEvent event = new Events.ErrorEvent(str(msg.get("msg")), str(msg.get("code")));
        fire(l -> l.onError(event));
    }

    // ---------- 数据拉取 ----------

    private void fetchAndApply(boolean fromRefresh) {
        try {
            TableData data = http.getTableJson(tableId);
            state.replace(data);
            fire(l -> l.onTableLoaded(new Events.TableLoadedEvent(data, fromRefresh)));
        } catch (Exception e) {
            log.error("Failed to fetch table data", e);
            fire(l -> l.onException(e));
        }
    }

    // ---------- 工具 ----------

    private static Map<String, Object> baseOp(String type) {
        Map<String, Object> m = new HashMap<>();
        m.put("type", type);
        m.put("t", type);
        return m;
    }

    private void fire(java.util.function.Consumer<CollabTableEventListener> action) {
        for (CollabTableEventListener listener : listeners) {
            try {
                action.accept(listener);
            } catch (Exception e) {
                log.error("Listener threw exception", e);
            }
        }
    }

    private static String str(Object o) { return o == null ? null : String.valueOf(o); }

    private static int intVal(Object o, int fallback) {
        if (o instanceof Number) return ((Number) o).intValue();
        if (o instanceof String) {
            try { return Integer.parseInt((String) o); }
            catch (NumberFormatException e) { return fallback; }
        }
        return fallback;
    }

    private static String toWsUrl(String httpUrl) {
        if (httpUrl.startsWith("https://")) return "wss://" + httpUrl.substring(8);
        if (httpUrl.startsWith("http://")) return "ws://" + httpUrl.substring(7);
        return httpUrl;
    }

    // ---------- Builder ----------

    public static Builder builder() { return new Builder(); }

    public static final class Builder {
        private String serverUrl;
        private String tableId;
        private String userName;
        private final List<CollabTableEventListener> listeners = new ArrayList<>();

        public Builder serverUrl(String serverUrl) {
            this.serverUrl = serverUrl;
            return this;
        }

        public Builder tableId(String tableId) {
            this.tableId = tableId;
            return this;
        }

        public Builder userName(String userName) {
            this.userName = userName;
            return this;
        }

        public Builder addListener(CollabTableEventListener listener) {
            if (listener != null) listeners.add(listener);
            return this;
        }

        public CollabTableClient build() {
            if (serverUrl == null || serverUrl.isEmpty())
                throw new IllegalArgumentException("serverUrl is required");
            if (tableId == null || tableId.isEmpty())
                throw new IllegalArgumentException("tableId is required");
            if (userName == null || userName.isEmpty())
                throw new IllegalArgumentException("userName is required");
            return new CollabTableClient(this);
        }
    }
}