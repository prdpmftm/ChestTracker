# Chest Tracker

[![Stars](https://img.shields.io/github/stars/prdpmftm/ChestTracker?style=for-the-badge&logo=github&logoColor=white&label=Stars&color=yellow)](https://github.com/prdpmftm/ChestTracker/stargazers)
[![Issues](https://img.shields.io/github/issues/prdpmftm/ChestTracker?style=for-the-badge&label=Issues&color=green)](https://github.com/prdpmftm/ChestTracker/issues)
[![Version](https://img.shields.io/badge/Version-V2.9.5-blue?style=for-the-badge)](https://github.com/prdpmftm/ChestTracker/releases)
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
| **低开销附近容器同步** | 按需分片扫描周围未打开过的容器，并在下发前进行内容指纹比对——内容未变化时跳过重复发包，彻底消除大型仓库刷屏与高负载。 |
| **远程拿取（RemoteTake）** | 在界面中右键物品即可选择数量从附近容器直接取物，优先直查目标容器坐标，支持距离、权限、方块黑名单与单次上限校验。 |
| **多模组联动兼容** | 适配 **Litematica**（0.25.x / 0.26.x）、**Jade**、**WTHIT**、**WhereIsIt**、**JEI**（书签搜索）与 **ShulkerBoxTooltip**，优先复用本地缓存，避免被动触发全量重扫。 |

## 使用方法

- 按 `` ` ``（`GRAVE`）打开 Chest Tracker 主界面：左键点击物品高亮对应容器，右键选择数量远程取物。
- 在物品或 JEI 书签上悬停按 `Y`，通过 WhereIsIt 高亮搜索存放位置。
- 准星指向任意容器按 `H`，直接搜索该容器内的物品。
- 界面左侧图标可切换不同维度的记忆库。

更多基础用法可参考上游文档：https://docs.jackf.red/chest-tracker

## 安装与配置提示

> **重要提示：服务端与客户端必须安装同版本 jar（`2.9.5+1.21.11`）。** 新旧版本混用会导致远程拿取数据包协议不兼容。

必需依赖：

- [Fabric API](https://modrinth.com/mod/fabric-api)
- [YACL (YetAnotherConfigLib)](https://modrinth.com/mod/yacl)

已内嵌：WhereIsIt、Searchables。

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
| `logNearbyContainerSync` | `false` | 是否以 `INFO` 输出常规同步日志（关闭时为 `DEBUG`） |
| `remoteTakeEnabled` | `true` | 是否开启远程拿取功能 |
| `remoteTakePermissionLevel` | `0` | 远程拿取所需原版权限等级 |
| `remoteTakeMaxPerRequest` | `2304` | 单次远程拿取的最大物品数量（默认满背包 36 组） |
| `logRemoteTake` | `false` | 是否以 `INFO` 输出常规远程拿取日志（关闭时为 `DEBUG`） |

修改配置后，在服务端执行 `/reload` 或重启即可生效。

## 构建

需要 **JDK 21**：

```bash
scripts/fetch-deps.sh
./gradlew build
```

构建产物位于 `build/libs/`。

## 许可与致谢

本项目沿用 **LGPL-3.0-only** 协议，详见 [LICENSE](LICENSE)。

- 原作者：**JackFred**（[JackFred2/ChestTracker](https://github.com/JackFred2/ChestTracker)）
- 1.21.11 移植：**ponuing**（[ponuing/ChestTracker](https://github.com/ponuing/ChestTracker)）
- 服务端限制与附近容器同步：**Mgmt_Dept**
- 当前维护与性能优化：**prdpmftm**
