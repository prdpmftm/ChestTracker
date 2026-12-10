# Chest Tracker (Mgmt_Dept port) 项目分析

> 本文档由 2026-12 的源码复原工作产出，用于在没有原始开发环境的情况下继续维护。
> 源码位置：`https://github.com/prdpmftm/ChestTracker`（master，最新提交 `0a29d01`，"Fix Jade entrypoint crashing dedicated servers"）。

## 1. 项目来源

| 阶段 | 仓库 / 作者 | 说明 |
| --- | --- | --- |
| 原始模组 | [JackFred2/ChestTracker](https://github.com/JackFred2/ChestTracker) | JackFred 编写的客户端存储/搜索模组，LGPL-3.0 |
| 1.21.11 移植 | [ponuing/ChestTracker](https://github.com/ponuing/ChestTracker) | 把上游迁移到 1.21.11（官方 Mappings + Parchment） |
| 本 fork | [prdpmftm/ChestTracker](https://github.com/prdpmftm/ChestTracker) | Mgmt_Dept 维护：服务端搜索半径、附近容器同步、Litematica 0.26 兼容 |

Modrinth 项目：`chest-tracker-mgmtdept`（项目 ID `L3LRH06A`，团队 `epa5lJtO`）。
当前 **status = processing（审核中）**，因此匿名访问 404，带作者令牌才能读到。
已上传版本：`2.9.0+1.21.11`、`2.9.1+1.21.11`（两条重复记录）、`2.9.2+1.21.11`。
2.9.2 已同时发布到 Modrinth 与 GitHub Release（tag `v2.9.2`）。

## 2. 技术栈

- Minecraft **1.21.11**，Fabric Loader 0.17.3，Fabric API 0.140.0
- Java **21**，Gradle **9.6.1**，Fabric Loom **1.17-SNAPSHOT**
- 映射：Mojang 官方 mappings + Parchment 2025.12.20
- 配置库：YACL 3.8.1；依赖内嵌：WhereIsIt 2.7.4+1.21.11、Searchables 1.0.2
- 可选兼容：Mod Menu、Jade、WTHIT、Shulker Box Tooltip、Litematica 0.25.x/0.26.x

## 3. 代码结构

```
src/main   服务端 + 网络协议 + Jade 服务端入口（common 代码）
src/client 全部客户端逻辑（GUI、存储、渲染、provider、mixin）
```

| 包 | 职责 |
| --- | --- |
| `api/` | 对外 API：`ChestTrackerPlugin`、`MemoryBank`/`MemoryKey`、`ServerProvider`、`gui` |
| `api/providers/defaults/` | 默认 provider：打开容器时记录位置与内容 |
| `impl/providers/` | provider 注册与当前 provider 选择（按服务器地址/坐标） |
| `impl/memory/` | `MemoryBankImpl`、`MemoryKeyImpl`（每个维度一个 key）、metadata、完整性检查 |
| `impl/storage/` | 后端抽象 + `NbtBackend`（默认）/ `JsonBackend`，异步保存 |
| `impl/gui/` | 主界面 `ChestTrackerScreen`、编辑界面、背包旁的按钮、屏幕黑名单 |
| `impl/rendering/` | 世界内名称渲染、高亮 |
| `impl/compat/mods/` | Jade、Litematica、Searchables、ShulkerBoxTooltip、WTHIT、ModMenu 集成 |
| `impl/compat/servers/hypixel/` | Hypixel SkyBlock provider |
| `mixins/` | 14 个 mixin（容器界面、Screen、LevelRenderer、Litematica 材料列表、数据修复） |

## 4. 数据流

1. **记录**：打开容器界面 → `ScreenEvents.BEFORE_INIT` → `ProviderHandler.getCurrentProvider()` →
   `provider.onScreenOpen()`；关闭界面 → `onScreenClose()` → 生成 `Memory`（位置、维度 key、物品列表、时间）
   → `MemoryBank.addMemory()`。
2. **存储**：`Storage.save()` → `Backend.save()`。默认 `NbtBackend`，按 memory bank 一个文件，保存是异步的，
   退出/单人服务器停止时 `waitForPendingSaves()` 等待落盘。
3. **搜索**：WhereIsIt 的 `SearchInvoker.EVENT` → `MemoryBank.doSearch()` 查已记录容器；
   再合并服务端同步来的附近容器（`NearbyContainers`）；结果交给 WhereIsIt 渲染高亮。
4. **渲染**：`NameRenderer` / `LevelRendererMixin` 在世界里画容器名与高亮，距离受服务端限额限制。

## 5. 本 fork 相对上游的改动

**网络协议（3 个 payload，全部在 `src/main/.../impl/network/`）**

| 包 | 方向 | 内容 |
| --- | --- | --- |
| `ServerLimitsPayload` | S2C | 最大范围（方块）、是否限制物品列表、是否限制搜索/高亮 |
| `NearbyContainersPayload` | S2C | 附近容器：位置 + 物品列表（上限 256 容器 / 1024 物品） |
| `RequestNearbyContainersPayload` | C2S | 客户端请求一次附近容器扫描 |

**服务端**（`src/main/.../impl/server/`）

- 玩家加入时下发限额；`/reload` 后重新读取配置并给在线玩家重发。
- 按玩家 500ms、全局 50ms 节流；权限等级用 1.21.11 的 `Permissions` 集合判断，而不是 `isOp()`。
- `NearbyContainerScanner` 只读已加载区块，排除空容器，单个容器最多 64 格，总量有上限。
- 配置：`config/chesttracker-server.json`，`maxRangeChunks=0` 表示跟随服务器 `view-distance`。

**客户端**

- `ClientServerLimits`：保存服务端限额（限制在 4–1024 方块），断开时清空。
- `NearbyContainers`：5 秒缓存、请求节流，供主界面、Jade 提示、Litematica 材料统计使用。
- 搜索优先用本地/已同步数据，避免 WhereIsIt 在服务端逐方块扫描。
- 箱子矿车/漏斗矿车在搜索与同步中排除。

## 6. 构建（2026-12 已实际验证）

需要：JDK 21、Gradle 9.6.1（仓库已带 wrapper）、可联网。

```bash
scripts/fetch-deps.sh   # 一次性：拉取公开源依赖
./gradlew build         # 产物 build/libs/chesttracker-2.9.1+1.21.11.jar
```

`scripts/fetch-deps.sh` 解决原来的三个构建障碍：

1. 从 GitHub Release 下载 `whereisit-2.7.4+1.21.11.jar`，安装到
   `~/.m2/repository/red/jackf/whereisit/2.7.4+1.21.11/`；
   这样即使没有 `GITHUB_TOKEN`（read:packages），也能解析
   `red.jackf:whereisit`，不再依赖 ponuing 的私有 GitHub Packages。
2. 把 WhereIsIt 内嵌的 JackFredLib 模块解压到 `libs/jackfredlib/`。
   Loom 不会把 mod 依赖里嵌套的 jar 放进编译 classpath，所以 `build.gradle.kts` 里
   用 `modCompileOnly(fileTree("libs/jackfredlib"))` 显式加上（Loom 负责 remap）。
3. 从 Modrinth 下载 Litematica `0.26.17`、malilib `0.27.21`（1.21.11）到 `libs/`，
   对应 `modCompileOnly(fileTree("libs"))`。

另外修复了 `.gitignore`：`*.jar` 曾把 `gradle/wrapper/gradle-wrapper.jar` 也忽略掉，
导致克隆后 `./gradlew` 直接报 `ClassNotFoundException: GradleWrapperMain`。
现在 wrapper jar 会随仓库提交。

**可复现性验证**：用这套流程重建的 jar 与 Modrinth 上已发布的 `2.9.1+1.21.11`
条目数一致（539 个），只有 master 上 3 个后续提交改到的类不同，
说明 GitHub 上的源码与发布版本一致、且能重新构建。

## 7. 发布

- 版本号来自 `gradle.properties` 的 `mod_version` + `minecraft_version`。
- 发布走 `me.modmuss50.mod-publish-plugin`（Modrinth + CurseForge）与 `github-release` 插件，
  需要环境变量：`RELEASE`、`NEW_TAG`、`GITHUB_TOKEN`、`MODRINTH_TOKEN`、`CURSEFORGE_TOKEN`。
- 另外还有 `modrinth/upload.py`：创建 draft 项目 → 上传图标 → 上传版本（直接调 REST API）。
- Modrinth 的 `MODRINTH_TOKEN` 需要是账号的 personal access token；
  用户本次给的 `mrp_...` 令牌可以读取项目，但 `GET /v2/user` 返回 401。

## 8. 已知问题与维护建议

1. **仓库卫生**：`.gitignore` 的 `*.jar` 误伤 wrapper jar；应改为只忽略 `build/`、`libs/` 等目录。
2. **构建依赖已脚本化**：`scripts/fetch-deps.sh` 从公开 Release 下载
   WhereIsIt/JackFredLib/Litematica/malilib，不再需要 GitHub Packages 凭据。
3. **CI**：已添加 `.github/workflows/build.yml`，push / PR 时用 JDK 21 自动构建并上传 jar。
4. **Modrinth 重复版本**：`2.9.1+1.21.11` 仍有两条记录（`WxsVC3d6` 与 `IRpWRbDu`），
   建议删掉没有下载量的较新那条，避免用户下错。
5. **审核状态**：项目处于 processing，确认 Moderation 的反馈后再发新版本。
6. 代码层面可继续处理的小问题：`ChestTracker.java` 中 DISCONNECT 注册块缩进错乱；
   `Constants.java` 的 "TODO: Make user configurable"；`EditMemoryBankScreen` 的内部 hack。

## 9. 后续可选工作

- 适配新的 Minecraft 快照/正式版（改 `gradle.properties` 与 mixin 即可，工作量大）。
- 给服务端扫描加缓存（同一玩家短时间内重复打开界面时复用结果）。
- 为 `ServerLimitsPayload` 增加版本字段，方便以后协议演进。
- 补中文文档与 server 配置示例。
