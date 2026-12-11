## 2.9.3 (beta 4)

### English — base
- **Search and in-world rendering go back to the v2.9.1-stable implementation**: the extra range
  filter and the synced-content override added in 2.9.2/2.9.3 are removed. Only the features below
  are layered on top of that stable base.

### English — remote take
- Right-click an item to open an amount dialog: drag the slider or type a number, then press Done.
- **The 64 item cap is gone**: you can ask for any amount up to the stack you see (the server still
  clamps every request to 4096 and moves only what the container actually holds).
- All players can use it by default, no OP required; per-container permission levels are available.
- Hoppers and minecarts are never targets; shulker boxes **can** be taken.
- Concurrent takes are safe: the request runs on the server thread and re-checks the container
  before every slot.

### English — integrations
- Jade marks the preview source, JEI warms the nearby cache, Litematica's search button is translated.
- The screen opens directly instead of detouring to the memory bank manager.

### 中文 — 基底
- **搜索与世界内渲染回到 v2.9.1-stable 的实现**：2.9.2/2.9.3 加的额外范围过滤和同步覆盖已移除。
  下面这些功能是在这个稳定版本基础上叠加的。

### 中文 — 远程取物
- 右键物品弹出数量窗口：拖动滑块或直接输入数字，点确定。
- **64 个的上限已去掉**：可以按界面上显示的数量取（服务端仍限制单次最多 4096，并且只取容器里真实存在的数量）。
- 默认所有玩家可用，不需要 OP；支持按容器类型单独设权限。
- 漏斗和矿车永远不会被当作目标；潜影盒**可以**取。
- 并发安全：请求在服务端主线程执行，每个槽位操作前都会重新检查容器。

### 中文 — 集成
- Jade 标出来源、JEI 预热缓存、投影搜索按钮本地化。
- 打开界面直接进入搜索界面，不再跳到记忆库管理器。
