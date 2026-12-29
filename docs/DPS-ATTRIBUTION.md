# 无法归属伤害（DPS 归因）

MWITools 的 DPS 面板里，“无法归属伤害”不是单独记录的伤害，而是
**总伤害减去已归到各玩家的伤害后剩下的残差**。这部分伤害已经计入总伤害，
但没有对应的玩家和技能来源。内置修改版 MWITools 26.4.28 对两类已知漏因补了归因：
血刃斩的持续伤害（DoT）和君王剑格挡后的自动反击（parry）。只有证据唯一时才归因，
证据不足的部分仍留在残差里；同帧多个来源无法精确拆分时也不猜。

这些规则用合成战斗消息验证过（S1–S15、G1–G6）；**尚未登录真实游戏战斗验证**。
文末列出未验证的假设和残余风险。

当前内置修改版基于上游 MWITools 26.4.28（2,079,868 B，SHA-256
`360dc8e68672f8cf9a5b771402886e8fc865b94a7fb8d4bff3a03e6c731c7b7a`）。移植核对结论：
上游 26.4.25→26.4.28 的 DoT / parry 归因核心（`scheduledDot*`、`consumeScheduledDotHits`、
`processGuildBattleUpdated`、`processBattleUpdated` 的归因段、`learn*ReflectionState` 与各 reset）
没有语义变化；上游主要新增 damage-credit / party 接线、“增伤归因”设置与 UI（`creditRanking`、
credit 行/过滤、`resetCredit()`），这些功能在内置修改版中完整保留，不改变下面的归因规则。

## 残差怎么算

MWITools 的 SocketHook 从战斗消息中分别累计：

- `teamDamage`：怪物生命值下降的伤害合计；
- 每个玩家的 `damage`：由 `playerDamage` 事件按玩家和 source 累计的伤害。

`withUnattributedDamage()` 计算
`Math.max(0, teamDamage − Σ players.damage)`；结果超过一个很小的 epsilon 时，在玩家列表末尾
补一条 `synthetic: "unattributed-damage"` 的合成行“无法归属伤害”。这条行的 `damage` 就是残差，
不是另一个账本。修复只增加正确的 `playerDamage` 归属，不改变 `teamDamage`，所以归因成功时残差
会自动减少，不会重复扣减。

“无法归属”也不等于 `DamageSources` 的 `unknown`（未识别来源）：前者是没有玩家归属的总量，
后者是一种具体的 source 标签。没有 dispatch `playerDamage` 的怪物掉血都会进入残差。

## 上游 26.4.28 为什么会漏

战斗消息每帧只给出“怪物总掉血”一个 `tickDmg`，协议没有逐事件金额。归因代码只能按时间、
技能记录、玩家状态等线索推断这一帧的伤害属于谁。上游实现里有两类稳定可复现的漏因；
26.4.25→26.4.28 没有改动这两类归因核心，因此下面的漏因在 26.4.28 中仍然存在。

### 血刃斩持续伤害

血刃斩 `/abilities/maim` 的 DoT 有 3 个 tick，间隔 3 秒（3s / 6s / 9s）；每 tick 约为初始伤害
的 1/3，多次施放刷新持续时间而不叠加。MWITools 的规则是
`{direct: true, dotDuration: 9000, dotInterval: 3000}`。上游的问题包括：

- `scheduledDotCandidate` 只接受**迟到 0–500ms** 的 tick；早到或晚到超过 500ms 都不匹配。
- `scheduledDot` 只在 `attributedKey === null && reflectors.length === 0 &&
  monsterActors.length === 0` 时计算；DoT tick 与怪物出手同帧时直接落入 orphan。
- `bindDotTargets` 只在“直伤这一帧被归到该技能”时才执行；多人同帧出招、`castPlayer` 不唯一、
  直伤被 active-dot fallback 归成 `dot:`、直伤 miss 等情况都会让 target 永远绑不上。
- active-dot fallback 要求“全队只有一个带 dot 的玩家”且没有未消费的 target tick；5 人队或
  公会试炼中多个 maim 玩家时必漏。`hasPendingTargetSchedule` 只要有未消费 tick 就为 true，
  而 maim 刷新不叠加，旧 tick 未消费时还会长期阻塞 fallback。
- 公会试炼路径 `processGuildBattleUpdated` 没有 scheduledDot/timeline，只有
  `uniqueDotCandidate` fallback；两个以上 DoT 来源时被判为歧义。
- 同帧已经有普攻、主动技能或反射被归因时，整个 `tickDmg` 归给那个来源（过归因），
  协议没有逐事件金额可拆。

### 君王剑格挡反击

`parry` 是 `combatDetails.combatStats.parry` 这个属性；君王剑 `/items/regal_sword`（含
`_refined`）提供格挡几率。一次 incoming attack 会随机选一名 `parry > 0` 的队员判定；
成功则这次攻击对全队免伤，格挡者立即自动攻击施法者一次。多个格挡者不叠加，反击使用普通
自动攻击的伤害和命中；格挡也能保护被攻击的队友。

上游的 `REFLECTION_TYPES` 只有 `physical_thorns`、`elemental_thorns` 和 `retaliation`，
没有读取 `parry` 属性，也没有 parry 分支。格挡成功时，怪物出手帧满足
`monsterActors >= 1`、没有 reflector、没有 counter actor，`attributedKey` 为 null，于是
`tickDmg` 落到 `Diagnostics.recordOrphan(tickDmg)`，成为残差。

## 当前的归因规则

### 血刃斩 DoT

- **对称时间窗**：`DOT_MATCH_TOLERANCE_MS = 1500`，匹配使用
  `Math.abs(lateness) <= 1500`。tick 间隔是 3 秒，±1.5 秒不会碰到相邻 tick；客户端收到的
  时间可能因网络和事件循环早到或晚到，因此不再只接受迟到 0–500ms。
- **cast 时间 loose tick**：新增 `looseDotTickCandidate(timeline, ts)`。没有 target 绑定
  时，用 `landedAt`（已绑定）或 `startedAt`（未绑定）作为基准，按
  `base + n × dotInterval` 推出各个 tick，取唯一最近的候选；两个候选一样近（距离差小于
  1ms）就视为歧义，不归因。匹配后用 `looseConsumed` 标记，避免 target/loose 两条路径重复
  消费同一个 tick。它不依赖直伤 target 绑定。
- **放宽 scheduledDot 的调用条件**：只要 `attributedKey === null`、
  `reflectors.length === 0`，就先尝试 scheduledDot，即使同帧有怪物出手。只有
  `scheduledDot.groups.length === 0 && monsterActors.length === 0` 时才走旧的 activeDot /
  唯一玩家 fallback。反射和直接动作的优先级不变。
- **公会试炼补 timeline**：新增 `guildDotCasts`，在施放时 `activateDot(...)` 记录 cast，
  直伤归属后执行 `recordDotAttribution(guildDotCasts, ...)`；tick 时先用
  `scheduledDotDamage(guildDotCasts, guildMonsterHits, ts)` 分组 dispatch，再用原有的
  `uniqueDotCandidate` fallback。`guildDotCasts`、`playerParryChance`、`guildParryChance`
  会在所有重置战斗状态的路径中一起清空。

命中后发出的 source 是 `dot:/abilities/maim`，中文标签为“持续伤害（血刃斩）”。
target 匹配仍然保留；loose 匹配只是 target 绑不上或时间稍有抖动时的保守补充。

### 君王剑格挡反击

- **读取 parry 属性**：`learnPlayerReflectionState`（普通队伍）和
  `learnGuildReflectionState`（公会）在读取其他反射属性时一并读取 `stats.parry`，存入
  `playerParryChance` / `guildParryChance`。字段为 `undefined` 视为未知。
- **候选必须唯一且可确认**：`soleParryCandidate(keys)` / `soleGuildParryCandidate(keys)`
  的候选集合是**全队**（普通队伍用 `keyToName` 与当前帧 keys 的并集，公会队伍用
  `guildSlotNames` 与当前帧并集）。只要 `parryChance > 0`，或武器 Hrid 包含
  `regal_sword`，就视为 `canParry`。其他队员若既没有 parry 数值也没有武器信息，则记为
  unknown；**存在任一 unknown，或 `canParry` 候选多于 1 人时，返回 null，不归因**。
  只有恰好 1 个候选、其余人都已知不能 parry 时才返回该队员。
- **触发条件**：在直接动作、反射和 scheduledDot 都没能归因后，若
  `attributedKey === null`、无 reflector、scheduledDot 没有 group、没有
  `scheduledDot.ambiguous`、`monsterActors.length > 0`，并且这一帧没有任何玩家损失 HP
  （`!lostHP`），才考虑 parry。全队格挡成功时不应有人掉血；若有人掉血，宁可记为残差，
  也不把混入的伤害判成格挡反击。
- **写入归属**：命中后 dispatch `playerDamage`，`source: "parry"`，`amount: tickDmg`，
  `name` 为该候选队员；普通战斗还会设置 `killAttributionKey`。`DamageSources.labels.parry`
  为“君王剑·格挡反击” / “Regal Sword Parry”，图标使用君王剑。

候选集合必须是全队而不是 `hitPlayers`：`hitPlayers` 指“这次攻击命中的玩家”，而格挡者
可以是替队友挡下攻击的人；格挡成功时全队免伤，HP 也不会下降。用全队候选加上 unknown
guard，才能做到“只有唯一可能者才归因”。

### 同帧的优先级

当前顺序如下（只列出与归因有关的路径）：

1. 有唯一直接动作或反射时，`attributedKey` 已确定，保持原有归属。
2. `attributedKey === null && reflectors.length === 0` 时，先尝试 scheduledDot：
   target 匹配，再 loose 匹配；有 group 就按 `dot:<abilityHrid>` dispatch，未匹配金额仍是 orphan。
3. 没有 scheduled group 且没有怪物出手时，才走 activeDot 唯一候选或唯一玩家 fallback。
4. 多个 reflectors 时按原有逻辑均分。
5. 其余帧若 `monsterActors.length > 0`、`!lostHP` 且 scheduledDot 不 ambiguous，则尝试
   唯一 parry 候选；否则记为 orphan。

**maim DoT 与 parry 同帧时**：协议只给一个总 `tickDmg`。scheduledDot 有证据时会优先，
整笔归给 DoT；若同帧还夹着 parry 反击伤害，那部分会算进 DoT（过归因，不是 orphan）。
若 DoT 候选本身 ambiguous，则 guard 阻止改归 parry，整笔仍是 orphan。当前没有按
“初始伤害 / 3”的期望 tick 拆分，因为该拆分依赖的取整、刷新和混帧行为尚未验证。

## 分项与总 DPS 的口径

`ViewData.teamBreakdown(players, teamDamage, elapsed)` 按每个玩家 `breakdown` 的 `source`
汇总为 `teamSources`：

- `dot:/abilities/maim` → 中文“持续伤害（血刃斩）”，由
  `DamageSources.label("dot:/abilities/maim")` 动态生成；
- `parry` → 中文“君王剑·格挡反击”；
- `unattributed-damage` 合成行 → `source: "unattributed"`，仍显示为“无法归属伤害”。

每个 team source 的 `ps = value / elapsed`，`pct = value / teamDamage × 100`。当前战斗和
历史战斗使用同一个 `teamBreakdown`；旧历史中的 `legacy` 记录保持原样，不会因为新 source
而需要迁移。总 DPS 仍是 `teamDamage / elapsed`，技能分项之和加上无法归属伤害应覆盖总伤害；
修复不会新增另一套 `teamDamage`，所以不会双计。

MWITools 的 DPS 主模式同时显示**总 DPS / 总伤害 / 用时**和按 source 汇总的**技能分项 DPS**，
也保留玩家排行。技能分项按伤害降序、可滚动，当前战斗和历史战斗都能查看；HPS、承伤、命中率
和走势图不显示这组信息。

## 边界与保守行为

- 两个 maim 的 tick 时间完全相同、又都没有 target 绑定时，loose 候选距离相同，判为
  ambiguous，保持 orphan，不做均分。
- 同帧如果已经有 counterActor、反射或主动技能被归因，整笔 `tickDmg` 仍归给那个来源
  （可能过归因）；协议没有逐事件金额，当前无法拆分，这是保留的老行为。
- maim DoT 与 parry 同帧时，scheduledDot 命中则整笔归 dot；scheduledDot ambiguous 时整笔
  仍是 orphan。当前不实现按期望 tick 拆分。
- parry 需要“恰好一个可确认候选、没有 unknown、没有玩家掉血、没有歧义 DoT”；任何一项
  不满足都不归因。
- parry 候选集合依赖当前帧能看到全队信息。如果 `battle_updated` 的 pMap 不是完整队伍，
  “未知”的队友可能没有被看见，存在把某个实际可格挡的队员漏掉的风险，需要真实消息验证。
- 未登录真实游戏战斗验证时，不能断言 parry 一定不增加 `attackAttemptCounter`，也不能确认
  各次 tick 的实际到达时间。如果真实游戏会增加 `atkCounter`，现有 counterActor 分支会先
  把它归为 auto/unknown，本 parry 分支不会触发；这不会误归成 parry，但会缺少“格挡反击”
  分项。

## 合成测试摘要

测试用的 harness 从 MWITools 源码中抽出**真正的** `SocketHook` IIFE 以及
`DamageSources`、`TakenSources`，stub `ClassSystem`、`Settings`、`Diagnostics`，再用
合成的 `new_battle` / `battle_updated` / `new_guild_battle` / `guild_battle_updated` 消息
驱动归因；时间由 `testSetNow` 精确控制，监听 `damage` 与 `playerDamage` 后统计总伤害、
每个玩家和 source。它不是另写一套算法，也不是真实战斗的替代品。harness 只用于分析，
不随 APK 发布。

下表对比上游 26.4.28 与当前内置修改版（26.4.25→26.4.28 归因核心无变化，结论与 26.4.25 一致）。
`orphan` 表示未产生 `playerDamage`、金额进入残差；
`dot` 表示归给 `dot:/abilities/maim`；`parry` 表示归给 `parry`。

| 编号 | 场景 | 上游 26.4.28 | 内置修改版 |
|---|---|---|---|
| S1 | solo maim 正常 tick | 4000 全归 | 不变 |
| S2 | tick 晚到 +600ms | orphan 1000 | dot 1000（A） |
| S3 | tick 与怪物出手同帧 | orphan 1000 | dot 1000 |
| S4 | parry，唯一候选 | orphan 500 | parry 500（A） |
| S5 | parry，两个候选 | orphan 500 | orphan 500（不误归） |
| S6 | parry，另一玩家 parry 未知 | orphan 500 | orphan 500 |
| S7 | 怪物命中（玩家掉 HP）+ stray 伤害 | orphan 500 | orphan 500（lostHP guard） |
| S8 | 普通 auto | auto 500 | auto 500（不变） |
| S9 | 两个 maim 同帧同 tick | orphan 8000 | orphan 8000（不拆） |
| S10 | 两个 maim 错开 200ms | 8000 全归 | 不变 |
| S11 | B 的 cast 因碰撞没绑 target；A 已绑 | orphan 7000 | orphan 6000 + B 的 tick 1000 归 dot（loose） |
| S12 | 晚到 600ms + 怪物出手 | orphan 1000 | dot 1000 |
| S13 | 两人中只 B parry > 0 | orphan 500 | parry 500（B） |
| S14 | parry 值未知但武器是君王剑 | orphan 500 | parry 500（A） |
| S15 | 两个歧义 dot 候选 + 像 parry 的帧 | orphan 8000 | orphan 8000（ambiguous guard） |
| G1 | guild solo maim | 4000 全归 | 不变 |
| G2 | guild 两个 maim 错开 | orphan 2000（tick 全漏） | 8000 全归（dot） |
| G3 | guild parry | orphan 500 | parry 500 |
| G4 | guild tick + 怪物出手 | orphan 1000 | dot 1000 |
| G5 | guild 两个 parry 候选 | orphan | orphan |
| G6 | guild 其它玩家 parry 未知 | orphan | orphan |

## 如何复现

合成测试不需要登录游戏：

1. 取当前 `app/src/main/assets/scripts/mwitools.user.js`，在 Node 中抽出真正的
   `SocketHook` IIFE 与 `DamageSources`/`TakenSources`，为 `ClassSystem`、`Settings`、
   `Diagnostics` 提供最小 stub。
2. 通过 stub 提供完整的 pMap/mMap（每帧含全队），构造上表的 `new_battle`、
   `battle_updated`、`new_guild_battle`、`guild_battle_updated` 消息；用
   `testSetNow` 固定时间，让消息时间精确落在或偏离 tick 的到期时间。
3. 监听 `damage`（累计 `teamDamage`）与 `playerDamage`（按玩家/`source` 累计），对比
   orphan 与上述断言。S1–S15 跑普通队伍路径，G1–G6 跑公会路径。
4. 对上游 26.4.28 和当前内置修改版各跑一遍，结果应与上表一致。harness 和分析期间的
   临时脚本不在仓库或 APK 中。

真实战斗目前**没有登录验证**。在允许登录的环境中，可在战斗后查看
`MWI.diagnostics()`（orphan / orphanDmg）与
`MWI.getDisplayedSegment().teamSources` 是否出现 `parry` 或
`dot:/abilities/maim`，并观察无法归属伤害是否减小。需要原始 `battle_updated` 时，可用
MWITools 自带的 Capture：`MWI.captureStart()` 开始、战斗结束后
`MWI.captureDownload()` 下载，再把捕获的消息喂给上面的 harness 复现。

## 未验证假设与残余风险

1. **pMap 完整性**：测试假设 `battle_updated` 每帧包含全队；真实消息若只给部分更新，
   parry 全队候选集会不完整。当前代码另外 union 了 `keyToName` / `guildSlotNames`，但无法
   覆盖到既不在当前帧、也没有名字的队友，unknown guard 也可能看不到他们。
2. **parry 属性是否可得**：`combatDetails.combatStats.parry` 只在带完整 unit 的消息里；
   若 `new_battle` 不含其他队员的 stats，且武器也未知，他们会被视为 unknown，导致保守不归因。
3. **parry 是否增加 attackAttemptCounter**：这是按“立即反击、不消耗时间”推断的，尚无真机
   验证。若实际会 +1，现有 counterActor 分支会先归成 auto/unknown，不会误归成 parry，
   但分项会缺失。
4. **parry 成功是否一定没有玩家掉 HP**：按 wiki 的全队免伤推断。若同帧混入独立伤害，
   `lostHP` 会让这次 parry 不归因（保守漏归）。
5. **同帧不可拆分**：maim DoT 与 parry 同帧时优先把整笔归给 dot（过归因）；dot 歧义时
   整笔 orphan。没有实现基于“初始伤害 / 3”的期望 tick 拆分。
6. **±1500ms 是启发式**：取 3 秒 tick 间隔的一半，基于客户端收包时钟；真实服务端时间基准与
   网络抖动没有采样验证。只有唯一候选才归因，歧义保持 orphan。
7. **`damageSplatCounter` 对 parry 的行为未知**：没有使用 `hitPlayers` 的
   damageCounter；只用 HP 是否下降（`lostHP`）作为玩家掉血判据。
8. **机制来源**：parry 的随机队友判定、全队免伤、DoT 刷新不叠加等来自 Milky Way Idle
   Wiki、游戏文本和客户端 `main.js` 字段；游戏客户端 JS 不含服务端战斗实现，无法直接核对
   服务端代码。
9. **尚未登录真实游戏战斗验证**：以上全部结论来自合成消息；pMap 完整性、parry 的实际字段
   与触发行为、真实 tick 抖动都需要在真实账号战斗中确认。
10. **未登录首页看不到 MWITools 的角色作用域 UI**：未登录首页没有 `.GamePage_*` DOM，
    `#mwitools-procurement-host` 不挂载（采购助手等属于 character-scope feature），因此在
    真实页面只确认了 MWITools 全局对象存在、旧 fixed DPS 按钮已移除；DPS 便签卡、技能分项、
    购物车与归因显示都只在 jsdom / 合成 DOM 的 harness 中验证。
