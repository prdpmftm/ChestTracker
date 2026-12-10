# 箱子追踪（Mgmt_Dept 移植版）

## 条目字段

| 字段 | 内容 |
| --- | --- |
| 主要名称 | 箱子追踪（Mgmt_Dept 移植版） |
| 次要名称 | Chest Tracker (Mgmt_Dept port) |
| 简写名称 | ChestTracker、CT |
| 模组元素 | 存储、实用、辅助 |
| 支持平台 | 客户端、服务端 |
| 运作方式 | Fabric |
| 支持 MC 版本 | 1.21.11 |
| 相关链接 | GitHub：https://github.com/prdpmftm/ChestTracker<br>Modrinth：https://modrinth.com/mod/chest-tracker-mgmtdept |
| 封面 | 封面-720x450.png（720×450，16:10） |

---

## 正文

箱子追踪是一个客户端存储管理模组：它会记录你打开过的容器内容，之后按物品搜索，
并在世界里高亮这些容器的位置。

本条目是 1.21.11 的维护分支，在原版基础上增加了服务端搜索半径与附近容器同步。

**特性**

- 记录打开过的箱子、潜影盒、木桶，按维度分库，支持按名称、模组、标签筛选。
- 服务端可按视距限制搜索与高亮半径，防止跨图查箱子。
- 附近容器同步：向服务端请求附近容器，没打开过的箱子也能查到。
- 支持 Litematica 0.25.x / 0.26.x 材料统计；箱子矿车、漏斗矿车不参与搜索。

**使用**

- 按 `（反引号）打开主界面，左侧图标切换维度记忆库。
- 按 Y 搜索手中物品。
- 搜索栏可按物品名、模组、标签筛选；点击结果在世界中高亮。

**服务端配置**（`config/chesttracker-server.json`）

- `enabled`：总开关
- `maxRangeChunks`：搜索半径，0 = 跟随服务器视距
- `enforceSearchRange`：限制高亮与名称渲染，默认开启
- `nearbyContainerSyncEnabled` / `nearbyContainerSyncPermissionLevel`：附近同步开关与权限
- 修改后 `/reload` 生效

**依赖**

Fabric API、YACL；内嵌 WhereIsIt 与 Searchables，无需单独安装。
客户端与服务端使用同一个 jar。

**说明**

基于 JackFred 的 Chest Tracker 与 ponuing 的 1.21.11 移植版维护，遵循 LGPL-3.0 许可。
