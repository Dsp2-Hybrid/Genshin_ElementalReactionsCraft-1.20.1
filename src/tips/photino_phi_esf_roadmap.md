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

1. **Photino**：未来派生 Photon 的 `photino/forge-1.20.1`，负责 VFX 资源、离线图编译、预览、Forge 运行时。先在此放共享工程格式、编辑命令、桌面壳与 MCP 协议模块，独立版本发布；不可引用 Phi。保留 upstream 只读远端与基线标签，移植提交按平台/语义拆开。
2. **Phi Eagine**：未来派生 EntityStudio 的 `phi/forge-1.20.1`。使用上述共用模块，不复制编辑器内核。Phi Studio 可独立启动，也能打开 Photino 面板；实体工程通过资源 ID 和事件引用特效，不把 VFX 源图展开到每个实体。提供给 GERC 的是稳定的 `phi-api`，不公开上游内部 MC 类。
3. **Positron Lib（候选）**：先不 fork。用同一份属性面板、可滚动列表、9 切片、连线画布、焦点/键盘、中文输入、可缩放 HUD、服务端校验交互做一次 1.20.1 样例。旧 LDLib 足够时，仅写 `phi-ui-forge` 适配器。若缺的是布局样式，用精简主题/布局适配；若缺大量不可替代的序列化、节点、同步 API，再建立 LDLib2 最小移植分支 `positron/forge-1.20.1`，列 API 覆盖清单，不承诺全量兼容。禁止复制两个时代的同名注册和 Mixin。底层图数据不得反向依赖 UI。
4. **GERC 内部 ESF**：不单独增加玩家前置。建议包 `com.dsp2.genshinerc.common.combat.esf`、`client.render.entity.player.esf`；迁移前仍以当前包为准。本轮不创建这些包。

```
作者：Photino Studio ─┐                         ┌─ 纯离线预览 / C++ 渲染器
      Phi Studio ────┼─ 命令与图内核 ─ 编译器 ─┼─ 选用：独立 Forge 预览实例
      CLI / MCP ─────┘                         └─ 导出工程对应的运行资源包
玩家：GERC（含 ESF）→ Phi runtime → Photino runtime → 最小公共能力
                    └→ 游戏 UI 适配 → LDLib 或 Positron（二选一）
```

目标安装体验先做到 GERC + Phi + Photino，若 UI 或其他模块须外置，如实列出；再评估只装 GERC + Phi。JiJ 仅减少手装数量，不减少代码、许可、初始化或 GPU 成本。Photino 必须能被其他模组独立依赖。公共模块只能有一个提供方，避免两个包各带同一套单例。专服仅加载注册、协议、玩法数据、事件和校验，不能碰窗口、客户端着色器、桌面壳或 MCP。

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
|P0 / 1|版本锁、许可证矩阵、节点清单、LDLib UI 验证、KilaGraph 与 MineBox3D 依赖切片；冻结现有 EF 对照场景|一个粒子图及一个骨架能读出字段与缺口。未确认许可的模块隔离，只用自制样例。|
|P1 / 2–3|无 MC Java 17 核心，工程 schema、验证、撤销、CLI、MCP stdio、节点 MD 生成、导入报告|从空工程创建上表 Burst 图；保存→重开→编译 IR 一致，坏边/未知节点能定位，撤销可恢复。|
|P2 / 4–6|Photino 最薄纵切：桌面图画布、独立视口、Forge 加载器、纹理与透明队列、MC 预览桥|同一自制火花能在 A/B/C 走通，用户关游戏仍可编辑；无 GPU 走参考模式。先做这一条，不先追百万粒子。|
|P3 / 7–9|GPU 模块栈与连线、Shader Graph、参数公开、逐帧调试、Timeline、拖拽、粒子表；地形和实体采样|CPU 小样本与 GPU 计数/范围对照，开启光影验证深度、阴影与透明；不支持的节点显式禁用。|
|P4 / 9–12|Phi 编辑器与运行时，Prefab 组合/覆盖、编辑态运行隔离、模型导入、动画蓝图、Control Rig、重定向、IK、相机、Sequence|Nachoneko 静止、跑、挥击、眨眼、冻结、主副手与双人追踪通过。退出播放还原编辑态，运行改动须显式应用。|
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

## 5. MCP、教程和前端从第一天一起做

**一个命令模型，三个调用入口。** UI、CLI 和 MCP 都调用同一个有类型的编辑命令服务；MCP 走 [官方 tools 协议](https://modelcontextprotocol.io/specification/latest/server/tools)，默认 stdio，仅离线工程工作区。两个引擎各发布自己的工具清单、示例与基础 MD；共用 schema、事务和校验器，不靠模拟点鼠标。MC 预览是可选能力，不给公共游戏服安装 MCP。

|拟议工具|输入 → 输出|
|---|---|
|`project.open / describe / validate`|工程相对路径、版本 → revision、可用节点、依赖和诊断。|
|`graph.list_nodes / describe_node`|系统、节点类型、后端 → 端口 schema、单位、默认值、示例、限制。|
|`graph.apply`|baseRevision、批量 add/connect/set/remove、dryRun → diff、稳定 ID、错误定位、撤销凭据。版本冲突必须重读，失败整体回滚。|
|`rig.inspect / motion.sample / motion.bake`|骨架、片段、时间、空间和采样率 → 覆盖表、握点轨迹、滑步和曲线差异；烘焙生成新版本。|
|`preview.start / step / capture / stop`|后端、种子、固定帧、相机 → 统计、日志、截图引用；启动 MC 需用户明确允许。|
|`build.export / compare`|目标版本、预算、预定输出目录 → 依赖清单、哈希、差异和兼容报告。覆盖、发布和删除分开确认。|

每个节点的合并条件：描述注册、编辑器控件、编译或解释路径、MCP 查询和编辑、自动生成的基础 MD、一个正常样例和一个失败样例同步提交。示例 `burst`：先 queries 查端口 → dryRun 新增 32 粒子连线 → 应用 → 在 0/15/60 帧预览 → 比较 → 导出；断线或出错保持最近正确版本。外部图、文本、图片和工程附注只作为数据；不接受任意路径、命令或任意 URL。日志剔除本机路径和凭据。每次发版更新 `docs/nodes/`、`docs/systems/`、`docs/mcp/`、`examples/` 与 GERC `src/tips` 索引，开源可复现实例，不提交 MC 资产。

**桌面视觉决策**：参考 [React Flow 性能](https://reactflow.dev/learn/advanced-use/performance)、[键盘和辅助功能](https://reactflow.dev/learn/advanced-use/accessibility)、[Blender 编辑器布局](https://docs.blender.org/manual/en/latest/interface/window_system/areas.html) 与 [Dear ImGui docking](https://github.com/ocornut/imgui/wiki/Docking)。先做工作台，不做宣传型首页：顶部文件/撤销/播放/构建；左侧大纲与资产；中间视口和图可拆分；右侧属性；底部时间轴、调试与日志。布局可停靠、可恢复，视口最大化保留上下文。

- 基色建议 `#1C1E22`、面板 `#26292E`、边界 `#393D44`、文字 `#E0E3E7`、焦点 `#63B6EF`；4/8 间距，使用系统中文字体与等宽数字，按 100/125/150/200% 缩放检查。只让选中、高频状态和错误突出。不要巨型标题、全屏霓虹渐变、玻璃面板堆叠、每项都做圆角卡片或不用时也不停闪光。
- 连线端点方向决定 Bézier 切线，前进距离短时缩手柄，回连绕开节点；连线命中带大于可见线宽。类型同时用形状、文本、颜色表示。仅运行中的选中路径按弧长推进流光，远景只画概览，减少动态时改静态方向标。拖动只更新受影响节点和相邻边，视口剔除、事件合并、属性订阅局部化。键盘能新增、接线、断开、撤销和定位错误。游戏 UI 共享主题、图标规范和交互语义，不要求嵌浏览器。

## 6. GERC 迁移账本：最后才动 EF

**先抽取可观测契约，再替换实现。** 现有 `EpicFightPlayerModelRegistry / PlayerPoseRetargeter / PlayerMotionLayers / PlayerMeshRenderer` 提供参照；`PlayerModelPacket / PlayerModelSyncEvents` 只同步模型，不能直接代替战斗协议。第一刀不是删除 EF import，而是记录一次 `输入 → 姿态/技能选择 → 动作时间 → 根位移 → 命中 → 元素 → 视觉事件`。每条记录带实例 ID、tick、时间倍率、手别、目标和事件序号。

1. **旧后端基线**：列出所有强引用、注册、技能预设、能力、动画、Mixin、反射、网络、配置、资源、语言、配方和存档 ID。把 EF 的行为与第三方扩展行为分开，先做空手、单手、双手、远程、防御、受击、冻结各一份。未授权的原动作不复制、反编译重发或据此承诺一比一复刻；以自有/获授权工程转换，缺失项按功能重新创作。旧作者与新作者分别记录。
2. **ESF 只依赖能力**：输入缓冲、锁定、姿态、技能成本、取消窗、精力、无敌帧、硬直、霸体、格挡、翻滚、处决、碰撞扫掠、击退、根运动、AI、死亡和存档均单列对照表。通用骨骼求值、动画层、IK、挂点、物理、时钟、事件调度缺口下沉 Phi；武器规则、元素、技能、平衡放 ESF；视觉图放 Photino。不把 EF 类型泄漏到共同接口。
3. **多人**：客户端发操作意图和输入序号；服务端验证持物、窗口、体力、冷却、距离、遮挡，决定动作实例、起始 tick、倍率、目标和种子；客户端插值，按实例+事件序号去重。追踪、重生、换维、重连补快照，迟到事件不重放旧伤害。网络只传白名单资源 ID 和必要参数，不传每帧骨矩阵。测试本地、专服、两客户端、高延迟和重复输入。迁移协议显式协商，不复用既有包号。
4. **网格**：从现有 35 骨样例导出中立骨架，保留 `Root/Hand/Tool` 语义、逆绑定、独立附件、分区、接缝、有序权重、眼睛缩放、第一人称、阴影和冻结。核心契约是 `角色世界矩阵 × 目标骨姿态 × 挂点局部偏移`，蒙皮另乘逆绑定。相机修正绝不进入伤害、世界拖尾或探针。MCP 输出接触点、相邻角速度、循环接缝与采样差异图。先做一个原创三段连击，再做动作库。
5. **对照与切换**：影子模式只读同一输入，禁止第二套伤害、包、移动与特效。按武器或实体名单启用单一后端，旧存档有版本化读取路径，回滚保留旧 ID。最后阶段才迁移模型命令和 API、切换默认、清理依赖并重做游戏面板。不能以“ES 有动画蓝图”代替战斗等价证明。

### 6.1 前置、JiJ 和着色器退役条件

本次读取 `build.gradle`、`META-INF/mods.toml` 和本机依赖 JAR 元数据，**没有调整构建**。先做“依赖 → 所用符号/资源 → 谁提供替代 → 许可 → 发行方式 → 移除验收”表。[ForgeGradle 6 JarJar 扩展](https://github.com/MinecraftForge/ForgeGradle/blob/FG_6.0/src/userdev/java/net/minecraftforge/gradle/userdev/jarjar/JarJarProjectExtension.java) 有 enable/ranged/pin；不能把开发用 `fg.deobf` 成品直接解压进发行包。用可解析 Maven 坐标和经过验证的版本范围，核查最终 `META-INF/jarjar/metadata.json`、原始 mod ID、嵌套依赖、Mixin 与服务发现；同一依赖有外置较新版本时不得注册两次。

|依赖|决策与止损|
|---|---|
|YACL 3.6.6+1.20.1-forge（6336646）|本地声明 LGPL-3.0-or-later，优先做 JiJ 小实验，保留许可证、源码与可替换路径；检查配置 UI、三语言、无客户端专服、嵌套依赖、外置同版/升级版/冲突版及发行平台规则。不通过则显式前置；成熟后可由 Phi UI 迁移配置而保留旧键。|
|Patchouli（nU0bVIaL:94dtOLgZ）|本地声明 CC BY-NC-SA 3.0，不默认打包。先做可选推荐，检查手册物品、配方、进度和类加载有无硬引用；无书时给仓库指南。只有再分发、非商业、署名、相同方式共享和整包规则核清才试 JiJ。|
|LumenFX 0.4.1+hotfix2|本地 `mods.toml` 同时列 MIT、Darius Bacon expr、Photon CC BY-NC-SA 4.0、Unreal Engine EULA 组件。**拒绝把整个包按 MIT 直接 JiJ**；暂保留外置与已有适配。逐文件澄清或改用独立授权替代后再评估。|
|Guhao VIX / AAA Particles 2.2.3|现为必需依赖。先把击打、光源、刀光与光影查询换成独立后端；尤其 `GercShaderpackDetection`、冻结和光源路径还可能调用 VIX。逐场景对比，切断所有强引用再改 mods.toml。|
|Invincible、Indestructible、Avalon、EFN、Zylob、EF|前两者的怪物/动作能力先在 Phi + ESF 证明；逐项区分开发样本、运行必需与可选兼容。EFN 本地声明 All Rights Reserved，不纳入新发行包。EF 最后移除。Architectury 等传递需求重新绘图，不因移除一个依赖就一并删。|
|LDLib、KilaGraph、MineBox3D|按实际 Forge 可用版本、原生平台、许可和重复类风险单独过门。无 1.20.1 兼容物时先做接口切片，不能把 NeoForge jar 直接 JiJ 到 Forge。|

**资源清理顺序**：以 `assets/genshinerc/shaders/{compute,core,program,gerc_mesh_glow,gerc_niagara_bloom,gerc_niagara_style,gerc_point_light,lumenfx}` 为起点，追 Java 注册、动态 ResourceLocation、JSON、include、Mixin、配置、粒子脚本和热重载。先保留 UE 风格发光、环境光、体积/元素探针、刀光采样、冻结、深度与阴影能力。AAA 或 VIX 独占且新效果验收通过者才列删除候选；`core/program/compute` 和共享 include 不整目录删除。每个效果只能有一个拖尾采样、一次 bloom 合成和一个最终调色拥有者；配置矩阵覆盖旧开新关、旧关新开、共存互斥及全关。删除候选先在独立发行构建中排除并对比截图、帧耗、日志和资源清单，失败恢复原图。没有引用证据时不删。

## 7. 发布与维护约定

- 固定硬件、分辨率、视距、场景、预热和驱动，记录 1/8/32 人、1k/10k/100k 粒子、透明过绘、光影开关和 200/2000 节点的 CPU/GPU 毫秒、P50/P95/P99、VRAM、堆分配、网络包与 TPS。百万粒子只作可选极限档，不把宣传 120fps 当基准。先做基线，再定准入阈值，视觉误差和帧耗都要签收。
- 每次发版保留 schema 兼容表、迁移器、可回滚工程、SBOM/THIRD_PARTY、上游差异、构建指引、原生源码、符号和测试录屏。按月挑上游可独立修复的提交，避免跨版本整枝合并。桌面与游戏运行库独立版本，按 manifest 协商能力，不以“同版本号”代替兼容检查。
- 双人/专服、无光影、至少两套光影包、无可选模组、外置依赖冲突和无 MC 离线工作流是发行门槛。示例全部自制或有分发证明。发布、建远端、上传或替换主分支需单独授权。
- **续作指令**：读取本文件与 [角色工作流](bb_blender_ef_workflow.md)，只进入最早未验收阶段。按“日期｜阶段｜上游 SHA｜完成证据｜未验风险｜下一步”追加进度。初始状态：P0 未开始；已完成的是资料调查和当前 EF 的独立修复。
