# Photino（光微子）× Phi Eagine × ESF 路线图

状态：**设计与取证，未启动迁移**。目标 Minecraft 1.20.1 / Forge 47.4.0 / Java 17。保留项目命名 **Phi Eagine**，内部短名 `phi`。计划窗口 12–24 个月，不是上线承诺。先让两套创作工具和运行库可交付，再在 GERC 内建设 ESF，最后才替换 EF。每阶段可单独停止，当前主线仍可发版。沿用用户 `photino.md` 中“离线核心优先、MC 实例可选”的设计，不把评估中的功能、工期或宣传数字当验收结果。

## 0. 下次从哪一步开始

只执行 P0，除非另行授权。先建 **本地实验目录**，不直接改主模组依赖，不推送公开仓。记录上游 commit、JDK、Gradle、分发包和许可证摘要；把下表具体版本重查一次。提交 `docs/upstream-lock.md`、`docs/dependency-ledger.md`、一张 UI 对照图、一个能打开/保存的最小图和一份导入差异报告。未通过 P0 时，不宣称支持 V3 工程、ES 资产或全套 LDLib2。后续每个任务注明前置、输出、复现输入、验收、回滚和下一步；未通过的写成阻塞项，不在下一阶段假设已经完成。

## 1. 源码调查与取舍

本文的 SHA 为读取时的短标识，不是发布版本认定；下列是上游原始资料，链接随分支可能变化，后续固化完整 SHA。

|上游 / 快照|实际证据|对方案的影响|
|---|---|---|
|[EntityStudio](https://github.com/Low-Drag-MC/EntityStudio/tree/21352679a581) `master`，21.0.0.5.alpha|`gradle.properties`、`build.gradle`、`src/main/resources/META-INF/neoforge.mods.toml`：1.21.1 NeoForge、工具链 21；LDLib2 ≥2.2.53、Photon ≥2.2.15，KilaGraph、MineBox3D required，后两者在构建中用 jarJar。源码含 AnimationBlueprint、ControlRig、SkinnedGeometry、SkinnedMeshDrawer。|未见官方 1.20.1 Forge 分支。不能把 Photon 下限理解为只支持 V3，也不能假设 V3 与 ES 的 V2 调用二进制兼容。蒙皮类存在不证明 Nachoneko 可原样读取。|
|[Photon](https://github.com/Low-Drag-MC/Photon/tree/a72a01a4a77c) `1.21`，属性标 3.0.0|Java 21、LDLib2 2.2.54.a；KilaGraph required 且嵌入，MineBox3D optional。`client/vfx/graph/VFXGraph.java` 直接使用 KilaGraph 的 ShaderNode、ShaderStage 和 MC Component；另有 VFXGraphModel、VFXCompiler、ShaderGraph。|有 1.20.1 旧线，不用旧编辑器作为 V3 底座。先分离节点语义、诊断文本和 GPU 后端；分支存在不代表正式发布。|
|[LDLib2](https://github.com/Low-Drag-MC/LDLib2/tree/c8e1f65a2a21) `1.21`|ModularUI、UIElement、UIXmlProject、GraphView，Taffy 布局、LSS、XML、数据绑定、RPC；UI 类直接引入 MC。未看到对应 1.20.1 分支。|类似前端组件与样式系统，不是浏览器 DOM。桌面不启动 MC，不直接载入这些 UI 类。|
|[LDLib-MultiLoader](https://github.com/Low-Drag-MC/LDLib-MultiLoader/tree/35549ae023df) `1.20.1`|有 ModularUI、SceneWidget、GraphProcessor、XmlUtils，包名 `com.lowdragmc.lowdraglib`，与 LDLib2 不同。该分支 LICENSE 为 GPLv3。|先作为独立依赖试用，不能认定提供 LDLib2 的 LSS、Taffy、序列化和节点 ABI；不能直接复制到 LGPL 项目后改许可证。|
|[EntityStudioExamples](https://github.com/Low-Drag-MC/EntityStudioExamples/tree/ee6723bbb062)|README 当前列 10 个示例，包括 sports car、cinderfall、chess、shop、band、gravity、colossus 等；示例有开发资产挂载、PrefabIdsGameTest 等。|视频的八个 one-shot 与仓库样例数分开记。API 未给示例仓明确许可证；只观察行为，写自己的测试场景，不搬运素材。|

**许可闸门**：保留 Low-Drag-MC、KilaBash 与各文件原作者署名，保留上游历史、LICENSE、NOTICE、GPL 配套文本、来源路径、改动日期、替换/重建方法及对应源码。ES 的 [NOTICE](https://github.com/Low-Drag-MC/EntityStudio/blob/21352679a581/NOTICE) 仍提 Photon 2 非商业附加条款，而 Photon 上述 V3 快照 LICENSE 是 LGPLv3；旧 Photon 1.20.1 又是 GPL。按实际引入的文件和依赖版本分别登记，冲突未厘清前不发布混合包。独立核查 KilaGraph、MineBox3D、Taffy、字体、图标、原生二进制和示例素材。代码许可不自动授权贴图、音乐、模型、动作或品牌。若不可再分发，只提供适配接口和用户本地导入。不要把 MC 客户端、资产、账号或授权数据塞入发行物。此处是工程发布门槛，不是法律结论。

## 2. 仓库和安装边界

**决策：一个源码工作区，两个可独立启动的产品，不按依赖数开仓。** 先以多模块维护，保留各自上游基线、原作者署名、完整 SHA、补丁和许可证。工程集成、源码移植、Jar-in-Jar（JiJ）是三个不同决定。只有模块需要独立发版给第三方、持续跟踪不兼容上游或必须隔离构建时再拆仓。分仓本身不解决授权或 ABI 问题。

1. **公共内核**只含工程格式、资源 ID、图类型、命令、诊断、迁移和时间轴。桌面壳、离线渲染、UITest 开发工具、Forge 分别接入；不从内核引用 MC、窗口或客户端类型。P0 同一张图分别在 CLI、独立 Photino 和 Phi 内保存，比较规范化图、引用与诊断。
2. **Photino** 提供 VFX 编辑器、编译器、运行时和 API，不能引用 Phi。**Phi Eagine** 在同一窗口直接挂载该编辑器，可打开、修改、保存独立光微子工程；实体只存资源 ID、版本和参数覆盖。跨窗口修改检测文件版本，冲突另存，不静默覆盖；遇到未知节点保留原始字段、禁用对应编译。验收：Phi 改发射率后独立端重开不丢连线，反向也成立，导出不依赖编辑器。
3. **Positron** 默认是内部游戏 UI 模块，不是第三个必装模组。先用旧 LDLib 外置适配做属性面板、列表、9 切片、连线、中文输入、键盘焦点、缩放 HUD 与服务端交互校验。缺样式或布局就补所需功能；二代序列化、同步或节点缺口大时移植 LDLib2 必要部分，重写 Java 21 / NeoForge 平台耦合，列出支持表。桌面只共享设计与交互规范，不移植整套游戏 UI。
4. **GERC 内部 ESF**（需求中的 EFS 同义，下文统一 ESF）：建议包 `com.dsp2.genshinerc.common.combat.esf`、`client.render.entity.player.esf`。Phi 提供 EF 风格网格、蒙皮、动作与查询能力，ESF 定义战斗规则，Photino 消费表现事件。P7 验收前不撤 EF。

```
作者：Photino Studio ─┐                         ┌─ 纯离线预览 / C++ 渲染器
      Phi Studio ────┼─ 命令与图内核 ─ 编译器 ─┼─ 选用：独立 Forge 预览实例
      CLI / UITest ──┘                         └─ 导出工程对应的运行资源包
玩家：GERC（含 ESF）→ Phi runtime → Photino runtime → 最小公共能力
                    └→ 游戏 UI 适配 → LDLib 或 Positron（二选一）
```

目标安装体验先做到 GERC + Phi + Photino，若 UI 或其他模块须外置，如实列出；再评估只装 GERC + Phi。JiJ 仅减少手装数量，不减少代码、许可、初始化或 GPU 成本。Photino 必须能被其他模组独立依赖。公共模块只能有一个提供方，避免两个包各带同一套单例。专服仅加载注册、协议、玩法数据、事件和校验，不能碰窗口、客户端着色器、桌面壳或 UITest 开发运行器。

## 3. 一条语义链，三种预览

**优先 Java 17 无游戏核心 + 可替换视图**。保留 Java 节点约束、类型检查、版本迁移和编译规则；建立 `platform` 边界替换 NeoForge 注册/事件、数据组件与 1.20.1 NBT、网络、资源重载、映射、渲染状态和线程调用。先列 Java 21 语法/API、NeoForge、MC、LDLib2、KilaGraph、MineBox3D 的导入表，再决定移植或重写；不是全局替换包名。Java 17 core CI 不带 MC classpath，避免静态初始化牵入游戏。

- **A 无 GPU/无 MC**：CLI 能验证图、编译受支持节点、检查引用、输出统计、差异和迁移报告；无窗口机器也能制作。核心用资源键而非 Minecraft 实例，对未知节点保留原字段且拒绝静默导出。
- **B 独立桌面**：先用本机 C++ 工具链做小型视口进程，选择 CMake + SDL/GLFW 之一 + OpenGL，离线 WebView 本地前端或 Qt 原生视图做停靠壳；用 1 个 viewport、200/2000 节点压测再定选型，不同时维护两套。桌面使用本地命名管道/stdio 与 Java 核心通信，只传命令和资源句柄，不逐帧传像素 JSON。能力探测 compute/SSBO、工作组与显存；无 compute 时有界 CPU 参考模式，明确哪些图不能预览。固定步长、随机种子、暂停、单帧、时间定位、统计与抓帧。代理地形/碰撞体有醒目标识。
- **C 可选 MC 实例**：用户选择自己的合法 1.20.1 Forge 配置，独立 gameDir、测试存档和模组白名单；显式启动/停止，不劫持正在玩的实例。仅本机握手并校验会话、协议、资源哈希。预览方在主线程重载，渲染线程上传；失败保留旧版本。必要时窗口可独立游玩。真实方块模型、资源包、光影、模组生物以此为准。关闭引擎只关闭它自己启动并持有的预览进程。离线保存和导出不要求开游戏。

### 3.1 资产约定（拟议，非上游原生格式）

|对象|最低字段及约束|
|---|---|
|源工程|`formatVersion, projectId, units, axes, fps, dependencies, graphs, assets, editor`；布局、注释、分组、折叠和编辑历史不进入运行包。稳定 UUID，重命名不破坏引用。|
|节点与连线|`id, typeId, typeVersion, inputs, parameters, space, domain, ports`；边按节点 ID + 稳定端口 ID。类型、默认值、单位、色域、执行阶段和可用后端可查询。显式 Feedback 才允许跨帧环。|
|运行包|`manifest, target, runtimeRange, featureFlags, digest, resources, dependencies, budgets`；客户端 `assets/<ns>/photino/`、`assets/<ns>/phi/`，服务端 `data/<ns>/phi/`。允许资源包/数据包或附属模组提供；不执行来自资源包的任意 Java、原生代码或 shell。|
|骨架与动作|骨名、父链、逆绑定、单位、轴向、关节角色、权重、分区、挂点和曲线；动作事件 ID、时间、层、遮罩、循环、Root 消费方。显式区分视觉与命中。|

**导出流程**：读取指定版本 → 校验尺寸、数值、循环、引用和目录边界 → 迁移副本 → 类型化中间表示 → 稳定排序、常量折叠、不可达裁剪 → 根据 profile 生成图指令/受限 shader 变体与调试映射 → 临时目录回读和哈希比对 → 原子发布。限制压缩展开体积、递归、纹理、粒子和每帧工作量。签名未知或高版本只读，不覆盖原件。上游导入器逐节点标 `exact / approximated / unsupported`，报告误差和降级，缺必须节点必须停止。不同机器编译产物可不同，比较规范化 IR 与语义输出，不比较驱动二进制。

### 3.2 极简可用节点手册模板

每个节点只写一页：**用途，端口/单位，阶段与空间，默认值和范围，最小例，开销，失败回退**。以下是第一批语义，不声称等同于上游节点名。

|系统|最小节点链与用途|验收|
|---|---|---|
|Photino|Event 触发 → Burst 定数生成 → Init 初值与种子 → Acceleration 力 → Integrate 积分 → ColorOverLife 颜色 → Billboard 绘制|固定种子帧 0/15/60 比较活粒数、位置、颜色和纹理采样；同一事件只生成一次。|
|环境交互|BlockSample 读局部体素 → Collision 反弹 → SpawnChild 碰撞派生；MeshSample 面积采样、UV 和重心坐标|坡面、半砖、移动实体、区块卸载；禁止 GPU 每帧同步回读全场。|
|Phi|Prefab 实例 → StateMachine 条件 → Clip 采样 → Mask 分骨 → Additive 增量 → IK 接触 → Socket 挂点 → Notify 事件|两名同模玩家动作互不影响；换装、打断、循环、重载无串姿态。|
|ESF|Input 采集 → AbilityCheck 校验 → ComboWindow 接续 → HitSweep 扫掠 → ElementProbe 元素采样 → VfxEvent 表现|只由服务端结算；延迟重放不重复扣血，画质变化不改变命中。|

## 4. 可持续开发顺序

|阶段 / 计划月|交付与依赖|放行证据；失败处理|
|---|---|---|
|P0 / 1|版本锁、许可证矩阵、节点清单、LDLib UI 验证、UITest 移植清单（Gradle、注册、输入、计时与抓帧）、KilaGraph 与 MineBox3D 依赖切片；冻结现有 EF 对照场景|一个粒子图及一个骨架能读出字段与缺口。未确认许可的模块隔离，只用自制样例。|
|P1 / 2–3|无 MC Java 17 核心，工程 schema、验证、撤销、CLI、UITest 场景注册与报告、节点 MD 生成、导入报告|从空工程创建上表 Burst 图；保存→重开→编译 IR 一致，坏边/未知节点能定位，撤销可恢复。|
|P2 / 4–6|Photino 最薄纵切：桌面图画布、独立视口、Forge 加载器、纹理与透明队列、MC 预览桥、UITest 桌面与 Forge 首个场景|同一自制火花能在 A/B/C 走通，用户关游戏仍可编辑；无 GPU 走参考模式。先做这一条，不先追百万粒子。|
|P3 / 7–9|GPU 模块栈与连线、Shader Graph、参数公开、逐帧调试、Timeline、拖拽、粒子表；地形和实体采样|CPU 小样本与 GPU 计数/范围对照，开启光影验证深度、阴影与透明；不支持的节点显式禁用。|
|P4 / 9–12|Phi 编辑器与运行时，Prefab 组合/覆盖、编辑态运行隔离、模型导入、动画蓝图、Control Rig、重定向、IK、相机、Sequence|UITest 跨编辑器回读和握点场景通过；Nachoneko 静止、跑、挥击、眨眼、冻结、主副手与双人追踪通过。退出播放还原编辑态，运行改动须显式应用。|
|P5 / 12–16|Phi 调度、移动、技能图、寻路、感知、Java API、脚本节点、物理与载具分批；Photino 扩展实验|完成下方 8 个自制场景。物理/复杂流体可延后，不能阻断骨架与战斗必需能力。|
|P6 / 16–20|GERC 内 ESF 影子模式：只观察输入和结果，不写伤害；制作首个原创武器动作集，接元素、刀光和网络|单武器可切后端，旧存档可读，服务端只出现一次权威结算。失败切回 EF，不改变存档 ID。|
|P7 / 20–24|逐武器/怪物迁移，移除无调用依赖，清资源，JiJ 发行验证，重做游戏 UI，公开示例和文档|双后端对照表签收、无 EF 安装包独立启动、专服回归、升级/回滚通过才移除 EF。若未达到，延长双轨期。|

### 4.1 Photino 深水区

- GPU 数据分 spawn/update/output，结构化缓冲、活跃表、空闲表、间接绘制、容量上限、显式屏障；编译器输出绑定表与着色器错误到节点 ID。图热替换前创建新资源，帧末再回收旧资源。按 CPU 提交、GPU 模拟、绘制、透明过绘、显存分别计时。
- 水/沙先做稀疏体素邻域和守恒检查；波浪先高度场；烟火先低分辨率速度场；鱼群和虫群用空间分桶；球体用宽相位和固定子步；破碎用预切片与实例复用。先做小地形单元，再接区块缓存。GPU 视觉模拟不能作为服务器伤害来源。
- 自制样例先做剪影、色阶、节奏，再用现有 [刀光工作流](gerc_slash_vfx_workflow.md) 的轨迹、贴图、发光和衰减经验。文字、概念图、视频只生成可编辑草图；Unity/Unreal 只读用户有权使用的导出数据，建立属性映射和缺失报告，不复制引擎专有 shader。AI 迭代先给差异与预览，不静默覆盖。
- 光影：无光影、Oculus/Iris 兼容路径分别记录不透明、深度、透明、云、发光、后处理和阴影阶段。每个效果指定唯一 bloom/色调映射所有者；禁止重复叠加。阴影不画相机手臂和屏幕辉光，实体仍应投影。深度不可用时降级软粒子，保留方块遮挡。不要用禁深度解决云遮挡。

### 4.2 Phi 系统拆解与八个独立验收场景

- Prefab 支持稳定子对象 ID、继承覆盖、循环检测与撤销。组件区分作者态、运行态、服务端权威态及客户端表现。图从描述注册 Java 节点，编译期生成端口检查与文档；脚本限受信开发构建，资源图不直接执行用户代码。Java API 先暴露资源解析、实例生成/销毁、参数、事件、挂点查询、动画层和调试快照。
- 动画顺序：状态机基础动作 → 骨骼遮罩与交叉淡化 → 局部增量 → 重定向 → 目标空间末端约束 → 物理次级运动 → 挂点和蒙皮。指定增量属于源还是目标空间，不重复施加。双骨 IK 先测膝肘极向、不可达距离与脚底锁定，再做 FBIK 的迭代预算、关节限制与骨盆补偿。布娃娃记录切换速度并求起身匹配；布料先挂点与简单碰撞。物理全关时不影响战斗。
- Mover 先处理权威位移、台阶、坡面、受阻和根运动唯一消费；载具分座位、驾驶、乘客与下车点。大地图寻路先分区门户、后局部避障；感知按距离/视野/遮挡分频更新。相机、镜头碰撞、过场与输入锁都必须有取消和断线恢复。材质使用共享图后端，不能另做一套互不兼容的 Shader Graph。

|编号|只验证一个主要风险|通过条件|
|---|---|---|
|01|可复用训练木偶|嵌套 Prefab、覆盖与重载不丢引用，编辑播放退出复原。|
|02|少女跑跳与眨眼|原比例、边界不裂、刚体不变形；镜头和世界模型分离。|
|03|斜坡双手持杖|脚底锁定、主手挂点、副手 IK；不可达时平稳退让。|
|04|火花与湿地|固定种子、地形碰撞、半砖、透明/云/阴影、资源热重载。|
|05|自制小车与乘员|上车、转向、下车、跨区块与掉线恢复。|
|06|巡逻与追踪|感知丢失、远距离路径、障碍重算、区块卸载无阻塞。|
|07|三段技与元素|连按、过早、过晚、打断、冻结与恢复，不重复命中或播特效。|
|08|双人过场压力场|进入视距、换维、死亡、重连、跳过镜头、多人异步动作及视角恢复。|

## 5. UITest 1.20.1、教程和前端从第一天一起做

**决策：Photino 和 Phi 只维护一套面向 Minecraft 1.20.1 / Forge 47.4.0 / Java 17 的 UITest 开发工具，不再建设 MCP 服务或双套工具协议。** AI 从本地命令行选择、编写和重跑场景，查看真实界面与断言结果。普通 CLI 仍负责无界面的工程校验和构建，不把直接改文件当作界面验收。此决策不影响其他软件的自动化方式。

**参考上游，不假定现成兼容。** Kila 的 [LDLib2 UITest](https://github.com/Low-Drag-MC/LDLib2/tree/c8e1f65a2a21/src/main/java/com/lowdragmc/lowdraglib2/uitest) 已有 `UIScenario`、`ScenarioBuilder`、`TestContext`、元素查询、输入、录制和多人支持。[Gradle 入口](https://github.com/Low-Drag-MC/LDLib2/blob/c8e1f65a2a21/gradle/ldlib2-uitest.gradle) 以 `-PldTest` 跑批、`-PldTestLive` 常驻接受 HTTP 场景请求、`-PldRecord` 录制，三种模式互斥。这是上游用法，不是本仓已可用命令。移植参考 [Photon 资源创建场景](https://github.com/Low-Drag-MC/Photon/blob/a72a01a4a77c/src/main/java/com/lowdragmc/photon/uitest/AssetBrowserCreateScenario.java) 与 [ES 武器场景](https://github.com/Low-Drag-MC/EntityStudio/blob/21352679a581/src/main/java/com/lowdragmc/entitystudio/client/uitest/BladeWeaponScenario.java)。

### 5.1 一套场景，两种执行环境

- **共享开发模块 `uitest`**：内置于工作区，不新增玩家前置。场景按 `photino:`、`phi:` 注册，声明参数、标签、所需环境、是否需要世界、种子、超时和清理步骤。按控件稳定 ID、节点 ID、端口与元素树查询，驱动实际点击、拖拽、输入、快捷键，再等待布局完成、指定帧或服务端确认。缺少目标、重名或超时明确报错，不靠固定睡眠和屏幕绝对坐标。
- **离线桌面**：实现桌面控件查询和事件适配器，不加载 MC。独立 Photino 和 Phi 内嵌的特效面板复用相同场景；图编译和资源状态可作断言，不能绕过被测操作直接写入预期结果。
- **Forge 开发客户端**：重接 ForgeGradle 启动、客户端注册、窗口与输入、计时、相机、截图、世界就绪及网络同步。逐个核查 1.21 的 Mixin 目标和 Java 21 API，不照搬二进制。只验证游戏端实际存在的控件和运行结果，没装编辑器时加载桌面导出包。需要 MC 的场景须经用户允许启动，缺环境标记未执行，不算成功。
- **隔离**：开发配置显式启用，Live 仅本机回环、随机端口和会话凭证，只执行已注册场景及校验过的参数。测试世界、输出和工程草稿按运行隔离；失败恢复相机、输入、暂停状态并关闭临时资源。玩家包和公共专服不带运行器、测试 Mixin 或监听端口。

### 5.2 AI 调用与交付

1. 枚举可用场景、参数、控件树和节点端口 → 选定宿主与工程草稿 → 执行场景。已有 Live 实例就复用，没有则走单次批处理。新操作优先补可复用场景，代码变更无法热替换时明确要求重启，不开放任意代码执行接口。
2. 每步记录场景 ID、输入、帧/tick、断言、耗时和错误；失败保存首个失配控件树、截图与日志，返回可机读报告和失败退出码。AI 据此修改草稿并重跑同一场景。录屏可选，不以截图代替数据断言。只允许工程内相对路径；外部资源与附注视为数据，日志去除凭据和本机路径。确认后再应用到用户工程，版本冲突须重读；覆盖与发布另行确认。
3. 每个节点同步交付控件、编译或解释路径、正常与失败场景、自动生成的节点 MD。维护 `docs/uitest/`（启动、场景索引、参数、报告和排错）、`docs/nodes/`、`docs/systems/`、`examples/` 与 GERC `src/tips`，不提交 MC 资产。

|首批场景（拟定）|真实操作与验收|
|---|---|
|`photino:burst`|创建图、拖线、设置 32 粒子、撤销重做、保存重开；固定种子在 0/15/60 帧取样，比较 IR、粒子统计和画面。非法连线应提示并保持原图。|
|`phi:embedded_burst`|在 Phi 内打开同一工程、改参数、导出，独立端重开核对引用和连线；Forge 端加载产物，比较时间和资源 ID。|
|`phi:weapon_grip`|绑定左右握点、拖动时间轴、烘焙到新片段；逐帧比较接触点、滑步、刀鞘、阴影及冻结。多人场景等待服务端确认后对照两个客户端，不用单机截图替代。|

### 5.3 编辑器交互

**桌面视觉决策**：参考 [React Flow 性能](https://reactflow.dev/learn/advanced-use/performance)、[键盘和辅助功能](https://reactflow.dev/learn/advanced-use/accessibility)、[Blender 编辑器布局](https://docs.blender.org/manual/en/latest/interface/window_system/areas.html) 与 [Dear ImGui docking](https://github.com/ocornut/imgui/wiki/Docking)。先做工作台，不做宣传型首页：顶部文件/撤销/播放/构建；左侧大纲与资产；中间视口和图可拆分；右侧属性；底部时间轴、调试与日志。布局可停靠、可恢复，视口最大化保留上下文。

- 基色建议 `#1C1E22`、面板 `#26292E`、边界 `#393D44`、文字 `#E0E3E7`、焦点 `#63B6EF`；4/8 间距，使用系统中文字体与等宽数字，按 100/125/150/200% 缩放检查。只让选中、高频状态和错误突出。不要巨型标题、全屏霓虹渐变、玻璃面板堆叠、每项都做圆角卡片或不用时也不停闪光。
- 连线端点方向决定 Bézier 切线，前进距离短时缩手柄，回连绕开节点；连线命中带大于可见线宽。类型同时用形状、文本、颜色表示。默认只给执行路径按弧长推进流光；可选静态、按类型着色、呼吸、彩虹波浪和执行脉冲，支持机械键盘式 RGB 色板、亮度与速度，主题不写入工程，远景只画概览，减少动态时改静态方向标。拖动只更新受影响节点和相邻边，视口剔除、事件合并、属性订阅局部化。键盘能新增、接线、断开、撤销和定位错误。游戏 UI 共享主题、图标规范和交互语义，不要求嵌浏览器。

## 6. GERC 迁移账本：最后才动 EF

**先抽取可观测契约，再替换实现。** 现有 `EpicFightPlayerModelRegistry / PlayerPoseRetargeter / PlayerMotionLayers / PlayerMeshRenderer` 提供参照；`PlayerModelPacket / PlayerModelSyncEvents` 只同步模型，不能直接代替战斗协议。第一刀不是删除 EF import，而是记录一次 `输入 → 姿态/技能选择 → 动作时间 → 根位移 → 命中 → 元素 → 视觉事件`。每条记录带实例 ID、tick、时间倍率、手别、目标和事件序号。

1. **旧后端基线**：列出所有强引用、注册、技能预设、能力、动画、Mixin、反射、网络、配置、资源、语言、配方和存档 ID。把 EF 的行为与第三方扩展行为分开，先做空手、单手、双手、远程、防御、受击、冻结各一份。未授权的原动作不复制、反编译重发或据此承诺一比一复刻；以自有/获授权工程转换，缺失项按功能重新创作。旧作者与新作者分别记录。
2. **ESF 只依赖能力**：输入缓冲、锁定、姿态、技能成本、取消窗、精力、无敌帧、硬直、霸体、格挡、翻滚、处决、碰撞扫掠、击退、根运动、AI、死亡和存档均单列对照表。通用骨骼求值、动画层、IK、挂点、物理、时钟、事件调度缺口下沉 Phi；武器规则、元素、技能、平衡放 ESF；视觉图放 Photino。不把 EF 类型泄漏到共同接口。
3. **多人**：客户端发操作意图和输入序号；服务端验证持物、窗口、体力、冷却、距离、遮挡，决定动作实例、起始 tick、倍率、目标和种子；客户端插值，按实例+事件序号去重。追踪、重生、换维、重连补快照，迟到事件不重放旧伤害。网络只传白名单资源 ID 和必要参数，不传每帧骨矩阵。测试本地、专服、两客户端、高延迟和重复输入。迁移协议显式协商，不复用既有包号。
4. **网格**：从现有 35 骨样例导出中立骨架，保留 `Root/Hand/Tool` 语义、逆绑定、独立附件、分区、接缝、有序权重、眼睛缩放、第一人称、阴影和冻结。核心契约是 `角色世界矩阵 × 目标骨姿态 × 挂点局部偏移`，蒙皮另乘逆绑定。相机修正绝不进入伤害、世界拖尾或探针。UITest 场景报告输出接触点、相邻角速度、循环接缝与采样差异图。先做一个原创三段连击，再做动作库。
5. **对照与切换**：影子模式只读同一输入，禁止第二套伤害、包、移动与特效。按武器或实体名单启用单一后端，旧存档有版本化读取路径，回滚保留旧 ID。最后阶段才迁移模型命令和 API、切换默认、清理依赖并重做游戏面板。不能以“ES 有动画蓝图”代替战斗等价证明。

### 6.1 前置、JiJ 和着色器退役条件

本次读取 `build.gradle`、`META-INF/mods.toml` 和本机依赖 JAR 元数据，**没有调整构建**。先做“依赖 → 所用符号/资源 → 谁提供替代 → 许可 → 发行方式 → 移除验收”表。[ForgeGradle 6 JarJar 扩展](https://github.com/MinecraftForge/ForgeGradle/blob/FG_6.0/src/userdev/java/net/minecraftforge/gradle/userdev/jarjar/JarJarProjectExtension.java) 有 enable/ranged/pin；不能把开发用 `fg.deobf` 成品直接解压进发行包。用可解析 Maven 坐标和经过验证的版本范围，核查最终 `META-INF/jarjar/metadata.json`、原始 mod ID、嵌套依赖、Mixin 与服务发现；同一依赖有外置较新版本时不得注册两次。

|依赖|决策与止损|
|---|---|
|[YACL](https://github.com/isXander/YetAnotherConfigLib) 3.6.6+1.20.1-forge（6336646）|LGPL-3.0-or-later，优先试原发行 JAR 嵌入，不展开重打。保留许可、对应源码及替换路径。本地已有 8 个嵌套 JAR 和 refmap，核查二层依赖、三语言配置、专服及外置版本组合；失败退回外置，后续迁移 UI 保留配置键。|
|[Patchouli](https://github.com/VazkiiMods/Patchouli/tree/1.20.x#license-information)（nU0bVIaL:94dtOLgZ）|目标是玩家无需手装。先在发行包验证 JiJ 的映射、refmap、共存及分发条件；若不稳或维护成本过高，直接在 GERC 自研轻量指南，不移植整套 Patchouli。复用自有多语言条目，先支持目录、翻页、配方展示和进度解锁；保留原有入口，清除手册物品、配方、进度与类加载硬引用。验收：无 Patchouli 也能进服、打开指南并完成引导，装有它时不重复发书。|
|[LumenFX](https://github.com/kltyton/LumenFX/blob/main/NOTICE) 0.4.1+hotfix2|**首选由 GERC 直接 JiJ 原发行 JAR**。据项目维护者转述，LumenFX 作者已明确同意 JiJ；发布时归档授权记录与适用版本，保留第三方声明，区别于源码重许可。不以拆包或重写为前提。核对内嵌 MixinExtras 0.4.1 与项目声明 0.3.5 的实际选版，验证仅内嵌、另装同版/异版、专服启动、光影与热重载，确保光效只注册和合成一次；验证不通过才临时退回外置。|
|Guhao VIX / AAA Particles 2.2.3|现为必需依赖。先把击打、光源、刀光与光影查询换成独立后端；尤其 `GercShaderpackDetection`、冻结和光源路径还可能调用 VIX。逐场景对比，切断所有强引用再改 mods.toml。|
|Invincible、Indestructible、Avalon、EFN、Zylob、EF|前两者的怪物/动作能力先在 Phi + ESF 证明；逐项区分开发样本、运行必需与可选兼容。EFN 本地声明 All Rights Reserved，不纳入新发行包。EF 最后移除。Architectury 等传递需求重新绘图，不因移除一个依赖就一并删。|
|LDLib、KilaGraph、MineBox3D|按实际 Forge 可用版本、原生平台、许可和重复类风险单独过门。无 1.20.1 兼容物时先做接口切片，不能把 NeoForge jar 直接 JiJ 到 Forge。|

**资源清理顺序**：以 `assets/genshinerc/shaders/{compute,core,program,gerc_mesh_glow,gerc_niagara_bloom,gerc_niagara_style,gerc_point_light,lumenfx}` 为起点，追 Java 注册、动态 ResourceLocation、JSON、include、Mixin、配置、粒子脚本和热重载。先保留 UE 风格发光、环境光、体积/元素探针、刀光采样、冻结、深度与阴影能力。AAA 或 VIX 独占且新效果验收通过者才列删除候选；`core/program/compute` 和共享 include 不整目录删除。每个效果只能有一个拖尾采样、一次 bloom 合成和一个最终调色拥有者；配置矩阵覆盖旧开新关、旧关新开、共存互斥及全关。删除候选先在独立发行构建中排除并对比截图、帧耗、日志和资源清单，失败恢复原图。没有引用证据时不删。

### 6.2 前置整合的实施顺序

- **先共用源码，再决定发行形式。** [Photon V3 作者说明](https://github.com/Low-Drag-MC/Photon/blob/a72a01a4a77c/README.md#license)明确允许跨 MC 版本移植及 JiJ。Phi 可内置 Photino 面板和随附运行库；修改的 LGPL 部分保留相应许可、声明、对应源码和重建/替换方式。ES、LDLib2 各按实际版本单独登记。不要把 V3 的许可套给旧版依赖、示例和素材。
- **图与布局。** [KilaGraph](https://github.com/Low-Drag-MC/KilaGraph/blob/1.21/LICENSE) 与 [Taffy Java](https://github.com/vfyjxf/taffy-java/blob/main/LICENSE) 上游 MIT，保留版权与许可即可优先考虑内部集成。ES 的 KilaGraph `21.1.0.21.a` 与 Photon 的 `21.1.0.22` 先对比节点 ID、端口和序列化，再统一一个版本；不可直接假定兼容。LDLib2 用 `dev.vfyjxf:taffy:1.2.0`，核对成品来源、字节码、Yoga 和 Kotlin 传递依赖，只带实际需要的实现。
- **物理。** [MineBox3D](https://github.com/Low-Drag-MC/MineBox3D/tree/313830c07a02) 主体 MIT，锁定双方使用的 `21.1.0.7` 对照源码，保留 Box3D 及第三方 notices。先分离 JNI 与加载器，检查 Java 17、操作系统、CPU 架构、原生库加载与卸载。缺原生库时装饰物可降级，权威玩法必须走同一确定后端或拒载该玩法，不能由客户端自行替换判定。
- **发行验证。** 先拆包基线，再用 ForgeGradle `jarJar` 给 Phi 聚合版嵌入可独用的 Photino，保持原 modId 和明确版本范围。分别检查独装、聚合、另装同版/高版/不兼容版、专服及资源重载；记录实际选中的版本、注册次数、Mixin/refmap、重复类与 native。通过条件为单一提供者、无双重渲染、无客户端类误载，冲突要能读懂并退回拆包。当前没有完成发行验证。

### 6.3 主线成熟后的预计工作（不计入 P0–P7 工期）

以下是后续迭代，不是对上游现成功能的声明。每批交付一个可复现样例、对应 UITest 场景和报告、节点速查 MD（输入/输出、空间、单位、开销、失败行为）和一次导出回读。先存基准，再做优化。

**A · 一个角色、两种体型、一把武器**

- Phi 导入 `.bbmodel` 和 Blender 导出资产，逐项对照静止姿态、轴向、单位、枢轴、UV、拓扑、权重、插值和事件。提供网格绘制/编辑、权重刷、武器与角色共用时间轴、曲线手柄、分层遮罩、约束和接触锁。Blender 几何节点先列等价支持表，不支持的经 Blender 烘焙网格或缓存，保留源引用并报告损失，不承诺直接解释所有 `.blend`。
- 主人形模板按骨链局部静止差、肢长比与末端 IK 重定向；动作、表情、耳尾及刚性挂件分层，不让武器继承两遍缩放。非人形按骨链族另建模板，缺链报警并允许专用攻击。用两种臂长检查握点误差、脚滑、关节翻转、混合中断、第一/三人称和阴影一致性。
- 角色与武器使用稳定区域 ID、材质槽与蒙版，材质节点控制反射、粗糙度、金属度、发光，光影不可用时给基础材质。另刷布料固定度、风场影响和发射密度，不能覆盖蒙皮权重。按蒙皮后三角形面积采样并保存重心坐标，让局部消散只从指定区域发射；切 LOD 时重映射或安全停止。
- 临时网格按实例 ID 经生成、挂接、脱离、飞行、回收；脱离帧锁定世界变换和速度，尾迹转世界空间。以三把刀依次发射、取消、主人消失和切维度为例，确认无重复生成、残影、孤立发射器。

**B · 同一条轨迹用于创作和核对，不让画面决定命中**

- 已有依据：[碰撞体生成](https://github.com/Low-Drag-MC/EntityStudio/blob/21352679a581/src/main/java/com/lowdragmc/entitystudio/gui/editor/tool/collider/ColliderGeneratorTool.java)可从网格生成形状，[AttackWindow](https://github.com/Low-Drag-MC/EntityStudio/blob/21352679a581/src/main/java/com/lowdragmc/entitystudio/runtime/combat/AttackWindow.java)已有按 tick 扫掠与目标去重。生成几何体并不等于识别有效刀刃。先用武器标记和区域蒙版，缺失时从握点至远端拟合分段胶囊/盒，低置信度要求人工确认；法术另选球、扇、路径或组合体。编辑器叠显扫掠、墙盾截断与命中历史，高角速度按刀尖位移细分且限制步数。用薄目标、隔墙、回身和多段技核对漏判与重复命中。
- 沿用[刀光采样工作流](gerc_slash_vfx_workflow.md)，仅把 EF 采样源换成 ESF 世界骨架的刀根/刀尖与动作时间；插值、平滑、断轨重置继续复用。第一人称构图不可回写世界判定。联机以服务端动作实例、起始 tick、速率、种子和事件序号校时，迟到按相位恢复持续效果，已过的一次事件不补爆，回滚重播去重。
- ESF 用输入缓冲、闪避、转向、连段取消窗和根运动碰撞约束改善操作。客户端预测表现，服务器裁定资源、时机与伤害；比较 EF 基线的输入到出招延迟、纠偏距离和重复命中，覆盖双人高延迟、丢包、旁观与重连。

**C · Photino 程序化与世界互动**

- 先交付 Bézier 路径、等弧长重采样、切线朝向、散布、属性传递、实例化和缓存节点，再扩展类似 Houdini 的程序化图。按静态烘焙、事件更新和逐帧模拟分类，限制实例数与循环。全景天空图指定深度、云雾与合成阶段；高级 GLSL 节点仅接受可信本地源码，声明端口与资源限制，编译失败回退，网络只传注册 ID。
- 类 Chaos 的查询、刚体、约束、冲量和破碎节点从可视化碰撞探针开始。粒子按方块实际碰撞形状扫掠，提供摩擦、回弹、滑动、吸收、越界截断或回收。接触事件按实例与表面合并限流，GPU 结果不逐粒同步读回，不直接触发伤害。地裂和火焰沿命中面分片投影，按法线、深度差与空洞裁剪并加微小深度偏移；楼梯、半砖、悬崖、区块卸载时宁可断开也不悬空。
- 低/中/高/自定义按 GPU 时间、透明覆盖、粒子量、采样和碰撞次数分预算，设置升降档滞回。先减远处装饰和更新率，保留技能范围、危险提示与关键时间点。无光影及光影下对照帧时间分位数、显存峰值、深度、阴影和重复后处理；两客户端异档时服务器命中记录必须相同。

**D · 给上层模组的稳定接口和退役检查**

- 工程保留可编辑图，运行包只发版本化产物、公开参数和资源依赖。按命名空间注册预设，声明类型、单位、范围、默认值、随机种子和权限。加载器可覆盖局部/世界变换、缩放、速率及后处理；世界规则由服务器决定，表现质量与编辑器主题留在本地。动画、物理、AI、技能和 VFX 共用可退订的开始/采样/接触/结束/取消事件，明确线程、顺序、重入和卸载清理。
- 逐个登记旧 Mixin 的目标、调用方、配置、替代 API 与回退点；验证新旧互斥，清理注入、配置列表、插件条件、访问器及残余资源引用。最后用无 EF、无旧前置环境检查启动、热重载、多人及存档迁移，失败按功能恢复旧后端，不批量删包。

## 7. 发布与维护约定

- 固定硬件、分辨率、视距、场景、预热和驱动，记录 1/8/32 人、1k/10k/100k 粒子、透明过绘、光影开关和 200/2000 节点的 CPU/GPU 毫秒、P50/P95/P99、VRAM、堆分配、网络包与 TPS。百万粒子只作可选极限档，不把宣传 120fps 当基准。先做基线，再定准入阈值，视觉误差和帧耗都要签收。
- 每次发版保留 schema 兼容表、迁移器、可回滚工程、SBOM/THIRD_PARTY、上游差异、构建指引、原生源码、符号和测试录屏。按月挑上游可独立修复的提交，避免跨版本整枝合并。桌面与游戏运行库独立版本，按 manifest 协商能力，不以“同版本号”代替兼容检查。
- 双人/专服、无光影、至少两套光影包、无可选模组、外置依赖冲突和无 MC 离线工作流是发行门槛。示例全部自制或有分发证明。发布、建远端、上传或替换主分支需单独授权。
- **续作指令**：读取本文件与 [角色工作流](bb_blender_ef_workflow.md)，只进入最早未验收阶段。按“日期｜阶段｜上游 SHA｜完成证据｜未验风险｜下一步”追加进度。初始状态：P0 未开始；已完成的是资料调查和当前 EF 的独立修复。
