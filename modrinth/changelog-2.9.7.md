## 2.9.7

### English
- **Fixed `custom_payload` disconnect**: Removed custom Remote Take packets and switched to `/chesttracker take <item> [count] [x y z]` (works even without the client mod; GUI flow unchanged, no long SNBT for shulker boxes).
- **OP-only Remote Take**: Locked `/chesttracker take` and `/chesttracker area ...` to OP level 2+ (`remoteTakePermissionLevel = 2`).
- **Real inventory & stack-size cap**: Dynamically caps take amounts by real free inventory space (64 / 16 / 1) and full `DataComponents` (filled shulker boxes counted separately; excess stays in containers).
- **Marked take areas**: Added `/chesttracker area pos1|pos2|add|point|list|remove|clear` persisted server-wide in `config/chesttracker-take-areas.json`; remote take is strictly limited to marked areas while unmarked containers retain full sync & previews.
- **OP hover tooltip**: Shows `Remote takeable: <count>` for OP level 2+ from local cache only.
- **Important**: **Both server and client must update to `2.9.7+1.21.11`**.

### 中文
- **修复 `custom_payload` 掉线**：移除远程拿取自定义网络包，改用 `/chesttracker take <item> [count] [x y z]`（原版客户端也可使用，UI 交互不变，潜影盒不拼超长 SNBT）。
- **OP 权限硬锁定**：`/chesttracker take` 与 `/chesttracker area ...` 仅限 OP 2+ 使用（默认 `remoteTakePermissionLevel = 2`）。
- **真实堆叠与背包容量动态限额**：严格按 64 / 16 / 1 堆叠上限与完整组件计算（潜影盒单独匹配），多余物品保留在原容器内不掉地不吞物。
- **多区域 / 单点标记**：新增 `/chesttracker area pos1|pos2|add|point|list|remove|clear` 并持久化至 `config/chesttracker-take-areas.json` 全服共享；未标记容器仍保留完整同步与预览功能。
- **OP 悬浮提示**：OP 2+ 悬停物品时基于本地缓存显示 `可远程拿取: <数量>`。
- **重要提示**：**服务端与客户端必须同步更新至 `2.9.7+1.21.11`**。
