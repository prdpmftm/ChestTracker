# Chest Tracker (Mgmt_Dept port)

Fabric client-side storage management and searching, maintained fork with **server-side search limits** and
**on-demand nearby container sync**.

Based on [Chest Tracker](https://modrinth.com/mod/chest-tracker) by JackFred and the 1.21.11 port by ponuing.
Licensed under LGPL-3.0.

## Features

- Remember the contents of containers you open, and search them later.
- **Server-side search radius**: the radius follows the server `view-distance` and is synced to clients,
  capping WhereIsIt highlights and in-world name rendering.
- **Nearby container sync**: opening the Chest Tracker screen (or a Jade tooltip / Litematica material list)
  asks the server for the contents of nearby containers, so containers you never opened are shown too.
- Highlights prefer locally synced data, avoiding the expensive server-side block scan.
- Litematica 0.25.x / 0.26.x material list integration.
- Chest minecarts and hopper minecarts are excluded from sync and search.

## 中文说明

Fabric 客户端存储/搜索模组，带**服务端搜索半径限制**与**按需的附近容器同步**。

- 记录打开过的容器，随时搜索。
- 服务端按 `view-distance` 下发搜索半径，限制高亮与名字渲染距离。
- 打开箱子追踪界面时向服务端请求附近容器内容，未打开过的箱子也能显示。
- 搜索优先使用本地同步数据，避免服务端逐方块扫描。
- 支持 Litematica 0.25.x / 0.26.x 材料列表。
- 箱子矿车与漏斗矿车不参与同步与搜索。

## Requirements

- [Fabric API](https://modrinth.com/mod/fabric-api)
- [YACL](https://modrinth.com/mod/yacl)

WhereIsIt and Searchables are embedded.

## Server configuration

`config/chesttracker-server.json` (generated on first start):

```json
{
  "enabled": true,
  "maxRangeChunks": 0,
  "enforceItemListRange": false,
  "enforceSearchRange": true
}
```

- `maxRangeChunks`: `0` = follow the server view-distance, `>0` = fixed chunk radius
- `nearbyContainerSyncEnabled`: allow clients to request nearby container contents
- `nearbyContainerSyncPermissionLevel`: `0` = all players, `>0` = operators only

Client and server use the same jar.

## Community

QQ group: **1126223776** (Chinese community for support and feedback).

中文交流群：**1126223776**

## Links

- Source: https://github.com/prdpmftm/ChestTracker
- Issues: https://github.com/prdpmftm/ChestTracker/issues
