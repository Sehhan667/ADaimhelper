# AD的妙妙模组 — Minecraft Java 26.3 / Fabric 客户端辅助瞄准

> 内部自用，不做公开分发。mod id `suger100mod`。

给手机端（PojavLauncher 之类）玩 Java 版的朋友做的客户端辅助瞄准。思路对标《三角洲行动》手机版那一套：
**准心吸附 + 滑屏阻尼 + 目标预判**，全部在客户端算，不碰服务端。

- Minecraft：`26.3`（Wilderness Bound）
- Fabric Loader：`>= 0.20.1`
- Fabric API：`0.165.2+26.3` 及以上（必需，tick 事件和按键注册用的它）
- Java：`25`（26.3 起游戏本体就是 Java 25）
- 纯客户端 mod，服务器不用装

**开关快捷键：`K`**，**设置界面：`J`**（都能在「选项 → 控制 → 按键绑定 → 杂项」里改）。
按 K 后聊天栏会打一行 `[AimHelper] 辅助瞄准：开/关`，同时把 `enabled` 写回配置文件，下次启动保持。

**装了 ModMenu 的话**，模组列表里「AD的妙妙模组」会有「配置」按钮，打开的就是同一个界面（`J` 打开的那一屏）：
两列 6 行，滑块直接拖动即时生效，点「完成」落盘。没装 ModMenu 也完全能用，只是走 `J` 键那条路。
界面尺寸按屏幕实时算（列宽/行距自适应），手机竖屏和小窗口都不会顶出去。

**默认是常驻的**（`trigger = ALWAYS`）。原因很直白：Minecraft 是「先瞄、再点」，等你按下攻击键，攻击
已经按旧视角发出去了，按键触发在 MC 里等于没用。所以改成只要准心贴近目标就帮，唯一的例外是**正在挖方块时
完全停手**（`skipWhileMining = true`），否则挖矿挖到一半会被旁边的怪拽走。

---

## 一、先看清楚：这东西的边界

- 它是**客户端模组**，只改本机视角，不改服务端判定、不改伤害、不加弹道追踪（那是服务端的事）。
- 官方 EULA 与绝大多数公开服务器（Hypixel、各种生存服/竞技服）把"修改瞄准的客户端"归类为作弊。
  **建议只在单机、局域网、以及和朋友约定好的私人服里用**，公开服用有被封的风险，这个风险得自己认。
- 如果朋友是想"手机操作太难受"，更稳的路径是把参数调弱一点（第四节有推荐值），当辅助轮用。

---

## 二、算法是怎么来的

不是拍脑袋想的，参考了三类公开资料：

1. **吸附类辅助瞄准的工程拆解**
   《"追求平滑！"——针对射击游戏中吸附类/阻尼类辅助瞄准的平滑性优化探索》（GameRes，Minke）
   这篇把吸附拆成 `生效条件 → 生效时间 → 生效区域 → 吸附点 → 分段吸附速度 → 逃逸判定`，
   把阻尼拆成 `判定框 → 胶囊体 → 逃逸`，并明确了两条关键结论，本 mod 直接照做：
   - 吸附速度必须**归一到角速度 + 过渡时间**，否则触发瞬间镜头会"跳"；
   - 吸附强度要跟**目标自身的角速度**挂钩，而不是跟"准心到目标的距离"挂钩；
     玩家主动滑屏经过目标时不该吸附（否则会收获"你往右滑、辅助把你往左扯"）。
2. **学术综述：辅助瞄准技术分类**
   Kostic 等，2026，*Aim Assistance in Video Games: A Review of Techniques for Accessibility and Player Support*
   里面把技术分成 bullet magnetism / sticky target / target gravity / area cursor 几类，
   并强调"目标有效宽度"（Fitts 定律）才是决定手感的关键量——所以本 mod 按**角半径**判定，
   而不是按屏幕像素判定，这样手机屏幕比例、FOV、分辨率都不影响手感一致性。
3. **个性化强度 / 公平性**
   Vicencio-Moreira 等，*The Effectiveness of Dynamic Balancing in a Competitive Game*、
   *Target assistance for subtly balancing competitive play*（CHI）；
   Schneider 等，CHI 2023，*Supporting Aim Assistance Algorithms through a Rapidly Trainable,
   Personalized Model of Players' Spatial and Temporal Aiming Ability*。
   结论是"辅助要刚好补到期望水平、别抹平技术差距"，对应到本 mod 就是**默认强度偏保守**，
   并且带逃逸机制：玩家自己会瞄的时候，辅助自动让路。

---

## 三、四层结构

```
                ┌── 目标筛选（角半径 + 视线遮挡 + 粘性锁定）
每 tick (20Hz) ─┤
                └── 投掷物预判（弓 / 弩 / 三叉戟 提前量）

                  ┌── 阻尼：准心压在目标上 + 正在快速滑屏 → 像素位移 ×0.45
每帧 runTick TAIL ┘── 吸附：角误差 × 平滑增益，按最大角速度钳制后叠加到视角
```

### 1. 目标筛选（每 tick）
- 以眼睛为中心、`maxRange` 为半径搜实体，筛 `LivingEntity`，按配置区分玩家 / 敌对 / 被动；
- 用**角误差减去目标角半径**得到"准心到碰撞盒边缘的角度余量"，小于 `coneDeg` 才算进入吸附框；
- `requireLineOfSight` 默认开，隔墙不锁；
- 已锁定的目标有 1.2° 的粘性优惠，避免两只怪之间来回跳。

### 2. 吸附（每帧）
```
err  = 当前视角 → 吸附点 的角误差（yaw/pitch 分开算，取模长）
gain = 1 - e^(-pullLambda · dt)                    // 指数平滑，帧率无关
step = min(err · gain, pullStrength · dt) · escapeWeight · ramp
```
- `ramp`：刚锁定的 `rampTime` 秒内从 0 线性拉到 1 —— 这条就是"过渡时间"，防跳变；
- `escapeWeight`：玩家自己的滑屏角速度超过 `escapeDegPerSec` 后，在 `escapeBandDegPerSec` 区间内
  线性渐弱到 0（不是一刀切，所以不会"拔瓶塞"）；
- 吸附点默认落在碰撞盒 78% 高度（上胸），不是几何中心——中心会让想打头的玩家一直跟吸附对抗。

### 3. 阻尼（每帧，输入层）
钩在 `MouseHandler#handleAccumulatedMovement` 的 HEAD，把累积的像素位移先缩放再交给原版：
```
factor = 1 - (1 - dampingStrength) · (1 - err/zone) · clamp(滑屏速度 / dampingSpeedGate, 0, 1)
```
- 准心越居中、滑得越快，减速越狠；
- **低速微调完全不干预**（`dampingSpeedGate`），手机上的精细微调不会"发黏"；
- 只改本次位移量，不动玩家的灵敏度设置。

### 4. 预判（每帧，按手持物）
只有手里真的在做投掷动作才算：
- 弓：`v = 蓄力 × 3.0 格/tick`（蓄满 3.0，约 60 格/秒）
- 弩：`3.15`，三叉戟：`2.5`
- 提前量 = 目标速度 × (距离 / v) × `leadFactor`，上限 `leadMaxBlocks` 格

---

## 四、手持物品：什么时候才吸

两个模式，主界面底部左边那个按钮切：

- **生效物品：规则**（默认）— 只有手里拿着白名单里的东西才吸；
- **生效物品：全部** — 不看手持物，什么状态下都吸。

规则模式的白名单 = 13 个内置类别（可在「物品规则 ▸」那一页逐个开关）+ 你手动指派的任意物品。

| 类别 | 判定方式 |
|---|---|
| 空手 | 主手为空 |
| 剑 / 斧 / 镐 / 锹 / 锄 | 原版物品标签 `#minecraft:swords` / `axes` / `pickaxes` / `shovels` / `hoes` |
| 长矛 | `#minecraft:spears`（26.3 新增的武器） |
| 三叉戟 / 弓 / 弩 / 重锤 / 钓竿 | `TridentItem` / `BowItem` / `CrossbowItem` / `MaceItem` / `FishingRodItem` |
| 投掷物 | 雪球、鸡蛋、末影珍珠、喷溅药水 |

> 剑斧镐锹锄在 26.3 已经**数据驱动化**，没有对应的 `SwordItem` 之类的类了，所以只能走标签。
> 好处是模组武器只要打了同样的标签，也会自动被认出来。

**「设手上为生效」**：把主手正拿着的物品 id 加进白名单，方块、食物、胡萝卜钓竿、模组物品都行，
加进去之后拿着它就会吸。按钮上会显示已加的数量，例如「设手上为生效(3)」。
「恢复默认」会把这些手动条目清空。

---

## 五、参数怎么调

配置文件：`.minecraft/config/suger100mod.json`（改完 2 秒内自动热重载，不用重启；手机上用文件管理器改就行）
界面里有 **预设：轻 / 中 / 强** 三档，先选一档再微调单项最省事。默认落在「中」。

| 档位 | 吸附速度 | 锥角 | 贴上速度 | 逃逸阈值 | 阻尼 | 距离 |
|---|---|---|---|---|---|---|
| 轻 | 30 | 3.0° | 6 | 200 | 0.70 | 12 |
| 中（默认） | 100 | 5.0° | 10 | 420 | 0.55 | 18 |
| 强 | 170 | 7.0° | 14 | 780 | 0.45 | 24 |

三个旋钮的方向别搞反：

- **吸附速度**（`pullStrengthDegPerSec`）：视角被拉的最大角速度，**越小越软**；
- **生效锥角**（`coneDeg`）：准心离目标多远就开始吸，**越小越不打扰**；
- **贴上速度**（`pullLambda`）：贴上去的快慢，**越小越奶油**（拉大反而会"啪"一下吸住）。

| 想要的效果 | 改哪个 |
|---|---|
| 更"抓"、更容易贴住 | 预设切「强」，或 `pullStrengthDegPerSec` → 150；`coneDeg` → 6 |
| 更"奶油"、更软 | 预设切「轻」，或 `pullLambda` → 5；`pullStrengthDegPerSec` → 30 |
| 别抢我的手感 | `escapeDegPerSec` → 150（更容易让路）；`dampingStrength` → 0.75 |
| 只在我主动瞄的时候帮 | `trigger` 改 `ON_ATTACK_OR_USE`（弓弩有效、近战无效）；`coneDeg` → 3 |
| 挖矿/搭方块时别吸 | `skipWhileMining: true`（默认） |
| 弓老是射偏 | `leadFactor` 1.0 → 1.2；确认 `leadProjectiles` 为 true |
| 隔墙乱吸 | 保持 `requireLineOfSight: true`；`maxRange` → 12 |
| 打怪不吸 | `targetMonsters: true`；确认怪是 `Enemy`（僵尸/骷髅/苦力怕等都算） |
| 不想吸玩家 | 界面关掉「玩家」（`targetPlayers: false`） |
| 别吸队友 | `ignoreTeamMates: true`（默认），同计分板队伍的人直接跳过；服务器没分队伍时这条件不生效 |
| 完全关掉 | `enabled: false`，或按 K |

界面是三列五行：左列吸附手感、中列目标筛选、右列其他；每个控件悬停 200ms 有说明文字。
窗口小的时列宽和行距会自动压缩（实测 350×215 逻辑像素下三列各 106px、行距 21px 仍不溢出）。

鼠标玩家建议从「轻」起步；手机触屏默认「中」，手指操作比鼠标抖，多给一点才够用。

> `pullLambda` 和 `pullStrengthDegPerSec` 都是按"每秒"归一化的量，手机掉帧时吸附不会变快也不会变慢。
> 如果你是在**电脑上用鼠标**试（键鼠甩枪比手指快得多），先把 `escapeDegPerSec` 提到 `1300`、
> `escapeBandDegPerSec` 提到 `900`，否则正常甩枪就会被判成"玩家在拉枪"而让路。

---

## 六、编译与安装

```bash
# JDK 25（26.3 要求），Gradle 9.8.2 由 wrapper 自带
./gradlew build
# 产物：build/libs/suger100mod-1.1.0.jar
```

安装（本机已装好，路径如下）：
- 实例：`D:\Games\HMCL\.minecraft\versions\26.3`（HMCL 版本隔离实例）
- 已放入：`versions\26.3\mods\suger100mod-1.1.0.jar`，Fabric API 用的是实例里已有的 `fabric-api-0.165.2+26.3.jar`
- 配置文件首次进游戏生成：`versions\26.3\config\suger100mod.json`（旧的 `aimhelper.json` 会自动迁移过去）

装到手机（PojavLauncher 之类）：
1. 手机装 Fabric Loader 对应 `26.3`（新建实例，版本选 26.3，装 Fabric）；
2. 把 `suger100mod-1.1.0.jar` 和对应 26.3 的 `fabric-api` 一起丢进该实例的 `mods/`；
3. 进游戏看日志里有没有 `[suger100mod] 已加载`。

---

## 七、已知限制

- 只处理"视角"，不处理"服务端弹道"：箭矢的实际飞行方向仍由服务端按你开火那一 tick 的视角算，
  所以预判是"提前把视角放到位"，不是"改写子弹"。
- 不处理自动开火，也不做 HUD 高亮。
- 界面只有两页（主设置 + 物品规则），更细的参数（提前量上限、阻尼生效速度门限等）仍然要改 `suger100mod.json`。
- 个别启动器把触控层做成 `Screen`，会让 mod 认为"开着界面"而暂停；如果真遇到，先在日志里看 `[suger100mod]` 有没有打出来。
