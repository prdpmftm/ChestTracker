## 2.9.3 (beta 2)

### English — fixes in beta 2
- **Right-click take now actually works**: the item list widget only accepted the left mouse
  button, so the remote-take branch never ran. Both buttons are accepted now.
- **Opening the screen goes straight to the search screen**: with no memory bank loaded, the
  inventory button and the grave key use a default bank instead of redirecting to the bank manager.

### English — new: remote take (experimental)
- Right-click an item in the Chest Tracker list to take it from the closest container around you.
  The server checks config, permission, distance and a cooldown, then moves the items.
- All players can use it by default, no OP required (`remoteTakePermissionLevel: 0`).
- Hoppers and minecarts are never valid targets; containers can have their own permission level.
- Server options: `remoteTakeEnabled`, `remoteTakeMaxRangeBlocks`, `remoteTakePermissionLevel`,
  `remoteTakeCooldownMs`, `remoteTakeBlockedBlocks`, `remoteTakeBlockPermissions`.

### English — integrations
- Jade marks whether a preview comes from the memory bank or from server-synced containers.
- JEI warms the nearby cache on the first empty search.
- The Litematica material-list search button is translated.

### 中文 — beta 2 修复
- **右键取物现在真的能用了**：物品列表组件默认只接受左键，右键分支从来没被执行过。
  现在左右键都会处理。
- **打开界面直接进入搜索界面**：没有加载记忆库时，背包按钮和反引号键会用默认记忆库，
  不再跳到记忆库管理器。

### 中文 — 新增：远程取物（实验性）
- 在物品列表里右键物品，从附近的容器取出。服务端校验开关、权限、距离、冷却后再移动物品。
- 默认所有玩家可用，不需要 OP（`remoteTakePermissionLevel: 0`）。
- 漏斗和矿车永远不是目标；容器可以单独设权限等级。
- 配置项：`remoteTakeEnabled`、`remoteTakeMaxRangeBlocks`、`remoteTakePermissionLevel`、
  `remoteTakeCooldownMs`、`remoteTakeBlockedBlocks`、`remoteTakeBlockPermissions`。

### 中文 — 集成
- Jade 会标出预览来源（记忆库 / 服务器同步）。
- JEI 第一次搜索为空时会预热附近缓存。
- 投影材料列表的搜索按钮使用翻译文本。
