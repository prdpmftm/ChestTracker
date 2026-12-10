# Chest Tracker

[![Stars](https://img.shields.io/github/stars/prdpmftm/ChestTracker?style=for-the-badge&logo=github&logoColor=white&label=Stars&color=yellow)](https://github.com/prdpmftm/ChestTracker/stargazers)
[![Issues](https://img.shields.io/github/issues/prdpmftm/ChestTracker?style=for-the-badge&label=Issues&color=green)](https://github.com/prdpmftm/ChestTracker/issues)
[![Release](https://img.shields.io/github/v/release/prdpmftm/ChestTracker?style=for-the-badge&label=Release&color=blue)](https://github.com/prdpmftm/ChestTracker/releases)
[![License](https://img.shields.io/badge/License-LGPL--3.0-orange?style=for-the-badge)](LICENSE)
[![Fabric](https://img.shields.io/badge/Loader-Fabric-DBB69C?style=for-the-badge)]()
[![Build](https://github.com/prdpmftm/ChestTracker/actions/workflows/build.yml/badge.svg?branch=master)](https://github.com/prdpmftm/ChestTracker/actions/workflows/build.yml)

[English](README.md) | **中文**

Fabric 客户端存储/搜索模组 **Chest Tracker** 的 1.21.11 维护分支，由 **Mgmt_Dept** 维护。

基于 [JackFred2/ChestTracker](https://github.com/JackFred2/ChestTracker)（原作者 JackFred，LGPL-3.0-only）与
[ponuing/ChestTracker](https://github.com/ponuing/ChestTracker) 的 1.21.11 移植版本。

本分支新增/修改的内容：

- **服务端搜索半径限制**：半径默认跟随服务器 `view-distance`，登录时下发给客户端，
  限制 WhereIsIt 高亮和世界内名称渲染的距离；GUI 物品列表保持全图可查。
- **附近容器内容同步**：打开箱子追踪界面（或 Jade 提示、Litematica 材料列表）时，
  客户端向服务端请求一次附近容器内容，服务端扫描后回发；界面会自动刷新，
  未打开过的箱子也能显示物品。
- **高亮优化**：搜索时优先使用本地同步的容器数据，避免服务端逐方块暴力扫描和限流刷屏。
- **Litematica 0.26 兼容**：材料列表的搜索/统计按钮在 0.25.x 与 0.26.x 均可用。

## 使用方法

- 按 `Y` 按物品搜索（沿用 Where Is It 的快捷键）。
- 按 `GRAVE`（`` ` ``）打开主界面。点物品即可在当前维度搜索；用搜索栏和过滤器缩小范围。
- 界面左侧的图标是记忆库（每个维度一个），点击切换。
- 联机时服务端可能限制高亮/材料统计的距离上限（见下方“服务端配置”）。

更多说明见上游 wiki：https://docs.jackf.red/chest-tracker

## 翻译

游戏内文本沿用上游语言文件（含 `zh_cn`）。README 提供 [English](README.md) 与 [中文](README.zh-CN.md) 两个版本。

## 安装

客户端与服务端放置同一个 jar。

必需依赖：

- [Fabric API](https://modrinth.com/mod/fabric-api)
- [YACL](https://modrinth.com/mod/yacl)

已内嵌：WhereIsIt、Searchables。

## 服务端配置

首次启动生成 `config/chesttracker-server.json`：

```json
{
  "enabled": true,
  "maxRangeChunks": 0,
  "enforceItemListRange": false,
  "enforceSearchRange": true
}
```

| 字段 | 说明 |
| --- | --- |
| `enabled` | 是否启用限制 |
| `maxRangeChunks` | `0` = 跟随服务器视距；`>0` = 固定区块数 |
| `enforceItemListRange` | 是否限制 GUI 物品列表范围（默认关闭） |
| `enforceSearchRange` | 是否限制搜索/高亮范围（默认开启） |

修改后在服务器执行 `/reload` 或重启。

## 构建

需要 JDK 21：

```bash
# 1. 放入 Litematica / MaLiLib 的对应版本 jar（仅编译期需要，不随本仓库分发）
#    下载后放到 libs/
# 2. 构建
./gradlew build
```

产物在 `build/libs/`。

构建前置（依赖来自 ponuing 的 GitHub Packages）：

- `red.jackf:whereisit` 与 `red.jackf.jackfredlib:*` 需要凭据，设置环境变量
  `GITHUB_ACTOR` / `GITHUB_TOKEN`（token 需 `read:packages`），或先把这两个库
  `publishToMavenLocal` 到本机 `~/.m2`。

## 交流群

QQ 交流群：**1126223776**（问题反馈、使用交流）。

## 许可与署名

本项目沿用 **LGPL-3.0-only**，详见 [LICENSE](LICENSE)。

- 原作者：JackFred（[ChestTracker](https://github.com/JackFred2/ChestTracker)）
- 1.21.11 移植：ponuing（[仓库](https://github.com/ponuing/ChestTracker)）
- 本分支修改与维护：Mgmt_Dept

修改说明见 [NOTICE](NOTICE)。
