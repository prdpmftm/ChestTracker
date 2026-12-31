<div align="center">

<h1>Chest Tracker</h1>

<p>Fabric 1.21.11 · 低开销附近容器同步与 OP 指令远程拿取优化版</p>

<p>
  <a href="https://github.com/prdpmftm/ChestTracker/releases"><img src="https://img.shields.io/github/v/release/prdpmftm/ChestTracker?label=Latest%20Release&style=flat" alt="Latest Release"></a>
  <a href="https://github.com/prdpmftm/ChestTracker/releases"><img src="https://img.shields.io/github/downloads/prdpmftm/ChestTracker/total?label=Downloads&style=flat" alt="Downloads"></a>
  <a href="https://github.com/prdpmftm/ChestTracker/actions/workflows/build.yml"><img src="https://img.shields.io/github/actions/workflow/status/prdpmftm/ChestTracker/build.yml?branch=master&label=Actions&style=flat" alt="Actions"></a>
  <a href="https://github.com/prdpmftm/ChestTracker"><img src="https://img.shields.io/badge/Platform-Fabric%201.21.11%20%2F%20Java%2021-DBB69C?style=flat" alt="Platform: Fabric 1.21.11 / Java 21"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-LGPL--3.0-blue?style=flat" alt="License: LGPL-3.0"></a>
</p>

<p><a href="README.md">English</a> | <strong>中文</strong></p>

</div>

基于 [JackFred2/ChestTracker](https://github.com/JackFred2/ChestTracker)（原作者）、[ponuing/ChestTracker](https://github.com/ponuing/ChestTracker)（1.21.11 移植）与 **Mgmt_Dept**（服务端范围限制与同步），当前由 **prdpmftm** 维护与性能优化。

> [!IMPORTANT]
> **服务端与客户端必须同时安装同版本 jar（`2.9.7+1.21.11`）**，新旧版本混用会导致附近容器同步协议不匹配。

> [!TIP]
> 从 [Releases](https://github.com/prdpmftm/ChestTracker/releases) 下载最新版 jar，放入服务端与客户端的 `mods/` 目录重启即可；常规同步日志默认关闭。

## 核心特性

- **增量附近容器同步**：仅读取已加载区块，支持单箱同物品合并瘦身与多玩家并发排队，首次全量后仅传差异；未标记容器仍对所有玩家完整保留同步、搜索与预览。
- **远程拿取改用指令（仅 OP 2+）**：移除远程拿取自定义网络包（彻底修复 `custom_payload` 掉线），改用 `/chesttracker take`（未装客户端 mod 也能用），原有 UI 与右键交互保持不变。
- **真实堆叠与背包容量动态限额**：取物上限按 `min(标记区域内可取数量, 背包真实剩余可装数量)` 动态计算，严格区分 64 / 16 / 1 堆叠与完整组件（装有物品的潜影盒单独计算，超出部分保留在原容器内不掉地不吞物）。
- **多区域 / 单点标记与 OP 悬浮提示**：通过 `/chesttracker area ...` 标记全服共享取物区域（持久化于 `config/chesttracker-take-areas.json`），严格隔离未标记容器；OP 2+ 鼠标悬停物品时基于本地缓存显示 `可远程拿取: <数量>`。
- **流畅体验与模组联动**：搜索防抖、物品预聚合缓存、高亮与名称渲染数量上限（默认 `64`），并兼容 **Litematica**、**Jade**、**WTHIT**、**WhereIsIt**、**JEI** 与 **ShulkerBoxTooltip**。

## 服务端指令（仅 OP 2+ 可用）

- `/chesttracker take <item> [count] [x y z]`：从已标记取物区域取出匹配物品（数量不足时自动跨箱补齐）。
- `/chesttracker area pos1 [x y z]` / `pos2 [x y z]`：记录当前或指定坐标为对角点（按玩家独立存储，须同维度）。
- `/chesttracker area add <name>`：将 `pos1` 与 `pos2` 保存为全服共享取物区域。
- `/chesttracker area point <name> [x y z]`：将单个容器坐标保存为 1×1×1 取物区域。
- `/chesttracker area list` / `remove <name>` / `clear`：查看、删除或清空全部已标记取物区域。
- `/chesttracker reload`：免重启热重载 `chesttracker-server.json` 与 `chesttracker-take-areas.json`。

## 安装与依赖

- **必需依赖**：[Fabric API](https://modrinth.com/mod/fabric-api)、[YACL](https://modrinth.com/mod/yacl)
- **内嵌说明**：已内嵌 `WhereIsIt 2.7.4+1.21.11`（含 `JackFredLib 0.10.6+1.21.11`）与 `Searchables 1.21.11-1.0.2`，无需单独下载；请勿与不兼容的独立 `whereisit` 版本混装以免冲突。

## 服务端配置（`config/chesttracker-server.json`）

首次启动服务端自动生成，修改后可执行 `/chesttracker reload` 免重启热重载：

- `enabled`（`true`）/ `maxRangeChunks`（`0`）：启用范围限制（`0` = 跟随服务端默认）。
- `nearbyContainerSyncEnabled`（`true`）/ `nearbyContainerSyncPermissionLevel`（`0`）：附近容器同步开关与最低权限等级。
- `nearbyContainerScanCooldownMs`（`500`）：单名玩家扫描冷却时间（毫秒）。
- `nearbyContainerMaxConcurrentScans`（`2`）/ `nearbyContainerChunksPerTick`（`4`）：最大并发扫描数与每 tick 扫描区块数。
- `logNearbyContainerSync`（`false`）/ `logRemoteTake`（`false`）：常规同步与远程拿取日志是否输出为 `INFO`（默认关闭）。
- `remoteTakeEnabled`（`true`）/ `remoteTakePermissionLevel`（`2`）：远程拿取开关与权限等级（硬锁定 OP `>= 2`）。
- `remoteTakeMaxPerRequest`（`2304`）：防异常请求的全局安全兜底上限（实际仍受背包真实剩余容量限制）。

## 许可与致谢

**LGPL-3.0-only**，详见 [LICENSE](LICENSE)。致谢：**JackFred**、**ponuing**、**Mgmt_Dept**、**prdpmftm**。
