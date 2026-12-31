<div align="center">

<h1>Chest Tracker</h1>

<p>Fabric 1.21.11 · Low-Overhead Nearby Container Sync &amp; OP Command Remote Take</p>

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
> **Both the server and client must install the same version jar (`2.9.7+1.21.11`).** Mixing older and newer versions will cause nearby sync packet mismatches.

> [!TIP]
> Download the latest jar from [Releases](https://github.com/prdpmftm/ChestTracker/releases), place it into `mods/` on both server and client, and restart. Routine sync logs are disabled by default.

## Core Features

- **Incremental nearby sync**: Scans loaded chunks only, merges identical stacks per container, queues concurrent player scans, and sends only changed/removed containers. Unmarked containers keep full sync, search, and previews for all players.
- **Command-based Remote Take (OP 2+ only)**: Replaced custom Remote Take packets with `/chesttracker take <item> [count] [x y z]` (fixing `custom_payload` disconnects and working on vanilla clients too). GUI layout and right-click flow stay unchanged.
- **Dynamic real-capacity limits**: Dynamically caps takes to `min(available in marked areas, real free inventory space)` respecting 64 / 16 / 1 stack sizes and full `DataComponents` (filled shulker boxes are matched separately; excess stays in containers).
- **Shared marked take areas & OP tooltip**: Mark multi-block areas or single chests via `/chesttracker area ...` (shared server-wide in `config/chesttracker-take-areas.json`); OPs see `Remote takeable: <count>` in item tooltips using local cache only.
- **Smooth UI & mod integrations**: Search debounce (`120 ms`), pre-aggregated item caching, closest-first highlight/name caps (default `64`), and compatibility with **Litematica**, **Jade**, **WTHIT**, **WhereIsIt**, **JEI**, and **ShulkerBoxTooltip**.

## Commands (OP Level 2+ Only)

- `/chesttracker take <item> [count] [x y z]` — Take matching items from marked areas (auto top-up across valid containers in range).
- `/chesttracker area pos1 [x y z]` / `pos2 [x y z]` — Set per-player corner positions (same dimension required).
- `/chesttracker area add <name>` — Save the `pos1`–`pos2` box as a shared take area.
- `/chesttracker area point <name> [x y z]` — Save a single container coordinate as a 1×1×1 take area.
- `/chesttracker area list` / `remove <name>` / `clear` — List, delete, or clear shared take areas.
- `/chesttracker reload` — Hot-reload `chesttracker-server.json` and `chesttracker-take-areas.json`.

## Install & Dependencies

- **Required**: [Fabric API](https://modrinth.com/mod/fabric-api), [YACL](https://modrinth.com/mod/yacl)
- **Embedded**: `WhereIsIt 2.7.4+1.21.11` (includes `JackFredLib 0.10.6+1.21.11`) and `Searchables 1.21.11-1.0.2` — no separate install needed; avoid placing an incompatible standalone `whereisit` jar alongside this mod.

## Server Config (`config/chesttracker-server.json`)

Generated automatically on first server start. Run `/chesttracker reload` after editing:

- `enabled` (`true`) / `maxRangeChunks` (`0`): Enable search range limits (`0` = server default).
- `nearbyContainerSyncEnabled` (`true`) / `nearbyContainerSyncPermissionLevel` (`0`): Toggle nearby sync and minimum OP level.
- `nearbyContainerScanCooldownMs` (`500`): Per-player minimum scan cooldown (ms).
- `nearbyContainerMaxConcurrentScans` (`2`) / `nearbyContainerChunksPerTick` (`4`): Concurrent scan limit and chunks scanned per tick.
- `logNearbyContainerSync` (`false`) / `logRemoteTake` (`false`): Log routine sync or Remote Take events at `INFO` (`DEBUG` when `false`).
- `remoteTakeEnabled` (`true`) / `remoteTakePermissionLevel` (`2`): Toggle Remote Take (hard-locked to OP level `>= 2`).
- `remoteTakeMaxPerRequest` (`2304`): Global safety cap (actual cap is also bounded by real free inventory space).

## License

**LGPL-3.0-only** — see [LICENSE](LICENSE). Credits: **JackFred**, **ponuing**, **Mgmt_Dept**, **prdpmftm**.
