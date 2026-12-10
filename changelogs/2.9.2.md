## 2.9.2

### English — fixes
- **Nearby containers ignored your search range**: containers synced from the server were shown
  even when they were outside the configured search distance, because the server sends everything
  inside its own limit. They now use the smaller of the player range and the server limit.
- **In-world names ignored the server limit**: container names are now capped by the same radius
  as the search.
- **Faster minecart exclusion**: chest/hopper minecarts are collected with one entity query for
  the whole result set instead of one query per search result.
- **/reload after changing the server config** re-sends the limits to online players.

### English — includes the unreleased 2.9.1 follow-ups
- Jade entrypoint no longer crashes a dedicated server: it moved to the common source set and
  resolves the client preview reflectively.
- Nearby sync is hardened against modded containers that return null item stacks; the request
  throttle is reset on disconnect.
- The nearby-container cache is cleared on dimension change.
- The configured server radius is clamped, and one container is capped at the payload limit.

### 中文 — 修复
- **附近容器不遵守玩家的搜索范围**：服务端会把它限制半径内的容器全部发下来，
  即使超出玩家设置的搜索距离也会显示。现在取「玩家范围」和「服务端限额」中较小的一个。
- **世界内名字渲染不遵守服务端限额**：现在和搜索使用同一个半径上限。
- **排除箱子矿车更快**：整批结果只查询一次实体，而不是每个结果查一次。
- **修改服务端配置后 /reload** 会给在线玩家重新下发限额。

### 中文 — 包含未发布的 2.9.1 后续修复
- Jade 入口不再导致专用服务器崩溃（移到 common 源集，客户端预览用反射获取）。
- 附近同步对返回 null 物品的模组容器做了防护；断线时重置请求节流。
- 切换维度时清理附近容器缓存。
- 服务端配置的半径会被限制在合理范围，单个容器物品数对齐网络包上限。
