## 2.9.3 (beta 3)

### English — new
- **Pick the amount before taking**: right-clicking an item opens a small dialog with a slider and a
  number field; type a value or drag, then press Done. The server still clamps everything to one stack.
- **Nearby containers are sorted by distance** before the packet caps are applied, so a storage room
  is no longer cut off on one side.
- **Concurrent takes are safe**: the whole request runs on the server thread and re-checks that the
  container is still valid before every slot, so two players taking the same item cannot duplicate it.

### English — from beta 2
- Right-click take actually works now (the item list only accepted left clicks).
- The screen opens directly instead of detouring to the memory bank manager.
- Jade marks the preview source, JEI warms the cache, Litematica's search button is translated.

### 中文 — 新增
- **取物前可选数量**：右键物品会弹出一个带滑块和数字输入框的小窗口，拖动或直接输入数字，
  点确定后发送。服务端仍会限制最多一组。
- **附近容器按距离排序**：在应用数量上限之前先按距离排序，仓库不会再被"切掉一半"。
- **并发取物安全**：整个请求在服务端主线程执行，每个槽位操作前都会重新检查容器是否有效，
  两个玩家同时取同一物品不会复制。

### 中文 — 来自 beta 2
- 右键取物已经真正可用（之前物品列表只接受左键）。
- 打开界面直接进入搜索界面，不再先跳到记忆库管理器。
- Jade 标出来源、JEI 预热缓存、投影搜索按钮本地化。
