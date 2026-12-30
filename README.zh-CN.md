<div align="center">

<h1>Chest Tracker</h1>

<p>Fabric 1.21.11 · 低开销附近容器同步与远程拿取优化版</p>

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
> **服务端与客户端必须同时安装同版本 jar**，新旧版本混用会导致附近容器同步或远程拿取失败。

> [!TIP]
> 从 [Releases](https://github.com/prdpmftm/ChestTracker/releases) 下载最新版 jar，放入服务端与客户端的 `mods/` 目录重启即可；常规同步日志默认关闭。

## 核心特性

- **增量附近容器同步**：仅读取已加载区块，支持同物品合并瘦身与多玩家并发排队，首次全量同步后仅下发变动与移除项。
- **远程拿取（直查 + 跨箱补齐）**：界面右键物品即可取物，优先直查目标容器，数量不足时自动从范围内其他合规容器补齐。
- **搜索防抖与渲染上限**：搜索框自带防抖与物品预聚合缓存，搜索高亮与容器名称标签按距离排序限流（默认 `64`，可调），手机端更流畅。
- **服务端范围限制**：统一约束搜索高亮与世界内容器名称的可见范围，同时保留记忆库完整检索。
- **常用模组联动**：兼容 **Litematica**、**Jade**、**WTHIT**、**WhereIsIt**、**JEI** 与 **ShulkerBoxTooltip**，优先复用本地缓存不反复触发重扫。

## 安装与依赖

- **必需依赖**：[Fabric API](https://modrinth.com/mod/fabric-api)、[YACL](https://modrinth.com/mod/yacl)
- **内嵌说明**：已内嵌 `WhereIsIt 2.7.4+1.21.11`（含 `JackFredLib 0.10.6+1.21.11`）与 `Searchables 1.21.11-1.0.2`，无需单独下载；请勿与不兼容的独立 `whereisit` 版本混装以免冲突。

## 服务端配置（`config/chesttracker-server.json`）

首次启动服务端自动生成，修改后可执行 `/chesttracker reload`（OP / 控制台）免重启热重载：

- `enabled`（`true`）/ `maxRangeChunks`（`0`）：启用范围限制（`0` = 跟随服务端默认）。
- `nearbyContainerSyncEnabled`（`true`）/ `nearbyContainerSyncPermissionLevel`（`0`）：附近容器同步开关与最低权限等级。
- `nearbyContainerScanCooldownMs`（`500`）：单名玩家扫描冷却时间（毫秒）。
- `nearbyContainerMaxConcurrentScans`（`2`）/ `nearbyContainerChunksPerTick`（`4`）：最大并发扫描数与每 tick 扫描区块数。
- `logNearbyContainerSync`（`false`）/ `logRemoteTake`（`false`）：常规同步与远程拿取日志是否输出为 `INFO`（默认关闭）。
- `remoteTakeEnabled`（`true`）/ `remoteTakeMaxPerRequest`（`2304`）：远程拿取开关与单次最大数量上限。

## 许可与致谢

**LGPL-3.0-only**，详见 [LICENSE](LICENSE)。致谢：**JackFred**、**ponuing**、**Mgmt_Dept**、**prdpmftm**。
