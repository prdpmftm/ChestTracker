# Chest Tracker

[![Stars](https://img.shields.io/github/stars/prdpmftm/ChestTracker?style=for-the-badge&logo=github&logoColor=white&label=Stars&color=yellow)](https://github.com/prdpmftm/ChestTracker/stargazers)
[![Issues](https://img.shields.io/github/issues/prdpmftm/ChestTracker?style=for-the-badge&label=Issues&color=green)](https://github.com/prdpmftm/ChestTracker/issues)
[![Version](https://img.shields.io/badge/Version-V2.9.6-blue?style=for-the-badge)](https://github.com/prdpmftm/ChestTracker/releases)
[![License](https://img.shields.io/badge/License-LGPL--3.0-orange?style=for-the-badge)](LICENSE)
[![Fabric](https://img.shields.io/badge/Loader-Fabric_1.21.11-DBB69C?style=for-the-badge)]()
[![Build](https://github.com/prdpmftm/ChestTracker/actions/workflows/build.yml/badge.svg?branch=master)](https://github.com/prdpmftm/ChestTracker/actions/workflows/build.yml)

[English](README.md) | **中文**

Minecraft **1.21.11**（Fabric，Java 21）存储管理与物品检索模组 **Chest Tracker**，当前由 **prdpmftm** 维护与性能优化。

本项目基于 [JackFred2/ChestTracker](https://github.com/JackFred2/ChestTracker)（原作者 **JackFred**，LGPL-3.0-only）、[ponuing/ChestTracker](https://github.com/ponuing/ChestTracker)（1.21.11 移植）以及 **Mgmt_Dept**（服务端范围限制与附近容器同步）。

## 核心特性

| 特性 | 说明 |
| --- | --- |
| **服务端搜索范围限制** | 服务端统一下发距离限制，约束 WhereIsIt 高亮与世界内名称显示范围，同时保持记忆库可查。 |
| **低开销增量容器同步** | 仅读取已加载区块分片扫描，支持多玩家并发队列限流、单箱同物品合并瘦身与按容器坐标增量同步——未变动跳过发包，局部变动仅传差异。 |
| **远程拿取（支持跨箱补齐）** | 在界面右键物品选择数量即可直接取物，优先直查目标容器并在数量不足时自动从范围内其他同类容器补齐，完整保留距离、权限、黑名单与上限校验。 |
| **客户端与手机端流畅度** | 搜索框支持防抖输入，物品列表预聚合缓存，搜索高亮与容器名称标签均按距离排序限制最大渲染数量（默认 `64`，可在设置中调整）。 |
| **多模组联动兼容** | 适配 **Litematica**（0.25.x / 0.26.x）、**Jade**、**WTHIT**、**WhereIsIt**、**JEI**（书签搜索）与 **ShulkerBoxTooltip**，优先复用本地缓存，避免被动触发全量重扫。 |

## 使用方法

- 按 `` ` ``（`GRAVE`）打开 Chest Tracker 主界面：左键点击物品高亮对应容器，右键选择数量远程取物。
- 在物品或 JEI 书签上悬停按 `Y`，通过 WhereIsIt 高亮搜索存放位置。
- 准星指向任意容器按 `H`，直接搜索该容器内的物品。
- 界面左侧图标可切换不同维度的记忆库。
- 服主或 OP（权限等级 2+ / 控制台）可执行 `/chesttracker reload` 免重启热重载服务端配置。

更多基础用法可参考上游文档：https://docs.jackf.red/chest-tracker

## 安装与配置提示

> **重要提示：服务端与客户端必须同步更新并安装同版本 jar（`2.9.6+1.21.11`）。** 新旧版本混用会导致增量同步与远程拿取数据包协议不兼容。

必需依赖：

- [Fabric API](https://modrinth.com/mod/fabric-api)（`>=0.140.0+1.21.11`）
- [YACL (YetAnotherConfigLib)](https://modrinth.com/mod/yacl)（`>=3.8.1+1.21.11-fabric`）

已内嵌依赖（无需单独下载）：

- **WhereIsIt** `2.7.4+1.21.11`（内含 **JackFredLib** `0.10.6+1.21.11`）——为保证 1.21.11 开箱即用而继续保留内嵌，请避免同时放入不兼容版本的独立 `whereisit` jar 以防升级冲突。
- **Searchables** `1.21.11-1.0.2`

### 服务端配置（`config/chesttracker-server.json`）

首次启动服务端后自动生成，常用配置项如下：

```json
{
  "enabled": true,
  "maxRangeChunks": 0,
  "enforceItemListRange": false,
  "enforceSearchRange": true,
  "nearbyContainerSyncEnabled": true,
  "nearbyContainerSyncPermissionLevel": 0,
  "nearbyContainerScanCooldownMs": 500,
  "nearbyContainerMaxConcurrentScans": 2,
  "nearbyContainerChunksPerTick": 4,
  "logNearbyContainerSync": false,
  "remoteTakeEnabled": true,
  "remoteTakeMaxRangeBlocks": 0,
  "remoteTakePermissionLevel": 0,
  "remoteTakeCooldownMs": 400,
  "remoteTakeMaxPerRequest": 2304,
  "logRemoteTake": false
}
```

| 配置项 | 默认值 | 说明 |
| --- | --- | --- |
| `enabled` | `true` | 是否启用服务端搜索范围限制 |
| `maxRangeChunks` | `0` | `0` = 跟随服务端默认范围；`>0` = 固定区块半径 |
| `enforceItemListRange` | `false` | 是否限制 GUI 物品列表统计范围 |
| `enforceSearchRange` | `true` | 是否限制搜索高亮与世界内名称显示范围 |
| `nearbyContainerSyncEnabled` | `true` | 是否允许客户端同步附近容器内容 |
| `nearbyContainerSyncPermissionLevel` | `0` | 所需原版权限等级（`0` = 所有玩家，`2` = OP） |
| `nearbyContainerScanCooldownMs` | `500` | 单名玩家两次扫描之间的最小冷却时间（毫秒） |
| `nearbyContainerMaxConcurrentScans` | `2` | 服务端同时进行的最大扫描任务数（超出自动排队） |
| `nearbyContainerChunksPerTick` | `4` | 每个扫描任务每 tick 扫描的已加载区块数 |
| `logNearbyContainerSync` | `false` | 是否以 `INFO` 输出常规同步日志（关闭时为 `DEBUG`） |
| `remoteTakeEnabled` | `true` | 是否开启远程拿取功能 |
| `remoteTakePermissionLevel` | `0` | 远程拿取所需原版权限等级 |
| `remoteTakeMaxPerRequest` | `2304` | 单次远程拿取的最大物品数量（默认满背包 36 组） |
| `logRemoteTake` | `false` | 是否以 `INFO` 输出常规远程拿取日志（关闭时为 `DEBUG`） |

修改配置后，在服务端执行 `/chesttracker reload`（或 `/reload` / 重启）即可立即生效。

## 构建

构建工具需 JDK 25 运行 Gradle（Fabric Loom `1.18.4`），产物字节码仍严格编译为 **Java 21**（适配 MC `1.21.11`）：

```bash
scripts/fetch-deps.sh
./gradlew build
```

构建产物位于 `build/libs/`。推送版本 tag（如 `v2.9.6+1.21.11`）将通过 GitHub Actions 自动构建并上传 jar 至 Releases 页面。

## 许可与致谢

本项目沿用 **LGPL-3.0-only** 协议，详见 [LICENSE](LICENSE)。

- 原作者：**JackFred**（[JackFred2/ChestTracker](https://github.com/JackFred2/ChestTracker)）
- 1.21.11 移植：**ponuing**（[ponuing/ChestTracker](https://github.com/ponuing/ChestTracker)）
- 服务端限制与附近容器同步：**Mgmt_Dept**
- 当前维护与性能优化：**prdpmftm**
