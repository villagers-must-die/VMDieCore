# VMDieCore 交叉验证包（提交 `68944ac`）

- 项目：VMDieCore（Minecraft 1.21.1 / NeoForge 21.1 / Java 21）
- 分支：`feat/vmd-race-rework`
- 上次审查包基线：`97527b9`；本包：`68944ac`
- 构建产物：`vmdiecore-0.2.0.jar`，378,325 字节，SHA-256 `D0982390C6929AF8153FB2E6E689F54946AA734B815F231F256624AFF7539F76`
- GameTest：**62 个全部通过**

包内目录：

```
README.md                    本文件
docs/                        map-remediation-baseline.md / map-remediation-report.md / post-review-changes.md
src/main/java/...            全部 Java 源码（112 个文件）
src/main/resources/...       资源（lang、mixin 配置、模型、贴图、数据）
src/main/templates/META-INF/neoforge.mods.toml
src/gameTest/...             GameTest 源码
build.gradle / gradle.properties
```

---

## 1. 自上次审查包以来的提交

| 提交 | 内容 |
|---|---|
| `8fa8049` | 地图系统改造阶段 0 基线报告 |
| `a04d82e` | 阶段 1–10：权限、ZIP/manifest 校验、region 校验、实体/POI、快照语义、事务导入、生命周期、落点安全、防误生成区块 |
| `f1bd1ae` | 阶段 1–10 修改/测试/兼容/风险报告 |
| `4389403` | 未识别到点位/中转方块时提示实际覆盖范围 |
| `2695131` | `/vmdmapexport` 改为 X/Z 平面选区（忽略 Y） |
| `4267051` | 新玩家默认僵尸；UI 不再自动弹出、按键默认未绑定；新增 `/vmdrace` |
| `68944ac` | Freecam 仅骷髅种族可用 |

---

## 2. 地图系统现状（简述，详见 docs/）

- 格式 `.mcmap` **v2**：ZIP（`manifest.json` + `region/*.mca` + `entities/*.mca` + `poi/pois.nbt`）；兼容 v1 读取
- manifest v2：`selection` / `snapshot`（chunk_column 完整区块柱）/ `features` / `files[{path,size,sha256}]` / `dataVersion`
- 校验：ZIP 条目数、解压大小、重复名、路径穿越、未知条目；formatVersion；1.21.1；坐标范围；区块数 ≤ `map.maxChunks`；每个数据文件 size+SHA-256；region 清单与区块范围一致；解压后逐区块验证 NBT 可读且 `xPos/zPos` 一致
- 导出命令（**新语法**，旧 `<from> <to>` 已替换）：

  ```
  /vmdmapexport <名称> <起始X> <起始Z> <终点X> <终点Z>
  ```

  忽略 Y，导出选区覆盖到的所有区块柱（该维度全高）
- 实体：源维度 `entities/` 原生存档 + 已加载未落盘实体合并，导入在创建维度前解压 `entities/`
- POI：记录级导出入 `poi/pois.nbt`，导入时 `PoiManager.add` + `flush`（占用/免费票据不保留，非原生存档格式）
- 导入事务化：先校验→解压→校验区块→建新维度→恢复 POI→切换引用→**最后**卸载旧维度；失败回滚新维度、保留旧地图
- 防误生成：默认只导出已加载或磁盘 `Status=full` 的区块，缺失则报错列坐标；`map.allowChunkGeneration`（默认 false）
- 昼夜比例：`/vmdday <0.01~0.99>`（仅 `vmdiecore:` 下有昼夜循环的维度；`vmdiecore:origin`），持久化；地图/地牢维度保持冻结
- **未完成**：阶段 11 异步 I/O（导出/导入仍在主线程同步）；实体/POI 往返与故障注入的自动化测试；性能/50 次生命周期压力测试；旧版目录迁移提示；强杀残留的孤儿维度目录清理

详见 `docs/map-remediation-report.md` 与 `docs/map-remediation-baseline.md`。

---

## 3. 种族系统（本次改动重点）

### 3.1 新玩家默认僵尸

`RaceEvents.login(PlayerLoggedInEvent)`：

```java
if (Race.of(p) == null) p.getPersistentData().putString("mp_race", Race.ZOMBIE.id());
applyAttributes(p); p.refreshDimensions(); ... Network.sync(p);
```

- 进入世界时 `mp_race` 为空 → 直接写为 `zombie`，随后正常应用属性/尺寸并同步客户端
- 已有种族不会被覆盖；旧存档中未选种族的玩家也会在下次登录时变成僵尸
- 原先 OP 登录自动打开种族档案 UI 的逻辑已删除
- 测试：`newPlayersDefaultToZombie`

### 3.2 UI 与按键绑定

- `ClientEntrypoint.ARCHIVE` 默认键从 `O` 改为 `GLFW_KEY_UNKNOWN`（未绑定/null）
- 仍是原版 `KeyMapping`，分类「怪物视角」（`key.categories.monsterperspective`），出现在原版 设置→控制→按键绑定，可自行绑定
- 种族档案界面（`ArchiveScreen` / `Network.Open` / `Choose`）**未删除**，但不再自动弹出；手动打开仍需 OP（`requestOpen` 检查 `hasPermissions(2)`）；`/monster`（OP）仍可打开
- 对「不再显示 UI 界面」的当前实现理解为：不再自动显示 + 默认无按键；UI 保留为可选/管理员工具。如本意是彻底移除界面与按键条目，需要另行确认

### 3.3 `/vmdrace` 种族修改指令

```java
// self 形式：无权限要求（供 FTB Quests 命令奖励使用）
/vmdrace <zombie|skeleton|enderman|spider|vesperis>
// 目标形式：需要 OP（权限 2）或控制台
/vmdrace <种族> <玩家>
```

- 处理逻辑：`RaceEvents.choose(player, race, true)` 直接改种族，不打开 UI、跳过 `allowReselection` 与冷却，但仍做碰撞盒空间检查
- Tab 补全顺序即 `zombie, skeleton, enderman, spider, vesperis`
- 别名（提交 68944ac 时的状态）：`Race.parse` 接受 `spider`→`ARTHROPOD`、`vesperis`→`VAMPIRE`，同时保留旧 id `arthropod` / `vampire`；`Race.id()` 当时仍返回 `arthropod` / `vampire`。**后续提交已完成 Vesperis 迁移**：正式枚举/ID 为 `VESPERIS` / `vesperis`，`vampire` 仅作为旧存档兼容别名，详细见 `docs/vesperis-migration-report.md`
- 成功时 `choose` 发 `message.race_3` 行动栏消息；目标形式额外向命令源反馈 `command.race_set`；非法种族提示 `command.unknown_race`
- `/monster race <player> <race> reset` 现在把种族重置为默认僵尸（不再清空、不再打开 UI）
- 测试：`raceCommandNames`、`vmdraceCommandSetsRace`

### 3.4 Freecam 限制（仅骷髅）

已核实本机 Freecam 为 `freecam-neoforge-1.3.0+mc1.21.jar`：

- 模组 id `freecam`，客户端模组；主类 `net.xolt.freecam.Freecam`
- 公开静态方法：`isEnabled()`（freecam 或 tripod 启用即 true）、`toggle()`、`preTick/postTick(Minecraft)`、`disableNextTick()`
- 默认 Toggle Freecam 键：F4（keyCode 293）
- 按键在 `ClientTickEvent.Post` 中经 `ModBindings.forEach` 处理

我方集成（[FreecamCompat.java](src/main/java/org/dishanhai/vmdiecore/monster/client/FreecamCompat.java)）：

- 通过 `ModList.get().isLoaded("freecam")` + 反射查找 `isEnabled`/`toggle`，**没有编译期依赖**，未装 Freecam 时自动跳过
- `ClientEvents.tick(ClientTickEvent.Post)` 加 `@SubscribeEvent(priority = EventPriority.LOWEST)`，保证在 Freecam 的 NORMAL 监听器处理按键**之后**执行
- `FreecamCompat.enforce(mc)`：`Race.of(mc.player)` 非 `SKELETON` 且 `isEnabled()` 为真 → 立即反射调用 `toggle()` 关闭，并显示 `monsterperspective.message.freecam_only_skeleton`
- `Race.canUseFreecam()` 是唯一判定（仅 `SKELETON`）
- 已在 `neoforge.mods.toml` 把 `freecam` 声明为 `optional` / `CLIENT` / `AFTER` 依赖
- 测试：`freecamOnlyForSkeleton`（仅验证判定）
- 已知限制：纯客户端强制；玩家若用改过的客户端可绕过。非骷髅按下 F4 时 Freecam 会在同 tick 先开启、随即被本 mod 关闭（渲染前完成），玩家可能看到 Freecam 自身的短暂开关提示

---

## 4. 建议交叉验证 / 探讨的实现方式

1. **Freecam 门控方式：反射 + LOWEST tick vs Mixin**
   - 现状：反射、无硬依赖；缺点是非骷髅按下 F4 时 Freecam 先启动后同 tick 被关（会产生 Freecam 自己的提示，状态短暂变化）；对 Freecam 内部方法名/签名有隐式依赖（`isEnabled`/`toggle`）
   - 备选：写客户端 Mixin 注入 `net.xolt.freecam.Freecam.toggle()` 头部，非骷髅且当前未启用时直接取消；用 `IMixinConfigPlugin.shouldApplyMixin` 或独立 mixin config 确保 Freecam 缺失时不加载；需要让“关闭”仍然放行（否则切换种族后关不掉）
   - 请评估：是否值得改成 Mixin（更干净、无短暂提示），以及在无 Freecam 环境下如何最安全地条件加载 Mixin
2. **`/vmdrace` 权限模型**：self 形式当前对所有人开放（FTB Quests 奖励依赖）。这意味着任何玩家可绕过任务直接输入指令换种族；是否需要：
   - 增加配置开关（例如仅在允许时开放 self 形式）
   - 或依赖 FTB Quests 的任务锁定/命令奖励上下文（FTB Quests 命令奖励如以玩家身份执行可直接用 `vmdrace zombie`；如以控制台执行需 `vmdrace zombie <玩家>` 或 `execute as`）
   - 哪个更符合 FTB Quests 2101 的实际执行语义，请指正
3. **种族 id 规范（后续提交已完成）**：Vesperis 的正式枚举与 ID 现为 `VESPERIS` / `vesperis`；指令/补全用 `spider`/`vesperis`，`arthropod` 保留为节肢生物内部 id。旧 `mp_race = "vampire"` 在登录时识别为 Vesperis 并规范化写回 `vesperis`，`Race.parse("vampire")` 保留兼容，KubeJS `getRace()` 对血族返回 `vesperis`。详见 `docs/vesperis-migration-report.md`
4. **「不再显示 UI」的边界**：当前只取消自动弹出并把默认键设为未绑定，UI 仍可被 OP 通过按键/`/monster` 打开。如果目标是彻底不可访问，应删除/停用 `ArchiveScreen`、`Network.Open`、`Archive` KeyMapping（及 `ClientState` 的打开逻辑）
5. **默认种族的时机**：当前在 `PlayerLoggedInEvent` 写入，依赖玩家登录事件；`/monster race reset` 也改为僵尸。是否需要处理离线/其他设置种族入口（例如直接改 NBT、其他模组设置 `mp_race`）？
6. **地图系统未完成项**：异步 I/O、实体/POI 往返测试、v1 包无哈希/实体/POI、POI 自定义记录格式、旧 `structure.nbt` 目录不再支持等（见 docs）

---

## 5. 测试与构建

- 新增测试（相对上次审查包）：
  - `mapManifestRoundTrip`、`mapArchiveValidation`
  - `newPlayersDefaultToZombie`、`raceCommandNames`、`vmdraceCommandSetsRace`
  - `freecamOnlyForSkeleton`
- 62 个 GameTest 全部通过（`gradlew runGameTestServer`）
- 构建：`gradlew build` 成功；jar 378,325 字节；SHA-256 `D0982390C6929AF8153FB2E6E689F54946AA734B815F231F256624AFF7539F76`

## 6. 关键文件索引

- 种族：`monster/Race.java`、`monster/RaceEvents.java`、`monster/Commands.java`、`monster/Network.java`、`monster/client/{ClientEntrypoint,ClientEvents,ClientState,ArchiveScreen,FreecamCompat}.java`
- 地图：`map/{MapExporter,MapService,MapStorage,MapNetwork,MapPackage,McmapManifest,McmapReader,McmapWriter,SafePos,BaseAnchor}.java`、`command/MapCommands.java`
- 昼夜：`day/DayCycle.java`、`command/DayCommands.java`
- 配置：`config/VMDConfig.java`
- Mixin/元数据：`src/main/resources/*.mixins.json`、`src/main/templates/META-INF/neoforge.mods.toml`
- 测试：`src/gameTest/java/org/dishanhai/vmdiecore/monster/test/MonsterGameTests.java`
