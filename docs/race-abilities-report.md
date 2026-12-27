# 血族蝙蝠形态 / 僵尸死亡狂热 实现报告

- 依据：`VMDieCore_种族能力实现指导.md`
- 基线：`68944ac`；构建：`vmdiecore-0.2.0.jar`
- GameTest：**71 个全部通过**（新增 9 个相关测试）

---

## 1. 血族蝙蝠形态（VesperisBatForm）

### 状态与数据

玩家持久数据（`mp_` 前缀）：

| 键 | 类型 | 含义 |
|---|---|---|
| `mp_vesperis_bat_form` | boolean | 当前是否处于蝙蝠形态 |
| `mp_vesperis_bat_granted` | boolean | 本次形态是否由本能力授予了飞行权限 |
| `mp_vesperis_bat_old_mayfly` | boolean | 变身前的 `mayfly` |
| `mp_vesperis_bat_old_flying` | boolean | 变身前的 `flying` |

最大生命值修改器：`MonsterPerspective.id("vesperis_bat_health")`，`ADD_MULTIPLIED_TOTAL`，数值按当前（不含本修改器的）最大生命值动态计算，使最终上限为 **6**；每 tick 校验最终上限，如其他模组修改了最大生命值会在不改变当前生命值比例的前提下重新贴合 6。

### 进入流程（`VesperisBatForm.enter`，仅服务端）

1. 校验：`Race == VESPERIS`、存活、非旁观、非乘客、未睡眠、未处于蝙蝠形态
2. 记录当前生命比例与原有飞行权限（`mayfly` / `flying`）
3. 写入状态键、添加 `vesperis_bat_health` 修改器（上限 → 6）
4. 当前生命按比例转换：`newMax * oldHealth / oldMax`（例：10/20 → 3/6）
5. `mayfly = true`，调用 `ServerPlayer.onUpdateAbilities()` 同步能力包
6. 广播 `Network.Sync`（携带 bat 标记）并显示行动栏提示

### 退出流程（`VesperisBatForm.exit`）

1. 记录当前生命比例
2. 移除 `vesperis_bat_health` 修改器（恢复原有最大生命值，如 20）
3. 清除形态状态键，按比例恢复当前生命（例：3/6 → 10/20）
4. 仅当 `granted == true`（原本没有飞行权限）且当前不是创造/旁观时，恢复 `mayfly = oldMayfly`、`flying = oldFlying`；否则不触碰外部授予的飞行权限
5. 同步能力包与 `Sync`

### 退出触发

- **Shift + 落地**：服务端 `PlayerTickEvent.Post` 中检测 `isShiftKeyDown() && onGround()`（非乘客/旁观），满足即退出（空中按 Shift 不退出）
- 种族变更为非血族：`RaceEvents.choose` 在换种族前调用 `VesperisBatForm.onRaceChange` → `exit`
- 死亡：`PlayerEvent.Clone`（死亡）跳过所有蝙蝠瞬态键并清除修改器，重生后回到普通形态与 20 上限
- 退出服务器：`PlayerLoggedOutEvent` 中退出形态（若存档在退出前已写入 bat 状态，登录时 `restoreOnLogin` 会重新应用上限/飞行，保证一致）
- 崩溃/重启后登录：`login` 中 `restoreOnLogin` 重新添加修改器、把生命裁剪到新上限、恢复 `mayfly` 并同步
- 维度切换 / 末地传送门重生：同实体维度切换在 `PlayerChangedDimensionEvent` 中重新应用；末地传送门（非死亡 Clone）会复制状态并在 `Clone` 中 `restoreOnLogin`
- `/monster race ... reset`：先退出形态再重置为僵尸

### 客户端（双击与渲染）

- 双击检测：`ClientEvents.tick` 中检测本地玩家的 `mc.options.keyJump.consumeClick()`（使用玩家实际跳跃键，不硬编码空格），两次按下的间隔 ≤ 配置 `vesperisBatDoubleTapTicks`（默认 6 tick，范围 2–20）且当前是血族、非蝙蝠形态、存活、非旁观、无界面打开时，发送 `Network.BatFormRequest`；不消耗普通跳跃/创造飞行所需的按键状态（原版飞行使用 `input.jumping` 状态）
- 服务器收到请求再次完整校验（`VesperisBatForm.canEnter`），形态只能由服务端改变
- `Network.Sync` 新增 `bat` 字段用于全客户端同步；`ClientState` 将状态镜像到客户端玩家实体的 `mp_vesperis_bat_form`
- 渲染：`RenderPlayerEvent.Pre` 中最先判断蝙蝠形态，用客户端 `Bat` 代理实体渲染（`Map<UUID,Bat>` 独立缓存，不加入世界、不运行 AI；同步位置、旋转、tickCount、无敌/着火/地面状态、速度，启动 `flyAnimationState`），并使用原版 Bat 模型/贴图；保留玩家名字标签
- 第一人称：`RenderArmEvent` 在蝙蝠形态下取消
- 原血族“裸装隐形”在 `EntityMixin` 中排除蝙蝠形态（避免蝙蝠模型被误隐藏）
- 代理缓存随 `ClientState.clear`（退出世界）清理；`mp_preview` 预览不受蝙蝠形态影响
- 蝙蝠形态不渲染装备；手持物品的第一人称渲染未额外取消（仅按指导取消手臂）

### 已自动验证的测试

- `vesperisBatFormScalesHealthAndFlight`：10/20→3/6、退出 1/6→10/3、6→20 上限恢复、授予飞行及撤销、原有飞行权限保留、非血族不能变身
- `vesperisBatFormShiftLandingExits`：空中 Shift 不退出，落地 Shift 退出
- `vesperisBatFormExitsOnRaceChange`：切换种族退出并恢复上限
- `vesperisBatFormClearsOnDeathClone`：死亡克隆不保留形态与 6 上限
- `vesperisBatFormRestoresOnLogin`：模拟重连（移除修改器）后恢复 6 上限与飞行，保留已保存的 3 点生命

---

## 2. 僵尸死亡狂热（ZombieFrenzy）

### 状态键

| 键 | 类型 | 含义 |
|---|---|---|
| `mp_zombie_frenzy_active` | boolean | 是否处于狂热计时 |
| `mp_zombie_frenzy_until` | long | 结束时间（**主世界游戏时间**，跨维度/重登统一时钟） |
| `mp_zombie_frenzy_bypass` | boolean | 内部最终死亡结算标记 |
| `mp_kill_command` | boolean | 由 `KillCommandMixin` 在 `/kill` 执行期间设置，结束后清除 |

### 事件时序（1.21.1 已核对源码）

- 致死流程：`LivingEntity.hurt`（`CommonHooks.onEntityIncomingDamage` → `LivingDamageEvent.Pre/Post`）→ `health ≤ 0` → 图腾检查 → `Player.die` / `ServerPlayer.die` 中 `CommonHooks.onLivingDeath`（`LivingDeathEvent` 可取消；取消后 `die` 立即返回，不设 `dead`、不掉落、不发死亡消息）
- `ZombieFrenzy` 以 `EventPriority.HIGHEST` 监听 `LivingDeathEvent`：
  - 仅对 `ServerPlayer`；排除旁观者
  - **bypass 优先**：若 `mp_zombie_frenzy_bypass` / `mp_cure_death` / `mp_kill_command` 任一为真 → 不拦截，仅清理计时状态，事件继续进入 `TechEvents.kill` 与 `Integration.tryRevive`
  - 首次归零（僵尸且未激活）：写入 `active`、`until = 主世界 gameTime + 100`，取消事件，恢复 `health = 1`，清火，`invulnerableTime ≥ 20`，显示“死亡狂热”提示
  - 已激活且再次收到致死事件（例如换了种族）：继续取消，保持原计时
- 濒死期间保护：`LivingIncomingDamageEvent` 取消（除 bypass 标记外，包括普通/环境/持续/虚空伤害）；治疗/回血不会减少或解除保护，也不会取消狂热（触发即锁定，直到计时结束）
- 计时结束（`tick` 中 `now >= until`）：`finish()` 清除 active/until → 设置 `mp_zombie_frenzy_bypass` → `player.kill()`（原版 `LivingEntity.kill()` = `hurt(genericKill, MAX)`，会再次触发 `LivingDeathEvent`）→ `finally` 清除 bypass
- 最终死亡事件中 `ZombieFrenzy` 因 bypass 不拦截；`TechEvents.kill` 正常执行（此前已加 `if (e.isCanceled()) return;` 防御性检查），`Integration.tryRevive` 的肉傀儡复活逻辑照常运行。首次归零事件已取消，因此**不会**提前消耗肉傀儡
- **狂热触发后无法解除**：计时期间被治疗/回血（含自然恢复、和平难度恢复、药水、其他模组治疗）、换种族、维度切换、非死亡重生事件、退出重登都不会取消狂热，计时到期一定会通过 `player.kill()` 触发此次死亡（即使已恢复到满血）；只有 bypass 致死事件（`/kill`、金苹果治愈）或最终死亡结算才清理状态。最终死亡时被肉傀儡复活（本身会取消死亡并回满）后状态清理；计时状态在退出/重登后保留，按主世界游戏时间判断，超时后登录第一 tick 即结算（`PlayerTickEvent.Post`）
- 调试日志：狂热开始/最终死亡/bypass 均以 `[frenzy]` 前缀写入 `latest.log`（如 `[frenzy] start player=… until=…`、`[frenzy] final death player=… health=…`、`[frenzy] final death resolved … revived=…`）
- 死亡/重生克隆：`PlayerEvent.Clone`（死亡）跳过所有狂热瞬态键并清理；`PlayerRespawnEvent` 不再清空已激活的狂热（避免末地传送门等非死亡重生清掉计时）
- 换种族不能逃避：`active` 期间致死事件仍被拦截、tick 仍继续计时，最终死亡不检查当前种族

### 指令击杀与内部 `kill()` 的区分依据（已核对源码）

- 1.21.1 的 `/kill` 命令（`KillCommand.kill`）对每个目标调用 `entity.kill()`；`LivingEntity.kill()` = `this.hurt(this.damageSources().genericKill(), Float.MAX_VALUE)`；工程内部金苹果治愈流程（`RaceEvents.finish`）同样是 `p.kill()`。因此**仅凭 `DamageTypes.GENERIC_KILL` 无法区分** `/kill` 与内部 `p.kill()`
- 实现：
  - `KillCommandMixin`（`monsterperspective.mixins.json`）在 `KillCommand.kill` 的 HEAD 给目标 `ServerPlayer` 写入 `mp_kill_command=true`，RETURN 清除
  - 保留 `mp_cure_death` 语义（金苹果治愈流程）
  - `ZombieFrenzy.isBypassed` 同时检查 `mp_zombie_frenzy_bypass`（内部最终结算）、`mp_cure_death`、`mp_kill_command`
  - 狂热期间 `LivingIncomingDamageEvent` 对带 bypass 标记的伤害放行，因此 `/kill` 在狂热期间也能立即生效
- 其他来源的 `genericKill`（例如别的模组直接调用 `kill()`）不会设置 `mp_kill_command`，在狂热激活时会被保护拦截；未激活时会触发狂热（不视为“指令击杀”）

### 已自动验证的测试

- `zombieFrenzyDelaysDeath`：首次致死→1 HP 且未死亡；后续伤害被阻止；治疗到满血不取消狂热且继续阻止伤害；非死亡重生事件不取消；计时到期即使满血也触发真实死亡
- `zombieFrenzyCommandKillBypasses`：通过反射调用真实 `KillCommand.kill`（经过 Mixin 标记）→ 立即死亡、狂热清除
- `zombieFrenzyCureDeathBypasses`：`mp_cure_death` 流程（内部 `kill()`）→ 立即死亡、不拦截
- `zombieFrenzyFleshGolemOnlyAtFinalDeath`：首次归零不消耗肉傀儡；把截止时间改为已过期并 tick → 最终死亡事件中肉傀儡才被消耗，玩家满血在傀儡位置复活
- 既有 `fleshGolemResurrectsOwner` 已更新为“首次归零进入狂热、计时结束后才复活”，仍然通过

---

## 3. 修改文件清单

新增：
- `src/main/java/org/dishanhai/vmdiecore/monster/VesperisBatForm.java`
- `src/main/java/org/dishanhai/vmdiecore/monster/ZombieFrenzy.java`
- `src/main/java/org/dishanhai/vmdiecore/monster/mixin/KillCommandMixin.java`
- `docs/race-abilities-report.md`（本报告）

修改：
- `monster/RaceEvents.java`：login/logout/clone/respawn/dimension/choose/tick 接入蝙蝠形态；死亡克隆跳过瞬态键；重置/换种族处理
- `monster/Network.java`：`Sync` 增加 `bat` 字段；新增 `BatFormRequest`（服务器校验）
- `monster/MonsterPerspective.java`：新增配置 `vesperisBatDoubleTapTicks`（默认 6，2–20）；注册 `ZombieFrenzy` 事件监听
- `monster/Commands.java`：`/monster race ... reset` 先退出蝙蝠形态
- `monster/TechEvents.java`：`LivingDeathEvent` 已被取消时不再执行复活/诅咒逻辑
- `monster/mixin/EntityMixin.java`：蝙蝠形态下不套用血族裸装隐形
- `src/main/resources/monsterperspective.mixins.json`：登记 `KillCommandMixin`
- `monster/client/ClientEvents.java`：跳跃键双击检测、Bat 代理渲染、第一人称手臂取消、缓存清理
- `monster/client/ClientState.java`：同步并镜像蝙蝠形态状态
- `src/main/resources/assets/vmd/lang/{zh_cn,en_us}.json`：形态/狂热提示文本
- `src/gameTest/.../MonsterGameTests.java`：9 个新测试 + 更新 `fleshGolemResurrectsOwner`

---

## 4. 构建与测试结果

- `gradlew runGameTestServer`：**All 71 required tests passed**
- `gradlew build`：成功（见最终 jar 哈希）

未自动化、需实际客户端验证：
- 双击跳跃的手感与按键重绑定（跳跃键改键后仍生效）/ 创造飞行按键状态未受影响
- 其他玩家视角的蝙蝠模型、动画、名字标签；第一人称无手臂
- Shift 空中/落地边界的实机体验（半砖、楼梯、水面、载具等）
- 多人模式同步、调试模式下形态/狂热的网络同步表现
- 服务端重启/重登时狂热计时与最终死亡的延迟结算
- 与其他模组的最大生命值/飞行/复活/伤害事件冲突（代码层已做保护与清理，但未在真实整合包中逐一实测）

## 5. 尚存风险与行为决定

- **最终死亡伤害源**：计时结束用 `player.kill()`（`genericKill`），死亡消息为通用击杀信息，不恢复原始伤害类型；如需要保留原始死因文字可后续把伤害类型/来源 UUID 持久化并在结算时重建 `DamageSource`
- **图腾**：拥有不死图腾的僵尸在首次致死时由原版图腾先触发（不进入狂热）；如希望图腾也无法规避，可改为在伤害结算前拦截
- **治疗不解除狂热**：触发后状态锁定，即使自然恢复/和平难度恢复/药水/其他模组治疗到满血，5 秒到期仍会通过 `player.kill()` 触发死亡；目前只有 bypass 死亡（`/kill`、金苹果治愈）或最终死亡/肉傀儡复活结算会清理状态
- **`/kill` 标记**：通过 `KillCommand.kill` 的 Mixin 实现；其他模组直接调用 `kill()`/`hurt(genericKill)` 不会设置标记，因此不会被当作指令击杀
- **蝙蝠形态与装备**：蝙蝠形态不渲染人形装备；第一人称仅取消 `RenderArmEvent`，手持物品渲染未额外隐藏（按需再调整）
- **蝙蝠形态跨会话策略**：正常退出服务器时退出形态；若存档在退出前已写入状态（崩溃/强杀），下次登录会恢复到蝙蝠形态并重新应用 6 上限与飞行（保持一致而非丢失）
- **末地传送门**：非死亡 Clone 保留蝙蝠/狂热状态；非死亡重生的 `PlayerRespawnEvent` 也不再清空狂热，计时/死亡结算才清理
- **属性兼容**：蝙蝠形态每次 tick 校正最终上限为 6；其他模组若在形态期间动态调整最大生命值，会以 6 为准并裁剪当前生命
- **客户端输入**：双击通过消耗跳跃键 click 队列检测；若其他模组也消耗跳跃键 click 可能产生竞争；原版跳跃/飞行使用按键按下状态，不受影响
- **网络兼容**：`Sync` 包新增字段与 `BatFormRequest`，客户端/服务端需同时更新（同一 jar）
