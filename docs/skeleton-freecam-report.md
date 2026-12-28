# 骷髅 Freecam（灵魂出窍）本体保护与最大距离分析

- Freecam 版本：`freecam-neoforge-1.3.0+mc1.21.jar`（客户端模组）
- GameTest：**75 个全部通过**
- 构建：`vmdiecore-0.2.0.jar`，395,072 字节，SHA-256 `F8DC78CE0F53D94B77A4A7B6B82A0A5070172C82187DB36A671E46F2912336B6`

---

## 1. 需求与实际行为

骷髅玩家开启 Freecam（灵魂出窍）时，本体：

- **仍然可以被怪物锁定为目标**：没有改动物体的可见性、AI 目标或实体存在状态；怪物的 `setTarget`/攻击仍会指向本体
- **不会受到伤害**：期间取消所有常规/环境/持续/爆炸/虚空伤害，以及绕过无敌标记的伤害（如 `genericKill` 伤害源）
- **不会被击退**：取消近战/攻击击退事件；爆炸击退单独清零（原版爆炸击退在伤害事件之外直接修改速度）
- **`/kill` 指令仍可生效**：通过 `KillCommandMixin` 的 `mp_kill_command` 标记放行，避免管理员指令无法管理本体（`/damage ... generic_kill` 不属于 `/kill`，仍会被拦截）
- **退出 Freecam 立即恢复正常**：客户端上报关闭后保护解除；之后受伤/击退照常生效

## 2. 实现

### 2.1 客户端上报

- 新增 C2S 负载 `Network.FreecamState`（id `vmd:freecam_state`，布尔 `active`）
- `ClientEvents.tick` 在 `FreecamCompat.enforce(mc)` 之后调用 `syncFreecamState(mc)`：
  - 仅当本地玩家是 `SKELETON`、非旁观且 Freecam 处于启用状态时上报 `true`
  - 在开关切换、客户端玩家对象变化（重登/重生/维度切换）时立即上报
  - 启用期间每 20 tick（1 秒）重发一次 `true`，避免服务端因死亡克隆/重生清理后，Freecam 仍开着但本体失去保护
  - 关闭或不再满足条件时上报一次 `false`
  - 退出世界时重置状态
- `FreecamCompat.enforce` 原有的“只有骷髅能保持 Freecam”逻辑不变

### 2.2 服务端保护（`SkeletonFreecam`）

- 静态 `Set<UUID>` 记录受保护玩家（仅服务端内存，不写入存档）；注册在 `MonsterPerspective.initialize`
- 校验：只有 `SKELETON` 种族、存活、非旁观玩家的 `true` 才被接受；非骷髅玩家上报不会获得保护
- 事件处理：
  - `LivingIncomingDamageEvent`（`HIGHEST`）：取消伤害；`/kill` 的 `mp_kill_command` 标记放行
  - `LivingKnockBackEvent`：取消近战/攻击击退
  - `ExplosionKnockbackEvent`：将爆炸击退速度设为 `Vec3.ZERO`
  - `PlayerTickEvent.Post`：种族变更、死亡、旁观等状态失效时移除保护
  - `LivingDeathEvent` / `PlayerEvent.Clone` / `PlayerRespawnEvent` / 登录 / 登出：清理保护；`ServerStoppedEvent`：清空集合
- 调试日志（`latest.log`）：
  - `[freecam] body protection on player=…`
  - `[freecam] body protection off player=… reason=…`（`client-off` / `death` / `clone` / `state-invalidated` / `race-changed` / `logout` 等）
- 未改动怪物 AI 目标逻辑、可见性、实体存在状态，因此“能被锁敌”保持原样；GameTest 中用僵尸 `setTarget` + `doHurtTarget` 验证目标仍指向本体且不造成伤害

### 2.3 边界与副作用

- Freecam 是纯客户端模组，服务端只知道“开/关”，不知道相机位置、Freecam 距离或客户端是否真的装了 Freecam；保护只对已确认的骷髅玩家生效
- 新增网络负载，**客户端与服务端需要同一版 jar**（原协议版本字符串未变，但缺少新负载的一端会影响连接/上报）
- 当前整合包 `config/freecam.json5` 中 `utility.disableOnDamage=true`（“受到伤害时关闭 Freecam”）。本体保护生效后不会再受到伤害，因此**被怪物攻击时 Freecam 不会自动关闭**；需要手动按 Freecam 键退出（或调整该配置）
- `KillCommandMixin` 标记由本模组设置，其他模组直接调用 `kill()`/`hurt` 走 `genericKill` 且无该标记时仍会被拦截
- 只处理伤害与击退事件；实体碰撞推挤、活塞推动、传送等非“击退”位移不在本次范围内
- Freecam 的 Tripod 功能若使 `Freecam.isEnabled()` 为真，同样会上报保护；如果只想主相机生效，需要额外区分 Freecam 内部状态

## 3. 自动化测试

新增：

- `skeletonFreecamBodyBlocksDamageAndKnockback`
  - 骷髅上报 Freecam → 保护开启
  - `genericKill` 伤害与普通 `generic` 伤害均返回 false、生命不变、仍存活
  - `knockback(...)` 后速度不变（击退被取消）
  - 僵尸可 `setTarget` 本体，且 `doHurtTarget` 返回 false、目标保持、本体生命不变
  - 带 `/kill` 标记的 `genericKill` 仍造成死亡，随后保护被清理
- `skeletonFreecamOnlyAppliesToSkeletons`
  - 关闭上报后保护移除
  - 骷髅改种族后 `tick` 使保护失效
  - 非骷髅上报 `true` 不获得保护
  - 未开启 Freecam 的骷髅正常受到伤害

既有 73 个测试保持通过：**All 75 required tests passed**。

## 4. Freecam 是否能配置“灵魂出窍最大距离”

**结论：Freecam 1.3.0 没有最大距离 / 最大范围配置项，也不能通过现有配置限制相机离本体的距离。**

核对依据（安装的 `freecam-neoforge-1.3.0+mc1.21.jar`）：

- `ModConfig$MovementConfig` 只有 `flightMode`、`horizontalSpeed`、`verticalSpeed` 三个字段
- 语言文件中的配置项只有：移动（飞行模式/水平速度/垂直速度）、碰撞（忽略透明方块/可开合方块/自定义列表/忽略全部碰撞/始终检查初始碰撞）、视觉（初始视角/显示玩家/显示手/满亮度/显示水下雾）、功能（受伤关闭/冻结玩家/允许交互/交互模式）、多人（限制模式+黑名单/白名单，按服务器地址启用或禁用 Freecam）、通知、按键
- 当前 `config/freecam.json5` 同样没有任何距离/范围字段
- `FreeCamera` 字节码里的 `distance` / `maxDistance` 是 `moveForwardUntilCollision` / `moveForward` 方法内用于逐步碰撞检测的局部变量名，不是配置或硬性上限；`FlightMode` 只影响移动手感
- 相机是纯客户端实体，移动不受服务端区块加载约束的硬性距离限制；但实际可见范围受**服务端为真实玩家实体加载的区块**限制：相机飞得离本体太远时，周围区块不会加载/渲染（看起来是空的或未加载）
- Freecam 的“多人选项”只能按服务器地址白名单/黑名单整体禁用 Freecam，不能按距离限制

### 如果确实需要限制距离

可选方案：

1. **在本模组客户端侧加限制**：在客户端 tick/Mixin 中读取 Freecam 相机实体位置与本体位置，超过 N 格时自动关闭 Freecam（或把相机位置拉回/阻止继续移动），并新增配置项。这需要决定超限后的行为，以及是否允许 Tripod 相机例外
2. **修改/派生 Freecam 模组**，在相机移动逻辑中加钳制，并向上游提需求
3. 无法在服务端实现“相机距离限制”：服务端收不到相机位置，只知道 Freecam 开关；只能由客户端侧实现

当前未实现距离限制；如果要做，建议方案 1（由本模组统一配置与超限行为）。另外，由于本模组现在会保护骷髅本体，若将 `disableOnDamage` 作为“被打就退出灵魂出窍”的手段，需要注意它不会再被普通伤害触发。

## 5. 尚需实机验证

- 实际客户端 F4 开启/关闭 Freecam 的状态上报与 `[freecam]` 日志
- 怪物 AI 真实锁敌与持续攻击（GameTest 仅用 `setTarget`/`doHurtTarget` 验证）
- 爆炸、风弹等击退与伤害拦截
- `disableOnDamage=true` 下的退出行为（本体不会受伤，因此不会自动退出）
- 多人模式下新网络负载的兼容性（两端同 jar）
