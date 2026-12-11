## 2.9.3

### English
- **Remote take**: right-click an item in the list, pick an amount with the slider or the number field,
  then press Done. The server validates config, permission, distance, cooldown and the container,
  and moves only what actually exists. Hoppers and minecarts are never targets; shulker boxes can be
  taken (matched by item type, contents preserved). Concurrent requests are serialised on the server
  thread, so two players cannot duplicate the same stack.
- **Nearby sync rework**: a fixed six-chunk circle around the player, independent of the view
  distance. Scans are spread over server ticks (four chunks per tick) and sent in batches, so a
  warehouse of thousands of containers neither freezes the server nor hits the packet limit. The
  client replaces its older memory-bank entries with the synced data, so the item list shows every
  container in range instead of only the ones never opened before.
- **Search and in-world rendering stay on the v2.9.1-stable implementation**: no extra range filter,
  no distance sorting.
- **Integrations**: Jade marks whether a preview comes from the memory bank or from the server,
  JEI warms the cache on an empty search, and the Litematica material-list button is translated.
- **Direct open**: the inventory button and the grave key go straight to the search screen instead
  of the memory bank manager.
- **Server config**: `remoteTakeEnabled`, `remoteTakeMaxRangeBlocks`, `remoteTakePermissionLevel`,
  `remoteTakeCooldownMs`, `remoteTakeBlockedBlocks`, `remoteTakeBlockPermissions`.

### 中文
- **远程取物**：在物品列表右键，用滑块或输入框选数量，点确定。服务端校验开关、权限、距离、
  冷却和容器本身，只移动真实存在的数量。漏斗和矿车永远不是目标；潜影盒可以取（按物品类型匹配，
  内容保留）。并发请求在服务端主线程串行处理，两个玩家不会复制同一组物品。
- **附近同步重做**：以玩家为中心固定六区块的圆形范围，不再受视距影响。扫描分散到多个 tick
  （每 tick 四个区块）并分批发送，上千个容器的仓库既不会卡服也不会超包大小。客户端会用它替换
  记忆库里的旧记录，物品列表显示范围内所有容器，而不只是没打开过的。
- **搜索与世界内渲染保持 v2.9.1-stable 的实现**：没有额外范围过滤，没有距离排序。
- **集成**：Jade 标出来源，JEI 空搜索时预热缓存，投影材料列表按钮本地化。
- **直接打开**：背包按钮和反引号键直接进入搜索界面，不再先跳记忆库管理器。
- **服务端配置**：`remoteTakeEnabled`、`remoteTakeMaxRangeBlocks`、`remoteTakePermissionLevel`、
  `remoteTakeCooldownMs`、`remoteTakeBlockedBlocks`、`remoteTakeBlockPermissions`。
