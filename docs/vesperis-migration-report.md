# Vampire → Vesperis 命名迁移报告

- 依据：`VMDieCore_Vesperis命名迁移指导.md`
- 基线：`b00e361`（血族蝙蝠形态 / 僵尸死亡狂热）→ 本次迁移
- GameTest：**72 个全部通过**
- 构建：`vmdiecore-0.2.0.jar`，390,343 字节，SHA-256 `2C2360DB5DDA931602FCB294DB63F312F8C27ECADE486BAB6178FAB90B3B1FE6`

---

## 1. 最终规范

| 项目 | 结果 |
|---|---|
| Java 枚举常量 | `Race.VESPERIS`（`Race.VAMPIRE` 已删除） |
| 正式种族 ID | `vesperis`（`Race.id()` = 枚举名小写） |
| 指令 ID / 补全 | `vesperis` |
| `mp_race` 新数据 | `vesperis` |
| Network 同步种族字符串 | 规范化为 `vesperis`（`Network.packet` 先经 `Race.parse` 规范化） |
| KubeJS `VMDieTechnology.getRace()` | 血族返回 `vesperis` |
| 种族本地化键 | `monsterperspective.race.vesperis.*`（name/story/summary/trait_1..4/technology_1..4） |
| UI 角色/警告键 | `monsterperspective.ui.role.vesperis` / `monsterperspective.ui.warning.vesperis` |
| 旧值兼容 | `Race.parse("vampire")` 仍返回 `Race.VESPERIS`；登录时 `mp_race = "vampire"` 规范化写回 `vesperis` |
| 英文显示名 | `Vesperis`（`monsterperspective.race.vesperis.name`、提示文本中的 Vampire 均改为 Vesperis） |
| 中文显示名 | 保持「血族」 |

枚举声明顺序保持不变：ZOMBIE、SKELETON、ENDERMAN、ARTHROPOD、VESPERIS（不使用 ordinal 做网络/存档编码）。

---

## 2. 代码修改

### 2.1 `Race.java`

- `VAMPIRE` → `VESPERIS`，所有资源键改为 `.vesperis.*`
- `burns()`、`hasTech()` 使用 `VESPERIS`
- `parse(String)`：先匹配正式 ID（`vesperis` 由枚举名小写自动得到）；保留别名：
  - `"spider" -> ARTHROPOD`
  - `"vampire" -> VESPERIS`（旧存档/脚本兼容，注释标明新数据使用 `vesperis`）
- `commandId()`：`this == ARTHROPOD ? "spider" : id()`（Vesperis 与正式 ID 一致）
- 新增 `Race.migrateLegacy(CompoundTag)`：仅当 `mp_race` 解析为 Vesperis 且存储值不是 `vesperis` 时写回 `vesperis`；其他种族与未知值不改写

### 2.2 持久化与同步

- `RaceEvents.login`：在默认种族补全前调用 `Race.migrateLegacy(p.getPersistentData())`
  - 旧值 `vampire` 登录后变为 `vesperis`
  - `zombie` 等非 Vesperis 值保持原样
  - 未知种族仍按原策略在 `Race.of(p) == null` 时默认僵尸（不会误判为 Vesperis）
- `Network.packet`：发送前通过 `Race.parse` 取规范 ID（`vesperis`）；无法解析的值原样发送；payload 结构/协议版本未改
- `RaceEvents.choose` / `/vmdrace` / `/monster race reset` 均写入 `Race.id()`（即 `vesperis`）
- KubeJS：`TechnologyBinding.getRace()` 直接返回 `race.id()` → `vesperis`；`raceArgument`/`hasTech` 现使用 `Race.VESPERIS`；`Race.parse("vampire")` 仍可用于旧脚本
- `EntityMixin`、`TechnologyBinding`、`RaceEvents`（摔落免疫、受伤召唤蝙蝠、目标 bat 重定向）等处 `Race.VAMPIRE` 全部替换为 `Race.VESPERIS`

### 2.3 本次新增功能受影响的命名

由于迁移发生在蝙蝠形态功能之后，同步将本功能中的 `vampire` 命名统一：

- 类 `VampireBatForm` → `VesperisBatForm`（文件重命名，git 记录为 rename）
- 属性修改器 ID：`vampire_bat_health` → `vesperis_bat_health`
- 持久键：`mp_vampire_bat_form/granted/old_mayfly/old_flying` → `mp_vesperis_bat_form/...`（后续飞行策略调整后仅保留 `mp_vesperis_bat_form` 与新增的 `mp_vesperis_flight_granted`；旧 granted/old_* 在登录时迁移为飞行标记后清理）
  - `VesperisBatForm.migrateLegacy` / `VesperisFlight.migrateLegacy` 在登录时把旧键迁移到新键并删除旧键（兼容本次迁移前的存档/崩溃残留）
  - 客户端镜像键同步改为 `mp_vesperis_bat_form`（`ClientState`、`EntityMixin`）
- 配置项：`vampireBatDoubleTapTicks` → `vesperisBatDoubleTapTicks`（字段 `VESPERIS_BAT_DOUBLE_TAP`，默认 6，2–20）；旧配置文件中的旧键不再读取，启动后会写入新键默认值。**注：该配置项已在后续飞行策略调整中移除，不再存在**
- 未改动：其他种族（ARTHROPOD/spider 等）、血族全部能力/属性/科技权限逻辑

### 2.4 UI 与本地化

- `ArchiveScreen.ROLE` / `WARNING` 数组最后一项键改为 `.vesperis`
- `ArchiveScreen` 中 `selected == Race.VAMPIRE` → `Race.VESPERIS`
- `zh_cn.json`：仅迁移键名（`race.vampire.*`→`race.vesperis.*`、`ui.role.vampire`→`ui.role.vesperis`、`ui.warning.vampire`→`ui.warning.vesperis`）；中文值仍为「血族」及原有描述
- `en_us.json`：迁移键名；`race.vesperis.name` 显示值改为 `Vesperis`；其余指代该种族的英文文本（`message.bat_form_exit`、`message.teleport_0`、`tooltip.0`）由 `Vampire` 改为 `Vesperis`
- 外部资源包若覆盖旧键 `monsterperspective.race.vampire.*` / `ui.*.vampire`，迁移后将不再生效（正常资源键改名边界）

### 2.5 工具与文档

- `tools/integration/kubejs/server_scripts/vmdiecore_binding_test.js`：`Races.VAMPIRE` → `Races.VESPERIS`，查询结果断言由 `vampire` 改为 `vesperis`，错误消息改为 Vesperis
- `docs/怪物视角使用说明.md` 中 `/monster race <玩家> vampire` 改为 `vesperis`
- `README.md`：更新种族 ID/`/vmdrace` 说明、登录迁移说明、KubeJS 返回值说明；并修正旧 `O` 键说明（默认已解绑）
- `docs/race-abilities-report.md`：类名/键名/测试名/配置名同步更新
- `docs/review-68944ac.md`：更新为历史状态并注明后续迁移完成

---

## 3. 测试与验收

新增/更新测试（`MonsterGameTests`）：
- `raceCommandNames`：新增 `Race.VESPERIS.id().equals("vesperis")` 与 `Race.VESPERIS.commandId().equals("vesperis")` 断言；保留 `Race.parse("vampire") == Race.VESPERIS` 旧值兼容断言
- `vesperisLegacySaveMigration`（新增）：旧 `mp_race="vampire"` 仍被读为 Vesperis；登录后规范化为 `vesperis`；`zombie` 不被改写；新 Vesperis 存档使用 `vesperis`；KubeJS `getRace` 返回 `vesperis`；`Race.parse("vampire")` 兼容
- 全部 `Race.VAMPIRE` 引用替换为 `Race.VESPERIS`；测试方法 `vampireBatForm*`→`vesperisBatForm*`、`vampireBodyAndFallImmunity`→`vesperisBodyAndFallImmunity`、`vampireSharesOnlyTechnology`→`vesperisSharesOnlyTechnology`、`milkRequiresFullHealthAtStartForSkeletonAndVampire`→`...SkeletonAndVesperis`；断言文本中的 Vampire 称呼改为 Vesperis
- 既有能力测试（感电/摔落免疫、隐身、蝙蝠召唤、全科技、其他种族）保持通过
- 结果：**72 个 GameTest 全部通过**；`gradlew build` 成功

### 全工程残留检查

除以下兼容/说明位置外，不再出现 `VAMPIRE` / `Vampire` / `vampire` 作为正式名称：
- `Race.java` 的 `case "vampire"` 旧值兼容与注释
- `VesperisBatForm.java` 的旧键迁移表 `mp_vampire_bat_*`
- 测试中对旧值 `"vampire"` 的兼容性断言
- README / 迁移报告 / 历史 review 文档中的“旧值兼容”说明

---

## 4. 已知兼容性影响与风险

- **KubeJS 脚本**：`VMDieTechnology.getRace(player)` 对血族由 `vampire` 变为 `vesperis`；`hasTech` 对旧字符串 `vampire` 仍兼容（`Race.parse`），但建议脚本改用 `vesperis`
- **外部数据/脚本**：旧存档 `mp_race="vampire"` 登录后自动规范化；若其他模组/脚本直接读写 `mp_race`，请使用 `vesperis`；`Race.parse("vampire")` 仍可读
- **资源包**：旧本地化键不再存在，覆盖旧键的资源包需更新键名
- **配置**：`vampireBatDoubleTapTicks` 配置键曾改名为 `vesperisBatDoubleTapTicks`；该配置项已在后续飞行策略调整中移除（Vesperis 直接飞行，不再需要双击窗口）
- **服务端/客户端**：需同一版本 jar（种族字符串随 Sync 传输，协议结构未变）
- **未实机验证**：本次为命名/数据迁移，已通过 GameTest 与编译；客户端 UI（档案界面英文显示 Vesperis、中文仍显示血族）与旧存档实机登录迁移仍需实机确认
