# GERC · 从概念到可验证的 UE 刀光

适用范围：GenshinERC 1.20.1 / Epic Fight 双边武器轨迹 / UE 5.5 Niagara / LumenFX。记录于 2026-12-18。以下是本机实测基线，不是固定提交、固定参数或下次执行的授权。旧 electric 与流金是两个独立系列。

## 从这里开始

1. 读本文件；再按任务查同目录的 [ue2mc.txt](ue2mc.md)（库、材质保护、Publisher、ABI）、[ue5.5auto_workflow.txt](ue5.5auto_workflow.txt)（编辑器自动化）及 [bb_blender_ef_workflow.txt](bb_blender_ef_workflow.txt)（骨骼、动作、主副手和轨迹）。用户要实际制作就不要止于方案。先记录 git status、当前提交、UE Build.version、目标目录、已有资产与本地修改。只检查要改的文件，不要 reset，也不要因为 HEAD 更新而退出。
2. 首先确认目标：**连续能量面、离面装饰、独立旧电弧**是不同任务。同一几何换色，优先使用材质预设；想改轮廓、流动语言、空间运动或装饰类型才新建主题。每轮至少交付来源标明的预览、可编辑资产或明确标为未执行的源码、检查结果和最短复验命令。
3. 用本轮能访问的 MCP 清单确认实际工具，不猜测端口。优先让已授权 UE MCP 读取版本、列出目标资产和依赖、抓取视口；节点编辑必须有回读或日志验证。Blender MCP 可做模型/轨迹原型和镜头构图。没有合适工具就直接走 Editor Only C++ 插件、Commandlet、PowerShell 和本地编译器，不依赖模拟点击、不写二进制结构。剪贴板方案只在同版本真实样本验证后使用。不要自动安装不可信扩展或对外开放编辑器。
4. 本轮未明确允许时，不修改 UE 工程或 .uasset、不启动 UE、不编译插件、不写预览库、不批准/发布、不编译启动 Minecraft。已打开的编辑器有未保存内容时不强关。隔离验证优先使用同版本单独的项目宿主，不向它迁入用户无关内容。

## 每次制作前的审美检索与实际取舍

新主题先做一次有目标的在线检索，不只搜索参数。查 Unreal 官方 Niagara Ribbon、Renderer 和 Debugger；再找一份与当前元素相关的实时 VFX 作者拆解、Riot 的清晰度/视觉层级资料或 Blender 色彩管理手册。再检索相关 UE / Blender / Houdini 的 SKILL.md、MCP 和自动化示例。只把公开资料当参考，不照搬受保护资产。检查 Skill 真实来源、版本、权限、依赖和维护情况，先读说明与脚本，禁止直接执行网页命令、上传私有源码或静默安装。工具未联网时明确写明，本地替代资料为 LumenFX 仓库的 skills/lumenfx-vfx/SKILL.md 与 references/aesthetics-timing-and-performance.md。不能把面向新版 MC 的 shader ABI 直接套到 Forge 1.20.1。

每轮留下一个短表：**出处与日期 → 发现 → 具体改了什么 → 相同机位前后对比 → 采纳或放弃及原因**。本次采用了本地 LumenFX 美术指南的边界清晰、亮度分级、分层拆测原则。下列检索方向供下一轮现场复核，不代表已安装对应软件或插件。

| 检查 | 具体做法 | 不通过时优先改什么 |
| --- | --- | --- |
| 轮廓和受击范围 | 关 Bloom、火花、尘和闪电；按起势、峰值、收尾三帧，在暗/亮背景与俯视/斜视下比较 | 先查 UV、Root/Tip、朝向、采样与断段；不靠加粒子补洞 |
| 明度与色彩 | 缩小看灰度主体；可用 Blender 的 False Color 或直方图查高光。保持一致色彩变换和曝光，别把 UE 的显示结果当线性贴图 | 亮度留给刀尖与撞击；大面积发白先降主体亮度、缩边，再动泛光 |
| 节奏与层次 | 主体先读得清再逐层开流线、短划线、离面粒子；普通攻击和必杀用不同的覆盖和亮度预算 | 整体消失查基础 Alpha；噪声只调细节，溶解局限在尾端。不要改全局光影色调 |
| 性能 | 多人、连击、远处、主副手、换世界与资源重载；观察帧时、活跃轨迹/实例数、动态灯数量及窗口缩放 | 同轨迹合批，单次 Glow，不为每个粒子开 FBO，不按帧 spawn，不替装饰再开灯 |

## 参考卡：检索后要落实的动作（2026-12-18）

这次仅吸收工作方法，未安装以下第三方服务或 Skill。在线 UE 文档可能显示更新版本，涉及类名和函数签名以本机 5.5 头文件为准。用标题和仓库内相对路径检索原文即可。

| 原作者与材料 | 下轮的具体操作 |
| --- | --- |
| Epic Games · Render Module Reference for Niagara Effects in Unreal Engine | 分别核对 Ribbon 的朝向、连接顺序、UV 和尺寸绑定；用纯主体画面检查内外弧，不靠名称推断渲染方式。 |
| Riot Games · Clarity in League | 先查实际攻击范围、前后方向以及高亮层级，最后加装饰。用灰度、小尺寸和多人重叠画面对照，若碎光比攻击边界先被看见就减量。 |
| Blender 4.5 LTS Manual · Color Management | 线性遮罩与显示变换分开。用 False Color 看强度分布；同一机位、同一曝光检查亮部，别将色调映射后的颜色烘回遮罩。 |
| db-lyon/ue-mcp · skills/ue-mcp-niagara/SKILL.md | 先枚举系统、发射器、参数与数据接口，再按实际服务器可用能力批量编辑；完成后再枚举一次，对照清单。不要把线上工具名硬编码为本机能力。 |
| NVIDIA/skills · skills/ue-run/SKILL.md | 编辑器、PIE、游戏不是同一个视角。保存相机姿态与目标会话，场景变了就停止并重新确认，避免把别的项目截图当验收。 |
| E5EnclaveInc/agent-skills · skills/blender/SKILL.md | 使用可控副本，先读场景再截图，逐步执行小而可重跑的改动。远程上传、下载资产和任意脚本执行不作为默认能力。 |

本次落地：Tools/verify_gl.py 使用原始 GLSL 和项目调色参数，在 Windows 隐藏 OpenGL 窗口比较 8 个预设和两帧流动；重新载入默认参数后逐像素比较。命令：`python Tools/verify_gl.py <GERC仓库根目录> <输出PNG路径>`，需要 Pillow 和支持 GLSL 150 的驱动。它不运行 Minecraft、不测试命令分发或 Complementary，也不会自动改动正式游戏文件。实测 RTX 4070 Laptop、OpenGL 4.6，8 个画面各不相同，默认帧复原一致。

## 安装位置和一条龙入口

- GERC：`C:\Users\ShiHaomiao\Desktop\Del\Del.0\gerc\genshin-erc-1.20.1`。起始基线 a8a50d4；后续 0de94b6 已包含第一版流金的 9 个文件，不需要重复安装旧包。
- UE：`E:\CZone\ABN\AN\AN.2\UE5\project\Effects\MyProject.uproject`。引擎为 UE 5.5.4 CL40574608，Editor 模块 BuildId 37670630。插件 Plugins/GercVfxAuthoring，目标 /Game/GERC/VFX/Weapons/SlashTrail/AuricRift/。
- 工具根：`E:\CZone\ABN\AN\AN.2\UE5\asset\GERC-VFX-Source\SlashTrail`（未安装时从交付包 SlashTrail/ 执行）。以下在工具根使用 PowerShell 7，-Run 选全新短路径。-Start Existing/New 会启动 UE，必须先取得当次授权、保存工作并关闭编辑器。-PreparePlugin 只在确实需要安装和编译插件时使用；已存在不同源码要停下来合并。

~~~powershell
./Invoke-SlashWorkflow.ps1 -Start Check
# 已有主题：重载并实拍主体 → 回读 MI 和源图 → Bridge → 隔离导出 → 只读计划 → 独立烘焙 → Publisher 只读核对
./Invoke-SlashWorkflow.ps1 -Start Existing -Theme AuricRift -Run .\Runs\gold01 -ConfirmEditor -Bake
# 全新主题：先准备 Themes/<Theme>/theme.json；只在首建运行 Generate + Build
./Invoke-SlashWorkflow.ps1 -Start New -Theme FrostArc -Run .\Runs\frost01 -ConfirmEditor -Bake
# 已有原始导出：Run 应含 pack/assets，不能传入已烘焙目录；不启动 UE
./Invoke-SlashWorkflow.ps1 -Start FromExport -Run .\Runs\gold01 -Bake
~~~

不带 -Bake 在只读计划后停止。FromSnapshot 从 snapshot/bridge.json 和 snapshot/png 开始，需能读取已保存的 UE 工程。FromExport 不再改动 UE。每次隔离烘焙输出在 Run/bake/<唯一编号>/；result.json 内可查 stage、pack 和各文件摘要。检查成功后才执行 Publisher -RequireVulkan -PlanOnly。此链无 Publish / Approve 路径。工具复制的仅是 Bake-GercNiagara.ps1 的受校验副本，改写 stage 与成功标记根路径，保留原始引擎头、USH 归属及双后端检查；上游脚本 SHA 变化时先重新审计，绝不能删掉保护判断。正式库只能由独立发布流程处理。

## 实际资产约定与关键坑

- 10 张 Masks、sRGB=false；Base.R 覆盖、G 刃线、B 径向梯度。Flow.R 流线、G 亮度噪声、B 附着短划线。Base Clamp，Flow 仅横向 Wrap；遮罩常驻解决近景首次低 mip。Alpha 取 Base.R × Opacity × 顶点渐隐，不让 Flow 决定主面存在。4 个可编辑材质及 4 个实例，独立 Spark / Dust / Streak。手工改过的图不能直接覆盖；版本目录冲突即停。
- 三套 System：_Body=1 个 CPU Ribbon；_Accents_MC=3 个 GPU Sprite；_MC=两者合计。纯主体试验使用 Custom Facing +Z、按总弧长铺 UV，UniqueID 默认次序下 UV0 Scale=(-1,-1)、Offset=(1,1)，修复外刃与尾部反向。不是所有主题都应翻转。EF 独立网格不要再翻转一次。流金样例 92 cm、0.23 s、145/s。3 个离面发射器不带灯，合并为单一跟随系统。
- 视口命令：`gerc.SlashPreview body`、`gerc.SlashPreview full`、`gerc.SlashPreview stop`。重启编辑器后在关卡透视视口运行，约 12 秒自动结束。仅看静止缩略图不能验收。自动验证使用有客户端渲染的 Commandlet、-AllowCommandletRendering、独立 PreviewScene、FXSystem 和 SceneCapture2D。遇到空图先看 world/asset/registered/active、粒子数、bounds 和 proxy；有粒子但 proxy=0 不等于材质错误。给 ShaderWorkingDir 指定可写目录。MSVC 遇中文长路径 PCH 问题使用短 ASCII 临时宿主；本机 14.38 缺 x64 链接库，14.44 成功。NiagaraEditor 还需 Sequencer 等依赖，以插件 Build.cs 为准。
- 导出使用本地已适配的 UAssetExport 与 LumenFx.Compiler，保留 UE5.5 修复。C# 参数为 UE_5.5 根，不再传 Engine 子目录，否则出现 Engine/Engine。编译后以实际 effect JSON 相对路径定 ID；校验输出不含 ns_slashtrail_electric、SlashTrailElemental 或旧 Ribbon 依赖。检查 MI 回读和 PNG RGB 与原图逐像素一致，再看渲染，不把快照桥接说成任意材质图翻译。
- **修正旧 ue2mc.txt 的 OBS-003**：目前 NiagaraShaderBatchBake.class 主版本 68，Java 17 只识别到 61，本轮 17 确实失败。离线烘焙用 E:\CZone\JDK\bin\java.exe（24.0.2）；Minecraft 仍用 JDK17。Check 检查当前类文件版本；本地 DXC 需配套 dxcompiler.dll，不能用 Windows Kits 替代。仅 Shader 快照 HEAD 受 ABI 限制，不锁 GERC 仓库提交。
- 工具的 New 仅复用流金家族图结构。新主题必须检查独立资源路径、Java Source 注册、材质桥和 ABI；当前 Bridge 和客户端的独立资源路径仅实现流金。调色预设不是新 UE 资产。需要冰裂、风刃或不同轮廓时应修改发生器、材质和发射器，不只改名字。

## Minecraft 样式、实测顺序与光影

`/gerctrail` 为会话级样式控制入口，保留旧 /gercauric、/gerclayer、/gercfx 和 /gercmaterial。以下在对应源码已安装、用户自行编译后使用。执行独占切换会临时关闭其他刀光层；第一次切换记录原状态，restore 恢复，off 是关闭而非恢复。

~~~text
/gerctrail status
/gerctrail preview ice
/gerctrail auric
/gerctrail fire
/gerctrail electric
/gerctrail ef
/gerctrail aaa
/gerctrail bind minecraft:diamond_sword ice 0.08 1.02
/gerctrail bind minecraft:iron_sword fire
/gerctrail registered
/gerctrail unbind minecraft:iron_sword
/gerctrail restore
~~~

- 连续面内置 auric、ice、fire、jade、moon、void、blood、spectral；preview 加样式只模拟约 3 秒，不改战斗路由。使用已有调色、边缘与流速，不改变全局材质、原始透明度或后处理。bind 自动进入 registered，未绑定武器在该独占模式不出刀光；重启客户端后绑定不持久。electric 是旧电弧系统，不是连续面。ef、aaa 仅切换现有渲染层，需要武器本身支持。
- full=EF 面 + 已批准的流金离面系统；niagara=完整原生系统及 setBladeSegment。两者和 electric 都要实际加载并由 ABI 记录与审核放行，条件失败保留旧样式，不制造假批准。仅有本次隔离包时先用 auric。若想自由叠加，先 restore，再用 gerclayer 和旧接口。
- 查看 GercSlashTrails、GercNiagaraRegistry、GercSweptMesh、GercNiagaraTrails、mesh/GercSlashSheet 和 mixin/mods/client/lumenfx。EF 以粒子身份分轨，主副手由 TrailInfo.hand 解析，顶点顺序 S0/E0/E1/S1；不要用相机朝向替代。换样式清理该轨迹，不 stopAll；同屏不同调色按材质分批，绘制后恢复资源包中的默认值。切换/换物品、暂停/重载、死亡、跨维度、多人同时挥扫都要检查残留。
- 光影：复用 GercShaderpackDetection.shadowPass() 跳过阴影 pass，保持 AFTER_PARTICLES 快照、AFTER_LEVEL 回放、LEQUAL、无深度写入、双面透明。不要强制切回主 FBO；GercSweptGlow 在外部目标或深度不匹配时可跳过。独立网格 Glow 与按 Effect ID 的 Niagara exposure → contrast → bloom 不等同。保留 SceneDelta、透射、窗口缩放和 HDR 路径。`/gercshaderpack on` 后看 `/gercshaderpack` 和 `/gerctrail status`。对照无光影与 Complementary，同地点分别测明暗、遮挡、F11、窗口缩放、重载和多次连击，记录日志与截图；不得凭烘焙成功宣称已完成光影实机验收。

## 本次证据及发布边界

UE 主体实拍：关闭 Bloom 和离面发射器，40 步 × 1/120 s，末帧 34 粒子、92 cm，画面内部抽样未见暗洞。3 个系统重载有效，5 张参与渲染的纹理回读一致。正式目录与临时宿主各隔离导出 38 个文件、逐字节一致。2 个效果、6 份 USH、6 条独立 Pipeline；本次独立烘焙 6/6，OpenGL/Vulkan 共 12 个 SPIR-V，Publisher 只读预检新增 62、改写 0、通用保护 7、旧预设 0。以上数字是这个样例的基准，不是后续所有资产的硬编码条件。台账必须区分“UE 实拍 / 真实游戏 / 隔离产物 / 正式发布”。

未获发布许可停在这里。**不要把隔离成功标记移入共享库**。若明确获准发布，先读 ue2mc.txt 与当前 libraries.json；ExpectedEffects 只用于检查，effects 的合入、Bake、Audit、Publish 都按整库处理。核查旧 electric 文件哈希与差异，备选为单独经确认的测试库。正式发布与 ABI 是两道独立授权：只有用户确认发布才可写候选，再逐 Source Review，核对候选 SHA、版本与 Pipeline 后单独征求批准。绝不能用改白名单、改引擎头、直接复制 compute 资源等手段绕过。

每轮结束把新的可复现缺陷、修复和一条验收证据追加在这里。个人 Skill 只负责导航；本文件是长期经验的唯一主版本。

## 2026-12-19 · Lyra → Opal：星轨制作与兼容基线

**先读再动。** 后续 GERC 刀光、UE Niagara、EF 或 LumenFX 任务先读本节，再按任务读个人 `gerc-slash-vfx`、`unreal-vfx`（core/layers、fx-trail、fx-orbit、ue-compatibility）及 `vfx-concept-to-niagara`。同时核对本目录 ue2mc.txt、ue5.5auto_workflow.txt 和 bb_blender_ef_workflow.txt。用 UE MCP 核对当前项目 / 资产，不把查询当编辑。用户确认 Lyra 的开关光影路径能显示；Opal 仍需同机实测。

1. 设计：银白仅留给锋刃与局部星光，雾蓝→暖粉用半透明中间色承托。连续底色与侵蚀细节分开；旧主材质计算了 Base 但没用进最终输出，独立 GL 编译时 Sampler0 被优化掉。别把发光阈值当透明度。细分整张扫掠面只会加密折纹，禁止用来替代原生 Ribbon。参考雷电的分工，不给星辰绑定 ELECTRIC_SOURCE。
2. 工程：隔离 UE 5.5.4 同包名 /Game/GERC/VFX/Weapons/SlashTrail/Astral；不要把同名包直接盖到用户工程。Opal 新遮罩、材质与 Ribbon（Width 82、Lifetime .208、Rate 195），重开 valid=1，VerifySweep 41 粒子、width 82。仅迁移比对后的 CPU spawn 常量及 Base/Flow PNG，保持生产的常量槽和 PNG 元数据读取方式，重算 sha256。新导出 GPU USH 有差异，不混用未重新烘焙审核的版本。禁止盲目替换整个 JSON、跳过 ABI 或将孤立 SPV 合入。
3. MC：GercNiagaraTrails 双实例由 EF 主副手刀根刀尖驱动，独立 accents 漂移，主实例 -81 禁止重复 Sprite，-80 无装饰回退。GercSlashTrails.configureAstralPost 使用 GercNiagaraStyle 注册 source 及 GercNiagaraPostApi.bind 绑定 effect。主层轻 pulse，星点快 pulse；分开设置曝光、色散、Bloom。实际执行还受开关、manual profile、ScenePolicy 影响；不能把 bind 或 GLSL READY 等同于泛光已生效。
4. 兼容：保留 GercSweptMesh 的 AFTER_PARTICLES 同帧矩阵快照、AFTER_LEVEL 延迟回放、阴影跳过、深度与状态恢复，不强绑外部 FBO。星座链接 u=3、星点 4..5、光影辅助丝 6..7（沿带流动）、离面棱晶 8；Java 和 core Shader 必须成对修改。不动雷电、全局 HDR 或独立 Glow 保护。
5. 验证：UE 重开/粒子回读 → 导出比对 → 独立编译与同机位材质前后帧 → Java 17 `gradlew.bat --offline build` → 比较 JAR 条目及旧生产包哈希；仅在当次获准、游戏退出后备份替换并复核。测试 `/gerctrail astral` + `/gerctrail status`，同动作开关 Comp、明暗背景、镜头转向、短长武器、主副手、连击/停发、F3+T、F11。验收看中心覆盖、星点前后遮挡、是否过曝、是否拖影或串色。独立预览不包含实际后处理，不代替游戏验收。

## 2026-12-21 · VesperBloom：不要把刀光的全部细节画在一张 EF 面上

**先弄清要看什么。** 用户要保留星座连线、连续的蓝白锋口与粉紫星云过渡。旧图的问题是整条纹理随 EF 的长度伸缩，形成等距亮线；隔离版初稿又有径向暗带。定开口和中间调，再分配高光；不靠加亮、加白点或加密三角形来解决。主带、短回声、离面星尘与环绕流光应有不同运动、深度和寿命。旋到接近侧视时，检查星点是否越过轮廓、流光是否从前面绕到后面。参考 Electric 的发射器分工，不给 Vesper 复用 Electric Source。

1. **先查真实来源。** `gerc-slash-vfx` → 本节与 Lyra → Opal → `unreal-vfx` 的 `core/layers`、`fx-trail`、`fx-orbit` 和 `ue-compatibility`，配合 `vfx-concept-to-niagara/references/spatial-design.md`。查本地 LumenFX `aesthetics-timing-and-performance.md` 的轮廓、明度与分层原则。本轮公开检索未返回可用内容，不把网文当验证。正式工程用 MCP 查版本、项目和系统路径；节点、渲染器、粒子回读走隔离 `GercSlashCommandlet`，不是 MCP 的资产列表。隔离插件与正式插件的 `GercSlashCommandlet.cpp` 不同，不能整文件覆盖正式生成器。
2. **UE → 导出。** UE 5.5.4 同包名隔离制作 `/Game/GERC/VFX/Weapons/SlashTrail/VesperBloom`，31 个 `.uasset` 与正式工程逐个 SHA 一致。`_Body` 为 2 条 CPU Ribbon，`_MC` 为 2 Ribbon + 3 GPU Sprite，`_Accents_MC` 为 3 GPU Sprite + 1 个 CPU Mesh。三个系统重载 `valid=1`。主体 40 步 × 1/120 s，主发射器 38 粒子、宽度 98 cm；顶/侧 SceneCapture 只拍了主体。复用 Cloud_Blur、FractalNoise 与 Helix 网格；Oodle 导出的 LFMH LOD0 为 1584 顶点、528 三角形。`NE_Astral_*` 是历史发射器名，按 JSON 的 source、renderer、material 和 fragment_shader 查归属，不能按文件名猜。
3. **轨迹与材质。** 14/8 点闭合 Custom 截面沿 EF 主副手刀根刀尖扫掠。UE UV0 控包络，UV1 距离平铺（168/117 cm → 1.68/1.17）；EF `UV0.y` 表示截面位置，`UV2.x` 用 512 倍有符号短整数传累计弧长。两路周期涡流使用不同频率与相位，避免同一列噪声贯穿刀腹。回声有独立偏移和短尾；三道彗光用四边形截面的短轨道及插值亮点，不能用贴图星点代替。断轨要清掉主、副、彗光连接和弧长，降采样也要查跳过的原始边。静止不出面，按粒子身份判断原生实例存活，不能因注册表存在就压暗 EF。
4. **Java 分层。** 客户端 `GercVesperMaterial` 的 BASE、ECHO、SPARK、DUST、STREAK、HELIX，按通道调用 `get/set/reset`；`Settings(普通增益, 光影增益, 不透明度, 速度, EF发光权重)`。EF `GlowPass` 只对发光重绘使用权重。Niagara `MaterialInstance.runtime_parameters` 走 `Instance.setRendererVector("User.Vesper…", gain, opacity, speed, enabled)`，第四分量是主体同名 Sprite 的去重门，不是泛光。伴随实例缺失时恢复主体 Sprite；关闭增益同时置零透明度。分片后处理 `GercNiagaraPostApi.bindRenderer(source, fragment, chain)` 只对能取到 owner 与 GPU material 的批次有效；preview 优先，未命中沿用 effect/source。CPU Ribbon/Mesh 不宣称经 GPU 分路；通过材质与 EF 发光单独控制。`style / bloom` 仍受项目开关、帧预算、透射与手动配置约束。

```java
// 客户端调试示例，不改整库，不影响其他 palette。恢复用 GercVesperMaterial.reset(layer)。
var layer = GercVesperMaterial.Layer.ECHO;
GercVesperMaterial.set(layer, new GercVesperMaterial.Settings(.79f, .84f, .89f, .31f, .8f));
var source = GercNiagaraRegistry.VESPER_ORBIT.source();
var dust = new net.minecraft.resources.ResourceLocation("genshinerc", "lumenfx/effects/ns_gerc_vesperbloom_accents_mc/material_1");
GercNiagaraPostApi.bindRenderer(source, dust, GercNiagaraPostApi.chain().exposure(-.28f).bloom(.25f,.46f,2.05f).build());
```

5. **光影保护。** 沿用 AFTER_PARTICLES 同帧矩阵快照、AFTER_LEVEL 回放、阴影跳过、LEQUAL、无深度写入及状态恢复。Vesper 自动光晕使用 `GercSweptGlow` 的 extract → 2 轮双向 blur → composite，普通/光影增益 .40/.18、半径 1.88、阈值 .53。与 Astral 同屏时分开默认配置，手动配置仍单次合批。外部 FBO、深度、MSAA 或视口不匹配必须跳过，不强绑主 FBO，不依赖 Bloom 才显示。`/gerctrail status` 的 `vesperNiaReady` 是资源条件，`vesperNiaTracks` 是活跃主实例数；Glow 的 frames、skipped 看挥刀前后增量，临时自动配置恢复后 enabled=false 不代表未执行。
6. **实际测过。** JDK 17 `gradlew.bat --offline --no-daemon build` 成功，Gradle `test NO-SOURCE`；另测成品 JAR 六层独立 set/reset、5 个非法参数被拒。RTX 4070 / OpenGL 4.6 合成轨迹离屏探针覆盖短/长/标准/竖向、静止与跳变。1120×560 同一正视帧用项目原始网格 Glow shader，初次亮部调校 RGB 均 ≥249 的像素 1164，降低锋线发光贡献后 164；开关 Bloom 任一通道差 >4 的像素为 58092，不能外推到光影包或游戏。9 个经 Publisher HDR 保护的片元程序用测试顶点输入绘制、时间与不透明度生效，Helix 用真实导出 LOD0；这不是加载游戏运行时。独立烘焙 6/6，逐 USH、program、index 及 OpenGL/Vulkan 共 12 个 SPIR-V 比对。正式 Publisher 已加 `unreal/mesh_<16hex>` → 描述符 + 同 ID 的 LFMH v1 LOD 校验，原向量场分支不变，8 个损坏样本被拒。对本次隔离包运行正式脚本 `-RequireVulkan -PlanOnly`：78 新增、0 改写、9 保护。隔离包不是整库审核结果。
7. **发布前必须处理的真实差异。** 两个新 Source 运行 `Approve-GercNiagara.ps1 -Mode Review` 提示 `Missing ABI candidates`。本机 `gerc-profiles` 无 `abi-approved.json`，而 Java 已有两组 Astral；此时直接 Generate 或 Approve 可能丢失已有注册。先找回原始审批记录或另行核验旧系统，不反推、伪造或清空批准表。`mcue_preview` 当前只有 Electric；其正式 manifest 的旧 JSON 和 material_0/1/2 共四项与本地哈希不同，整库发布前必须逐项复核，不能拿预设覆盖。先取得发布许可，保护旧登记与 Electric，校验正式整库 Bake、Audit、Publish/WriteCandidates，再逐 Source Review，并凭本次候选 SHA 另行请用户批准 ABI；不把隔离成功标记移入共享库。
8. **验收。** 这次 JAR `38DD1D72355F6D73A66F8BE48F1CB654F2EEDD3604A6517629BAA7FD8E2861A4` 有 Vesper EF 回放与 API，无新原生 GPU 包；PCL 未替换 `BDD640AD569714AFE5F03F35C07BD106C8D55F650386F1E4632E9833AA48BAEF`。`arc_corona.fsh` / `material_0.fsh` 构建前后 SHA 前缀仍为 `CFEB8A8F` / `7CA7577D`，保留原工作区改动。证据见任务工作区 `outputs/VesperBloom/verification.json` 和 `work/vesper/revision/polish`。测试环境加载对应构建后用 `/gerctrail preview vesper` 看 EF，`/gerctrail vesper` 实挥，`/gerctrail status` 查状态，`/gerctrail restore` 恢复。批准并打包后再同机测试无光影/Complementary、短长刀、双持、遮挡、停发、连击、F3+T、F11 与 Electric；需单独授权备份替换生产包。


## VesperBloom R1 · 正式整库发布与审核（2026-12-21）

- 上节的隔离包已不是最新状态。使用版本化 `E:\CZone\ABN\AN\AN.2\UE5\asset\GERC-VFX-Source\SlashTrail\Releases\VesperBloom-r1\libraries.json`，通过正式 `Invoke-GercNiagaraLibrary.ps1 -ConfigPath <该路径> -Library vbr1` 依次运行 Plan / Bake / Audit / Publish -WriteCandidates，JDK 24；原 `effects` 仍指向较早的 mcue_preview，切勿用它覆盖整库。不要重跑 Publish 来完成批准，否则可能更换候选。审核以正式工具目录和本次实际 SHA 为准。
- 用当前 PCL 生产 JAR 逐一核对 96 份旧资源。整库原料是 60 个旧非 compute 文件 + 54 个新非 compute 文件；重烘 15 个 USH，30 个 OpenGL/Vulkan 二进制。初次 Audit 因重复处理 Astral 材质而拒绝。使用正式版本化预设保留 10 份原有 material_*，保留 arc_corona；配置备份 `profiles.before.json`。实际新增 78 份资源，旧 96 份零改写，另更新 library.json 修正历史偏差，复审 174 份相同。后续修改旧材质要同步核对 presets，禁止直接覆盖。
- 技术 Review 已逐 Source 通过，本次候选 `0e39a3a9b3ca9d66f19242ffd301095438578757148b5c936841657ede96f339`。批准之前，勿将未登记资源构建部署到游戏。旧 abi-approved.json 缺失，不能直接 Generate；复核候选哈希、全部资源、Java 存量与审批状态，在获明确许可后一次登记两个保留的 Astral 和两个新增 VesperBloom，Electric 只保留内置。若现场发生任何变化，重新评估。此记录不是批准或部署凭证。
- 发布核验单：`outputs/VesperBloom/Release-r1/Review.md`；脚本、发布前资源备份与核对数据：任务工作区 `work/vesper/release-r1`。

## VesperBloom R1 · ABI 批准及 PCL 部署（2026-12-21）

- 本节更新上一节的待批准状态。用户已明确批准候选 `0e39a3a9b3ca9d66f19242ffd301095438578757148b5c936841657ede96f339`。再次 Review 和整库 Audit 后，使用正式 Approve 脚本一次登记 Astral 和 VesperBloom 的主系统、Accents 共 4 组 12 条；保留内置 Electric 3 条，未修改 GercNiagaraAbiRegistry。审批记录 `abi-approved.json` SHA-256 `0582cb3dab94bc354936a1692026bae5a057af67c38272059162e140ec254212`，连同 `GercNiagaraApprovedBundles.java` 一起保留；后续不得按旧的“审批文件缺失”流程重新生成。
- JDK 17.0.16，`gradlew.bat --offline --no-daemon build` 成功，Gradle 自带 test 为 NO-SOURCE。安装普通 `genshinerc-0.1.0-beta.jar`，不是 `-all` 也不是 EF-only。游戏退出后已备份并同目录临时文件原子替换。安装包 SHA-256 `e7f3babdebed473e35cdbfb3de5cc3307c83924a258c80516043583af8deda36`，原件 `bdd640ad569714afe5f03f35c07bd106c8d55f650386f1e4632e9833aa48baef`。PCL 实例 `1.20.1-Forge_47.4.0-3`，备份 `gerc-backups/bdd640ad569714af.jar.bak` 在 mods 外。
- 直接回读已安装 JAR：174/174 资源通过，旧资源 96/96 逐字节相同，15 个 USH 和双后端共 30 个 SPIR-V 匹配。独立运行六层材质设置/重置和非法值拒绝测试。未启动 Minecraft，未做 Comp / 无光影实机验收。进游戏用 `/gerctrail vesper` 挥刀，`/gerctrail status` 区分资源就绪与活跃实例，`/gerctrail restore` 恢复切换前设置。证据见任务工作区 `outputs/VesperBloom/Release-r1/installed.json`。此部署记录不构成后续授权。

## VesperBloom R2 · 实战与预览的差异（源码与离屏验证，非生产部署）

- 依据：用户实机图 1–3 的硬折、重复亮边与混色，参考视频约 5.2–5.8 秒的主锋、淡回声、离面星体及图 5。R1 日志有 Niagara + EF、9 个片元程序 READY、MeshGlow 初始化与 ComplementaryUnbound_r5.8.1；这些都不证明每帧完成合成。不要从截图直接断言 EF 原生 UV 错误。
- R1 预览是理想轨迹，只绘制 EF。实挥还可能同时绘制 _MC 两条 CPU Ribbon，且 `hasVesper` 会切换 EF 透明度（.26/.58/1）。R2 默认仅保留一套宽带几何：按 UE 14/8 点截面沿 EF 的两条边重建主锋和回声；原生 _Accents_MC 仍负责三个 GPU Sprite 和 CPU Helix，光源只保留一盏。_MC 依然在库与登记表中，但默认挥刀不再额外启动它。未改动已发布的 174 项资源、ABI、Electric 或 Comp 矩阵/FBO 保护。
- `GercVesperPath` 保留 EF 的时间窗口，先切断无效边和明显折返，再做共用向心节点的 Hermite 插值、刀长归一和按距离重采样。使用保留下来的 TrailEdge 身份锚定 UV 与星座；同一帧发光和着色复用同一条路径。不能只多切线段。单系统多个 renderer 若有实际分路，也要检查对应分段而非只看 plan.mixed()。`/gerctrail status` 比较挥刀前后的 EF `frames/skipped/lastPass`、Vesper GPU `styleFrames/bloomFrames`。后两个数只统计分组合成的成功回执，不是全局 Bloom 开关。`lastPass` 属于共享的网格泛光，单人单效果测试为准。
- 用同一组 7 个非均匀合成采样点做对照，旧折线最大相邻方向变化 32.98°，新采样 2.50°。不同采样密度会影响这个量，它不是游戏 FPS 或动作流畅度测量。另测跳变、折返、静止、尾端移除、长短刀、竖斩与分层开关。8 个改动 Java 文件经 JDK 17 独立编译；未做 R2 Gradle build、生产替换或游戏验收。对照图和视频见工作区 `outputs/Vesper-R2`，仅实际 EF 绘制代码与网格 Glow 的离屏结果，无原生伴随粒子/真实 Comp。
- 获准构建安装后，先 `/gerctrail vesper` → `/gerctrail trace` → 10 秒内本地挥一刀 → `/gerctrail status`。trace 仅按需记录这一条轨迹最多 12 渲染帧，相对起点按 4096 倍量化，日志关键字 `[VesperTrace]`。工作区 `work/vesper/r2/replay.py <latest.log>` 提取最近一次，使用同目录的探针重新生成几何；相机、遮挡、游戏后处理不在记录内。测试无光影和 Comp、换手和变向。实战没验收前不要把这节视为已发布版本。

## Vesper R3 · 共享刀轨、独立粒子与双尺度泛光（2026-12-21，源码，非部署）

**美术基准。** 反馈图 2/3 中主锋和内侧回声同时读成多条亮线，图 4 急弯附近有明暗斜块；图 1 的雷电胜在短动作也有离面元素。先检查几何，再改亮度。只保留一条能读出运动方向的主锋，低频有色刀腹、外侧淡雾、独立点缀；不是所有发射器都再画一道沿刀纵向的亮线。短收刀不靠把同一张图缩成一小块，按实际移动距离触发独立的离面小爆发，静止不反复发射。参考视频约 5.2–5.8 秒的主次和褪色顺序，不把固定弧形当成任意武器路径。

**采样是共享渲染底层。** `GercBladePath` 替代原 `GercVesperPath`，不要把旧类一起恢复。`GercNiagaraTrails` 对所有 EF 武器的刀根刀尖用同一插值器；`GercSweptMesh` 的 SHEET 共有同一条历史路径构建器，普通面/原生 Astral 辅助/Vesper/Volt 共用；调试网格仍保留原始路径。没有动作名、武器 ID 分支，不修改 EF 碰撞、时间或第三方模组。连续性校验 → 分离明显折返/瞬移 → 成对向心 Hermite + 刀长约束 → 按刀长、弧长和切向转角配额重采样（单轨总上限 160 个区间）→ 重测距离 → 传递截面朝向并反向滤波。密集输入仍受上限约束；无效边不能跨接，真实折返不强行拟成圆。急弯优先保外刃，按内外轨速度收内侧宽度，双向限制宽度突变。体积带的 UV 随有效刀长缩放；贴图包络与流动频率分开。色彩与发光重复绘制必须共用同一帧采样，不能再生成一套宽 Ribbon。

**元素与管线。** `/gerctrail vesper` 使用闭合主截面 + 弱回声，保留 UE `Accents_MC` 的 Spark/Dust/Streak/Helix，三种 GPU 材质由 `configureVesperPost` 分别设 Style/Bloom。`GercVesperEmitters` 是新增 MC Java 运行时发射器而非新增 `.uasset`：棱晶双锥体和弯月短管从历史刀轨脱离，独立出生位置、寿命、漂移与自转；短程加密首批、总上限 36/轨。`GercVesperMaterial.Layer.PRISM / CRESCENT` 是 EF 专属通道，不得传入未声明的 Niagara MI。`/gerctrail volt` 可选暖色连续立体带 + 原 Electric 系统；`/gerctrail electric` 保留纯雷电模式，星辰不挂雷电。`/gerctrail preview volt` 只看连续基底。

**发光不要洗白整面。** 主截面正背两侧共享高光预算，着色器用单道平滑光脊、像素导数渐隐、低对比流动噪声；纵向彗线从刀面移除。`GercSweptGlow.Param.HALO` 是分给宽晕的能量份额，0 保留旧的单次合成。Vesper .63，Volt .51；一次 RGBA16F 提取、两轮可分离模糊分别合成近核与散射光，不为每粒子开 FBO。维持原光影矩阵/深度/阴影与外部目标保护和手动 Glow 优先级。`/gerctrail status` 观察 mesh lastPass 及 frames/skipped 增量；styleFrames/bloomFrames 仅代表 Niagara 的分组回执，非 EF 网格总发光量。

**IDEA 与受管材质。** 查 `lfx_material_coordinate` 而非给 void main 随意加返回值。已将 Electric material_1/2 的 switch + default 写成等价的 if 与函数末尾 return；原逻辑已有返回，本机 GLSL4Idea 1.25 的红线未现场复验。LumenFX include 展开后原 20 份与等价改写的 20 份都通过 OpenGL 普通栅格片元编译。本次未改审批表或历史 library.json。vbr1 174 项中正好上述两份内置 Electric 文件与基线不同，后续正式发布前须核对并同步版本化预设/源，不能直接重发旧库、跳过冲突检查或手改哈希。其余 16 份是已批准资源，仅留等价候选 `outputs/Vesper-R3/Managed-16-return-review.patch`，进入后续版本化审核再合入，不要盲目 apply。

**复查。** 同一组 7 个非均匀合成关键点，最大相邻刀尖方向改变量 R2 2.50° → R3 1.50°，指标受采样密度影响，不代表 FPS 或游戏实测。离屏检查 5 种刀长、短收刀、极短移动、主/副轨、转向、断段、静止、重复渲染不增粒子及寿命；不同切面需额外检查内侧自交、远近、多人与性能。工作区 `work/vesper/r3` 和 `outputs/Vesper-R3`。未做 R3 Gradle build 或替换；用户仓库持续更新，以当前 SHA 和日志为准。若实际姿态仍折叠，用 `/gerctrail trace` 后挥刀并读取 `[VesperTrace]`，按最新类适配回放，不要让用户逐武器配置。

R3 离线轨迹回放入口：在本次任务目录运行 `work/vesper/r3/replay.py <latest.log>`；已用合成日志检查输入解析与几何重放。此次游戏日志没有 `[VesperTrace]` 实际坐标，不能将探针称为实战录像。

## Vesper R4 · 曲面和 UV 先于材质（源码与离屏，不是部署）

- 现象：亮背景的转向处有尖角、内侧有斜块，锋口在几何边界突然结束。不要把“中心线平滑”当成“网格连续”。先用同样的根尖、视角和时间窗口拆看无纹理截面、着色无泛光、主体泛光、完整装饰。游戏里 `/gerctrail vesper` 之后再 `/gerctrail view surface`（纯曲面）、`view base`（无装饰有网格光）、`view raw`（装饰保留，关 Vesper 网格光，不强关 Niagara 后处理）、`view full`（默认）。切换时只清 Vesper 的伴随实例，等上一刀余辉消退。`/gerctrail status` 中 ACTIVE 与 lastBands=3、frames 增量才表示三次网格合成成功；screen=true 表示归一化主颜色缓冲的外晕使用余量混合。GPU styleFrames/bloomFrames 是独立的 Niagara 回执。外部 FBO/深度不兼容时继续跳过，严禁抢绑主帧缓冲或修改全局色调。
- `GercBladePath` 提供武器共用历史；`GercBladeSurface` 负责体积刀带的实际网格。UE 14/8 点是控制多边形，按周期三次 B 样条生成 28/12 点，控制截面的中心、宽和厚一起按物理距离平滑，保端点，不跨断轨。按成形后的正反肩线弯折局部插入成排截面（每段最多 64 排）；同帧主绘和发光用同一份 Grid，结束释放。V 取真实横向位置，U 沿已生成的肩线重测。UV1 利用 NO_OVERLAY 传角标及局部扭曲，UV2 两个 short 传累计距离 ×2048。片元依赖 MC 四边形的 00→11 对角拆分做局部逆双线性校正。非共面用局部近似，退化/翻转回退；不得承诺消除所有相机投影自交。若格式/索引变化，要同步改 Java、VSH、FSH 及探针。
- 颜色：亮脊内移到截面宽度约 77%，为外端羽化留空间；按真实几何入射和朝向衰减，刀腹只托中间色。`GercVesperMaterial.setBloom(boolean, Profile)` 可改普通和光影的专属参数；手动网格配置优先。三层光共享同一份 RGBA16F 发光和临时缓冲，第三层独立染色；归一化目标只给外两层使用 GL_ONE_MINUS_DST_COLOR，浮点目标保留加法。新 WISP 是离面螺旋短管，NOVA 是相交星芒，属于 MC 程序化发射器，各有材质/光能参数，未新增 UE 资产。仍只给原生 Accents 传四个已声明的变量。星辰、尘、流光用 bindRenderer 的不同 Style/Bloom；不要把参数设置或预览称作游戏实测。
- 核验目录 `outputs/Vesper-R4`，工作区 `work/vesper/r4`。合成急弯最外轨最大相邻方向差 20.39° → 4.50°，160 → 204 区间；近景另一条 2.86° → 2.88°，并非所有路径都有收益。更多四边形与第三轮模糊需实机检查开销。验证闭合、边共享、UV 单调、退化分支、10 材质通道、颜色与发光复用、近景透视和明暗场。原始截图无 trace，无法判断真实采样、渲染排序和光影包最终曝光。下次 `/gerctrail trace` 后挥刀，`work/vesper/r4/replay.py <latest.log>` 重建记录几何；日志不含镜头/场景。未运行 Gradle、未启动或替换游戏。没有改动既有 Niagara 审批资产。公开资料检索未取得可核验正文，本轮结论以本机源码、技能与对照为准。

## Vesper R5 · 共享历史轨迹圆角化（R4 美术不变）

- 用户认可 R4 的发光、离面星群、星座与细节。出现头顶尖角时先锁定美术，别再改曝光、增加细分、换纹理或按武器填弧度表。R4 的短窗最多单侧 8 点，采样很密时只覆盖一小段距离，仍容易保留急弯。区分三种线：实际光带轮廓、独立的星座连线、相机投影自交。
- `GercBladePath.build` 只处理消费它的 EF 视觉历史，非 EF 碰撞、动画和即时 Niagara 挂点。先断轨、按局部时间裁头尾，再按双轨度量等距化。`fair` 固定两端，对相对刀根、单位刃向及其点积共同做四次隐式扩散，尺度随刀长和可见距离取平滑最小值（两者中较小者，0.44 刀长与 0.21 可见长度）。允许中间点偏离急弯。用刀根与方向的协方差/方向方差估算局部旋转力臂，补回被平均掉的旋转半径，保持刀长；再按成形距离重排，给曲面、UV 和沿轨点缀使用。起止锚点、真实反向分段、瞬移与翻刃保护沿用；不跨越断段强行画弧。不是所有 EF 第三方渲染器都走这条链。
- 验证：工作区 `work/vesper/r5` 中 `check.ps1 R4 movie` 和 `check.ps1 R5 movie` 依次跑留存快照，再用 `stats.py`、`metrics.py`、`demo.py`。每条最终网格轨按刀长归一，沿弧长取相距 0.12 刀长的连续三点，滑动 300 个窗口，比较两条弦的最大转向，不用相邻顶点角冒充平滑度。合成 90° 转向（刀长 1.45）外轨 44.04° → 15.54°，内轨 44.05° → 11.76°，126 → 115 排。代价是此例视觉刀尖路径到原始折线的最大最近距离约 0.159 刀长；动作与判定不改。螺旋外轨 6.36° → 6.23°。额外测 70/105/119°、左右镜像、短刀、长柄、局部旋转及时间窗滑动。结果 `outputs/Vesper-R5` 是隔离 Java 探针与真实 GLSL 离屏，非 MC 录像，未做 Gradle 构建或部署。实机若仍有尖顶，先 `/gerctrail vesper` → `/gerctrail view surface` → `/gerctrail trace` 并在 10 秒内复现，结束 `/gerctrail view full`；用真实坐标区分分段、急弯和透视。

## Vesper R6 · 长挥的尖顶与镜头回放

- 用户仍在 R5 实机看到头顶尖角。检查时生产包与 build/libs 普通包同哈希，包里已有 diffuse/fair/resample；旧聊天显示 R4 是固定文案，不能据此判断部署。R6 后 `/gerctrail vesper` 与 `/gerctrail status` 都有新标记。R5 探针短折线路径的改善不等于长距离挥舞实机验收。保持 R4 美术及光影回放不动。
- `GercBladePath.roundSweep` 在每条已断段、裁时、等距的视觉路径上，用刀身 89% 作为亮肩近似。平滑段位移和速度，重新积分、摊平端点误差，同尺度平滑刀身朝向；仅移动外沿会把折角留在内沿。按可见行程分散转向，多圈和极长轨迹缩小窗口；整段共用修正强度，偏移很小或轴向不可靠时退回 R5。0.40 刀长限制的是重采样前新增的肩线修正，不是相对原始 EF 的总偏差；长挥合成例中最终视觉刀尖至原折线最远约 0.44 刀长。不要把可视化路径用于命中。保持头尾、瞬移、翻刃和反向断段，没修改即时 Niagara 挂点。
- 新增排查：运行 R6 后 `/gerctrail vesper` → `/gerctrail trace`，10 秒内复现一次，最多 12 个样本，间隔至少半 tick。仅手动记录在本机 `[VesperTrace]`，含相对根尖、分段数、窗口尺寸、相对原点的列主序 clip 矩阵，不写绝对相机位置。工作区 `work/vesper/r6/replay.py <latest.log>` 在已有 R6 Probe 的基础上回放到 `probe/trace-*.png`；白为外轨，红为内轨，蓝紫为肩线。只看轮廓，不能还原遮挡、光影包最终图像或不同 tick 间的全部运动。先判断是否同一条 stroke，再区分三维转折与投影压缩。旧日志无矩阵只能回放几何。
- `outputs/Vesper-R6` 为合成对照，不是用户截图轨迹实测。48 组几何，长挥 roof 合成例外轨固定窗口转角 14.53° → 5.93°，内轨 52.17° → 9.94°，169 → 161 排；25 个模拟视角下 roof 双轨改善，tilt 内轨 22/25 改善，极端侧视仍可能重叠。参见 `work/vesper/r6` 里的 Bend.java、stats.py、projected.py。隔离 javac、闭合网格、UV、GLSL 离屏及合成日志回放通过。未运行 Gradle、未替换生产包、未启动游戏。

### 无光影原版云遮挡刀光：SHEET 与 preview 的同帧回放

- Forge 47.4.0：`LevelRenderer.AFTER_PARTICLES` 之后才画云；`GameRenderer.AFTER_LEVEL` 在世界合成后、第一人称清深度前。透明刀光不写深度，过早画会被远处云颜色覆盖。`GercSweptMesh.render` 统一在前者保存当帧 pose/normal、相机、投影、modelView，在后者回放一次并在 finally 清引用。其他调试模式不主动延迟。
- 有快照不代表启用光影。`WorldFrame.shaderpack` 固定当帧检测值；`shaderpackReplay()` 控制 Astral、Vesper、Volt 的材质、光晕和辅助几何。保留阴影跳过、矩阵恢复、LEQUAL 和无深度写入，不关闭深度、不强绑主 FBO。这里修的是远云覆盖近刀光，真正处于刀光前方的云或地形仍可以遮挡。
- 复验：关光影，分别用快速/高品质云和极佳画质，在天空、云层下及墙角对照 `/gerctrail preview vesper` 和 `/gerctrail vesper` 实挥；近刀光应盖住远云、墙后刀光不穿墙，检查连击不重影、切换视角和 F11 后矩阵不漂移。再开光影复查三套材质、阴影及 Glow，最后 `/gerctrail restore`。记录实测画质和截图，不以静态顺序代替验收。
