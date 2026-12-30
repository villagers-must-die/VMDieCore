# 地图系统改造报告（阶段 1 – 10，部分 12）

- 基线：`8fa8049`（阶段 0 基线报告）
- 本次代码提交：`a04d82e`
- 构建：成功；GameTest **58 个全部通过**（新增 `mapManifestRoundTrip`、`mapArchiveValidation`）
- 部署：`D:\.vmdie\.minecraft\versions\初版2\mods\vmdiecore-0.2.0.jar`
- 产物：`build/libs/vmdiecore-0.2.0.jar`，SHA-256 `E5BF92AA5B55311493792532CBD7981BA8FA528531D3CF1CF18712A8014A9FE3`

---

## 1. 阶段逐一说明

### 阶段 1（P0）网络包服务端权限校验 — 已完成

- `OpenConsole` / `ConfirmConsole` / `DeleteConsole` 三个包都新增了 `BlockPos pos`（控制台方块坐标）。
- 新增服务端校验 `MapNetwork.mayManage(player, pos)`：
  - `player.isRemoved()` 拒绝；
  - `level` 必须是 ServerLevel；
  - 该坐标必须是 `vmdiecore:dungeon_console`；
  - 玩家到控制台中心的距离 ≤ 8 格；
  - `console.requireOp=true` 时必须为创造模式或拥有权限等级 2（与方块交互检查一致）。
- `ConfirmConsole` / `DeleteConsole` 拒绝时：玩家提示「无权操作该控制台」+ 服务端 warn 日志（操作、坐标、维度、玩家名、创造、权限）。`DeleteConsole` 新增 busy 检查。
- `SaveVisitPoint` 增加距离校验（≤8 格）与 `isRemoved` 检查；仍只允许创造模式。
- 客户端三个界面（`MapConsoleScreen` / `ConfirmCreateScreen` / `ConfirmDeleteScreen`）已传递 `pos`。
- 说明：包协议版本仍为 `"1"`，但包结构已变（新增 pos 字段）；新旧 jar 混用不兼容（同 jar 内客户端/服务端一致）。

### 阶段 2（P0）ZIP 与 manifest 安全校验 — 已完成

`McmapManifest` 升级为 **formatVersion 2**：

- 字段：`format`、`formatVersion`、`minecraftVersion`、`dataVersion`、`origin`、`size`、`selection{origin,size}`、`snapshot{mode,minChunk,maxChunk,minBlock,maxBlockExclusive}`、`features`、`dependencies`、`points`、`transfer`、`files[{path,size,sha256}]`。
- 读取兼容 v1（无 selection/snapshot/files 时按 origin/size 推导区块范围；不校验哈希）。
- `McmapReader.validate(file)` 校验：
  - 必需 `manifest.json`，大小 ≤ 1 MiB；
  - ZIP 条目总数 ≤ `map.maxArchiveEntries`（默认 8192）、总解压大小 ≤ `map.maxArchiveMegabytes`（默认 512 MB）；
  - 条目不允许目录、不允许重复名、不允许 `..`/绝对路径；只允许 `manifest.json`、`region/r.X.Z.mca`、`entities/r.X.Z.mca`、`poi/pois.nbt`；
  - `format` 必须为 `mcmap`；`formatVersion` 只接受 1 或 2，其余拒绝；
  - v2 必须为 `minecraftVersion = 1.21.1`、合法高度范围；`origin/size`、`selection` 坐标不越界、不溢出、尺寸 > 0；
  - 区块数 ≤ `map.maxChunks`；v2 的 snapshot 区块范围必须与 origin/size 一致；
  - v2 的 `files` 覆盖全部内容条目：文件存在、大小一致、SHA-256 一致；存在未声明的条目或列表缺失/重复即拒绝。
- `McmapWriter` 写出 `files` 的 size 与 SHA-256；先写 `export/<name>.mcmap.tmp`，完成后 `ATOMIC_MOVE` 覆盖到 `export/<name>.mcmap`（不支持原子移动时退回 `REPLACE_EXISTING`）；失败清理 tmp ZIP。
- 新增配置项（`config/vmdiecore-common.toml`，`[map]` 段）：
  - `maxArchiveEntries`（默认 8192，1–65536）
  - `maxArchiveMegabytes`（默认 512，1–16384）
  - `allowChunkGeneration`（默认 false）
- **测试缺口**：重复 ZIP 条目检查无法用 JDK `ZipOutputStream` 构造（会抛 duplicate entry），仅代码存在未自动化测试。

### 阶段 3（P0）region 完整性检查 — 已完成

- `validateRegionEntries`：根据 snapshot 区块范围计算应有的 `region/r.X.Z.mca` 集合，与 ZIP 中实际 region 条目必须完全一致（缺失/多出均拒绝）。
- 解压后 `verifyRegionChunks`：对 range 内每个区块打开 region 文件，`doesChunkExist` + 读取区块 NBT，验证存在、可解析、`xPos/zPos` 一致；缺失区块汇总报错（最多列 20 个）。
- 未覆盖：校验区块 NBT 的 `DataVersion`/DataFixer 兼容性。

### 阶段 4（P0）实体导出与导入 — 已完成（限定方式）

- 导出（`McmapWriter`）：
  - 先 `level.getChunkSource().save(true)`；
  - 读取源维度 `entities/r.X.Z.mca` 的区块标签（`{DataVersion, Position, Entities}` 原样复用）；
  - 再合并当前 `level.getAllEntities()` 中位于导出区块范围、非玩家、非乘客、未移除、且 UUID 不在磁盘标签中的实体（`entity.save(tag)`，含 `Passengers`），避免已加载未落盘的实体遗漏；
  - 写入 `entities/r.X.Z.mca`（与 `EntityStorage` 同格式：`Position` 为 int[2]，`Entities` 为 list）。
- 导入：`McmapReader.extract` 把 `entities/` 与 `region/` 一起解压到新维度目录 **在创建 `ServerLevel` 之前**；`EntityStorage` 会在区块加载时按原版方式恢复实体、乘客与模组 NBT。
- UUID：保留导出时的 UUID（若源世界中仍有同 UUID 实体，新维度中会出现跨维度同 UUID；未做去重/重生成）。
- 未覆盖：实体恢复的自动化对比测试（数量/UUID/坐标/装备/骑乘）、跨区块骑乘（与原版一致依赖存档格式）、实体位于非 full 区块等。

### 阶段 5（P0）快照范围语义 — 已完成

- 采用 **chunk_column（完整区块柱）** 模式：
  - manifest 顶层 `origin/size` 保留为请求选区；`selection` 同值；`snapshot` 记录实际导出区块范围与该维度实际高度（`minBlockY = level.getMinBuildHeight()`，`maxBlockYExclusive = minBlockY + level.getHeight()`，不硬编码）。
- 点位收集 `MapPackage.collect` 改为：选区覆盖到的每个区块的 `BlockEntity` 全部收集（不再按请求选区盒过滤）；`rel = pos - origin`（允许负值）。
- 中转方块扫描改为按区块 section（`section.maybeHas` 预过滤）遍历完整区块柱，取距 origin 最近者。
- `/vmdmapexport` 反馈文字标注「按完整区块柱保存」及区块/实体/POI 数量。
- manifest v1 读取时按 origin/size 推导 snapshot（无高度字段）。

### 阶段 6（P1）POI 支持 — 已完成（记录级恢复，非原生存档格式）

- 导出：`level.getPoiManager().getInChunk(any, chunkPos, Occupancy.ANY)` 收集选区区块全部 POI，写 `poi/pois.nbt`（`Pois` 列表：`X/Y/Z` + `Type` 资源位置），计入 `files` 与 SHA-256。
- 导入：创建维度并注册后，`MapService.restorePois`：
  - 先 `poiManager.getInChunk(..., chunkPos, ANY).count()` 强制对应区块 POI section 加载（避免稍后从磁盘读回覆盖）；
  - `poiManager.add(pos, holder)` 重新登记记录（类型从 `BuiltInRegistries.POINT_OF_INTEREST_TYPE` 按 id 查找，未知类型跳过）；
  - 每涉及区块 `poiManager.flush(chunkPos)`。
- 限制：POI 占用状态/免费票据不保留（记录级恢复）；不是原生 `poi/r.X.Z.mca` 格式；`features` 中声明 `poi`。
- 未覆盖：POI 恢复后的村民/床位行为自动化测试。

### 阶段 7（P1）事务式导入 — 已完成

`MapService.create` 新流程：

```
读取 → McmapReader.validate（只读，完整校验）
busy=true
分配 id/key → 维度目录
删除可能残留的目录 → 解压 region/entities → verifyRegionChunks
创建并注册新 DungeonLevel（revive）→ LevelEvent.Load → setDayTime(1000)
恢复 POI
切换静态引用（level/index/transfer/currentMap）
最后 unload(旧维度)
任意异常 → 回滚：移除新维度（若已注册）、close、删除其目录；旧地图引用与目录不动
finally busy=false
```

- 回滚保留旧地图（旧地图在切换成功前始终是当前地图）。

### 阶段 8（P1）统一生命周期 — 部分完成

- 抽取 `MapService.unload(DungeonLevel dying, boolean syncClose)`：送走玩家 → 移除 levels → `markWorldsDirty` → `LevelEvent.Unload` → 关闭存储 → 删除维度目录（`server.execute` 延迟关闭，`server.isRunning()==false` 时同步）。
- `destroy()`（控制台删除）与 `shutdown()`（服务器停止）都走这条路径；`shutdown` 同步关闭。
- 失败回滚里对新维度也是移除 + close + 删除目录（同步）。
- `DungeonPool` 既有生命周期实现未动（避免影响其他系统）。
- 未做：连续 50 次创建/卸载压力测试。

### 阶段 9（P1）传送落点安全 — 已完成

- 新增 `map/SafePos.java`：检查世界边界、高度范围、脚下非空气/非岩浆/非火/非液体且 `isFaceSturdy(UP)`、脚/头非液体非火、碰撞箱（0.6×1.0×0.6）可通过；`find(level, target)` 先测目标，再半径 3、Y ±3 范围搜索，找不到返回 null。
- `MapService.enter`：中转落点先安全检查；点位候选逐个检查，选中第一个安全点；无安全候选时尝试维度出生点（提示「已落在安全出生点」）；都不行则 `BaseAnchor.teleportHome` 并提示「落点不安全，传送已取消」。
- `BaseAnchor.teleportHome`：基地方块上方同样用 `SafePos.find`，不安全则回主世界出生点（安全搜索后落点）。

### 阶段 10（P1）防止导出意外生成区块 — 已完成

- 新增 `McmapWriter.ensureChunks`，`map.allowChunkGeneration=false`（默认）时：
  - 已加载区块（`getChunkNow != null`）直接使用；
  - 未加载区块从源维度 `region/r.X.Z.mca` 检查：不存在、`doesChunkExist == false` 或区块 NBT `Status != "minecraft:full"` 均记为缺失；
  - 发现缺失则抛出异常并列出前 20 个坐标与总数，提示调整 `map.allowChunkGeneration`；**不生成、不部分导出**。
- `MapExporter.export` 在采集点位之前调用 `ensureChunks`；`McmapWriter.write` 内再次调用（幂等）。
- `collect` 与 `write` 使用 `level.getChunk`，此时区块已确认存在/已允许生成。

### 阶段 11（P2）异步 I/O、进度与取消 — 未实现

- 导出/导入仍在服务端主线程同步执行；无进度条、取消、超时。
- 现有的耗时日志（见下）为后续拆分提供基线。

### 阶段 12（P2）原子写、日志与旧代码清理 — 部分完成

- ZIP 原子写已完成（`.tmp` → `ATOMIC_MOVE` → 失败删除 tmp）；注意 `export/<name>.mcmap.tmp` 文件本身在极端崩溃场景不会被 `ensureDirs` 清理（清理的是 `.tmp` 目录）；正常失败会删除。
- 日志：
  - 导出：`[map] export name= size= volume= chunks= regions= entities= poi= points= transfer= collectMs= writeMs= totalMs= compressedBytes= uncompressedBytes=`
  - 导入：`[map] import name= chunks= regions= points= poi= validateMs= extractMs= levelMs= restoreMs= totalMs=`
  - 均为实测值；`regions` 现为写入的 region 文件数（已修正旧统计口径）。
- 旧代码清理：
  - `MapStorage` 删除了 `saveExport/loadImport/exportBytes/importLegacyDir/hasLegacy/resolve` 与 Gson 依赖；
  - `listImport()` 只列出 `.mcmap` 文件（旧版 `structure.nbt` 目录不再显示也不再可导入；**旧地图需重新导出**，界面没有单独的迁移提示）；
  - `MapPackage` 记录仍保留废弃字段（`structure`/`size`/`template()`），仅 `collect`/`Collected` 在用——未彻底清理。
- manifest 的 `features` 由常量 `FEATURES` 写出（blocks、block_entities、biomes、heightmaps、light、scheduled_ticks、entities、poi、waypoints、transfer），读取时不校验 features 与文件是否一致。

---

## 2. 测试报告

- 编译：成功（`gradlew compileJava compileGameTestJava`）。
- GameTest：**58 个全部通过**。
- 新增测试：
  - `mapManifestRoundTrip`：manifest v2 JSON 往返（版本、快照高度、files、点位、transfer、区块范围）。
  - `mapArchiveValidation`：合法 v2 通过；篡改 region（SHA-256 不匹配）拒绝；`../evil.mca` 路径穿越拒绝；未知 formatVersion=3 拒绝；缺失声明的 region 拒绝；v1 兼容通过。
- 未覆盖（需要后续补）：重复 ZIP 条目、ZIP 炸弹/上限、实体/POI 导出导入端到端、`verifyRegionChunks`、`MapService` 事务回滚/故障注入、网络包权限（伪造 Confirm/Delete）、`SafePos`、`/vmdmapexport` 端到端、连续 50 次维度创建/卸载、性能/最大 tick 耗时。

---

## 3. 格式兼容报告

- 当前格式：`.mcmap` **formatVersion 2**（ZIP：`manifest.json` + `region/*.mca` + `entities/*.mca` + `poi/pois.nbt`）。
- 旧格式：`formatVersion 1`（只有 region + 旧 manifest 字段）仍可读取/导入，但无 SHA-256 与实体/POI 校验；`structure.nbt` 目录式旧包不再支持（不出现在导入列表）。
- v1 的 `minecraftVersion` 缺失不拦截；v2 要求 `1.21.1`。
- 实体/POI 支持状态：实体为原版 `entities/` 区域格式（方块实体在 region 内）；POI 为记录级自定义 `poi/pois.nbt`，非原生存档格式。

---

## 4. 风险清单

### 已修复（本轮）

- 伪造 `ConfirmConsole`/`DeleteConsole` 绕过 OP 权限/距离 → 已加服务端校验。
- ZIP 无大小/条目限制、无哈希校验、可含 `..`/目录/未知条目 → 已加校验。
- region 缺失/不可读未检查 → 已加 `validateRegionEntries` + `verifyRegionChunks`。
- 导出不含实体/POI → 已加（见限制）。
- 选区与快照范围不一致、点位/中转收集范围不一致 → manifest 拆分 selection/snapshot，采集按区块柱统一。
- 导入失败丢失旧地图 → 事务化 create（旧地图保留到新维度就绪）。
- 落点不安全 → `SafePos` + 回退链。
- 导出误生成区块 → `ensureChunks` + 配置开关。
- 旧版目录出现在导入列表 → `listImport` 仅 `.mcmap`。

### 部分修复

- 统一生命周期：`destroy`/`shutdown` 已统一，但 `DungeonPool` 仍是另一套；强杀/崩溃仍可能留下运行时维度目录（无启动清理）；`destroy()` 延迟关闭期间关服可能留下旧目录。
- 实体导出：基于「磁盘 entities 区块 + 已加载实体」，不是对源实体存储的完全事务快照；跨区块、实体存储异步等问题需要实测。
- POI：记录级恢复，占用状态重置；非原生格式。
- 旧代码清理：`MapPackage` 仍有死字段；旧地图目录无提示。
- 日志：`extractMs` 在 `MapService` 中包含了解压 + 区块校验（划分较粗）。

### 未修复 / 未实现

- 阶段 11：异步 I/O、进度、取消、超时、每阶段 tick 耗时统计。
- 实体/POI 的自动化测试；权限包测试；50 次生命周期压力测试；性能测试。
- 维度目录启动孤儿清理。
- 事务只针对运行时内存与磁盘目录回滚；没有跨进程崩溃的事务日志。

### 无法验证（当前环境）

- 导出/导入完整端到端（需要游戏内实际建图、20×20/40×40/64×64 区块测试）。
- 实体/POI 恢复结果的游戏内对比。
- 真机权限伪造包测试（需要客户端或发包工具）。

---

## 5. 后续建议（下一轮）

1. 阶段 11（异步导出/导入任务 + 进度 + 取消）。
2. 补 GameTest：entity/POI roundtrip、`verifyRegionChunks`、`SafePos`、事务回滚（可用损坏包触发）。
3. 实机验证 20×20 区块导出 → 导入 → 实体/POI/点位验证。
4. 清理 `MapPackage` 残留字段；为旧目录提供一次性提示。
