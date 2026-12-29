# Chest Tracker

[![Stars](https://img.shields.io/github/stars/prdpmftm/ChestTracker?style=for-the-badge&logo=github&logoColor=white&label=Stars&color=yellow)](https://github.com/prdpmftm/ChestTracker/stargazers)
[![Issues](https://img.shields.io/github/issues/prdpmftm/ChestTracker?style=for-the-badge&label=Issues&color=green)](https://github.com/prdpmftm/ChestTracker/issues)
[![Version](https://img.shields.io/badge/Version-V2.9.5-blue?style=for-the-badge)](https://github.com/prdpmftm/ChestTracker/releases)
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
| **Low-Overhead Nearby Sync** | Syncs nearby unopened containers on demand with batched scanning and content change detection—skips redundant transfers when unchanged and eliminates console spam in large storage halls. |
| **Remote Take** | Right-click an item in the GUI to take a chosen amount from nearby containers, with direct target lookup, distance/permission/blocklist checks, and configurable per-request limits. |
| **Mod Compatibility** | Built-in support for **Litematica** (0.25.x & 0.26.x), **Jade**, **WTHIT**, **WhereIsIt**, **JEI** (bookmark search), and **ShulkerBoxTooltip**—using cached nearby data without unnecessary rescans. |

## Usage

- Press `` ` `` (`GRAVE`) to open the Chest Tracker GUI. Left-click an item to highlight its containers; right-click to remotely take a chosen amount.
- Press `Y` while hovering an item (or JEI bookmark) to search nearby storage via WhereIsIt.
- Aim at any container and press `H` to search for the items inside it.
- Switch dimension memory banks from the icons on the left side of the GUI.

For upstream documentation, see: https://docs.jackf.red/chest-tracker

## Install & Compatibility

> **Important:** Both the **server** and **client** must install the **same version jar** (`2.9.5+1.21.11`). Mixing older and newer versions will cause Remote Take packet mismatches.

Required dependencies:

- [Fabric API](https://modrinth.com/mod/fabric-api)
- [YACL (YetAnotherConfigLib)](https://modrinth.com/mod/yacl)

Embedded: WhereIsIt, Searchables.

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
| `logNearbyContainerSync` | `false` | Log routine sync summaries at `INFO` level (`DEBUG` when `false`) |
| `remoteTakeEnabled` | `true` | Allow taking items remotely from nearby containers |
| `remoteTakePermissionLevel` | `0` | Minimum permission level required for Remote Take |
| `remoteTakeMaxPerRequest` | `2304` | Maximum items moved per request (36 slots × 64) |
| `logRemoteTake` | `false` | Log routine Remote Take transfers at `INFO` level (`DEBUG` when `false`) |

Run `/reload` or restart the server after editing.

## Build

Requires **JDK 21**:

```bash
scripts/fetch-deps.sh
./gradlew build
```

Compiled jars are written to `build/libs/`.

## License & Credits

Licensed under **LGPL-3.0-only**, see [LICENSE](LICENSE).

- Original author: **JackFred** ([JackFred2/ChestTracker](https://github.com/JackFred2/ChestTracker))
- 1.21.11 port: **ponuing** ([ponuing/ChestTracker](https://github.com/ponuing/ChestTracker))
- Server limits & nearby sync: **Mgmt_Dept**
- Maintenance & performance optimization: **prdpmftm**
