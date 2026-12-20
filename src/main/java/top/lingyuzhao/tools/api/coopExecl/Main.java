package top.lingyuzhao.tools.api.coopExecl;

import top.lingyuzhao.tools.api.coopExecl.event.CollabTableEventListener;
import top.lingyuzhao.tools.api.coopExecl.event.Events;
import top.lingyuzhao.tools.api.coopExecl.model.Column;
import top.lingyuzhao.tools.api.coopExecl.model.Row;
import top.lingyuzhao.tools.api.coopExecl.model.TableData;

import java.util.stream.Collectors;

//TIP 要<b>运行</b>代码，请按 <shortcut actionId="Run"/> 或
// 点击装订区域中的 <icon src="AllIcons.Actions.Execute"/> 图标。
public class Main {
    public static void main(String[] args) throws Exception {

        CollabTableClient client = CollabTableClient.builder()
                .serverUrl("https://tools.codebook.ltd")
                .tableId("team-mxugxas4-nmlm")
                .userName("Alice")
                .addListener(new CollabTableEventListener() {

                    @Override
                    public void onTableLoaded(Events.TableLoadedEvent event) {
                        TableData data = event.data;
                        System.out.println("表格已加载: " + data.getName()
                                + ", " + data.getColumns().size() + " 列, "
                                + data.getRows().size() + " 行");
                    }

                    @Override
                    public void onCellSet(Events.CellSetEvent event) {
                        if (!"Alice".equals(event.by)) {
                            System.out.printf("远程修改: %s -> %s = %s%n",
                                    event.rowId, event.colId, event.value);
                        }
                    }

                    @Override
                    public void onRowAdd(Events.RowAddEvent event) {
                        System.out.println("新增行: " + event.rowId);
                    }

                    @Override
                    public void onPresence(Events.PresenceEvent event) {
                        System.out.println("在线用户: " + event.users.size());
                    }

                    @Override
                    public void onError(Events.ErrorEvent event) {
                        System.err.println("服务端错误: " + event);
                    }

                    @Override
                    public void onConnectionChange(Events.ConnectionEvent event) {
                        System.out.println("连接状态: " + event.status);
                    }
                })
                .build();

        client.connect();
        Thread.sleep(2000); // 等待连接和初始数据加载

        // 获取到列和行ID
        System.out.println(client.getTableData().getColumns().stream().map(Column::getId).collect(Collectors.toList()));
        System.out.println(client.getTableData().getRows().stream().map(Row::getId).collect(Collectors.toList()));

//        // ---- 主表操作 ----
//        client.setCell("r_001", "col_name", "张三");
//
//        Map<String, Object> cells = new HashMap<>();
//        cells.put("col_name", "李四");
//        cells.put("col_age", 30);
//        client.addRow("r_new_002", cells);
//
//        client.addColumn("col_priority", "优先级", "enum");
//        client.setEnumOptions("col_priority", List.of("高", "中", "低"));
//
//        // ---- 嵌套子表操作 ----
//        CollabTableClient.NestedTable orders = client.nested("col_orders", "ORD001");
//        orders.addRow("nr_001", Map.of("col_product", "笔记本", "col_qty", 2));
//        orders.setCell("nr_001", "col_qty", 3);
//
//        // ---- 结构变更 ----
//        client.renameColumn("col_age", "年龄");
//        client.setColumnType("col_age", "number");
//
//        // ---- 全量替换 ----
//        // TableData newData = ...;
//        // client.replaceTable(newData);
//
//        // ---- 生成只读展示页 ----
//        // client.createShowcase().thenAccept(res -> {
//        //     System.out.println("展示页: " + res.url);
//        // });
//
//        Thread.sleep(60_000);
        client.close();
    }
}