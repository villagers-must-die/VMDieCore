# 地图系统改造基线报告（阶段 0）

- 基线提交：`97527b9`（分支 `feat/vmd-race-rework`）
- 基线 JAR：`build/libs/vmdiecore-0.2.0.jar`，351,074 字节，`3CF1D555…C84B99`
- GameTest：56 个全部通过
- 依据：`docs/post-review-changes.md` 与本次《修复与代码改造指导书》
- 说明：本报告只描述**当前源码事实**，不把指导书的目标当作已完成

---

## 1. 当前导出流程

入口：`/vmdmapexport <name> <from> <to>`（[MapCommands.java](../src/main/java/org/dishanhai/vmdiecore/command/MapCommands.java)，权限 2）

```
MapCommands.export
 → MapExporter.export(level, from, to, name)
    1. min/max 计算 origin / size
    2. 区块数校验（chunkBounds(origin,size) 的区块数 ≤ map.maxChunks）
    3. MapPackage.collect(level, origin, size)
         - 遍历选区覆盖区块的 BlockEntity → WaypointBlockEntity → 相对 origin 坐标
         - 逐格 getBlockState 扫选区体积找 TRANSFER，保留距 origin 最近者（绝对坐标）
    4. McmapWriter.write(level, origin, size, name, points, transfer)
         - 在 export/<name>.tmp/region 下按 region 打开 RegionFile
         - 对选区每个区块：ChunkSerializer.write(level, level.getChunk(cx, cz)) → 写 RegionFile
         - 关闭 RegionFile；ZipOutputStream 写 export/<name>.mcmap：
             manifest.json + region/r.X.Z.mca
         - 删除 .tmp 目录
    5. 日志：[map] export name= size= volume= collect=ms write=ms chunks= regions= points= transfer= bytes=
```

已做校验：地图名白名单（`MapStorage.validName`）、区块数上限（`map.maxChunks`，默认 4096）。

未做：导出中不加载新区块、实体导出、POI 导出、SHA-256、原子替换、失败清理、进度/取消、后台写盘。

---

## 2. 当前导入流程

入口：控制台方块右键 → `MapNetwork.openConsole`（S2C）→ 客户端 `MapConsoleScreen` →「确定」→ 二次确认 → `ConfirmConsole`（C2S）→ `MapNetwork.confirm` → `MapService.create(player, mapName)`

```
MapService.create(player, mapName)
 1. busy 检查、MapStorage.validName 检查
 2. 读取 import/<name>.mcmap 的 manifest（McmapReader.readManifest）
 3. size>0 且区块数 ≤ map.maxChunks
 4. busy=true → destroy() 旧地图维度（先删旧）
 5. id = nextId++（nextId 从 9000 起）；key = DungeonLevelFactory.key(id)（随机 hex 后缀）
 6. McmapReader.extractRegions(file, dimensionDir)：解压 ZIP 的 region/*.mca 到
    getStorageSource().getDimensionPath(key)（路径前缀校验）
 7. DungeonLevelFactory.revive(server, id, key, manifest.origin(), profile, seed)
    创建 DungeonLevel（dimension_type=minecraft:overworld，GeneratorSettings.Empty，landing 3/stone）
 8. 加入 server.levels、markWorldsDirty、LevelEvent.Load、setDayTime(1000)
 9. index = origin + points[].rel；transfer = manifest.transfer
10. 日志：[map] import name= volume= regions= read=ms extract=ms level=ms points=
```

进入/传送：`MapService.tryEnter(player)`（基地方块潜行右键）→ `MapConsoleData.read(player)` → `enter(player, key)`：
- level==null 或 busy 返回 false
- `enter`：先传送到 `transfer` 上方（无则维度共享出生点），再查索引；未命中 → `BaseAnchor.teleportHome(player)` + 提示「未找到点位」
- 删除地图：控制台「删除」→ 二次确认 → `DeleteConsole` → `MapService.destroy()`

当前 `MapService.create` 在准备新地图**之前**就销毁旧地图；解压/建维度失败时旧地图不可恢复。

---

## 3. 当前维度创建与卸载流程

**创建**：`DungeonLevelFactory.key(id)` 生成 `vmdiecore:dungeon_<id>_<随机hex>`；`MapService.create` 先写维度目录再 `DungeonLevelFactory.revive(...)`；通过 `ServerLevelsAccess` 注入 `server.levels`；`markWorldsDirty()`；`LevelEvent.Load`。地图维度使用 `DungeonLevel` 与 `DungeonLevelData`（`dayTimePerTick` 默认 0，时间冻结；`MapService.enter` 每次 `setDayTime(1000)`）。

**销毁**：`MapService.destroy()`：
```
送走维度内玩家（BaseAnchor.teleportHome）
→ server.levels.remove
→ markWorldsDirty
→ LevelEvent.Unload
→ 清空静态 level/index/transfer/currentMap
→ server.execute(release)：level.close() → 递归删除维度目录
```
**关服**：`ServerStoppedEvent` → `MapService.shutdown()`：从 levels 移除、清静态字段、同步 `close()` + 删除维度目录（不发送 LevelEvent.Unload）。与 `destroy()` 步骤不完全一致；`DungeonPool` 有自己的一套 `unload/release`。

**已知缺口**：无事务；`DungeonLevel` 静态保存，重启不恢复；`destroy` 延迟一 tick 释放期间若关服/强杀可能遗留目录；`shutdown` 只处理 `level != null` 的当前实例。

---

## 4. 当前地图数据实际包含的内容

`.mcmap`（ZIP）当前只有：

```
manifest.json
region/r.X.Z.mca
```

manifest（`McmapManifest`）字段：`format`（固定 `mcmap`）、`formatVersion`（写 1）、`minecraftVersion`（写 `1.21.1`）、`origin`、`size`、`transfer`（可选）、`points[]`（a/b/tag/rel）。读取时只看 `formatVersion`（记录但未校验）、`origin`、`size`、`transfer`、`points`；不校验 `format`/`minecraftVersion`/范围/哈希。

region 内容来自 `ChunkSerializer.write(level, chunk)`（1.21.1）：写入 `xPos/yPos/zPos/LastUpdate/InhabitedTime/Status`、`sections`（block_states + biomes）、`Heightmaps`、`block_entities`、`block_ticks`、`fluid_ticks`、`PostProcessing`、`structures`、光照等（`ChunkSerializer.write` 原样返回当前区块 NBT）。

**包含**：方块状态、方块实体 NBT（含点位方块的数据）、生物群系、高度图、光照、计划刻（方块/流体 tick）、结构引用。
**不包含**：普通实体（1.21.1 由 `EntityStorage` 写入独立 `entities/` 区域存储，`ServerLevel` 构造时创建，见 `ServerLevel.java:239`）、POI（`PoiManager` 独立的 `poi/`，见 `ChunkMap.poiManager` / `ServerLevel.getPoiManager()`）、结构模板/结构起始独立数据（chunk NBT 的 `structures` 仅是引用，本模组地图不依赖）。
**范围语义**：以选区 X/Z 覆盖的**完整区块柱**写入；垂直方向不是裁切到 `from.y..to.y`。manifest 的 `size` 记录的是请求选区，和实际区块/高度范围不完全一致；点位与中转点按选区体积/区块扫描收集。请求的 Y 范围只影响点位/中转扫描。

---

## 5. 网络包处理入口

`MapNetwork.register`（`RegisterPayloadHandlersEvent`，payload 版本 `"1"`）：

| 包 | 方向 | 服务端处理 | 服务端校验 |
|---|---|---|---|
| `OpenVisitPoint` | S2C | `MapClientHandler.openVisitPoint` | — |
| `OpenConsole` | S2C | `MapClientHandler.openConsole` | — |
| `SaveVisitPoint` | C2S | `save()` | 只有 `player.isCreative()` + 地图名/三元组合法性（`WaypointKey.valid`）+ 该位置是 `WaypointBlockEntity` |
| `ConfirmConsole` | C2S | `confirm()` | 只有 `MapStorage.validName`、`MapService.isBusy`、`key.valid`、`map.isEmpty` |
| `DeleteConsole` | C2S | 直接 `MapService.destroy()`，无任何校验 | **无** |

方块交互入口（服务端）：控制台 `DungeonConsoleBlock.useWithoutItem` 有 `VMDConfig.consoleRequireOp()`（非创造/非 OP 拒绝打开）；基地方块潜行右键调用 `MapService.tryEnter`；传送点方块创造模式才发 `OpenVisitPoint`。

**缺口**：`ConfirmConsole`/`DeleteConsole` 的网络处理器不做 OP 权限、距离、维度、控制台方块存在性校验；玩家可直接伪造包触发建图/删图。

---

## 6. 已有测试及覆盖范围

GameTest 总数 56，全部通过。与地图/昼夜相关：

| 测试 | 覆盖 |
|---|---|
| `mapNameWhitelist` | 地图名白名单（合法/非法/穿越/空/超长） |
| `mapChunkBoundsUseLastBlock` | 区块边界 `size-1` 计算 |
| `dayCycleRates` | `/vmdday` 速率与时长数学；非 vmd 维度不生效 |

其余 53 个为既有玩法（种族、傀儡、内容标签等），与地图系统无关。

**完全未覆盖**：`McmapWriter`/`McmapReader` 往返、manifest 解析/校验、ZIP 安全、region 有效性、实体/POI 导出导入、`MapNetwork` 权限、`MapService` 生命周期（create/destroy/shutdown）、传送落点安全、`/vmdmapexport` 端到端。

---

## 7. 本次准备修改的文件（按阶段）

| 阶段 | 优先级 | 文件 |
|---|---|---|
| 1 网络包服务端权限校验 | P0 | `map/MapNetwork.java`、`map/MapService.java`（操作者校验辅助）、`block/DungeonConsoleBlock.java`（暴露权限判定）、`assets/vmdiecore/lang/*.json` |
| 2 ZIP 与 manifest 安全验证 | P0 | `map/McmapReader.java`、`map/McmapManifest.java`、`map/MapStorage.java`、`config/VMDConfig.java`、`map/McmapWriter.java`（写校验和） |
| 3 region 完整性验证 | P0 | `map/McmapReader.java`（region 命名/范围/可读性检查）、`map/McmapWriter.java`（按范围写） |
| 4 实体导出与导入 | P0 | `map/McmapWriter.java`、`map/McmapReader.java`、`map/MapService.java`（恢复实体/实体区域存储）、`map/McmapManifest.java` |
| 5 区块快照范围语义统一 | P0 | `map/McmapManifest.java`（`selection`/`snapshot`）、`map/MapExporter.java`、`map/McmapWriter.java`、`map/MapPackage.java`、`command/MapCommands.java`（提示） |
| 6 POI 数据支持 | P1 | `map/McmapWriter.java`、`map/McmapReader.java`、`map/MapService.java`、`map/McmapManifest.java` |
| 7 导入事务与失败回滚 | P1 | `map/MapService.java`（状态机/临时维度目录/备份） |
| 8 统一维度生命周期 | P1 | `map/MapService.java`、可抽 `world/RuntimeLevelLifecycle.java`；参考 `dungeon/DungeonPool.java` |
| 9 传送落点安全校验 | P1 | `map/MapService.java`（`enter`）、`map/BaseAnchor.java`（回程落点） |
| 10 防止导出意外生成区块 | P1 | `map/McmapWriter.java`、`map/MapExporter.java`、`config/VMDConfig.java` |
| 11 异步 I/O、进度、取消 | P2 | 新增导出/导入任务类（如 `map/MapExportTask.java`、`map/MapImportTask.java`）；`MapCommands`、`MapNetwork` 接入 |
| 12 ZIP 原子写、日志与旧代码清理 | P2 | `map/McmapWriter.java`、`map/MapStorage.java`（移除未用旧版目录 API/`MapPackage` 死字段）、`map/MapExporter.java`/`MapService.java` 日志 |
| 测试 | — | `src/gameTest/.../MonsterGameTests.java`（或新增 `MapGameTests.java`） |

---

## 8. 1.21.1 API 已核实的事实（供后续阶段使用）

- `ChunkSerializer.write(ServerLevel, ChunkAccess)` 返回区块 NBT（方块/群系/高度图/光照/方块实体/计划刻/结构引用），**不含实体与 POI**。
- 实体存储：`EntityStorage`（`net.minecraft.world.level.chunk.storage`）实现 `EntityPersistentStorage<Entity>`，`loadEntities(ChunkPos)` / `storeEntities(ChunkEntities)` / `flush` / `close`；由 `ServerLevel` 构造（`ServerLevel.java:239`）创建并交给区块系统；磁盘目录 `entities/r.X.Z.mca`（`SimpleRegionStorage`）。`ChunkEntities` 保存 `ChunkPos` + 实体列表。
- POI 存储：`ServerLevel.getPoiManager()` → `ChunkMap.poiManager`（`PoiManager extends SectionStorage<PoiSection>`），磁盘目录 `poi/r.X.Z.mca`；可按区块查询 `PoiManager.getInChunk(Predicate<Holder<PoiType>>, ChunkPos, Occupancy)`。
- 区块 NBT 读写可用 `RegionFileStorage`（`protected write`，本模组通过 `RegionFile.getChunkDataOutputStream` 写）与 `RegionFile`（构造 `RegionFile(RegionStorageInfo, Path, Path, boolean)`）；`RegionStorageInfo(levelName, dimensionKey, "region")`。
- 维度生命周期参考：`dungeon/DungeonPool.java` 的 `unload`/`release` 顺序（移除 levels → markWorldsDirty → `LevelEvent.Unload` → 延迟 `level.close()` → 删目录）；`DungeonLevelFactory.revive(server, id, key, anchor, profile, seed)` 支持指定 key 创建。
- `MapService` 使用新 key 创建新维度，旧维度在抽取新包前 `destroy()`；当前无备份/回滚。

---

## 9. 与指导书逐项对照（基线）

| 指导书项 | 现状 |
|---|---|
| P0-1 实体导出导入 | 未实现（region 里无实体） |
| P0-2 导出范围语义 | 当前 = 完整区块柱写入；manifest 未区分 selection/snapshot |
| P0-3 网络包服务端权限 | 未实现（Confirm/Delete 无权限校验） |
| P0-4 ZIP/manifest 安全验证 | 仅路径前缀校验；无大小/条目/哈希/版本检查 |
| P1-1 POI | 未导出/未导入 |
| P1-2 事务式导入 | 未实现（先删旧） |
| P1-3 统一生命周期 | 部分（destroy/shutdown 步骤不一致） |
| P1-4 region 完整性 | 未实现 |
| P1-5 防意外生成区块 | 未实现（`getChunk` 会生成） |
| P1-6 落点安全 | 未实现（直接 y+1） |
| P2-1/2 任务化 | 未实现（主线程同步） |
| P2-3 原子 ZIP | 未实现（直接写最终路径，先写 `.tmp` 目录） |
| P2-4 旧代码清理 | 未做（`listImport` 仍列旧目录，旧 API 死代码） |
| P2-5 日志统计 | `regions` 统计口径错误（统计 export 目录文件数） |

已满足的既有项（不要重复实现）：地图名白名单、`map.maxChunks`、`maxChunks` 导出+导入双检查、`MapService.destroy` 的 Unload/延迟 close/删目录、`shutdown` 关服清理、`/vmdday`。
