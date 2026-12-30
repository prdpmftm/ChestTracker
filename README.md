# Chest Tracker

[![Stars](https://img.shields.io/github/stars/prdpmftm/ChestTracker?style=for-the-badge&logo=github&logoColor=white&label=Stars&color=yellow)](https://github.com/prdpmftm/ChestTracker/stargazers)
[![Issues](https://img.shields.io/github/issues/prdpmftm/ChestTracker?style=for-the-badge&label=Issues&color=green)](https://github.com/prdpmftm/ChestTracker/issues)
[![Version](https://img.shields.io/badge/Version-V2.9.6-blue?style=for-the-badge)](https://github.com/prdpmftm/ChestTracker/releases)
[![License](https://img.shields.io/badge/License-LGPL--3.0-orange?style=for-the-badge)](LICENSE)
[![Fabric](https://img.shields.io/badge/Loader-Fabric_1.21.11-DBB69C?style=for-the-badge)]()
[![Build](https://github.com/prdpmftm/ChestTracker/actions/workflows/build.yml/badge.svg?branch=master)](https://github.com/prdpmftm/ChestTracker/actions/workflows/build.yml)

**English** | [中文](README.zh-CN.md)

Fabric storage management and item search mod **Chest Tracker** for Minecraft **1.21.11** (Java 21), currently maintained and optimized by **prdpmftm**.

Based on [JackFred2/ChestTracker](https://github.com/JackFred2/ChestTracker) (original author **JackFred**, LGPL-3.0-only), the 1.21.11 port by [ponuing/ChestTracker](https://github.com/ponuing/ChestTracker), and server-side limits & nearby container sync by **Mgmt_Dept**.

## Features

| Feature | Description |
| --- | --- |
| **Server-Side Search Limits** | Caps WhereIsIt highlights and in-world container labels to a safe server-enforced radius while keeping the memory bank searchable. |
| **Incremental Nearby Sync** | Syncs nearby unopened containers on demand with loaded-chunk-only batched scanning, stack merging, concurrent scan queueing, and delta updates—skipping unchanged data and sending only changed/removed containers. |
| **Remote Take (Cross-Container)** | Right-click an item in the GUI to take a chosen amount from nearby containers, with direct target lookup, automatic cross-container top-up, and full distance/permission/blocklist checks. |
| **Smooth UI & Mobile FPS** | Search bar debounce, pre-aggregated item list caching, and configurable closest-first render caps for highlights and container name labels (`64` by default). |
| **Mod Compatibility** | Built-in support for **Litematica** (0.25.x & 0.26.x), **Jade**, **WTHIT**, **WhereIsIt**, **JEI** (bookmark search), and **ShulkerBoxTooltip**—reusing cached nearby data without unnecessary rescans. |

## Usage

- Press `` ` `` (`GRAVE`) to open the Chest Tracker GUI. Left-click an item to highlight its containers; right-click to remotely take a chosen amount.
- Press `Y` while hovering an item (or JEI bookmark) to search nearby storage via WhereIsIt.
- Aim at any container and press `H` to search for the items inside it.
- Switch dimension memory banks from the icons on the left side of the GUI.
- Server admins (OP level 2+ / console) can run `/chesttracker reload` to hot-reload `chesttracker-server.json`.

For upstream documentation, see: https://docs.jackf.red/chest-tracker

## Install & Compatibility

> **Important:** Both the **server** and **client** must install the **same version jar** (`2.9.6+1.21.11`). Mixing older and newer versions will cause network packet mismatches (incremental sync & Remote Take).

Required dependencies:

- [Fabric API](https://modrinth.com/mod/fabric-api) (`>=0.140.0+1.21.11`)
- [YACL (YetAnotherConfigLib)](https://modrinth.com/mod/yacl) (`>=3.8.1+1.21.11-fabric`)

Embedded libraries (no separate install required):

- **WhereIsIt** `2.7.4+1.21.11` (bundles **JackFredLib** `0.10.6+1.21.11`) — kept embedded for out-of-the-box 1.21.11 compatibility; avoid installing an incompatible standalone `whereisit` build alongside this jar.
- **Searchables** `1.21.11-1.0.2`

## Server Configuration

Generated on first server start at `config/chesttracker-server.json`:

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

| Field | Default | Description |
| --- | --- | --- |
| `enabled` | `true` | Enable server-side search radius limits |
| `maxRangeChunks` | `0` | `0` = follow server setting; `>0` = fixed chunk radius |
| `enforceItemListRange` | `false` | Cap the GUI item list range |
| `enforceSearchRange` | `true` | Cap WhereIsIt highlights and in-world labels |
| `nearbyContainerSyncEnabled` | `true` | Allow clients to sync nearby container contents |
| `nearbyContainerSyncPermissionLevel` | `0` | Minimum vanilla permission level (`0` = all players, `2` = ops) |
| `nearbyContainerScanCooldownMs` | `500` | Per-player minimum cooldown between scans (ms) |
| `nearbyContainerMaxConcurrentScans` | `2` | Maximum concurrent server scan jobs (extra requests are queued) |
| `nearbyContainerChunksPerTick` | `4` | Already-loaded chunks scanned per tick per job |
| `logNearbyContainerSync` | `false` | Log routine sync summaries at `INFO` level (`DEBUG` when `false`) |
| `remoteTakeEnabled` | `true` | Allow taking items remotely from nearby containers |
| `remoteTakePermissionLevel` | `0` | Minimum permission level required for Remote Take |
| `remoteTakeMaxPerRequest` | `2304` | Maximum items moved per request (36 slots × 64) |
| `logRemoteTake` | `false` | Log routine Remote Take transfers at `INFO` level (`DEBUG` when `false`) |

Run `/chesttracker reload` (or `/reload` / restart) after editing.

## Build

Requires Gradle JDK 25 (for Fabric Loom `1.18.4`; compiles **Java 21** bytecode for Minecraft `1.21.11`):

```bash
scripts/fetch-deps.sh
./gradlew build
```

Compiled jars are written to `build/libs/`. Pushing a version tag (e.g. `v2.9.6+1.21.11`) automatically builds and publishes a GitHub Release with the jars attached.

## License & Credits

Licensed under **LGPL-3.0-only**, see [LICENSE](LICENSE).

- Original author: **JackFred** ([JackFred2/ChestTracker](https://github.com/JackFred2/ChestTracker))
- 1.21.11 port: **ponuing** ([ponuing/ChestTracker](https://github.com/ponuing/ChestTracker))
- Server limits & nearby sync: **Mgmt_Dept**
- Maintenance & performance optimization: **prdpmftm**
