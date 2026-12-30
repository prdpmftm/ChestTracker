<div align="center">

<h1>Chest Tracker</h1>

<p>Fabric 1.21.11 · Low-Overhead Nearby Container Sync &amp; Remote Take</p>

<p>
  <a href="https://github.com/prdpmftm/ChestTracker/releases"><img src="https://img.shields.io/github/v/release/prdpmftm/ChestTracker?label=Latest%20Release&style=flat" alt="Latest Release"></a>
  <a href="https://github.com/prdpmftm/ChestTracker/releases"><img src="https://img.shields.io/github/downloads/prdpmftm/ChestTracker/total?label=Downloads&style=flat" alt="Downloads"></a>
  <a href="https://github.com/prdpmftm/ChestTracker/actions/workflows/build.yml"><img src="https://img.shields.io/github/actions/workflow/status/prdpmftm/ChestTracker/build.yml?branch=master&label=Actions&style=flat" alt="Actions"></a>
  <a href="https://github.com/prdpmftm/ChestTracker"><img src="https://img.shields.io/badge/Platform-Fabric%201.21.11%20%2F%20Java%2021-DBB69C?style=flat" alt="Platform: Fabric 1.21.11 / Java 21"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-LGPL--3.0-blue?style=flat" alt="License: LGPL-3.0"></a>
</p>

<p><strong>English</strong> | <a href="README.zh-CN.md">中文</a></p>

</div>

Based on [JackFred2/ChestTracker](https://github.com/JackFred2/ChestTracker) (original author), [ponuing/ChestTracker](https://github.com/ponuing/ChestTracker) (1.21.11 port), and **Mgmt_Dept** (server-side limits & container sync), currently maintained and optimized by **prdpmftm**.

> [!IMPORTANT]
> **Both the server and client must install the same version jar.** Mixing older and newer versions will cause nearby sync or Remote Take to fail.

> [!TIP]
> Download the latest jar from [Releases](https://github.com/prdpmftm/ChestTracker/releases), place it into `mods/` on both server and client, and restart. Routine sync logs are disabled by default.

## Core Features

- **Incremental nearby sync**: Scans loaded chunks only, merges identical stacks per container, queues concurrent player scans, and sends only changed or removed containers after the initial sync.
- **Remote Take**: Right-click an item in the GUI to take a chosen amount directly from the closest matching container, automatically topping up from other valid containers in range when needed.
- **Smooth UI & mobile FPS**: Search bar debounce (`120 ms`), pre-aggregated item caching, and closest-first render caps for highlights and name labels (default `64`, configurable).
- **Server search limits**: Enforces a server-side highlight and container-label radius while keeping memory banks searchable.
- **Mod integrations**: Works with **Litematica**, **Jade**, **WTHIT**, **WhereIsIt**, **JEI**, and **ShulkerBoxTooltip** using cached nearby data without unnecessary rescans.

## Install & Dependencies

- **Required**: [Fabric API](https://modrinth.com/mod/fabric-api), [YACL](https://modrinth.com/mod/yacl)
- **Embedded**: `WhereIsIt 2.7.4+1.21.11` (includes `JackFredLib 0.10.6+1.21.11`) and `Searchables 1.21.11-1.0.2` — no separate install needed; avoid placing an incompatible standalone `whereisit` jar alongside this mod.

## Server Config (`config/chesttracker-server.json`)

Generated automatically on first server start. Run `/chesttracker reload` (OP / console) to apply changes without restarting.

- `enabled` (`true`) / `maxRangeChunks` (`0`): Enable search range limits (`0` = server default).
- `nearbyContainerSyncEnabled` (`true`) / `nearbyContainerSyncPermissionLevel` (`0`): Toggle nearby sync and minimum OP level.
- `nearbyContainerScanCooldownMs` (`500`): Per-player minimum scan cooldown (ms).
- `nearbyContainerMaxConcurrentScans` (`2`) / `nearbyContainerChunksPerTick` (`4`): Concurrent scan limit and chunks scanned per tick.
- `logNearbyContainerSync` (`false`) / `logRemoteTake` (`false`): Log routine sync or Remote Take events at `INFO` (`DEBUG` when `false`).
- `remoteTakeEnabled` (`true`) / `remoteTakeMaxPerRequest` (`2304`): Toggle Remote Take and single-request item cap.

## License

**LGPL-3.0-only** — see [LICENSE](LICENSE). Credits: **JackFred**, **ponuing**, **Mgmt_Dept**, **prdpmftm**.
