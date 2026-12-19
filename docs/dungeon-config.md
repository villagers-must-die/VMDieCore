# 地牢内容配置手册（可配置项与配置方式）

本文只列「能配什么、在哪配、怎么生效」。不含设计意图说明。
未列出的功能（局内计时、撤离点方块、容器战利品、死亡结算）当前**没有实现，也没有对应配置项**。

---

## 1. 配置文件（TOML）

### 1.1 `config/vmdiecore-common.toml`

| 键 | 类型 | 缺省 | 范围 | 说明 |
|---|---|---|---|---|
| `dungeon.maxDungeons` | 整数 | `8` | `1`~`64` | 同时存在的地牢实例上限；超出时淘汰最早创建的 |
| `console.requireOp` | 布尔 | `true` | — | 地牢控制台是否要求 OP 才能打开界面；创造模式豁免 |

原文：

```toml
[dungeon]
maxDungeons = 8

[console]
requireOp = true
```

生效方式：改完**重启游戏**（服务端配置在服务器启动时读取）。

### 1.2 `config/monsterperspective-server.toml`

| 键 | 类型 | 缺省 | 范围 | 说明 |
|---|---|---|---|---|
| `allowReselection` | 布尔 | `true` | — | 是否允许在身份界面更换种族 |
| `raceChangeCooldown` | 整数（秒） | `60` | `0`~`3600` | 种族更换冷却 |
| `boneReviveCooldown` | 整数（秒） | `30` | `1`~`36000` | 骨傀儡复活冷却 |

原文：

```toml
allowReselection = true
raceChangeCooldown = 60
boneReviveCooldown = 30
```

生效方式：改完**重启游戏**。旧存档若已生成该文件，改默认值不会自动更新，需要手动改数值。

---

## 2. 数据包定义（JSON）

### 2.1 路径

```
data/<命名空间>/dungeon_theme/<名字>.json
data/<命名空间>/dungeon_profile/<名字>.json
data/<命名空间>/dungeon_rule/<名字>.json
```

id 即 `<命名空间>:<名字>`。模组**不自带**任何这三类定义，装完是空的。

生效方式：`/reload`，或 `/vmdiecore dungeon reload`（会打印三类定义数量）。单个文件解析失败只跳过该文件。

### 2.2 `dungeon_theme`

```json
{
  "name": "平层大厅",
  "icon": "minecraft:oak_planks",
  "tiers": [
    {
      "level": 1,
      "name": "浅层平房",
      "pool": "minecraft:trial_chambers/chamber/slanted",
      "has_exit": true,
      "profile": "example:room",
      "rule": "example:open"
    }
  ]
}
```

顶层：

| 字段 | 类型 | 必填 | 缺省 |
|---|---|---|---|
| `name` | 字符串 | 否 | 文件路径 |
| `icon` | 资源位置 | 否 | `minecraft:stone` |
| `tiers` | 数组 | 是 | — |

`tiers[]`：

| 字段 | 类型 | 必填 | 缺省 | 取值 |
|---|---|---|---|---|
| `level` | 整数 | 是 | — | > 0；同文件重复只保留第一个 |
| `name` | 字符串 | 否 | `第 N 级` | — |
| `pool` / `pools` | 字符串 / 字符串数组 | 是 | — | 二选一；按顺序尝试，第一个成功的生效 |
| `has_exit` | 布尔 | 否 | `true` | — |
| `profile` | 资源位置 | 是 | — | 必须是已存在的 `dungeon_profile` |
| `rule` | 资源位置 | 是 | — | 必须是已存在的 `dungeon_rule` |

### 2.3 `dungeon_profile`

```json
{
  "dimension_type": "vmdiecore:dungeon",
  "generator": { "type": "empty" },
  "fixed_time": 13000,
  "anchor": { "radius": 32, "min_y": -44, "max_y": -26 },
  "jigsaw": { "depth": 20, "landing_offset": 8, "keep_jigsaws": false },
  "clear_radius": 48,
  "landing": { "size": 3, "floor": "minecraft:stone" }
}
```

| 字段 | 类型 | 必填 | 缺省 |
|---|---|---|---|
| `dimension_type` | 资源位置 | 是 | — |
| `generator` | 对象 | 是 | — |
| `fixed_time` | 长整数 | 否 | `13000`（负数表示不改时间） |
| `anchor` | 对象 | 否 | `{radius:32, min_y:-44, max_y:-26}` |
| `jigsaw` | 对象 | 否 | `{depth:20, landing_offset:8, keep_jigsaws:false}` |
| `clear_radius` | 整数 | 否 | `48`（保留字段，当前不清方块） |
| `landing` | 对象 | 否 | `{size:3, floor:minecraft:stone}` |

`generator` 三种：

| type | 必填字段 | 说明 |
|---|---|---|
| `empty` | 无 | 只有结构；**唯一会拼结构池的生成器** |
| `flat` | `layers`（非空），`biome`（缺省 `minecraft:plains`） | 超平坦；不拼结构 |
| `noise` | `settings`、`biome_source` | 噪音地形；不拼结构 |

`flat.layers[]`：`{ "height": 整数, "block": "方块 id" }`，从最低 y 往上叠。

`noise.biome_source` 两种写法：

```json
"biome_source": "minecraft:overworld"
```

```json
"biome_source": { "type": "minecraft:multi_noise", "preset": "minecraft:overworld" }
```

`jigsaw.depth` 过小会静默失败（不报错、不返回结构）；`chamber/slanted` 这类需要 14 以上。

### 2.4 `dungeon_rule`

```json
{ "require_exit_point": true }
```

| 字段 | 类型 | 必填 | 缺省 |
|---|---|---|---|
| `require_exit_point` | 布尔 | 否 | `true` |

为 `true` 时，`has_exit: false` 的等级无法进入。

---

## 3. 命令（权限等级 2）

| 命令 | 作用 |
|---|---|
| `/vmdiecore dungeon create <theme> <level>` | 创建实例，打印 id 与锚点 |
| `/vmdiecore dungeon destroy <id>` | 删除实例 |
| `/vmdiecore dungeon enter <id>` | 传送进入（仅玩家） |
| `/vmdiecore dungeon leave` | 送回起源大厅（仅玩家） |
| `/vmdiecore dungeon list` | 列出实例，玩家执行时附带自己的进入次数 |
| `/vmdiecore dungeon current` | 当前所在地牢 id（仅玩家） |
| `/vmdiecore dungeon debug <id>` | 打印维度状态、玩家数、实体数、tick、出生点加载、时间 |
| `/vmdiecore dungeon reload` | 重扫三类定义并打印数量 |

---

## 4. 控制台方块

- 放置 `vmdiecore:dungeon_console`，右键打开界面
- 界面内：按主题选档位创建、查看列表、删除、进入
- `console.requireOp = true` 时非 OP 不能打开（创造模式豁免）
- 方块掉落表：`data/vmdiecore/loot_table/blocks/dungeon_console.json`

---

## 5. 其它可改的数据文件

| 文件 | 可配置内容 |
|---|---|
| `data/vmdiecore/modulargolems_config/materials/racial.json` | 傀儡材料的原料、修理材料、属性、部件限制、修饰符 |
| `data/vmd/tags/item/meat.json` | 「肉」标签内容 |
| `data/vmd/recipe/silk_enchant.json` | 蛛丝附魔配方 |
| `data/modulargolems/recipe/*_from_metal_golem_template_stonecutting.json` | 傀儡部件石切机配方（当前以失败条件禁用） |

---

## 6. 当前没有配置项的东西

以下都没有实现，写了也不会生效：

- 局内倒计时 / 阶段推进
- 撤离点方块、撤离读条、撤离条件
- 容器方块与容器战利品表
- 局内死亡掉落规则、安全格
- 撤离/失败结算
- 按玩家隔离的实例
