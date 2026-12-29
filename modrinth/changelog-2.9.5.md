## 2.9.5

### English
- **Fixed warehouse rescan & console spam**: Resolved an issue in large storage rooms where nearby containers were repeatedly rescanned roughly every 8 seconds and flooded server logs.
- **Server log switches**: Added `logNearbyContainerSync` and `logRemoteTake` to `config/chesttracker-server.json` (both `false` by default); routine sync and remote-take logs now default to `DEBUG`.
- **Unchanged snapshot skip**: Added content fingerprint comparison before sending sync batches, skipping redundant packets when nothing changed.
- **Cache-first mod integrations**: Jade, Litematica, WhereIsIt, and WTHIT now prioritize existing cached data instead of passively triggering full rescans.
- **Remote Take optimization**: Directly validates and reads the hinted target container before falling back to a radius scan, and tightens the default per-request cap to `2304` (configurable via `remoteTakeMaxPerRequest`).
- **Important**: Due to a Remote Take network protocol update, **both server and client must update to `2.9.5+1.21.11`**.

### 中文
- **修复大仓库高频重扫与刷屏**：修复大仓库场景下约每 8 秒重复扫描同步容器及控制台刷屏的问题。
- **新增服务端日志开关**：在 `config/chesttracker-server.json` 新增 `logNearbyContainerSync` 与 `logRemoteTake`（默认 `false`），常规日志默认降级为 `DEBUG`。
- **内容未变跳过重发**：下发前比对容器内容指纹，数据未变化时直接跳过重复发包，降低流量与 CPU 开销。
- **联动缓存优先**：Jade、Litematica、WhereIsIt 与 WTHIT 优先读取现有缓存，避免被动触发全量重扫。
- **远程拿取优化**：优先直查目标容器坐标再回退范围扫描，单次数量上限默认收紧为 `2304`（可由 `remoteTakeMaxPerRequest` 配置）。
- **重要提示**：因远程拿取网络协议变更，**服务端与客户端必须同步替换为 `2.9.5+1.21.11` 新 jar**。
