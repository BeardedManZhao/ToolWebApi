# CollabTable Java 客户端库 使用教程

> 一个让你用 **几行代码** 接入协作表格的 Java 库。它自动处理 HTTP 拉取、WebSocket 同步、断线重连、嵌套子表——你只需要关心「业务」。

---

## 目录

- [1. 这个库能做什么](#1-这个库能做什么)
- [2. 快速开始](#2-快速开始)
    - [2.1 引入依赖](#21-引入依赖)
    - [2.2 第一个例子:10 行接入](#22-第一个例子10-行接入)
- [3. 核心概念](#3-核心概念)
    - [3.1 一张图看懂](#31-一张图看懂)
    - [3.2 三种数据对象](#32-三种数据对象)
    - [3.3 两种「变更」的区别](#33-两种变更的区别)
- [4. 创建客户端](#4-创建客户端)
    - [4.1 Builder 参数](#41-builder-参数)
    - [4.2 生命周期:connect / close](#42-生命周期connect--close)
- [5. 监听事件](#5-监听事件)
    - [5.1 所有事件一览](#51-所有事件一览)
    - [5.2 典型场景:UI 刷新](#52-典型场景ui-刷新)
    - [5.3 如何区分「自己」和「别人」](#53-如何区分自己和别人)
- [6. 主表操作](#6-主表操作)
    - [6.1 单元格](#61-单元格)
    - [6.2 行](#62-行)
    - [6.3 列](#63-列)
    - [6.4 表名](#64-表名)
    - [6.5 枚举列选项](#65-枚举列选项)
    - [6.6 通知「正在编辑」](#66-通知正在编辑)
- [7. 结构变更操作](#7-结构变更操作)
    - [7.1 哪些操作是「结构变更」](#71-哪些操作是结构变更)
    - [7.2 删除列 / 重命名列 / 改列类型](#72-删除列--重命名列--改列类型)
    - [7.3 全量替换整张表](#73-全量替换整张表)
- [8. 嵌套子表](#8-嵌套子表)
    - [8.1 什么是嵌套子表](#81-什么是嵌套子表)
    - [8.2 一行代码拿到助手](#82-一行代码拿到助手)
    - [8.3 NestedTable 全部方法](#83-nestedtable-全部方法)
    - [8.4 嵌套子表也要监听](#84-嵌套子表也要监听)
- [9. 读取本地状态](#9-读取本地状态)
- [10. 自动重连机制](#10-自动重连机制)
- [11. 只读展示页与手动刷新](#11-只读展示页与手动刷新)
- [12. 错误处理](#12-错误处理)
- [13. 线程安全说明](#13-线程安全说明)
- [14. 完整可运行示例](#14-完整可运行示例)
- [15. 常见问题 FAQ](#15-常见问题-faq)
- [16. API 速查表](#16-api-速查表)

---

## 1. 这个库能做什么

CollabTable 是一个多人协作表格系统。它的官方协议是 **HTTP + WebSocket 双通道**:

- **HTTP** 负责"要一份完整数据"、"整体替换"——粗粒度的操作。
- **WebSocket** 负责"改了一个格子"、"新增了一行"——细粒度的实时操作。

如果每次用都需要自己写 HTTP 请求、维护 WebSocket 连接、处理心跳、断线重连、解析 JSON、分发消息、维护本地数据…… 那太痛苦了。

**这个库就是把这一切包起来**。你只需要:

```java
client.setCell("row_1", "col_name", "张三");
```

剩下的事它全帮你干了:发消息 → 服务端持久化 → 广播给所有客户端 → 更新你的本地数据 → 触发你的回调。

### 支持的协议特性

| 特性 | 支持 |
|------|------|
| HTTP: 获取 JSON、替换表、生成展示页 | ✅ |
| WebSocket: 增量操作 (单元格/行/列) | ✅ |
| WebSocket: 结构变更 (删列/改类型等) | ✅ |
| 嵌套子表 (parentColId + bindKey) | ✅ |
| 在线状态 (presence) | ✅ |
| 光标通知 (activate) | ✅ |
| 心跳 | ✅ 自动 |
| 断线重连 | ✅ 自动 (指数退避) |
| 本地状态自动维护 | ✅ |

---

## 2. 快速开始

### 2.1 引入依赖

**Maven**

```xml
<dependency>
    <groupId>com.collabtable</groupId>
    <artifactId>collabtable-java-client</artifactId>
    <version>1.0.0</version>
</dependency>
```

这个库本身需要:

| 依赖 | 用途 |
|------|------|
| `com.fasterxml.jackson.core:jackson-databind:2.17.0` | JSON 序列化 |
| `org.slf4j:slf4j-api:2.0.13` | 日志接口 |

> ⚠️ 请确保项目里有一个 SLF4J 的实现 (例如 `slf4j-simple`、`logback-classic`)，否则日志不会输出。

### 2.2 第一个例子:10 行接入

```java
import com.collabtable.CollabTableClient;

public class FirstExample {
    public static void main(String[] args) throws Exception {

        CollabTableClient client = CollabTableClient.builder()
                .serverUrl("http://localhost:8080")
                .tableId("my-project")
                .userName("Alice")
                .build();

        client.connect();

        // 等一下数据加载完
        Thread.sleep(2000);

        // 改个单元格
        client.setCell("row_001", "col_name", "张三");
    }
}
```

这三步: **build → connect → 操作**。就这样。

不过上面的例子还没"看到数据"。想看到数据，需要加一个 **监听器**——下一节讲。

---

## 3. 核心概念

### 3.1 一张图看懂

```
                          ┌──────────────────┐
   你的代码               │  CollabTableClient│
     │                    │    (门面)         │
     │  setCell(...)  ───▶│                   │
     │                    │  ┌──────┐  ┌────┐│
     │                    │  │ HTTP │  │ WS ││
     │                    │  └──────┘  └────┘│
     │                    └──────────────────┘
     │                            │
     │◀── 你的事件回调 ◀──────  服务端广播
     │                    │
     │                    ▼
     │            ┌──────────────────┐
     │            │   TableState      │
     │◀───────    │  (本地状态缓存)    │
     │ getTableData()
     │
     ▼
  你的 UI
```

三个关键角色:

1. **CollabTableClient** — 你唯一要打交道的对象。
2. **TableState** — 库内部维护的当前数据。它随服务端广播实时更新。
3. **你的监听器** — 事件发生时被通知。用来刷新 UI。

### 3.2 三种数据对象

所有数据模型都是 POJO，你只需要认识这三个:

#### `TableData` — 一张表格

```java
TableData data = client.getTableData();
data.getName();          // "Sheet1"
data.getColumns();       // List<Column>
data.getRows();          // List<Row>
data.findColumn("col_a");// 按 ID 找列 (找不到返回 null)
data.findRow("r_001");   // 按 ID 找行
```

#### `Column` — 一列

```java
Column col = data.findColumn("col_name");
col.getId();             // "col_name"
col.getName();           // "姓名"
col.getType();           // "text" | "number" | "date" | "link" | "image" | "enum" | "label"
col.getEnumOptions();    // 枚举选项 (只有 type=enum 时有)
col.getNested();         // 嵌套配置 (普通列返回 null)
col.isNested();          // 快捷判断
```

#### `Row` — 一行

```java
Row row = data.findRow("r_001");
row.getId();             // "r_001"
row.getCells();          // Map<String, Object>, key 是 colId
row.cell("col_name");    // 快捷读取某个格子的值
```

### 3.3 两种「变更」的区别

这是整个协议的核心设计，理解它，你就理解了 90%:

| 类型 | 举例 | 服务端行为 | 你的感受 |
|------|------|-----------|---------|
| **增量操作** | 改单元格、加行、加列、移动列、改表名 | 持久化后**直接广播**原消息 | 收到 `onCellSet`、`onRowAdd` 等事件 |
| **结构变更** | 删列、改列名、改列类型、整表替换 | 持久化后广播一个 **`refresh-v3`** 信号 | 收到 `onTableLoaded` 事件，数据是完整的 |

**为什么这么设计?**

结构变更会影响列的定义，而其他客户端可能正在基于旧的列结构渲染。直接广播"删了列 X"会让其他客户端不知道 X 原来是干嘛的。所以协议让服务端发一个"请刷新"的信号，客户端自己重新拉一份完整数据。

**对你的影响: 几乎不用管。** 库已经处理了:

- 收到 `refresh-v3` → 自动 HTTP 拉全量 → 更新本地状态 → 触发 `onTableLoaded`
- 你只要在 `onTableLoaded` 里刷新 UI 就行。

---

## 4. 创建客户端

### 4.1 Builder 参数

```java
CollabTableClient client = CollabTableClient.builder()
        .serverUrl("http://localhost:8080")   // 必填,HTTP 服务地址
        .tableId("my-project")                // 必填,房间 ID
        .userName("Alice")                    // 必填,你的昵称
        .addListener(myListener)              // 可选,事件监听器
        .addListener(otherListener)           // 可以加多个
        .build();
```

| 参数 | 必填 | 说明 |
|------|:----:|------|
| `serverUrl` | ✅ | HTTP 服务地址。WebSocket 地址会自动推导: `http://` → `ws://`, `https://` → `wss://`,路径固定 `/ws/table/v3` |
| `tableId` | ✅ | 房间 ID(字母数字 `_` `-`,最长 64 字符) |
| `userName` | ✅ | 显示昵称。这是别人在 `onCellSet.by` 里看到的名字,也是你区分"是否自己操作"的依据 |
| `addListener` | 可选 | 事件监听器,可多次调用 |

**Builder 只在构建时校验**,之后参数不可变。

### 4.2 生命周期:connect / close

```java
// 异步建立连接
client.connect();

// ... 使用 ...

// 释放所有资源 (WebSocket、线程、定时器)
client.close();
```

**关键点:**

- `connect()` **是异步的**。它立即返回,连接在后台建立。等 `onTableLoaded` 回调触发,说明数据已经可以用了。
- `connect()` 只能调用一次,重复调用只会 warn。
- `close()` 是幂等的,且会优雅地关闭连接(发 close 帧、停心跳、停线程、不再重连)。
- 如果你在 `try-with-resources` 里用,`AutoCloseable` 会自动调用 `close()`:

```java
try (CollabTableClient client = CollabTableClient.builder()...build()) {
    client.connect();
    // ... 干活 ...
} // 自动 close
```

**推荐的启动顺序:**

```
client.connect()
    ↓ (后台线程)
WebSocket 连接成功
    ↓
发送 join 消息
    ↓ (服务端回)
收到 init-v3
    ↓
HTTP GET /table/{id}/json
    ↓
更新 TableState
    ↓
🔥 触发 onTableLoaded —— 从这一刻起,数据可用
```

所以你的所有业务逻辑,应该 **从 `onTableLoaded` 开始**。

```java
client.addListener(new CollabTableEventListener() {
    @Override
    public void onTableLoaded(TableLoadedEvent event) {
        // 首屏渲染
        render(event.data);
        // 开始真正的业务逻辑
        doWork();
    }
});
```

---

## 5. 监听事件

### 5.1 所有事件一览

`CollabTableEventListener` 是一个接口,**所有方法都有默认空实现**,你只需要 override 你关心的:

| 方法 | 触发时机 | 事件携带 |
|------|---------|---------|
| `onTableLoaded` | 首次加载 / refresh-v3 / 手动 refresh / replaceTable | `TableData data`, `boolean fromRefresh` |
| `onCellSet` | 任何单元格被修改 (**包括自己**) | `rowId`, `colId`, `value`, `by`, `level`, `parentColId`, `bindKey` |
| `onRowAdd` | 新行被添加 | `rowId`, `cells`, `by`, `level`... |
| `onRowDel` | 行被删除 | `rowId`, `by`, `level`... |
| `onColAdd` | 新列被添加 | `colId`, `name`, `colType`, `toIndex`, `by` |
| `onColMove` | 列被移动 | `colId`, `toIndex`, `by` |
| `onRename` | 表名被改 | `name`, `by` |
| `onEnumOptions` | 枚举列选项变化 | `colId`, `enumOptions`, `level`... |
| `onPresence` | 在线用户变化 | `List<UserInfo> users` |
| `onActivate` | 有人正在编辑某个格子 | `userName`, `rowId`, `colId`, `level`... |
| `onError` | 服务端返回错误 | `msg`, `code` |
| `onConnectionChange` | 连接状态变化 | `Status`, `detail` |
| `onException` | 库内发生未预期异常 | `Throwable` |

> **重要提醒:** 增量事件 (`onCellSet`、`onRowAdd` 等) 会在 **所有客户端** 上触发,包括 **发起操作的那个客户端本身**。你需要用 `by` 字段区分。见 5.3。

### 5.2 典型场景:UI 刷新

```java
client.addListener(new CollabTableEventListener() {

    @Override
    public void onTableLoaded(TableLoadedEvent event) {
        // 全量刷新:整个表格重新渲染
        rebuildUI(event.data);
    }

    @Override
    public void onCellSet(CellSetEvent event) {
        // 增量刷新:只更新一个格子
        if (event.isNested()) {
            updateNestedCell(event.parentColId, event.bindKey,
                              event.rowId, event.colId, event.value);
        } else {
            updateCell(event.rowId, event.colId, event.value);
        }
    }

    @Override
    public void onRowAdd(RowAddEvent event) {
        // 增量刷新:插入一行
        insertRowUI(event);
    }

    @Override
    public void onRowDel(RowDelEvent event) {
        removeRowUI(event.rowId);
    }

    @Override
    public void onPresence(PresenceEvent event) {
        // 更新"在线用户"列表
        renderOnlineUsers(event.users);
    }

    @Override
    public void onActivate(ActivateEvent event) {
        // 在格子上显示"XX 正在编辑..."
        showEditingIndicator(event.userName, event.rowId, event.colId);
    }
});
```

### 5.3 如何区分「自己」和「别人」

服务端会 **广播所有增量操作给房间内所有客户端**。这意味着你自己的操作也会被广播回来。所以:

```java
@Override
public void onCellSet(CellSetEvent event) {
    if (client.getUserName().equals(event.by)) {
        // 是自己发的 —— 本地 UI 可能已经更新了,忽略
        return;
    }
    // 是别人发的 —— 需要更新 UI
    updateCell(event.rowId, event.colId, event.value);
}
```

`by` 字段就是操作者的 `userName`。

> 💡 **小技巧:** 库本身已经处理了 `TableState` 的更新(包括自己的操作),`client.getTableData()` 永远是准确的。所以你只在需要"视觉更新"时区分即可。

---

## 6. 主表操作

所有主表操作的返回值都是 `boolean`,表示 **消息是否成功进入发送队列**。`false` 通常意味着当前还没连接(可能是正在重连)。

### 6.1 单元格

```java
// 设置主表中 row_001 这一行的 col_name 列的值为 "张三"
boolean sent = client.setCell("row_001", "col_name", "张三");
```

`value` 是 `Object`,可以传字符串、数字、布尔值、null。

### 6.2 行

```java
// 新增一行,带初始数据
Map<String, Object> cells = new HashMap<>();
cells.put("col_name", "李四");
cells.put("col_age", 30);
client.addRow("r_new_001", cells);

// 删除一行
client.removeRow("r_new_001");
```

> ⚠️ **rowId 必须由你生成**,且在表内唯一。推荐用 `"r_" + UUID.randomUUID()`。

### 6.3 列

```java
// 在末尾添加一列
client.addColumn("col_priority", "优先级", "enum");

// 在指定位置插入 (索引 2)
client.addColumn("col_priority", "优先级", "enum", 2);

// 移动列
client.moveColumn("col_priority", 0);   // 移到最前面
```

**列类型 (`colType`) 可取值:**

| 值 | 说明 |
|----|------|
| `text` | 文本 |
| `number` | 数字 |
| `date` | 日期 |
| `link` | 链接 |
| `image` | 图片 |
| `enum` | 枚举 (需要配合 `setEnumOptions`) |
| `label` | 标签 |

### 6.4 表名

```java
client.rename("2024 Q1 项目计划");
```

### 6.5 枚举列选项

```java
// 添加一个 enum 列
client.addColumn("col_status", "状态", "enum");

// 设置选项
client.setEnumOptions("col_status", List.of("待办", "进行中", "已完成", "已取消"));
```

### 6.6 通知「正在编辑」

当用户光标进入某个格子时,通知其他用户"XX 正在编辑这里":

```java
client.activate("row_001", "col_name");
```

> ⚠️ **建议做防抖**。同一个格子的 `activate` 在 2 秒内不要重复发送。库不会帮你防抖,因为频率取决于你的交互设计。

```java
// 简易防抖
private String lastActivated = "";
private long lastActivateTime = 0;

public void activateWithThrottle(String rowId, String colId) {
    String key = rowId + ":" + colId;
    long now = System.currentTimeMillis();
    if (key.equals(lastActivated) && now - lastActivateTime < 2000) return;
    lastActivated = key;
    lastActivateTime = now;
    client.activate(rowId, colId);
}
```

**别人正在编辑的事件:**

```java
@Override
public void onActivate(ActivateEvent event) {
    // 注意:这个事件不会回到你发送的那个客户端,只有其他客户端会收到
    System.out.println(event.userName + " 正在编辑 "
            + event.rowId + "/" + event.colId);
}
```

---

## 7. 结构变更操作

### 7.1 哪些操作是「结构变更」

回顾 3.3 的概念,下面这些是结构变更:

| 操作 | 方法 |
|------|------|
| 删除列 | `deleteColumn(colId)` |
| 重命名列 | `renameColumn(colId, newName)` |
| 修改列类型 | `setColumnType(colId, colType)` |
| 全量替换 | `replaceTable(newData)` |

**它们的共性:** 服务端只回一个 `refresh-v3` 信号 → 库自动拉全量 → 触发 `onTableLoaded`。

**你的感受:** 不需要做任何事。`client.getTableData()` 会自动更新,`onTableLoaded` 会被调用。

### 7.2 删除列 / 重命名列 / 改列类型

```java
// 删除一列
client.deleteColumn("col_old");

// 重命名
client.renameColumn("col_name", "姓名");

// 改类型
client.setColumnType("col_age", "number");
```

调用后,大约一个网络往返后,你会收到:

```java
@Override
public void onTableLoaded(TableLoadedEvent event) {
    // event.fromRefresh == true 表示来自 refresh-v3
    System.out.println("表格已刷新,原因: " + (event.fromRefresh ? "结构变更" : "首次加载"));
    rebuildUI(event.data);
}
```

### 7.3 全量替换整张表

如果数据量很大(比如导入 10 万行),直接通过 WebSocket 发这么大一条消息可能撑爆连接。协议为此专门设计了"HTTP 写 + WS 通知"的两段式:

```java
TableData newData = buildBigTable();  // 你的 10 万行数据
client.replaceTable(newData);
```

库内部帮你做了:

1. HTTP `POST /table/{id}/replace` 把数据写进去
2. WS 发一个 `replaceTable-v3` 信号
3. 服务端广播 `refresh-v3` 给所有客户端
4. 所有客户端(包括你)自动拉最新数据

**这个方法异步执行**,内部用独立线程,不会阻塞你。完成后你会收到 `onTableLoaded` 事件,`event.fromRefresh == true`。

---

## 8. 嵌套子表

### 8.1 什么是嵌套子表

这是 CollabTable 的特色功能。

想象一张 **订单表**:

| 订单号 | 客户 | 订单明细 |
|--------|------|---------|
| ORD001 | 张三 | 📋 3 条子项 |
| ORD002 | 李四 | 📋 2 条子项 |

"订单明细"这一列是 **嵌套列**——它本身没有"值",而是展开成 **另一个小表格**。子表的行按 **父行的某个字段** 分组 (比如 `订单号`)。

协议里的表示:

```json
{
  "columns": [
    { "id": "col_order_id", "name": "订单号", "type": "text", "nested": null },
    {
      "id": "col_orders", "name": "订单明细", "type": "text",
      "nested": {
        "name": "订单明细",
        "bindFields": ["col_order_id"],      // 用父表的哪个字段做分组键
        "columns": [ /* 子表的列 */ ],
        "data": {
          "ORD001": [ /* 属于 ORD001 的子表行 */ ],
          "ORD002": [ /* 属于 ORD002 的子表行 */ ]
        }
      }
    }
  ]
}
```

关键字段:

- `bindFields` — 用父表的哪些字段来做分组。
- `data` — `bindKey → 子表行列表`。`bindKey` 就是 `bindFields` 对应值的拼接。

### 8.2 一行代码拿到助手

主表操作是 `client.setCell(rowId, colId, value)`。

子表操作多两个参数:`parentColId`(父表哪一列是嵌套列)和 `bindKey`(属于哪一行)。所有方法都要带这两个,写起来会啰嗦。

所以库提供助手:

```java
CollabTableClient.NestedTable orders = client.nested("col_orders", "ORD001");

// 用法和主表一模一样!
orders.setCell("nr_001", "col_product", "笔记本");
orders.addRow("nr_002", Map.of("col_product", "鼠标", "col_qty", 1));
orders.removeRow("nr_001");
```

### 8.3 NestedTable 全部方法

| 方法 | 说明 |
|------|------|
| `setCell(rowId, colId, value)` | 设置单元格 |
| `addRow(rowId, cells)` | 添加子表行 |
| `removeRow(rowId)` | 删除子表行 |
| `addColumn(colId, name, colType)` | 添加子表列 |
| `addColumn(colId, name, colType, toIndex)` | 在指定位置添加 |
| `setEnumOptions(colId, options)` | 设置子表枚举列的选项 |
| `activate(rowId, colId)` | 通知"正在编辑" |
| `deleteColumn(colId)` | 删除子表列 (结构变更) |
| `renameColumn(colId, newName)` | 重命名子表列 (结构变更) |
| `setColumnType(colId, colType)` | 改子表列类型 (结构变更) |

**这些方法全部复用主表的方法**。`NestedTable` 只是帮你预填了 `level=1` + `parentColId` + `bindKey`。

### 8.4 嵌套子表也要监听

`onCellSet` / `onRowAdd` 等事件也会触发在子表操作上。区分方式:

```java
@Override
public void onCellSet(CellSetEvent event) {
    if (event.isNested()) {          // 或者 event.level == 1
        // 子表更新
        updateNestedCell(event.parentColId, event.bindKey,
                         event.rowId, event.colId, event.value);
    } else {
        // 主表更新
        updateCell(event.rowId, event.colId, event.value);
    }
}
```

**读取子表数据:**

```java
TableData data = client.getTableData();

// 1. 找到父表里的嵌套列
Column parentCol = data.findColumn("col_orders");
NestedConfig nested = parentCol.getNested();

// 2. 拿到某个 bindKey 对应的子表行
List<Row> subRows = nested.getData().get("ORD001");

// 3. 读取子表列定义 (用于渲染)
List<Column> subColumns = nested.getColumns();

// 4. 读某个子表行里的格子
for (Row r : subRows) {
    Object product = r.cell("col_product");
    Object qty = r.cell("col_qty");
}
```

> 💡 **获取 bindKey 的方式:** 子表的 `bindKey` 通常来自父行的 `bindFields` 对应值。比如父表行 `r_001` 的 `col_order_id` 是 `"ORD001"`,那么该行的子表就是 `client.nested("col_orders", "ORD001")`。

---

## 9. 读取本地状态

库内部维护一份 `TableState`,随服务端广播自动更新。你可以在任何时刻读取:

```java
TableData data = client.getTableData();
```

**重要约定:**

1. **它是实时准确的。** 只要 `onTableLoaded` 已经触发过,`getTableData()` 就有效。
2. **它是只读的。** 请不要直接修改返回的对象(比如 `data.getRows().add(...)`)。你的修改不会被同步到服务端,而且会破坏状态一致性。要做修改,请用 `client.setCell` 等方法。
3. **不要长期持有引用。** `refresh-v3` 会 **整体替换** 内部对象。你缓存的旧引用会变成"过期的快照"。

**推荐用法:**

```java
// 每次需要时,重新拿
TableData current = client.getTableData();

// 在事件回调里,直接用 event 里的字段——它更精确
@Override
public void onCellSet(CellSetEvent event) {
    // 不要从 getTableData() 读 event 里已经给的值
    // event.rowId, event.colId, event.value 直接可用
}
```

**常用查询:**

```java
TableData data = client.getTableData();

// 按 ID 找列 / 行
Column col = data.findColumn("col_name");
Row row = data.findRow("r_001");

// 按 ID 找索引 (用于排序、定位)
int colIdx = data.indexOfColumn("col_name");
int rowIdx = data.indexOfRow("r_001");

// 遍历所有行
for (Row r : data.getRows()) {
    System.out.println(r.getId());
    for (Column c : data.getColumns()) {
        Object v = r.cell(c.getId());
        System.out.println("  " + c.getName() + " = " + v);
    }
}
```

---

## 10. 自动重连机制

这是库的"内置福利"。**你不需要写任何代码**,它自动工作。

### 重连过程

```
网络断开
    ↓
WebSocket onClose / onError
    ↓
触发 onConnectionChange(DISCONNECTED)
    ↓
调度重连 (指数退避 + 20% 抖动)
    ├─ 第 1 次: ~1s
    ├─ 第 2 次: ~2s
    ├─ 第 3 次: ~4s
    ├─ 第 4 次: ~8s
    ├─ 第 5 次: ~16s
    └─ 之后: ~30s (上限)
    ↓
连接成功
    ↓
自动重新 join 房间
    ↓
服务端回 init-v3
    ↓
自动 HTTP 拉全量数据
    ↓
🔥 触发 onTableLoaded —— 你的数据又回来了!
    ↓
触发 onConnectionChange(RECONNECTED)
```

### 关键特性

| 特性 | 说明 |
|------|------|
| **自动重连** | 不需要你做任何事 |
| **指数退避** | 1s → 2s → 4s → 8s → 16s → 30s (上限) |
| **随机抖动** | 每次实际等待加上 ±20%,避免多客户端同时连服务器把服务器打垮 |
| **状态重置** | 连接成功后,退避计数归零 |
| **自动重新 join** | 重连后自动 `join` + 拉最新数据 |
| **优雅关闭** | 调用 `close()` 后不再重连 |

### 监听连接状态

```java
@Override
public void onConnectionChange(ConnectionEvent event) {
    switch (event.status) {
        case CONNECTED:
            System.out.println("已连接");
            break;
        case DISCONNECTED:
            System.out.println("连接断开: " + event.detail);
            // 这时可以显示"正在重连..."的提示
            break;
        case RECONNECTING:
            System.out.println("正在重连: " + event.detail);  // 例如 attempt=3, delayMs=4000
            break;
        case RECONNECTED:
            System.out.println("重连成功");
            break;
    }
}
```

> ⚠️ 说明:`RECONNECTED` 状态实际会以 `CONNECTED` 触发(库不区分首连和重连)。如果你需要区分,可以自己记录一个 boolean。

### 断线时发送消息会怎样?

```java
boolean sent = client.setCell("r_001", "col_name", "xyz");
if (!sent) {
    // 未连接!消息被丢弃了 (没有进队列)
    // 你要自己决定怎么办: 提示用户? 稍后重试?
}
```

**库不会缓冲离线消息**。原因:

1. 重连后数据会重新全量拉取,离线消息可能已经失效(比如列被删了)。
2. 缓冲消息可能导致"重连瞬间发出大量陈旧操作",扰乱协作。

**你的处理策略:**

```java
boolean sent = client.setCell(...);
if (!sent) {
    // 最简单: 提示用户
    showError("网络断开,修改未保存,请稍后重试");

    // 或者: 记下来,等 onConnectionChange(CONNECTED) 时重放
    pendingOps.add(() -> client.setCell(...));
}
```

---

## 11. 只读展示页与手动刷新

### 生成只读展示页

协议支持把当前表格渲染成一个 **独立的静态 HTML 页面**,通过加密 URL 访问,无需登录即可查看。

```java
client.createShowcase().thenAccept(result -> {
    if (result.ok) {
        System.out.println("展示页地址: " + result.url);
        // result.url 形如 "/table/abc123encrypted/show.html"
    } else {
        System.out.println("生成失败: " + result.msg);
    }
});
```

**方法返回 `CompletableFuture`**,不阻塞你。

### 手动刷新数据

如果想主动拉一次最新数据(比如用户点了"刷新"按钮):

```java
client.refresh().thenRun(() -> {
    System.out.println("已拉取最新数据");
});
```

内部就是 HTTP `GET /table/{id}/json` → 更新 `TableState` → 触发 `onTableLoaded(fromRefresh=true)`。

---

## 12. 错误处理

### 服务端业务错误

通过 `onError` 事件接收:

```java
@Override
public void onError(ErrorEvent event) {
    System.err.println("服务端错误: code=" + event.code + ", msg=" + event.msg);
    // 常见 code: OP_REJECTED —— 操作被拒绝 (比如目标列不存在)
}
```

**`OP_REJECTED` 的常见原因:**

- 操作了不存在的列 / 行
- 删除列时该列被别的操作依赖
- 结构变更操作参数非法

这些错误是 **非致命的**——连接依然正常,继续使用即可。

### 库内异常

通过 `onException` 事件接收:

```java
@Override
public void onException(Throwable t) {
    log.error("库内异常", t);
}
```

这些是 **未预期的** 异常(JSON 解析失败、监听器抛异常等)。通常表示有 bug,值得排查。

**监听器里抛异常会被隔离**,不会影响其他监听器:

```java
// 在 fire() 里,每个 listener 独立 try-catch
for (CollabTableEventListener listener : listeners) {
    try {
        action.accept(listener);
    } catch (Exception e) {
        log.error("Listener threw exception", e);
    }
}
```

所以一个监听器写崩了,不影响别的监听器,也不影响库本身。

### HTTP 调用异常

`refresh()`、`createShowcase()` 返回的 future 可能以异常完成:

```java
client.refresh().exceptionally(t -> {
    log.error("刷新失败", t);
    return null;
});
```

---

## 13. 线程安全说明

库被设计为 **可在任意线程调用**:

| 方法 | 线程安全 |
|------|:--------:|
| `client.setCell(...)` 等所有操作 | ✅ |
| `client.getTableData()` | ✅ (返回的对象不要改) |
| `client.connect()` / `close()` | ✅ (内部 synchronized) |
| `client.addListener()` / `removeListener()` | ✅ (`CopyOnWriteArrayList`) |
| 事件回调 | ⚠️ **在内部线程执行**,做耗时操作请另起线程 |

### 事件回调注意事项

`onCellSet`、`onRowAdd`、`onTableLoaded` 等回调**由库的后台线程触发**,不是你的主线程。所以:

1. **不要在里面做耗时操作**(HTTP 请求、文件 IO、大量计算)。
2. **如果要更新 UI**,请切到 UI 线程:

```java
@Override
public void onCellSet(CellSetEvent event) {
    SwingUtilities.invokeLater(() -> updateCellUI(event));
    // 或 JavaFX: Platform.runLater(() -> ...)
    // 或 Android: runOnUiThread(() -> ...)
}
```

3. **不要在里面阻塞等待其他事件**(比如等待下一次 `onCellSet`),可能死锁。

### 库内部线程

| 线程名 | 作用 |
|--------|------|
| `collabtable-ws-sender` | WebSocket 发送队列消费 |
| `collabtable-ws-scheduler` | 心跳 + 重连调度 |
| `collabtable-data` | HTTP 数据拉取、全量替换串行执行 |

这三个线程都是 **daemon 线程**,不会阻止 JVM 退出。

`close()` 会优雅关闭它们。

---

## 14. 完整可运行示例

下面是一个完整的控制台程序,覆盖大部分功能:

```java
import com.collabtable.CollabTableClient;
import com.collabtable.event.CollabTableEventListener;
import com.collabtable.event.Events.*;
import com.collabtable.model.Column;
import com.collabtable.model.Row;
import com.collabtable.model.TableData;

import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class FullDemo {

    public static void main(String[] args) throws Exception {

        CountDownLatch loaded = new CountDownLatch(1);
        CollabTableClient client = CollabTableClient.builder()
                .serverUrl("http://localhost:8080")
                .tableId("demo-room")
                .userName("Alice")
                .addListener(new CollabTableEventListener() {

                    @Override
                    public void onTableLoaded(TableLoadedEvent event) {
                        System.out.println("📥 表格已加载: " + event.data);
                        if (!event.fromRefresh) loaded.countDown();
                    }

                    @Override
                    public void onCellSet(CellSetEvent event) {
                        String who = "Alice".equals(event.by) ? "自己" : event.by;
                        String loc = event.isNested()
                                ? "[子表 " + event.parentColId + "/" + event.bindKey + "]"
                                : "[主表]";
                        System.out.printf("✏️  %s 修改 %s %s.%s = %s%n",
                                who, loc, event.rowId, event.colId, event.value);
                    }

                    @Override
                    public void onRowAdd(RowAddEvent event) {
                        System.out.printf("➕ %s 新增行 %s (level=%d)%n",
                                event.by, event.rowId, event.level);
                    }

                    @Override
                    public void onPresence(PresenceEvent event) {
                        System.out.print("👥 在线: ");
                        event.users.forEach(u -> System.out.print(u.name + " "));
                        System.out.println();
                    }

                    @Override
                    public void onConnectionChange(ConnectionEvent event) {
                        System.out.println("🔌 连接状态: " + event.status
                                + (event.detail != null ? " (" + event.detail + ")" : ""));
                    }

                    @Override
                    public void onError(ErrorEvent event) {
                        System.err.println("❌ 服务端错误: " + event);
                    }

                    @Override
                    public void onException(Throwable t) {
                        t.printStackTrace();
                    }
                })
                .build();

        client.connect();

        // 等首次加载完成
        if (!loaded.await(15, TimeUnit.SECONDS)) {
            System.err.println("加载超时");
            client.close();
            return;
        }

        // ---- 主表操作 ----
        System.out.println("\n=== 主表操作 ===");
        client.addColumn("col_name", "姓名", "text");
        client.addColumn("col_age", "年龄", "number");
        client.addColumn("col_status", "状态", "enum");
        client.setEnumOptions("col_status", List.of("待办", "进行中", "已完成"));
        client.rename("演示表格");

        client.addRow("r_001", Map.of("col_name", "张三", "col_age", 30, "col_status", "待办"));
        client.addRow("r_002", Map.of("col_name", "李四", "col_age", 25, "col_status", "进行中"));
        client.setCell("r_001", "col_age", 31);

        // ---- 嵌套子表 ----
        System.out.println("\n=== 嵌套子表操作 ===");
        CollabTableClient.NestedTable orders = client.nested("col_orders", "ORD001");
        orders.addRow("nr_001", Map.of("col_product", "笔记本", "col_qty", 2));
        orders.addRow("nr_002", Map.of("col_product", "鼠标", "col_qty", 1));
        orders.setCell("nr_001", "col_qty", 3);

        // ---- 结构变更 ----
        System.out.println("\n=== 结构变更 ===");
        client.renameColumn("col_age", "年龄(岁)");
        client.setColumnType("col_status", "text");
        // 等 refresh 完
        Thread.sleep(2000);

        // ---- 读本地状态 ----
        System.out.println("\n=== 本地状态 ===");
        TableData data = client.getTableData();
        System.out.println("表名: " + data.getName());
        for (Column c : data.getColumns()) {
            System.out.println("  列: " + c.getId() + " / " + c.getName() + " / " + c.getType());
        }
        for (Row r : data.getRows()) {
            System.out.println("  行: " + r.getId() + " -> " + r.getCells());
        }

        // ---- 展示页 ----
        client.createShowcase().thenAccept(res -> {
            System.out.println("\n🖼 展示页: ok=" + res.ok + ", url=" + res.url);
        });

        // 运行 60 秒观察事件
        Thread.sleep(60_000);
        client.close();
    }
}
```

---

## 15. 常见问题 FAQ

### Q: 为什么我的监听器没被触发?

**A:** 检查顺序:

1. 调用了 `client.connect()` 吗?
2. 监听器是在 `build()` 时通过 `addListener` 传的吗?(也可以在之后 `client.addListener(...)`)
3. `onTableLoaded` 是否触发?—— 如果没有,说明连接没建立或没收到 `init-v3`。看日志。
4. 是否是 `refresh-v3` 场景?—— 结构变更不会触发 `onCellSet`,只会触发 `onTableLoaded(fromRefresh=true)`。

### Q: 为什么我自己 `setCell` 后也收到了 `onCellSet`?

**A:** 设计如此。服务端广播操作给 **所有客户端包括发起者**,用来确保每个人看到的顺序一致。用 `by` 字段区分:

```java
if (!client.getUserName().equals(event.by)) {
    // 是别人
}
```

### Q: `setCell` 返回 `false` 是什么意思?

**A:** 表示 WebSocket 当前未连接,消息没有发出去。可能正在重连,也可能 `connect()` 还没完成。等 `onConnectionChange(CONNECTED)` 后再试。

### Q: 我修改了 `getTableData()` 返回的对象,为什么没有生效?

**A:** `getTableData()` 返回的是 **只读视图**。你的修改只影响本地副本,不会同步到服务端。要做修改,请用 `client.setCell(...)` 等方法。

### Q: 为什么 `rowId` / `colId` 要我自己生成?

**A:** 因为协议要求 **客户端生成 ID** 以保证幂等性(重发同一个操作不会产生两行)。推荐:

```java
String rowId = "r_" + UUID.randomUUID().toString().replace("-", "");
String colId = "col_" + UUID.randomUUID().toString().replace("-", "");
```

### Q: `refresh-v3` 和 `init-v3` 有什么区别?

**A:**

| | `init-v3` | `refresh-v3` |
|---|-----------|-------------|
| 触发时机 | 首次连接、重连后 | 结构变更后 |
| 客户端动作 | 拉全量数据 | 拉全量数据 |
| 库处理 | 触发 `onTableLoaded(fromRefresh=false)` | 触发 `onTableLoaded(fromRefresh=true)` |

**对你的影响:** 基本一样。唯一区别是 `event.fromRefresh` 字段。

### Q: 网络断了,我正在输入的文字怎么办?

**A:** 库不会缓冲离线消息。你有两个选择:

1. **提示用户** "网络断开,请稍后重试"
2. **自己缓冲**,在 `onConnectionChange(CONNECTED)` 时重放:

```java
Deque<Runnable> pending = new ArrayDeque<>();

@Override
public void onConnectionChange(ConnectionEvent event) {
    if (event.status == ConnectionEvent.Status.CONNECTED) {
        while (!pending.isEmpty()) pending.poll().run();
    }
}

public void safeSetCell(String rowId, String colId, Object value) {
    if (!client.setCell(rowId, colId, value)) {
        pending.add(() -> client.setCell(rowId, colId, value));
    }
}
```

### Q: 怎么处理 `onCellSet` 到得太多(刷屏)?

**A:** 如果表格很大、协作很频繁,事件会很多。常见优化:

1. **合并**:用节流器把短时间内的多次更新合并成一次 UI 刷新。

```java
private final Map<String, Object> pendingUpdates = new ConcurrentHashMap<>();
private ScheduledFuture<?> flushTask;

@Override
public void onCellSet(CellSetEvent event) {
    if (client.getUserName().equals(event.by)) return;
    pendingUpdates.put(event.rowId + ":" + event.colId, event.value);
    scheduleFlush();
}

private synchronized void scheduleFlush() {
    if (flushTask != null && !flushTask.isDone()) return;
    flushTask = scheduler.schedule(this::flush, 50, TimeUnit.MILLISECONDS);
}

private void flush() {
    Map<String, Object> batch = new HashMap<>(pendingUpdates);
    pendingUpdates.clear();
    applyBatchToUI(batch);  // 一次刷新多个格子
}
```

2. **只更新可见部分**:如果用虚拟滚动表格,只刷新视口内的行。

### Q: `close()` 之后还能再用吗?

**A:** 不能。`close()` 会永久关闭所有资源,`connect()` 会失败。需要重新 `new` 一个客户端。

### Q: `connect()` 后要等多久才能操作?

**A:** **必须等 `onTableLoaded` 首次触发**。原因:

- 在此之前,`setCell` 可能因为连接未就绪而失败。
- 在此之前,`getTableData()` 返回的是空 `TableData`。

```java
CountDownLatch loaded = new CountDownLatch(1);
client.addListener(new CollabTableEventListener() {
    @Override public void onTableLoaded(TableLoadedEvent e) {
        if (!e.fromRefresh) loaded.countDown();
    }
});
client.connect();
loaded.await(15, TimeUnit.SECONDS);  // 等待就绪
// 现在可以安全操作了
```

### Q: 库支持 Android 吗?

**A:** 理论上支持,但需要:

- 使用 `HttpClient` 需要 Android API 26+ (或引入 OkHttp 适配层)。
- `WebSocketClient` 依赖 `java.net.http.WebSocket`,这是 JDK 11+ 的 API,Android 不支持。

**当前版本不适用于 Android**。如需 Android 支持,建议改用 OkHttp 实现 WebSocket 层。

---

## 16. API 速查表

### CollabTableClient 完整方法

| 方法 | 说明 |
|------|------|
| **生命周期** | |
| `connect()` | 异步建立连接 |
| `close()` | 关闭客户端 (AutoCloseable) |
| `isConnected()` | 是否已连接 |
| `getTableId()` / `getUserName()` / `getCurrentUser()` | 元信息 |
| `getTableData()` | 读本地数据 (只读) |
| **监听** | |
| `addListener(listener)` | 添加监听器 |
| `removeListener(listener)` | 移除监听器 |
| **主表操作** | |
| `setCell(rowId, colId, value)` | 设置单元格 |
| `addRow(rowId, cells)` | 添加行 |
| `removeRow(rowId)` | 删除行 |
| `addColumn(colId, name, type)` | 添加列 (末尾) |
| `addColumn(colId, name, type, toIndex)` | 添加列 (指定位置) |
| `moveColumn(colId, toIndex)` | 移动列 |
| `rename(newName)` | 改表名 |
| `setEnumOptions(colId, options)` | 设置枚举选项 |
| `activate(rowId, colId)` | 通知"正在编辑" |
| **结构变更** | |
| `deleteColumn(colId)` | 删除主表列 |
| `renameColumn(colId, newName)` | 重命名主表列 |
| `setColumnType(colId, type)` | 修改主表列类型 |
| `replaceTable(newData)` | 全量替换 (HTTP + WS 两段式) |
| **嵌套子表** | |
| `nested(parentColId, bindKey)` | 返回子表助手 `NestedTable` |
| **其他** | |
| `createShowcase()` | 生成只读展示页 (Future) |
| `refresh()` | 手动刷新数据 (Future) |

### NestedTable 方法

与主表操作一一对应,全部同名,只是隐式带 `level=1` + `parentColId` + `bindKey`:

`setCell`, `addRow`, `removeRow`, `addColumn` (2 种重载), `setEnumOptions`, `activate`, `deleteColumn`, `renameColumn`, `setColumnType`

### 事件速查

| 事件 | 监听方法 | 关键字段 |
|------|---------|---------|
| 全量加载 | `onTableLoaded` | `data`, `fromRefresh` |
| 单元格 | `onCellSet` | `level`, `rowId`, `colId`, `value`, `parentColId`, `bindKey`, `by` |
| 加行 | `onRowAdd` | `level`, `rowId`, `cells`, `parentColId`, `bindKey`, `by` |
| 删行 | `onRowDel` | `level`, `rowId`, `parentColId`, `bindKey`, `by` |
| 加列 | `onColAdd` | `level`, `colId`, `name`, `colType`, `toIndex`, `parentColId`, `by` |
| 移动列 | `onColMove` | `colId`, `toIndex`, `by` |
| 改表名 | `onRename` | `name`, `by` |
| 枚举选项 | `onEnumOptions` | `level`, `colId`, `enumOptions`, `parentColId`, `by` |
| 在线用户 | `onPresence` | `users` (List\<UserInfo\>) |
| 正在编辑 | `onActivate` | `userName`, `level`, `rowId`, `colId`, `parentColId`, `bindKey` |
| 服务端错误 | `onError` | `msg`, `code` |
| 连接状态 | `onConnectionChange` | `status`, `detail` |
| 库内异常 | `onException` | `Throwable` |

### 列类型速查

| 类型 | 说明 | 值类型 |
|------|------|--------|
| `text` | 文本 | `String` |
| `number` | 数字 | `Number` |
| `date` | 日期 | `String` 或时间戳 |
| `link` | 链接 | `String` (URL) |
| `image` | 图片 | `String` (URL) |
| `enum` | 枚举 | `String` (必须是 `enumOptions` 之一) |
| `label` | 标签 | `String` |