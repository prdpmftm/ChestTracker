## 2.9.1

### English — fixes
- **Search did nothing in singleplayer / on servers without the mod**: the WhereIsIt integration always
  returned "handled", so with no local data and no server sync the search stayed empty. It now falls back
  to WhereIsIt's own search when the server cannot sync.
- **Request spam while typing in the search bar**: client requests are throttled to one per 200 ms and
  search reuses the 5 second cache instead of asking every keystroke.
- **Possible NPE when switching dimension / closing the screen**: the nearby-item lookup now handles a
  null level.
- **Thread safety of the server rate-limit table**: replaced `HashMap` with `ConcurrentHashMap`.
- **Config visibility across threads**: `ServerLimitsConfig.current` is now `volatile`.
- **Item order after merging**: items merged from nearby containers are sorted with the current sort mode.

### 中文 — 修复
- **单人游戏 / 未安装模组的服务器上搜索没有任何结果**：WhereIsIt 集成原先总是返回“已处理”，
  本地没有数据、服务端又无法同步时搜索会是空的。现在服务端无法同步时会回退到 WhereIsIt 自己的搜索。
- **搜索框输入时刷请求**：客户端请求限制为 200 毫秒一次，搜索改用 5 秒缓存，不再每敲一个字就请求。
- **切维度 / 关闭界面时可能空指针**：附近容器查询对 `level` 做了判空。
- **服务端限流表的线程安全问题**：`HashMap` 换成 `ConcurrentHashMap`。
- **配置跨线程可见性**：`ServerLimitsConfig.current` 加了 `volatile`。
- **合并后的物品顺序**：从附近容器合并进来的物品会按当前排序规则重新排序。
