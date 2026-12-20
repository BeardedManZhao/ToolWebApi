package top.lingyuzhao.tools.api.coopExecl.event;

/**
 * 事件监听器。所有方法均有默认空实现，用户按需覆盖即可。
 */
public interface CollabTableEventListener {

    /** 表格全量数据已加载（首次或 refresh-v3 后） */
    default void onTableLoaded(Events.TableLoadedEvent event) {}

    /** 单元格被修改（包括自己的操作，通过 by 字段区分） */
    default void onCellSet(Events.CellSetEvent event) {}

    /** 行新增 */
    default void onRowAdd(Events.RowAddEvent event) {}

    /** 行删除 */
    default void onRowDel(Events.RowDelEvent event) {}

    /** 列新增 */
    default void onColAdd(Events.ColAddEvent event) {}

    /** 列移动 */
    default void onColMove(Events.ColMoveEvent event) {}

    /** 表名修改 */
    default void onRename(Events.RenameEvent event) {}

    /** 枚举选项更新 */
    default void onEnumOptions(Events.EnumOptionsEvent event) {}

    /** 在线用户变化 */
    default void onPresence(Events.PresenceEvent event) {}

    /** 有人正在编辑某个单元格 */
    default void onActivate(Events.ActivateEvent event) {}

    /** 服务端返回错误 */
    default void onError(Events.ErrorEvent event) {}

    /** 连接状态变化 */
    default void onConnectionChange(Events.ConnectionEvent event) {}

    /** 发生未预期的异常（由库捕获，不影响主流程） */
    default void onException(Throwable t) {}
}