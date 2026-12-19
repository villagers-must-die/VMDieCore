# 审查文档之后的新增内容总结（VMDCore 地图系统 + 昼夜比例）

> 范围：自收到两份审查文档（`VMDCore_地图系统源码审查与改造方案.md`、`Minecraft_1.21.1_NeoForge_大型地图导入导出方案.md`）之后，到本次打包为止的全部新增/修改。
> 对应提交范围：`f3c34ee` .. `2adcf8f`（分支 `feat/vmd-race-rework`）。
> 外部文档里的设计建议只作为参考，本文件只记录**实际落地**的内容；未落地的部分列在第 9 节，供交叉验证。

---

## 1. 提交清单

| 提交 | 内容 |
|---|---|
| `f3c34ee` | P0/P1：地图维度安全卸载、导入安全校验、区块边界修复、busy 互斥 |
| `7896757` | 导出体积上限配置化 + 导出/导入计时日志（P2 仪表） |
| `b46f7be` | 地图格式切换为 `.mcmap`（ZIP + `manifest.json` + 原生 `.mca` region） |
| `94517c4` | 上限由「方块体积」改为「区块数量」（`map.maxChunks`） |
| `61b0a84` | 关服清理地图维度目录、启动清理 `export/*.tmp` 残留（顺带删除了误提交的临时文件 `0`） |
| `2adcf8f` | `/vmdday` 昼夜比例命令 + `DayCycle` 服务 |

---

## 2. P0：地图维度生命周期

实现位置：`map/MapService.java`、`VMDieCore.java`。

### 2.1 `destroy()`（对照 `DungeonPool.unload` 补齐）

```
1. 维度内玩家 → BaseAnchor.teleportHome(player)
2. server.levels 移除该维度
3. server.markWorldsDirty()
4. 发布 LevelEvent.Unload
5. 清空静态状态 level / index / transfer / currentMap
6. server.isRunning() 时 server.execute(() -> release(...))：下一 tick 执行；否则同步执行
7. release：level.close() → 递归删除 dimensions/vmdiecore/<key> 目录（失败仅 warn）
```

### 2.2 `shutdown()`（新增）

挂在 `ServerStoppedEvent`：服务器停止时把当前地图维度从 `server.levels` 移除、同步 `close()` 并删除维度目录，避免正常关服遗留 `dimensions/vmdiecore/dungeon_9000_*` 目录。

### 2.3 busy 互斥

`create()` 执行期间 `busy = true`（`try/finally` 复位）。`tryEnter()` 与 `MapNetwork.confirm()` 在 busy 时拒绝并提示。`enter()` 本身不检查 busy（只由 `tryEnter`/`console confirm` 调用）。

### 2.4 强制加载说明

早期版本（结构粘贴阶段）用了 `setChunkForced` 并跟踪 `FORCED` 集合；切到 `.mcmap` 后**不再强制加载任何区块**，这段逻辑已随 `b46f7be` 一起移除。

---

## 3. P1：导入安全与边界

| 项 | 实现 |
|---|---|
| 地图名白名单 | `MapStorage.validName`：`[A-Za-z0-9_-]{1,64}` |
| 路径穿越 | `MapStorage.resolve`（旧目录）/ `importPackage`：绝对化 + `normalize()` + `startsWith(importDir())` |
| 网络包列表上限 | `MapNetwork.OpenConsole` 解码时列表长度 > 256 抛 `DecoderException` |
| 尺寸校验 | 三轴 > 0；区块数 > `map.maxChunks` 拒绝（导出与导入两侧都检查） |
| 区块边界 | 最大区块 `(origin + size - 1) >> 4`，修正 `origin + size` 多算一个区块 |
| 导入入口权限 | `ConfirmConsole` 处理时校验地图名合法、`MapService.isBusy()`、`MapService.create` 内部再次校验 |

---

## 4. 地图格式：`.mcmap`（替换 `StructureTemplate` NBT）

实现：`map/McmapManifest.java`、`map/McmapWriter.java`、`map/McmapReader.java`、`map/MapExporter.java`、`map/MapService.java`、`map/MapStorage.java`。

### 4.1 文件布局

```
local/vmd/map/export/<name>.mcmap       导出产物（ZIP）
local/vmd/map/import/<name>.mcmap       导入输入（同一格式）
```

ZIP 内容：

```
manifest.json
region/r.X.Z.mca        （一个 region 覆盖 32×32 区块）
```

### 4.2 manifest 字段

```json
{
  "format": "mcmap",
  "formatVersion": 1,
  "minecraftVersion": "1.21.1",
  "origin": [x, y, z],
  "size": [sx, sy, sz],
  "transfer": [x, y, z],          // 可选，导出时选区内的中转方块绝对坐标
  "points": [
    { "a": 1, "b": 2, "tag": "c", "rel": [dx, dy, dz] }   // rel = 点位方块坐标 − origin
  ]
}
```

`McmapManifest.fromJson` 只读取 `origin/size/transfer/points/formatVersion`；`format` 与 `minecraftVersion` 仅写入、不校验。

### 4.3 导出流程（`MapExporter.export` → `McmapWriter.write`）

```
1. 选区 → origin / size；校验区块数 ≤ map.maxChunks
2. MapPackage.collect：按选区区块遍历 BlockEntity 收集 WaypointBlockEntity（相对 origin）；
   逐格 getBlockState 找 TRANSFER，只保留距 origin 最近的一个（绝对坐标）
3. McmapWriter：
   - 在 export/<name>.tmp/region 下为每个涉及到的 region 打开一个 RegionFile
   - 对选区每个区块：ChunkSerializer.write(level, level.getChunk(cx, cz)) 得到区块 NBT
     写入对应 RegionFile（getChunkDataOutputStream + NbtIo.write）
   - 关闭 RegionFile，写 manifest.json + region/*.mca 到 export/<name>.mcmap（ZIP）
   - 删除 .tmp 目录
4. 日志：[map] export ... size=.. volume=.. collect=..ms write=..ms chunks=.. regions=.. points=.. transfer=.. bytes=..
```

说明：导出**逐区块读取已加载/现场生成的 chunk**，不再构造 `StructureTemplate`；因此不再有 `StructureTemplate.save` 的 OOM 路径（这正是之前 5.6GB 堆崩溃的位置）。

### 4.4 导入/建图流程（`MapService.create`）

```
1. 校验 mapName、busy；读取 import/<name>.mcmap 的 manifest
2. 校验 size > 0、区块数 ≤ map.maxChunks
3. busy=true → destroy() 旧地图维度
4. id = nextId++（nextId 从 9000 起）；key = DungeonLevelFactory.key(id)（随机 hex 后缀）
5. 目标维度目录 = getStorageSource().getDimensionPath(key)
6. McmapReader.extractRegions：把 ZIP 内 region/*.mca 解压到该维度目录（路径前缀校验防越界）
7. DungeonLevelFactory.revive(server, id, key, manifest.origin(), profile, seed) 创建 DungeonLevel
   profile：dimension_type = minecraft:overworld，generator = GeneratorSettings.Empty，
            landing 3/stone，anchor 32/-44/-26，jigsaw 20/8/false
8. 放入 server.levels、markWorldsDirty、LevelEvent.Load、setDayTime(1000)
9. 建立索引：index[key] = origin + rel（相对坐标）；transfer = manifest.transfer
10. 日志：[map] import ... volume=.. regions=.. read=..ms extract=..ms level=..ms points=..
```

关键点：**region 文件在创建 `ServerLevel` 之前写入维度目录**，所以区块从磁盘直接加载，不再有逐方块 `setBlock`。区块坐标保持导出时的绝对坐标（未做平移），因此点位、中转方块坐标一致。

### 4.5 文件系统 API / 可能踩坑

- 用 `ChunkSerializer.write(...)`（区块 NBT 直接来自当前服务端世界对象，需在主线程）
- 用 `RegionFile`（`getChunkDataOutputStream`）写 `.mca`；`RegionStorageInfo(levelName, dimension, "region")`
- 用 `DungeonLevelFactory.revive(server, id, key, anchor, profile, seed)` 走已有的「给定 key 创建」重载，避免新建随机 key 与预置目录不一致
- `MapStorage.listImport` 同时列出 `.mcmap` 与**旧版目录**（含 `structure.nbt`）——见已知问题 9.1

---

## 5. 体积上限的演变

| 版本 | 机制 | 默认 |
|---|---|---|
| `7896757`（结构 NBT 时代） | `[map] maxVolume` 方块体积（配置项） | 1,000,000 |
| `94517c4`（`.mcmap` 之后） | `[map] maxChunks` 区块数量（配置项，范围 1 ~ 65536） | 4096 |

导出与导入都以 `map.maxChunks` 为准（`MapExporter` 用 `chunkBounds`；`MapService` 用同一 `chunkBounds`）。

---

## 6. 清理逻辑（`61b0a84`）

- `ServerStoppedEvent` → `MapService.shutdown()`
- `MapStorage.ensureDirs()`：创建 `export` / `import`，同时递归删除 `export/*.tmp` 目录（异常中断的导出残留）
- `destroy()` 的 `release()` 递归删除维度目录（`Files.walk` + 逆序删除，失败 warn）

---

## 7. 昼夜比例（`2adcf8f`）

实现：`day/DayCycle.java`、`command/DayCommands.java`、`VMDieCore` 监听器。

### 7.1 命令

```
/vmdday               查询
/vmdday <ratio>       设置，参数范围 0.01 ~ 0.99，权限等级 2
```

输出示例：`白昼比例 0.90：白昼 21600 tick（1.80×），黑夜 2400 tick（0.20×）`

### 7.2 数学

`dayTime` 周期 24000；`0..12000` 白昼（日出到日落），`12000..24000` 黑夜。

| 阶段 | 每 tick 推进量 | 真实时长 |
|---|---|---|
| 白昼 | `0.5 / r` | `24000·r` |
| 黑夜 | `0.5 / (1-r)` | `24000·(1-r)` |

- r=0.5 → 两个阶段都是 1.0（与原版一致）
- r=0.9 → 白昼 21600 tick（1.8×）、黑夜 2400 tick（0.2×）
- r=0.2 → 白昼 4800 tick（0.4×）、黑夜 19200 tick（1.6×）
- 总和恒为 24000 tick；太阳/月亮轨迹由 `dayTime mod 24000` 决定，不受影响；亡灵灼烧、村民作息基于 `dayTime` 自动跟随

### 7.3 实现方式

- 复用 NeoForge 1.21.1 的 `Level.advanceDaytime()`（`dayTimeFraction + dayTimePerTick` 分数累加）
- 服务端每 tick（`ServerTickEvent.Post`）对**作用范围内的 `ServerLevel`** 调 `level.setDayTimePerTick((float) rateAt(dayTime))`
- 作用范围 `DayCycle.appliesTo(level)`：
  - `dimension().location().getNamespace().equals("vmdiecore")`
  - `!(level instanceof DungeonLevel)`（地牢/地图维度）
  - `!dimensionType().hasFixedTime()`
  - `doDaylightCycle == true`
  即当前只影响 `vmdiecore:origin`
- 比例持久化：`SavedData`（`vmdiecore_day`，存主世界 data 目录的 `ratio` 字段）；`ServerStartedEvent` 加载并立即应用；`ServerStoppedEvent` 重置静态值
- 客户端同步：不新增自定义包，依赖 NeoForge 现有的 `ClientboundCustomSetTimePayload`（`dayTime`、`dayTimeFraction`、`dayTimePerTick`），服务器每 20 tick 同步 + 玩家登录时发送
- 地图/地牢维度时间冻结：`DungeonLevelData` 的 `dayTimePerTick` 默认为 0（`advanceDaytime` 返回 0），`MapService.enter` 仍会 `setDayTime(1000)`

### 7.4 测试

`dayCycleRates`（GameTest）：验证 0.5/0.9/0.2 的速率与时长、总时长 24000、非 vmd 维度不被作用。

---

## 8. 文件变更清单（`f3c34ee` .. `2adcf8f`）

新增：

```
src/main/java/org/dishanhai/vmdiecore/map/McmapManifest.java
src/main/java/org/dishanhai/vmdiecore/map/McmapWriter.java
src/main/java/org/dishanhai/vmdiecore/map/McmapReader.java
src/main/java/org/dishanhai/vmdiecore/day/DayCycle.java
src/main/java/org/dishanhai/vmdiecore/command/DayCommands.java
```

修改：

```
src/main/java/org/dishanhai/vmdiecore/map/MapExporter.java
src/main/java/org/dishanhai/vmdiecore/map/MapService.java
src/main/java/org/dishanhai/vmdiecore/map/MapStorage.java
src/main/java/org/dishanhai/vmdiecore/config/VMDConfig.java
src/main/java/org/dishanhai/vmdiecore/VMDieCore.java
src/gameTest/java/org/dishanhai/vmdiecore/monster/test/MonsterGameTests.java
```

---

## 9. 未完成项 / 与审查文档的差距（重点核对）

对照 `VMDCore_地图系统源码审查与改造方案.md` 与 `Minecraft_1.21.1_NeoForge_大型地图导入导出方案.md`：

| 文档要求 | 现状 |
|---|---|
| `.mcmap` ZIP + manifest + 原生 region 文件 | 已实现（见第 4 节） |
| manifest 的 `features` / `dependencies` / `dataVersion` / `createdAt` / `createdBy` / 校验和 | **未实现**；当前 manifest 只有 format/formatVersion/minecraftVersion/origin/size/transfer/points |
| SHA-256 校验、ZIP 条目数/解压大小上限（防 zip bomb） | **未实现**（仅路径前缀校验） |
| 导出时临时目录 + 原子重命名 | 部分：先写 `.tmp` 目录再写 ZIP，但 ZIP 直接写到最终路径，非原子替换 |
| 导入状态机（EMPTY→PREPARING→UNLOADING→…→READY）、进度、取消、超时 | **未实现**；目前同步执行，busy 布尔值互斥 |
| 备份/回滚（导入失败保留旧地图） | **未实现**（`destroy()` 先删除旧维度，失败后旧地图不可恢复） |
| 固定维度槽位池 / 单维度空间分区 | **未实现**；每次建图仍用新的随机维度 key（`dungeon_9000_<hex>`），旧维度在 destroy 时删除 |
| 导入前校验目标维度未加载/未持有存储 | `destroy()` 延迟一 tick 关闭存储并删目录；新维度使用不同 key，不会与旧目录冲突 |
| 实体/POI 导出（entities/poi 目录） | **未实现**；`ChunkSerializer.write` 的区块 NBT 含方块实体与计划刻，但**不包含实体**（entities 单独存储）与 POI（poi 单独存储） |
| 跨 region 坐标平移 | **未实现**；地图必须按导出时的绝对区块坐标使用（设计上当前就是同坐标放置） |
| 异步 I/O / 后台线程 | **未实现**；导出与导入都在服务端主线程同步执行 |
| 导出时只读已保存区块 / 避免重新生成 | 未做；`level.getChunk(cx, cz)` 会加载/生成选区区块 |
| 服务器重启后地图维度恢复 | **未实现**（`MapService` 为静态内存状态；`.mcmap` 可从磁盘重建，但不会自动恢复） |
| 地图名白名单 / 路径穿越 | 已实现 |
| 区块边界 `size-1` | 已实现 |
| 玩家传送需在地图 READY 后 | 部分：`busy` 期间 `tryEnter` 与 `confirm` 被拒，但 `enter()` 本身无状态检查 |
| 实体、POI、计划刻、亮度、模组附加数据 | 区块 NBT 保留方块状态、生物群系、方块实体、计划刻；光照/高度图由区块 NBT 自带；POI 与实体未保留 |

---

## 10. 已知问题 / 风险

1. **旧版目录仍出现在控制台列表**：`MapStorage.listImport` 会同时列出 `.mcmap` 与旧版目录（含 `structure.nbt`），但 `MapService.create` 只接受 `.mcmap`；选择旧目录会失败（提示读取失败）。旧 `MapStorage.saveExport/loadImport/exportBytes/importLegacyDir/hasLegacy` 与 `MapPackage` 的大部分字段已成为死代码。
2. **`.mcmap` 直接覆盖写**：导出先写 `.tmp`，但最终 ZIP 写到最终路径；导出失败可能留下半成品 `.mcmap`（`.tmp` 由启动清扫处理，半成品 ZIP 不会）。
3. **无事务**：`create()` 先 `destroy()` 旧维度，再读新包/解压；若解压或建维度失败，旧地图已丢失（但玩家在旧地图时会被送回基地）。
4. **重启丢失**：`MapService.level/index/transfer` 为静态字段，重启后 `level == null`；地图维度目录在 `shutdown()` 时被删除，但若进程被强杀则目录残留且不会自动清理识别（`dimensions/vmdiecore/dungeon_9000_*` 孤儿目录）。
5. **同步阻塞**：导出/导入/`destroy` 的 close+delete 都在主线程；400+ 区块导出（虽不再 OOM）可能单 tick 长时间阻塞。
6. **`MapNetwork.confirm` 无服务端权限校验**：控制台方块交互时有 `console.requireOp` 检查，但 `ConfirmConsole` 包处理器本身未校验玩家是否有权限（仅校验地图名/合法 key/busy）。理论上伪造包可绕过。
7. **传送落点无安全校验**：`enter` 直接把玩家放到 `transfer` 或点位 `y+1`，不检查脚下支撑/窒息/岩浆。
8. **`/vmdday` 与 `/time speed` 冲突**：每 tick 覆盖 `dayTimePerTick`；玩家手动 `/time speed` 在 vmd 维度会被覆盖。
9. **客户端同步延迟**：时间包每 20 tick 同步一次，跨阶段/改比例瞬间客户端最多有 1 秒旧速率。
10. **`MapService.create` 未保存 manifest.origin 的合法性**：只校验 size 与区块数；manifest 的 `origin` 未做范围/越界校验（坏包可能把 origin 指向很远坐标）。
11. **`McmapWriter` 的 regions 统计**：`Result.regions` 实际上统计了 `export/` 下以 `<name>.mcmap` 开头的文件数（正常为 1），不是 ZIP 内 region 数；日志里的 `regions` 字段含义不准确（`chunks` 正确）。
12. **`MapPackage.collect` 的中转方块扫描仍是 O(选区体积)** 的 `getBlockState` 循环（对 20×20×64 ≈ 40 万格，可接受；更大图会变慢）。
13. **`MapStorage.ensureDirs` 在 mod 构造时执行**：客户端也会创建目录并打印日志（无副作用，但会在 gameDir 下建 `local/vmd/map`）。
14. **误提交文件 `0`** 已在 `61b0a84` 删除（打包时再确认工作区干净）。
15. **`SavedData` 用 `vmdiecore_day`（主世界）**：仅主世界存档有；切换存档时通过 `ServerStartedEvent` 重新加载，静态默认 0.5。
16. **`DungeonLevelData.dayTimePerTick` 默认 0** 是实现「地图/地牢时间冻结」的关键依赖；若将来给 `DungeonLevel` 设置非 0 速率会影响地图维度时间（当前 `DayCycle` 跳过 `DungeonLevel`，无碍）。

---

## 11. 测试与构建记录

- GameTest 总数：**56** 全部通过（`All 56 required tests passed`）
  - 本次新增：`mapNameWhitelist`、`mapChunkBoundsUseLastBlock`（`f3c34ee`）、`dayCycleRates`（`2adcf8f`）
- 最新 jar：351,074 字节；SHA-256 `3CF1D555212BC4544F26849768E733ED3D81B166E25FFC0A1DFCBB0EF7C84B99`（提交 `2adcf8f` 构建）
- 已部署到 `D:\.vmdie\.minecraft\versions\初版2\mods\vmdiecore-0.2.0.jar`

### 复核命令

```
# 导出（校验在选区 → .mcmap）
/vmdmapexport <name> <from> <to>
# 导入（控制台选择 .mcmap → 确定 → 继续）
# 昼夜比例
/vmdday 0.9
# 查看日志
[map] export ...
[map] import ...
```
