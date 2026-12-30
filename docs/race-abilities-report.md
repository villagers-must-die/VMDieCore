# 血族蝙蝠形态 / 僵尸死亡狂热 实现报告

- 依据：`VMDieCore_种族能力实现指导.md`
- 基线：`68944ac`；构建：`vmdiecore-0.2.0.jar`
- 后续更新：`5addb5a`（死亡狂热不可解除）、飞行策略调整（Vesperis 直接飞行，飞行时自动进入蝙蝠形态）、蝙蝠形态碰撞箱/受击镜头调整、无伤变身视觉过渡（见 [bat-transition-visual-fix.md](bat-transition-visual-fix.md)）
- GameTest：**77 个全部通过**（Freecam 保护见 [skeleton-freecam-report.md](skeleton-freecam-report.md)）

---

## 1. 血族（Vesperis）飞行与蝙蝠形态（VesperisFlight / VesperisBatForm）

### 当前策略

- **Vesperis 直接拥有创造式飞行能力**：不需要先进入蝙蝠形态。`VesperisFlight.ensure` 在登录、重生、维度切换、换种族、Clone 以及每个服务端 tick 维护：
  - Vesperis 且非创造/旁观：若 `mayfly == false` → 设为 `true`，并写入 `mp_vesperis_flight_granted=true`
  - 离开 Vesperis 种族：仅当本种族授予过飞行且当前非创造/旁观时 → `mayfly=false`、`flying=false` 并清除标记；创造/旁观/其他模组的飞行不受影响
  - 创造/旁观状态：释放本种族的飞行所有权标记，不修改其飞行能力
- **飞行时自动进入蝙蝠形态**：服务端 tick 检测到 `Race == VESPERIS`、存活、非旁观、非乘客、`abilities.flying == true` 且未处于蝙蝠形态 → `VesperisBatForm.enter`（按比例转换血量、上限 6、广播 Sync、显示提示）；已在蝙蝠形态时不变（不重复转换）
- **退出逻辑不变**：Shift + 落地（非乘客/旁观）→ `exit`：恢复玩家模型与最大生命值（按比例回血），清除形态状态；当前飞行停止（`flying=false` 并同步能力），但保留 Vesperis 的飞行能力（可再次双击跳跃起飞 → 再次变蝙蝠）
- 种族变更、死亡、退服、登录/维度恢复沿用原有规则（见下方）

### 状态与数据

玩家持久数据（`mp_` 前缀）：

| 键 | 类型 | 含义 |
|---|---|---|
| `mp_vesperis_bat_form` | boolean | 当前是否处于蝙蝠形态 |
| `mp_vesperis_flight_granted` | boolean | 当前飞行是否由 Vesperis 种族授予（离开种族时据此撤销） |

旧键 `mp_vampire_bat_*`、`mp_vesperis_bat_granted`、`mp_vesperis_bat_old_mayfly`、`mp_vesperis_bat_old_flying` 在登录时迁移/清理（旧 bat granted 会转为新的种族飞行标记）。

最大生命值修改器：`MonsterPerspective.id("vesperis_bat_health")`，`ADD_MULTIPLIED_TOTAL`，数值按当前（不含本修改器的）最大生命值动态计算，使最终上限为 **6**；每 tick 校验最终上限，如其他模组修改了最大生命值会在不改变当前生命值比例的前提下重新贴合 6。

### 进入流程（`VesperisBatForm.enter`，仅服务端，由飞行状态触发）

1. 校验：`Race == VESPERIS`、存活、非旁观、非乘客、未睡眠、未处于蝙蝠形态
2. 记录当前生命比例
3. 写入 `mp_vesperis_bat_form`、刷新碰撞箱为普通蝙蝠尺寸（0.5×0.9、眼高 0.45）、添加 `vesperis_bat_health` 修改器（上限 → 6）
4. 当前生命按比例转换：`newMax * oldHealth / oldMax`（例：10/20 → 3/6）
5. 不改动飞行状态（保持 `flying=true`，玩家继续以蝙蝠形态飞行）
6. 广播 `Network.Sync`（携带 bat 标记）并显示行动栏提示

### 退出流程（`VesperisBatForm.exit`）

1. 记录当前生命比例
2. 移除 `vesperis_bat_health` 修改器（恢复原有最大生命值，如 20）
3. 清除形态状态键并刷新碰撞箱回种族默认尺寸，按比例恢复当前生命（例：3/6 → 10/20）
4. 若当前 `flying == true`：设为 `false` 并调用 `ServerPlayer.onUpdateAbilities()`（保留 Vesperis 的 `mayfly`；避免玩家模型刚恢复就因仍在飞行而立刻再次变蝙蝠）
5. 广播 `Sync` 并显示恢复提示

### 退出触发

- **Shift + 落地**：服务端 `PlayerTickEvent.Post` 中检测 `isShiftKeyDown() && onGround()`（非乘客/旁观），满足即退出（空中按 Shift 不退出）
- 种族变更为非血族：`RaceEvents.choose` 在换种族前调用 `VesperisBatForm.onRaceChange` → `exit`；随后 `VesperisFlight.ensure` 按所有权撤销种族授予的飞行
- 死亡：`PlayerEvent.Clone`（死亡）跳过蝙蝠形态与 `mp_vesperis_flight_granted` 瞬态键并清除修改器，重生后回到普通形态与 20 上限；重生事件再调用 `VesperisFlight.ensure`
- 退出服务器：`PlayerLoggedOutEvent` 中退出形态（若存档在退出前已写入 bat 状态，登录时 `restoreOnLogin` 会重新应用上限，保证一致）
- 崩溃/重启后登录：`login` 中 `restoreOnLogin` 重新添加修改器、把生命裁剪到新上限；`VesperisFlight.ensure` 维护飞行能力并同步
- 维度切换 / 末地传送门重生：同实体维度切换在 `PlayerChangedDimensionEvent` 中重新应用；末地传送门（非死亡 Clone）会复制状态并在 `Clone` 中 `restoreOnLogin`；两种路径都会调用 `VesperisFlight.ensure`
- `/monster race ... reset`：先退出形态再重置为僵尸，并调用 `VesperisFlight.ensure` 撤销种族飞行

### 碰撞箱与受击镜头

- **碰撞箱**：`PlayerMixin.getDefaultDimensions` 在 `Race == VESPERIS`、处于蝙蝠形态且非睡眠姿势时返回与 vanilla `BAT` 相同的 `0.5×0.9`、眼高 `0.45`（`EntityType.BAT` 的定义）；进入/退出/登录恢复/清空瞬态时立即调用 `refreshDimensions()`，客户端在 `Network.Sync` 接收及状态变化时也刷新碰撞箱；退出后恢复种族默认碰撞箱
- **受击视角摇晃**：新增客户端 Mixin `GameRendererMixin`，在 `GameRenderer.bobHurt` 头部取消执行——当本机相机实体是存活的蝙蝠形态玩家时，不再施加伤害倾斜（damage tilt）造成的视角摇晃，包括刚转化为蝙蝠前后受击的情况；死亡镜头倾斜仍保留，`hurtTime` 未被清零，因此其他玩家看到的蝙蝠代理受击闪红不变
- **无伤变身视觉过渡**：原版 `LocalPlayer.hurtTo` 会把服务端生命值缩放包误判为受伤（写入 `hurtTime`/`invulnerableTime`），同时 `Gui.displayHealth` 缓存旧上限导致 7 颗多余空心槽与 HUD 闪烁。当前由 `ClientState` 识别本地玩家 bat 边沿并维护短暂过渡窗口；`LocalPlayerMixin` 在窗口内静默应用生命值（真实伤害仍通过 `ClientboundDamageEventPacket` 触发受击反馈）；属性与生命值同步完成后由 `GuiHealthAccessor` 一次性重置 HUD 缓存；`ClientEvents` 在窗口内抑制代理 `hurtTime`。详见 [bat-transition-visual-fix.md](bat-transition-visual-fix.md)
- 其他视觉：`ClientState` 的 bat 镜像同步同时刷新碰撞箱，第一人称手臂与装备渲染规则不变

### 客户端

- **不再有客户端双击检测与 `BatFormRequest` 包**（已移除）；Vesperis 的 `mayfly` 由服务端授予并同步后，原版 `LocalPlayer` 双击跳跃即可起飞
- `Network.Sync` 的 `bat` 字段用于全客户端同步；`ClientState` 将状态镜像到客户端玩家实体的 `mp_vesperis_bat_form`，并同步刷新碰撞箱
- 渲染：`RenderPlayerEvent.Pre` 中最先判断蝙蝠形态，用客户端 `Bat` 代理实体渲染（`Map<UUID,Bat>` 独立缓存，不加入世界、不运行 AI；同步位置、旋转、tickCount、无敌/着火/地面状态、速度，启动 `flyAnimationState`），并使用原版 Bat 模型/贴图；保留玩家名字标签
- 第一人称：`RenderArmEvent` 在蝙蝠形态下取消
- 原血族“裸装隐形”在 `EntityMixin` 中排除蝙蝠形态（避免蝙蝠模型被误隐藏）
- 代理缓存随 `ClientState.clear`（退出世界）清理；`mp_preview` 预览不受蝙蝠形态影响
- 蝙蝠形态不渲染装备；手持物品的第一人称渲染未额外取消（仅按指导取消手臂）

### 已自动验证的测试

- `vesperisFlightEntersBatFormAndRestoresHealth`：Vesperis 直接获得飞行；飞行自动进入蝙蝠形态、10/20→3/6、已在蝙蝠形态不重复转换；退出 1/6→10/3、6→20 上限恢复、保留飞行能力且停止当前飞行；非 Vesperis 飞行不变身也不能变身
- `vesperisBatFormExitsOnRaceChange`：切换种族退出蝙蝠形态、恢复上限并撤销种族授予的飞行
- `vesperisBatFormHitboxMatchesBat`：飞行变身后碰撞箱为 0.5×0.9、眼高 0.45；Shift 落地退出后恢复 0.6×1.8 玩家碰撞箱
- `vesperisBatTransitionDoesNotSimulateDamage`：进入/退出蝙蝠形态均不设置服务端 `hurtTime`/`invulnerableTime`，并保持 10/20→3/6→10/20 的比例
- `vesperisFlightRespectsCreativeFlight`：创造模式飞行不被种族认领，离开种族后保留创造飞行
- `vesperisBatFormShiftLandingExits`：空中 Shift 不退出，落地 Shift 退出，保留飞行能力并停止当前飞行
- `vesperisBatFormClearsOnDeathClone`：死亡克隆不保留形态与 6 上限
- `vesperisBatFormRestoresOnLogin`：模拟重连后恢复 6 上限（保留已保存的 3 点生命），`VesperisFlight.ensure` 恢复飞行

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
- `src/main/java/org/dishanhai/vmdiecore/monster/VesperisFlight.java`
- `src/main/java/org/dishanhai/vmdiecore/monster/VesperisBatForm.java`
- `src/main/java/org/dishanhai/vmdiecore/monster/ZombieFrenzy.java`
- `src/main/java/org/dishanhai/vmdiecore/monster/mixin/KillCommandMixin.java`
- `src/main/java/org/dishanhai/vmdiecore/monster/mixin/GameRendererMixin.java`
- `src/main/java/org/dishanhai/vmdiecore/monster/mixin/LocalPlayerMixin.java`
- `src/main/java/org/dishanhai/vmdiecore/monster/mixin/GuiHealthAccessor.java`
- `docs/race-abilities-report.md`（本报告）
- `docs/bat-transition-visual-fix.md`

修改：
- `monster/RaceEvents.java`：login/logout/clone/respawn/dimension/choose/tick 接入飞行与蝙蝠形态；死亡克隆跳过瞬态键；重置/换种族处理
- `monster/Network.java`：`Sync` 增加 `bat` 字段（`BatFormRequest` 已随新策略移除）
- `monster/MonsterPerspective.java`：注册 `ZombieFrenzy` 事件监听（旧的 `vesperisBatDoubleTapTicks` 配置已随新策略移除）
- `monster/Commands.java`：`/monster race ... reset` 先退出蝙蝠形态
- `monster/TechEvents.java`：`LivingDeathEvent` 已被取消时不再执行复活/诅咒逻辑
- `monster/mixin/EntityMixin.java`：蝙蝠形态下不套用血族裸装隐形
- `monster/mixin/PlayerMixin.java`：蝙蝠形态碰撞箱 0.5×0.9、眼高 0.45（与普通蝙蝠一致）
- `src/main/resources/monsterperspective.mixins.json`：登记 `KillCommandMixin` 与客户端 `GameRendererMixin`
- `monster/client/ClientEvents.java`：Bat 代理渲染、第一人称手臂取消、缓存清理（旧的跳跃键双击检测已移除）
- `monster/client/ClientState.java`：同步并镜像蝙蝠形态状态，同时刷新客户端碰撞箱
- `src/main/resources/assets/vmd/lang/{zh_cn,en_us}.json`：形态/狂热提示文本
- `src/gameTest/.../MonsterGameTests.java`：新增蝙蝠飞行、碰撞箱、视觉过渡、狂热、Freecam 等测试并更新旧测试
- `src/gameTest/.../ClientSmokeChecks.java`：客户端启动冒烟检查中强制加载 `LocalPlayer` 并检查 `GuiHealthAccessor` 注入

---

## 4. 构建与测试结果

- `gradlew runGameTestServer`：**All 77 required tests passed**
- `gradlew runClient -PclientSmokeTest`：**通过**（标题界面自动退出；`LocalPlayer` Mixin 目标与 `GuiHealthAccessor` 检查通过）
- `gradlew build`：成功（见最终 jar 哈希）

未自动化、需实际客户端验证：
- Vesperis 在原版飞行按键（默认双击空格）下起飞、飞行时自动变蝙蝠、Shift 落地退出；创造/旁观/其他模组飞行兼容
- 蝙蝠形态受击时本机镜头不再摇晃（`GameRendererMixin`），其他玩家仍能看到蝙蝠代理的受击闪红；死亡镜头倾斜保留
- 无伤变身视觉过渡（`LocalPlayerMixin` + `GuiHealthAccessor`）：进入/退出无模型红闪、HUD 闪烁、7 颗多余空心槽；真实受伤反馈保留。客户端启动冒烟已通过，实际视觉表现仍待实机确认
- 蝙蝠形态 0.5×0.9 碰撞箱与 0.45 眼高：飞行/落地/狭窄空间/怪物索敌的实际表现与退出后恢复玩家碰撞箱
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
- **蝙蝠形态跨会话策略**：正常退出服务器时退出形态；若存档在退出前已写入状态（崩溃/强杀），下次登录会恢复到蝙蝠形态并重新应用 6 上限（飞行能力由 VesperisFlight.ensure 维护）
- **末地传送门**：非死亡 Clone 保留蝙蝠/狂热状态；非死亡重生的 `PlayerRespawnEvent` 也不再清空狂热，计时/死亡结算才清理
- **属性兼容**：蝙蝠形态每次 tick 校正最终上限为 6；其他模组若在形态期间动态调整最大生命值，会以 6 为准并裁剪当前生命
- **飞行所有权**：Vesperis 直接授予 `mayfly`；仅当由本种族授予（`mp_vesperis_flight_granted`）且当前非创造/旁观时，离开种族才撤销飞行；创造/旁观/外部模组飞行不认领、不撤销
- **网络兼容**：`Sync` 包新增 `bat` 字段，客户端/服务端需同时更新（同一 jar）；`BatFormRequest` 与跳跃键双击配置已移除
- **蝙蝠碰撞箱**：形态期间碰撞箱为 0.5×0.9、眼高 0.45（与 vanilla `BAT` 一致）；退出/恢复正常形态后回到种族默认碰撞箱。若在高度不足的空间退出，按原版碰撞/姿势规则处理
- **受击/变身镜头与 HUD**：`GameRendererMixin` 仅在存活且处于蝙蝠形态时取消本机 `bobHurt`；`LocalPlayerMixin` 只在变身过渡窗口静默应用健康值，`GuiHealthAccessor` 只重置一次 HUD 缓存。客户端启动冒烟已通过，但真实客户端中的红闪/HUD 视觉效果与真实受伤场景仍需实机验证
