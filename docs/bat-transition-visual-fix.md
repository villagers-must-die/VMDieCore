# Vesperis 蝙蝠变身无伤视觉过渡修复记录

- 提交：本轮修复（提交哈希见最终交付与 git 日志）
- GameTest：**77 个全部通过**
- 客户端启动冒烟测试：**通过**（`runClient -PclientSmokeTest`，标题界面自动退出；已强制加载 `LocalPlayer` 验证 Mixin 注入目标，并断言 `Gui` 已应用 `GuiHealthAccessor`）
- 构建：`vmdiecore-0.2.0.jar`，399,108 字节，SHA-256 `3AC999A1A9798E99E2950247BD360F4FD5B28F65C754D1CB498320BBF2258B32`

依据：`VMDieCore_蝙蝠变身无伤视觉过渡修复指导.md`

---

## 1. 定位到的实际根因

### 1.1 模型/玩家受击红闪与 HUD 闪烁：`LocalPlayer.hurtTo`

- 变身逻辑本身**没有**调用 `hurt()` / `actuallyHurt()`，也没有制造伤害事件；`VesperisBatForm.enter/exit` 只修改 `Attributes.MAX_HEALTH`、按比例设置当前生命值并同步。
- 真正触发伤害视觉的是原版生命值同步链路：
  - `ServerPlayer` 在生命值变化后发送 `ClientboundSetHealthPacket`
  - 客户端 `ClientPacketListener.handleSetHealth` 调用 `this.minecraft.player.hurtTo(health)`
  - 1.21.1 的 `LocalPlayer.hurtTo` 在 `newHealth < currentHealth` 时会写入 `lastHurt`、`invulnerableTime = 20`、`hurtDuration = 10`、`hurtTime = 10`，并调用 `setHealth`
- 蝙蝠形态进入时最大生命值从 20 缩到 6、当前生命按比例降低，因此被原版当成一次真实受伤：玩家/代理模型继承到非零 `hurtTime` → 红闪；HUD 看到生命值下降且 `invulnerableTime > 0` → 心形闪烁。
- 退出时生命值升高会在 `hurtTo` 中写入 `invulnerableTime = 10`，同样会触发 HUD 的“治疗/闪烁”动画。

### 1.2 HUD 心形缓存与 7 颗多余空心槽

已核对 1.21.1 `net.minecraft.client.gui.Gui` 源码，相关字段为：

| 字段 | 类型 | 作用 |
|---|---|---|
| `lastHealth` | int | 上一次观察到的生命值（整数） |
| `displayHealth` | int | HUD 显示/动画用的延迟生命值 |
| `lastHealthTime` | long | 上次生命值变化时间（毫秒，防抖/延迟基准） |
| `healthBlinkTime` | long | 受伤/治疗闪烁结束的 tick 时间 |

`renderHealthLevel` 的关键逻辑：

- 读取当前生命 `i = ceil(player.getHealth())`
- `f = max(player.getAttributeValue(MAX_HEALTH), max(displayHealth, i))`
- `displayHealth` 会在 `lastHealthTime` 超过 1 秒后才追上当前生命
- `healthBlinkTime > tickCount` 时心形闪烁

因此最大生命值降到 6 时，只要 `displayHealth` 还是旧的 20，`f` 就仍为 20，`renderHearts` 按 `ceil(f/2)` 画 10 颗心：3 颗正常 + **7 颗多余空心槽**。服务端属性包与生命值包到达顺序的短暂窗口也会放大这个问题。

### 1.3 结论

- 变身不需要、也没有真实伤害；问题来自**生命值缩放包被原版客户端误判为受伤**以及**HUD 动画缓存滞后**。
- `GameRendererMixin` 对 `bobHurt` 的取消已经覆盖了相机受击摇晃，本次保留不动。

---

## 2. 实现

### 2.1 客户端变身过渡窗口（`ClientState`）

- 只在“已知旧状态 → 新状态”发生 bat 布尔变化时启动过渡，且只针对本地玩家
  - 进入 `false → true` 与退出 `true → false` 都处理
  - 登录、首次同步、重登、维度切换/重生导致本地玩家对象变化时，以新对象首次同步作为基准，**不启动过渡**
  - 退出世界/换玩家时清理
- 过渡窗口上限 20 tick；在客户端确认：
  - 进入：`MAX_HEALTH` 已到约 6
  - 退出：`MAX_HEALTH` 已恢复到大于 6
  - 且当前生命值已发生变化（服务端生命比例转换已处理）
  - 且当前生命不超过上限
- 满足后**只执行一次** HUD 缓存重置，然后立即结束过渡；不在整个窗口内每 tick 重置
- 提供 `ClientState.isBatFormTransitionSuppressed(Player)` 供代理渲染与 `LocalPlayer.hurtTo` 使用

### 2.2 受击红闪抑制（`LocalPlayerMixin`，客户端 Mixin）

- 注入 `LocalPlayer.hurtTo` 头部：
  - 当本地玩家处于蝙蝠变身过渡窗口时，仅执行 `setHealth(health)` 并设置 `flashOnSetHealth=true`，取消原版 `hurtTo` 后续的 `hurtTime` / `invulnerableTime` / `lastHurt`/闪烁逻辑
  - 过渡窗口外完全使用原版逻辑
- 真实伤害仍具备受击反馈：服务端真实伤害会走 `LivingEntity.hurt` → `ServerLevel.broadcastDamageEvent` → 客户端 `ClientboundDamageEventPacket` → `LivingEntity.handleDamageEvent`（直接设置 `hurtTime` 并播放/处理受击表现），并不依赖 `hurtTo`。因此不会永久禁用蝙蝠形态受击反馈。
- **不修改真实 `Player.hurtTime`**，不改变伤害/生命值逻辑，不删除任何真实伤害调用。

### 2.3 HUD 缓存重置（`GuiHealthAccessor`，客户端 Mixin）

- 在 `Gui` 上新增 accessor（注册于 `monsterperspective.mixins.json` 的 `client` 列表）：
  - `lastHealth`、`displayHealth`、`lastHealthTime`、`healthBlinkTime`
- 变身过渡满足条件后执行一次：
  - `lastHealth = displayHealth = ceil(player.getHealth())`
  - `lastHealthTime = Util.getMillis()`
  - `healthBlinkTime = 0`
- 这样心形数量由 `max(maxHealth, displayHealth)` 立即以新形态为准，不会保留旧 `displayHealth` 的 10 颗心或闪烁计时。

### 2.4 代理渲染窗口（`ClientEvents`）

- `renderBat` 与普通种族代理路径在 `ClientState.isBatFormTransitionSuppressed(p)` 为真时将代理的 `hurtTime` 置 0，避免刚切换时继承旧受击计时；`deathTime` 不变。
- 窗口结束后恢复 `p.hurtTime` 的真实复制，真实蝙蝠受击红闪保留。

### 2.5 未改动

- `VesperisBatForm` 的 6 HP 上限、最大生命值修改器、比例转换、进入条件、飞行逻辑、Shift 落地退出、登录/维度/死亡恢复均未改变
- `Network` 未增加字段（仍使用 `Sync.bat` 客户端旧值比较）
- `GameRendererMixin` 的 `bobHurt` 取消逻辑保留

---

## 3. 变更文件

- `src/main/java/org/dishanhai/vmdiecore/monster/client/ClientState.java`
- `src/main/java/org/dishanhai/vmdiecore/monster/client/ClientEvents.java`
- `src/main/java/org/dishanhai/vmdiecore/monster/mixin/LocalPlayerMixin.java`（新增）
- `src/main/java/org/dishanhai/vmdiecore/monster/mixin/GuiHealthAccessor.java`（新增）
- `src/main/resources/monsterperspective.mixins.json`
- `src/gameTest/java/org/dishanhai/vmdiecore/monster/test/MonsterGameTests.java`
- `src/gameTest/java/org/dishanhai/vmdiecore/monster/test/ClientSmokeChecks.java`
- 文档：本文件、`docs/race-abilities-report.md`

---

## 4. 验证结果

### 自动化

- `runGameTestServer`：**All 77 required tests passed**
  - 新增 `vesperisBatTransitionDoesNotSimulateDamage`：进入/退出均不设置服务端 `hurtTime`/`invulnerableTime`；10/20→3/6 与 3/6→10/20 比例保持
  - 既有 `vesperisFlightEntersBatFormAndRestoresHealth`、`vesperisBatFormHitboxMatchesBat` 等全部通过
- 客户端启动冒烟测试：通过（证明新客户端 Mixin 能加载，不代表视觉表现已验证）
- 构建：成功，见上方 jar 哈希
- 发布 jar 已复制到整合包 `mods/` 目录（见最终交付说明）

### 手动测试矩阵（需要实机客户端确认）

| 测试 | 状态 |
|---|---|
| 满血进入：最大 6 HP，当前 6 HP，无红闪/HUD 闪烁/多余空心槽 | 待实机 |
| 半血/低血进入：比例正确，不额外掉血、不意外死亡 | 服务端比例已 GameTest；客户端视觉待实机 |
| 进入时相机无受击摇晃（保留 `GameRendererMixin`） | 待实机 |
| 蝙蝠形态真实被攻击：正常扣血、蝙蝠模型红闪、HUD 正常反馈 | 待实机 |
| Shift 落地退出：无红闪/闪烁/空心槽延迟，尺寸与飞行正常 | 待实机 |
| 登录恢复已保存的蝙蝠形态：不误触发过渡 | 待实机 |
| 维度切换/重生/登出清理过渡状态 | 待实机 |
| 其他玩家进出蝙蝠形态不重置本地 HUD | 客户端状态只在本地玩家边沿触发，逻辑已保证；待多人实机 |
| 快速进出不残留过渡标记 | 逻辑每边沿覆盖 + 清理；待实机 |

---

## 5. 仍需注意

- 客户端 Mixin 的 HUD/红闪效果无法由专用服务端 GameTest 验证，需要进入真实客户端确认；本报告不把“编译通过/启动通过”等同于视觉问题已最终关闭。
- 客户端属性包与生命值包的到达顺序已用状态机等待；如极高延迟下 20 tick 窗口超时，会回退为不重置 HUD（不会永久禁用真实受伤反馈）。
- 真实受伤事件通过 `ClientboundDamageEventPacket` 仍会设置 `hurtTime`；若伤害恰好发生在极短的变身过渡窗口内，可能受过渡过滤影响（概率窗口约 1 秒内且需与变身同 tick 级重叠），实机如遇到可再细化按伤害事件放行。
- HUD 字段基于本项目实际 1.21.1 mappings 核对（`lastHealth`、`displayHealth`、`lastHealthTime`、`healthBlinkTime`）；升级 Minecraft 版本时需要重新核对。
