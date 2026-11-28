# Chest Tracker（1.21.11）+ 服务端视距限制

基于社区移植版 `ponuing/ChestTracker` 的 `1.21.11` 分支构建，当前版本 2.9.0。

服务端功能：按**服务器视距**（`server.properties` 的 `view-distance`）自动决定搜索半径，
玩家登录时下发；客户端只把**世界内高亮/名称渲染**限制在这个半径内，
GUI 里的物品列表和全图搜索保持不变。

## 服务端配置

首次启动自动生成 `config/chesttracker-server.json`：

```json
{
  "enabled": true,
  "maxRangeChunks": 0,
  "enforceItemListRange": false,
  "enforceSearchRange": true
}
```

| 字段 | 说明 |
| --- | --- |
| `enabled` | 关掉后不下发任何限制 |
| `maxRangeChunks` | `0` = 跟随服务器视距（推荐，改视距即生效）；`>0` = 固定用这个区块数 |
| `enforceItemListRange` | 是否限制 GUI 物品列表范围，默认 `false`（保持全图可查） |
| `enforceSearchRange` | 是否限制搜索范围，也就是 WhereIsIt 高亮和世界内名字渲染，默认 `true` |
| `nearbyContainerSyncEnabled` | 是否允许客户端请求附近容器内容，默认 `true`；敏感服务器建议设 `false` |
| `nearbyContainerSyncPermissionLevel` | `0` = 所有玩家可用；`>0` = 仅 OP 可用 |
| `nearbyContainerScanCooldownMs` | 同一玩家两次扫描的最小间隔（毫秒），默认 `500` |

改完执行 `/reload`（或重启），会重新读取并给在线玩家重新下发。

启动日志会打印实际生效值，例如视距为 6 时：

```
Chest Tracker limits: 96 blocks (6 chunks) - itemList=false, search/highlights=true
```

## 附近容器内容同步（新）

除了上面的半径限制，服务端还会按客户端请求回发“玩家附近容器的内容”：

- 触发方式：**打开箱子追踪界面时**请求一次；Jade 提示框、Litematica 材料列表打开时也会请求。
  服务端对每个玩家做 0.5 秒节流，不做后台推送。
- 扫描范围：与限制半径一致（默认跟随服务器视距）。
- 只读已加载区块里的容器，单次最多回发 256 个容器、1024 个物品，避免大仓库把包撑爆。
- 用途：
  - 箱子追踪界面（按 G 打开）里会直接列出附近**没打开过**的箱子物品，数量和已记录容器合并去重；
  - Jade 提示框里，没打开过的箱子也能显示内容；
  - Litematica 材料列表的“附近材料”统计会包含这些容器（需要在 ChestTracker 配置里打开
    `兼容性 → Litematica → 计算附近材料`）。
- 没装模组的服务端、或客户端单人游戏时，这条链路不存在，行为与原本一致。

## 客户端行为

- 只对装了同一模组的客户端生效；原版客户端/没装模组的服务端不受影响。
- 收到限制后，世界里不会给半径外的容器描边、也不渲染它们的名字；
  GUI 搜索列表照旧可以查到全图记忆。
- 登录时聊天栏提示一次当前上限；断线后立即清除，单机不受影响。

## 安装

服务端与客户端放同一个 jar：

- 必需：Fabric API、YetAnotherConfigLib（YACL）
- 已内嵌：WhereIsIt 2.7.4、Searchables

## 构建

```bash
cd /root/workspace/chesttracker
JAVA_HOME=/usr/lib/jvm/java-21-openjdk-arm64 \
  /root/tools/gradle-9.8.2/bin/gradle build
```

依赖的 WhereIsIt / JackFredLib 已发布到本机 `~/.m2`（`mavenLocal()`）。

## 已验证

- 真实 Fabric 1.21.11 服务端（loader 0.18.2）加载，59 个模组，正常 `Done`
- 视距改为 6 后，启动日志输出 `96 blocks (6 chunks)`，配置项与预期一致
- 服务端无崩溃

## 兼容性

- **Litematica 0.25.x / 0.26.x**：材料列表的“搜索缺失物品”“材料统计”按钮均可用。
  0.26 去掉了 `exportType` 字段，模组改为反射读取（字段不存在时用固定偏移），不会因版本差异崩溃；
  相关注入点也设置了 `require = 0`，将来结构变化最多是按钮不显示，不会崩游戏。
- 服务端同时装 Jade 时会记录一条 `Failed to load plugin` 的 ERROR，不影响功能。

## 安全说明

- 半径、扫描范围完全由服务端决定，客户端只能“请求”，不能指定范围。
- 单次回发最多 256 个容器、1024 个物品；客户端缓存最多 256 个容器、2048 个物品。
- **箱子矿车和漏斗矿车不会被同步，也不会出现在搜索结果里**（普通箱子、木桶、熔炉、漏斗方块等不受影响）。
- 每个玩家默认 0.5 秒内最多扫描一次，另有全局 50ms 一次扫描的预算，防止多人同时请求打满 CPU。
- **注意**：该功能本质是“服务端授权透视”——开启时，玩家能看到附近所有容器内容（包括上锁容器，模组无法判断锁）。
  公共生存服建议把 `nearbyContainerSyncPermissionLevel` 调成 `2`（仅 OP），或直接关闭。

## 已知限制

- 服务端同时装 Jade 时会记录一条 `Failed to load plugin ... ChestTrackerJadePlugin` 的 ERROR：
  这是 Jade 主动反射加载客户端插件类被 `@Environment(CLIENT)` 拦下，不影响功能。
- 视距取的是服务器全局值，不是每个玩家各自的视距。
