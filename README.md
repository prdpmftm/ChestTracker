# Chest Tracker

[![Stars](https://img.shields.io/github/stars/prdpmftm/ChestTracker?style=for-the-badge&logo=github&logoColor=white&label=Stars&color=yellow)](https://github.com/prdpmftm/ChestTracker/stargazers)
[![Issues](https://img.shields.io/github/issues/prdpmftm/ChestTracker?style=for-the-badge&label=Issues&color=green)](https://github.com/prdpmftm/ChestTracker/issues)
[![Release](https://img.shields.io/github/v/release/prdpmftm/ChestTracker?style=for-the-badge&label=Release&color=blue)](https://github.com/prdpmftm/ChestTracker/releases)
[![License](https://img.shields.io/badge/License-LGPL--3.0-orange?style=for-the-badge)](LICENSE)
[![Fabric](https://img.shields.io/badge/Loader-Fabric-DBB69C?style=for-the-badge)]()
[![Build](https://github.com/prdpmftm/ChestTracker/actions/workflows/build.yml/badge.svg?branch=master)](https://github.com/prdpmftm/ChestTracker/actions/workflows/build.yml)

**English** | [中文](README.zh-CN.md)

Fabric client-side storage and search mod **Chest Tracker**, 1.21.11 maintenance fork maintained by **Mgmt_Dept**.

Based on [JackFred2/ChestTracker](https://github.com/JackFred2/ChestTracker) (original author JackFred, LGPL-3.0-only) and the 1.21.11 port by [ponuing/ChestTracker](https://github.com/ponuing/ChestTracker).

Changes in this fork:

- **Server-side search radius limit**: the radius follows the server `view-distance` by default and is sent to clients on join.
  It caps WhereIsIt highlights and in-world name rendering; the GUI item list still searches the whole memory bank.
- **Nearby container sync**: opening the Chest Tracker screen (or a Jade tooltip / Litematica material list) makes the
  client ask the server for the contents of nearby containers once. The server scans and replies, and the screen refreshes
  automatically, so containers you never opened are shown as well.
- **Highlight optimization**: search now prefers locally synced container data, avoiding the server-side brute-force
  block scan and its rate-limit spam.
- **Litematica 0.26 compatibility**: the material list search/count buttons work on both 0.25.x and 0.26.x.

## Usage

- Press `Y` to search by an item stack (this uses the Where Is It keybind).
- Press `GRAVE` (`` ` ``) to open the main GUI. Click an item to search for it in the current dimension;
  use the search bar and its filters to narrow down the results.
- The icons down the left side of the GUI are memory banks (one per dimension); click one to switch.
- When online, the server may cap how far highlights and material counts can see (see Server configuration below).

For more details, see the upstream wiki: https://docs.jackf.red/chest-tracker

## Translations

The in-game texts follow the upstream translations (including `zh_cn`). This README is available in
[English](README.md) and [中文](README.zh-CN.md).

## Install

Use the same jar on the client and on the server.

Required:

- [Fabric API](https://modrinth.com/mod/fabric-api)
- [YACL](https://modrinth.com/mod/yacl)

Embedded: WhereIsIt, Searchables.

## Server configuration

Generated on first start at `config/chesttracker-server.json`:

```json
{
  "enabled": true,
  "maxRangeChunks": 0,
  "enforceItemListRange": false,
  "enforceSearchRange": true
}
```

| Field | Description |
| --- | --- |
| `enabled` | Whether the limits are active |
| `maxRangeChunks` | `0` = follow the server view-distance; `>0` = fixed chunk radius |
| `enforceItemListRange` | Cap the GUI item list range (off by default) |
| `enforceSearchRange` | Cap the search/highlight range (on by default) |

Run `/reload` on the server, or restart it, after editing.

## Build

Requires JDK 21:

```bash
# 1. Put the matching Litematica / MaLiLib jars into libs/ (compile only, not bundled)
# 2. Build
./gradlew build
```

The output is in `build/libs/`.

Build prerequisites (dependencies come from ponuing's GitHub Packages):

- `red.jackf:whereisit` and `red.jackf.jackfredlib:*` need credentials. Set `GITHUB_ACTOR` / `GITHUB_TOKEN`
  (token needs `read:packages`), or `publishToMavenLocal` both libraries first.

## Community

QQ group: **1126223776** (Chinese community for support and feedback).

## License

LGPL-3.0-only, see [LICENSE](LICENSE).

- Original author: JackFred ([ChestTracker](https://github.com/JackFred2/ChestTracker))
- 1.21.11 port: ponuing ([repository](https://github.com/ponuing/ChestTracker))
- Fork modifications and maintenance: Mgmt_Dept
