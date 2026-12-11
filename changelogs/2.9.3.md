## 2.9.3 (beta)

### English — new: remote take (experimental)
- **Right-click an item in the Chest Tracker list to take it from the closest container around you.**
  The client only sends the intent; the server checks the config, permission level, distance and a
  cooldown, then moves the items and reports the result.
- **All players can use it by default, no OP required** (`remoteTakePermissionLevel: 0`).
- **Hoppers are never a valid target**, and neither are chest/hopper minecarts.
- New server options in `config/chesttracker-server.json`:
  `remoteTakeEnabled` (default `true`), `remoteTakeMaxRangeBlocks` (0 = search radius),
  `remoteTakePermissionLevel` (0 = everyone), `remoteTakeCooldownMs` (400 ms).
- The server always picks the closest loaded container that holds the item and never moves more than
  one stack per request. Every take is written to the server log.

### English — from 2.9.2
- Synced containers now respect the player's search range as well as the server limit.
- In-world names are capped by the same radius.
- Minecart exclusion uses one entity query per search instead of one per result.

### 中文 — 新增：远程取物（实验性）
- **在箱子追踪界面里右键物品，就能从最近的容器里把它取出来。**
  客户端只发送请求，由服务端校验开关、权限、距离和冷却后移动物品并回传结果。
- **默认所有玩家可用，不需要 OP**（`remoteTakePermissionLevel: 0`）。
- **漏斗永远不会被当作取物目标**，箱子矿车、漏斗矿车同样排除。
- 服务端新增配置：`remoteTakeEnabled`（默认开）、`remoteTakeMaxRangeBlocks`（0 = 跟随搜索半径）、
  `remoteTakePermissionLevel`（0 = 所有玩家）、`remoteTakeCooldownMs`（400 毫秒）。
- 服务端总是选择最近的、存有该物品的已加载容器，单次最多移动一组；每次取物都会写进服务端日志。

### 中文 — 包含 2.9.2 的修复
- 附近同步的容器会遵守玩家的搜索范围和服务端限额中较小的那个。
- 世界内名称渲染使用同一个半径上限。
- 排除箱子矿车改为整批结果只查询一次实体。
