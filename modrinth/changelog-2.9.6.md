## 2.9.6

### English
- **Incremental delta sync**: Only changed/added containers and removed positions are sent after the initial full snapshot.
- **Slimmer packets & loaded-chunk-only scans**: Merges identical item stacks within each container before sending, skips empty containers, and strictly avoids loading unloaded chunks.
- **Concurrent scan queue & `/chesttracker reload`**: Configurable `nearbyContainerMaxConcurrentScans` (default `2`), `nearbyContainerChunksPerTick` (default `4`), and OP command `/chesttracker reload`.
- **Client smoothness & highlight caps**: 120 ms search debounce, pre-aggregated item caching, and configurable closest-first render limits (`maxHighlights` / `maxNameLabels`, default `64`).
- **Cross-container Remote Take**: Automatically tops up remaining items from other valid containers in range when the first container does not have enough.
- **Important**: Due to the incremental sync protocol update, **both server and client must update to `2.9.6+1.21.11`**.

### 中文
- **增量同步**：首次全量同步后仅下发新增/变更容器与已移除坐标，大幅降低大仓库流量与开销。
- **同物品合并瘦身与安全扫区**：发送前合并单箱内同种同组件物品堆叠、跳过空箱，并严防隐式加载区块。
- **并发扫描限流与热重载指令**：新增 `nearbyContainerMaxConcurrentScans`（默认 `2`）、`nearbyContainerChunksPerTick`（默认 `4`）及 OP 指令 `/chesttracker reload`。
- **客户端流畅度与渲染上限**：新增 `120ms` 搜索防抖、同步物品预聚合缓存，以及按距离排序的高亮/名称渲染上限（默认 `64`，可配置）。
- **远程拿取跨箱补齐**：首个目标容器数量不足时，自动从范围内其他合规容器补齐剩余数量。
- **重要提示**：因增量同步网络协议变更，**服务端与客户端必须同步更新至 `2.9.6+1.21.11`**。
