# 配置说明

## 服务端：`config/chesttracker-server.json`

首次启动自动生成；改完执行 `/reload` 或重启生效。

```json
{
  "enabled": true,
  "maxRangeChunks": 0,
  "enforceItemListRange": false,
  "enforceSearchRange": true,
  "nearbyContainerSyncEnabled": true,
  "nearbyContainerSyncPermissionLevel": 0,
  "nearbyContainerScanCooldownMs": 500,
  "remoteTakeEnabled": true,
  "remoteTakeMaxRangeBlocks": 0,
  "remoteTakePermissionLevel": 0,
  "remoteTakeCooldownMs": 400,
  "remoteTakeBlockedBlocks": ["minecraft:hopper"],
  "remoteTakeBlockPermissions": {}
}
```

| 字段 | 默认 | 说明 |
| --- | --- | --- |
| enabled | true | 总开关，关闭后不下发任何限额 |
| maxRangeChunks | 0 | 0 = 跟随服务器视距；>0 = 固定区块数 |
| enforceItemListRange | false | 是否限制 GUI 物品列表范围 |
| enforceSearchRange | true | 是否限制世界内高亮与名称渲染 |
| nearbyContainerSyncEnabled | true | 是否允许客户端请求附近容器内容 |
| nearbyContainerSyncPermissionLevel | 0 | 0 = 所有玩家；>0 = 需要对应权限等级 |
| nearbyContainerScanCooldownMs | 500 | 同一玩家两次扫描的最小间隔 |
| remoteTakeEnabled | true | 是否开启远程取物（右键物品列表） |
| remoteTakeMaxRangeBlocks | 0 | 0 = 跟随搜索半径；>0 = 固定方块数 |
| remoteTakePermissionLevel | 0 | **0 = 所有玩家都能用，不需要 OP** |
| remoteTakeCooldownMs | 400 | 同一玩家两次取物的最小间隔 |
| remoteTakeBlockedBlocks | ["minecraft:hopper"] | 永远不能取的方块 id，默认排除漏斗 |
| remoteTakeBlockPermissions | {} | 按方块 id 单独设权限等级，见下 |

### 权限等级对照

`remoteTakePermissionLevel` 和 `nearbyContainerSyncPermissionLevel` 用的是原版权限等级：

| 值 | 谁能用 |
| --- | --- |
| 0 | 所有玩家（默认，**不需要 OP**） |
| 1 | OP 等级 1 及以上 |
| 2 | OP 等级 2 及以上 |
| 3 | OP 等级 3 及以上 |
| 4 | 服务器所有者（OP 4） |

想限制成"只有管理员能远程取物"，把 `remoteTakePermissionLevel` 改成 4 即可。
LuckPerms 等权限插件给玩家发的原版 OP 等级同样生效。

### 按容器分权限组（可选）

`remoteTakeBlockPermissions` 可以给不同容器设不同等级，没列出的容器用
`remoteTakePermissionLevel`。这里的值只能让容器更严格，不能比全局更宽松。

```json
"remoteTakeBlockPermissions": {
  "minecraft:chest": 0,
  "minecraft:barrel": 0,
  "minecraft:trapped_chest": 0,
  "minecraft:shulker_box": 2,
  "minecraft:furnace": 1,
  "minecraft:blast_furnace": 1,
  "minecraft:smoker": 1,
  "minecraft:dropper": 3,
  "minecraft:dispenser": 3,
  "minecraft:ender_chest": 4
}
```

这样普通箱子所有玩家都能取，潜影盒要 OP 2，投掷器要 OP 3，末影箱只有服主能用。
漏斗在 `remoteTakeBlockedBlocks` 里，无论这里怎么配都不会被取。

### 安全建议

远程取物等于"隔着距离直接拿箱子里的东西"。默认开启对所有玩家可用，
适合小队/朋友服；公开生存服、经济服建议：

```json
{
  "remoteTakeEnabled": true,
  "remoteTakePermissionLevel": 4,
  "remoteTakeMaxRangeBlocks": 32,
  "remoteTakeCooldownMs": 1000
}
```

这样只有服主能用，且必须在 32 格内。

## 客户端

客户端配置在 Mod Menu → Chest Tracker → Config（或配置文件 `config/chesttracker.json`）。

与远程取物相关的只有入口，没有单独开关：

- 打开主界面（` 键）后，**右键**物品列表里的物品 → 向服务端请求从最近的容器取出。
- 左键仍然是搜索/高亮。
- 服务端未安装本模组、或关闭了该项时，右键不会有任何反应。

其他常用客户端设置：

| 设置 | 说明 |
| --- | --- |
| searchSettings.itemListRange | 物品列表范围（可被服务端限额压小） |
| searchSettings.searchRange | 搜索范围（影响高亮） |
| rendering.nameRange | 世界内名称渲染距离（4–24） |
| gui.gridWidth / gridHeight | 主界面网格大小 |
| storage.storageBackend | NBT（默认）/ JSON |
