# GERC · 从概念到可验证的 UE 刀光

适用范围：GenshinERC 1.20.1 / Epic Fight 双边武器轨迹 / UE 5.5 Niagara / LumenFX。记录于 2026-12-18。以下是本机实测基线，不是固定提交、固定参数或下次执行的授权。旧 electric 与流金是两个独立系列。

## 从这里开始

1. 读本文件；再按任务查同目录的 [ue2mc.txt](ue2mc.txt)（库、材质保护、Publisher、ABI）、[ue5.5auto_workflow.txt](ue5.5auto_workflow.txt)（编辑器自动化）及 [bb_blender_ef_workflow.txt](bb_blender_ef_workflow.txt)（骨骼、动作、主副手和轨迹）。用户要实际制作就不要止于方案。先记录 git status、当前提交、UE Build.version、目标目录、已有资产与本地修改。只检查要改的文件，不要 reset，也不要因为 HEAD 更新而退出。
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
- 光影：复用 GercShaderpackDetection.shadowPass() 跳过阴影 pass，保持 AFTER_PARTICLES、LEQUAL、无深度写入、双面透明。不要强制切回主 FBO；GercSweptGlow 在外部目标或深度不匹配时可跳过。独立网格 Glow 与按 Effect ID 的 Niagara exposure → contrast → bloom 不等同。保留 SceneDelta、透射、窗口缩放和 HDR 路径。`/gercshaderpack on` 后看 `/gercshaderpack` 和 `/gerctrail status`。对照无光影与 Complementary，同地点分别测明暗、遮挡、F11、窗口缩放、重载和多次连击，记录日志与截图；不得凭烘焙成功宣称已完成光影实机验收。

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

