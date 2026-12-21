# 正式 UE 特效制作与导出操作手册

## Step 1：在 UE5.5 制作 Niagara

工程：

```text
E:\CZone\ABN\AN\AN.2\UE5\project\Effects\MyProject.uproject
```

例如制作：

```text
NS_SlashTrail_Water_MC
```

或者：

```text
NS_GERC_PostTest_01
```

先保存 Niagara System、关联的材质实例、纹理和其他依赖资源。

---

## Step 2：使用已经修改的 LumenFX Exporter

插件路径：

```text
E:\CZone\ABN\AN\AN.2\UE5\project\Effects\
Plugins\LumenFxExporter
```

根据你的实际插件源码，现在已有以下工作模式：

- Validate
- Bake
- BakePublish
- 以及原有普通导出路径

插件设置中，已经存在：

```text
Project Settings
    → Plugins
        → LumenFX Exporter
```

其中 GERC Integration 的默认入口是：

```text
E:/CZone/ABN/AN/AN.2/UE5/asset/
LumenFX-ShaderBake/Invoke-GercEditorExport.ps1
```

对应配置：

```text
E:/CZone/ABN/AN/AN.2/UE5/asset/
LumenFX-ShaderBake/gerc-profiles/libraries.json
```

PowerShell：

```text
pwsh.exe
```

这些是插件源码已经定义的默认值，实际编辑器设置仍以你本机保存的配置为准。

---

## Step 3：导出到预览资源包

当前资源库对应：

```text
E:\CZone\ABN\AN\AN.2\UE5\asset\mcue_preview
```

这个目录是资源包根目录，内部应当包含：

```text
mcue_preview/
├── pack.mcmeta
└── assets/
    └── genshinerc/
        ├── lumenfx/
        ├── shaders/
        └── ...
```

目前 electric 的实际原始资源文件是：

```text
assets/genshinerc/lumenfx/effects/effects/
ns_slashtrail_electric_mc.json
```

注意这里存在两个 `effects`：

```text
lumenfx/effects/effects/
```

这是符合当前注册 ID 的。

因为：

```text
lumenfx/effects/
```

是加载器的固定目录。

后面的：

```text
effects/ns_slashtrail_electric_mc
```

才是你的资源 ID 路径。

不要擅自删掉其中一个 `effects`。

---

## Step 4：检查资源库

直接在 PowerShell 运行：

```powershell
pwsh -NoProfile -File "E:\CZone\ABN\AN\AN.2\UE5\asset\LumenFX-ShaderBake\Invoke-GercNiagaraLibrary.ps1" -Mode List
```

检查：

- effects
- Enabled
- Source
- Vulkan
- Last bake
- Baked pack

这个步骤不会执行正式发布。

---

## Step 5：检查烘焙计划

```powershell
pwsh -NoProfile -File "E:\CZone\ABN\AN\AN.2\UE5\asset\LumenFX-ShaderBake\Invoke-GercNiagaraLibrary.ps1" -Mode Plan -Library effects -JavaExe "C:\Users\ShiHaomiao\.jdks\temurin-17.0.20.1\bin\java.exe"
```

这个步骤将调用：

```powershell
Bake-GercNiagara.ps1
    -PlanOnly
```

适合刚从 UE 导出完，还不确定资源是否适合烘焙的时候先检查。

---

## Step 6：执行烘焙

```powershell
pwsh -NoProfile -File "E:\CZone\ABN\AN\AN.2\UE5\asset\LumenFX-ShaderBake\Invoke-GercNiagaraLibrary.ps1" -Mode Bake -Library effects -JavaExe "C:\Users\ShiHaomiao\.jdks\temurin-17.0.20.1\bin\java.exe"
```

这一步执行实际 GPU Shader 烘焙。

底层会调用：

```powershell
Bake-GercNiagara.ps1
```

并要求本次烘焙生成新的结果记录，然后验证烘焙产物。

它不会继续执行正式 Publisher。

结果目录受到限制：

```text
LumenFX-ShaderBake/
└── stage/
    └── effects/
```

现在的统一工作流还检查了：

- 输入资源路径。
- 资源库 ID。
- 原始特效数量。
- 烘焙产物目录。
- Compute Shader 程序。
- Artifact 哈希。
- 固定的烘焙引擎标识。

不是简单地从预览目录复制文件。

---

## Step 7：执行发布前审核

```powershell
pwsh -NoProfile -File "E:\CZone\ABN\AN\AN.2\UE5\asset\LumenFX-ShaderBake\Invoke-GercNiagaraLibrary.ps1" -Mode Audit -Library effects
```

这个命令先获取已成功烘焙的资源库，再调用：

```powershell
Publish-GercNiagara.ps1
    -PlanOnly
```

完成发布前检查。

如果提示：

```text
No successful bake result for effects
```

说明当前没有可接受的成功烘焙记录，需要检查上一步的 Bake 是否成功以及正式成功标记是否生成。

如果提示 `source changed`、`hash mismatch` 等，则应重新进行 Bake，而不是跳过验证。

---

## Step 8：发布正式资源

确认需要更新 Minecraft 正式工程时，再执行：

```powershell
pwsh -NoProfile -File "E:\CZone\ABN\AN\AN.2\UE5\asset\LumenFX-ShaderBake\Invoke-GercNiagaraLibrary.ps1" -Mode Publish -Library effects -WriteCandidates
```

这个步骤会实际修改 Minecraft 项目的正式资源。

而不是只修改预览资源包。

---

## Step 9：日常最常用的一键命令

以后从 UE 完成普通导出，并确定要进行正式烘焙及发布时，可以直接用：

```powershell
pwsh -NoProfile -File "E:\CZone\ABN\AN\AN.2\UE5\asset\LumenFX-ShaderBake\Invoke-GercNiagaraLibrary.ps1" -Mode BakePublish -Library effects -JavaExe "C:\Users\ShiHaomiao\.jdks\temurin-17.0.20.1\bin\java.exe" -WriteCandidates
```

这才是你现在应该优先记住的组合命令。

实际执行顺序：

```text
读取 libraries.json
    ↓
定位 effects 资源库
    ↓
读取 mcue_preview
    ↓
Bake-GercNiagara.ps1
    ↓
生成本次烘焙结果
    ↓
校验源文件及产物
    ↓
Publisher -PlanOnly
    ↓
正式 Publisher
    ↓
写入 GERC 工程
    ↓
生成必要的候选记录
```

注意：

`-WriteCandidates` 不等于批准所有新 ABI。

你插件源代码中的正式提示已经明确写了：

```text
Unknown ABI candidates will not be approved automatically.
```

所以遇到新 UE 特效产生新的未知 Pipeline 时，还需要审核候选并确认兼容，不能为了消除报错直接放行所有 ABI。

---

## 九、UE 编辑器按钮和命令行是什么关系

根据 `temp3.txt` 中插件的实际代码：

```cpp
FReply SLumenFxExportDialog::OnGercPublishClicked()
{
    return StartExport(TEXT("BakePublish"));
}
```

并且当请求模式为 `BakePublish` 时：

```cpp
GercArgs += TEXT(" -WriteCandidates");
```

说明你之前实际上已经把部分统一工作流接到了 UE 编辑器界面上。

| 操作 | 预期职责 |
|---|---|
| 普通 Export | 原始资产导出 |
| Export + Check | 导出并检查 |
| Export + Bake | 导出并烘焙 |
| Export + Publish | 导出、烘焙、发布 |
| 命令行 BakePublish | 对已经导出的资源包执行烘焙及发布 |

因此如果 UE 编辑器的 `Export + Publish` 按钮已经完整执行成功，就没有必要再额外执行一次 `BakePublish`。

不过本次附件没有 `Invoke-GercEditorExport.ps1` 的完整正文，所以编辑器入口如何处理选中的单个 Effect ID、增量导出以及 Library 参数，仍需下一步核实，不能把它当成已经验收通过。

---

## PS：temp5.txt 已经核对完成

现在你之前制作的 UE5.5 导出、Shader 烘焙、材质矫正、正式发布、ABI 审核这套工作流基本已经梳理清楚了。

而且发现了一个需要注意的地方：你的工具链已经具备自动矫正能力，但本次检查没有发现统一工作流生成的成功烘焙记录。

这不代表以前的 electric 没有烘焙成功，而是说明还不能确认后来增加的统一工作流已经完整运行过。

所以接下来不用重新开发导出工具，优先实际跑通它。

---

## 一、最终确认：你的 UE5.5 特效制作工作流

你现在的整个工程实际上分为四大部分。

```text
┌───────────────────────────────────────────────┐
│              Unreal Engine 5.5.4              │
│                                               │
│  Niagara / Material / Texture / Vector Field   │
└──────────────────────┬────────────────────────┘
                       ↓
┌───────────────────────────────────────────────┐
│              LumenFxExporter                  │
│                                               │
│  原生纹理导出 / UAssetExport / C# Compiler     │
│  UE5.5 资产兼容 / 编辑器工作流集成              │
└──────────────────────┬────────────────────────┘
                       ↓
                 mcue_preview
                       ↓
┌───────────────────────────────────────────────┐
│             LumenFX-ShaderBake                │
│                                               │
│  Bake → 校验 → 材质矫正 → Publish → ABI 审核   │
└──────────────────────┬────────────────────────┘
                       ↓
┌───────────────────────────────────────────────┐
│                  GenshinERC                   │
│                                               │
│  LumenFX Runtime / UE5.5 ABI / Niagara         │
│  EF 轨迹 / 独立网格 / 动态光 / 有序后处理       │
└───────────────────────────────────────────────┘
```

这个结构可以继续维持，不需要再把本地修改过的工具全部集成到 Minecraft 模组内部。

---

## 二、你之前忘记的「矫正处理」已经找到了

这是本次附件里最重要的发现。

在你的：

```text
E:\CZone\ABN\AN\AN.2\UE5\asset\LumenFX-ShaderBake\Publish-GercNiagara.ps1
```

里面已经实现了：

```powershell
function Get-GercEffectProfile
```

以及：

```powershell
function New-GercProtectedShader
```

也就是说，之前 AI 帮你制作的通用特效材质矫正，是在 Publish 发布阶段进行的。

不是要求你每次在 UE 编辑器里面手动修改材质。

### 1. 通用 HDR 高亮保护

你现有的发布工具中，实际存在以下 GLSL：

```glsl
vec3 gercProtectEmission(vec3 sourceColor) {
    vec3 c = max(sourceColor, vec3(0.0));
    c *= vec3($R, $G, $B) * $Exposure;
float peak = max(max(c.r, c.g), c.b);
const float knee = $Knee;
const float headroom = $Headroom;
if (peak <= knee) { return c; }
float excess = peak - knee;
float mapped = knee + headroom * (excess / (headroom + excess));
return c * (mapped / max(peak, 0.000001));
}
```

这就是你之前要求的通用高亮保护。

采用的是保持 RGB 比例的峰值软压缩，而不是针对某一种电弧颜色进行定向矫正。

当前默认参数：

```json
{"enabled": true, "exposure": 1.0, "knee": 1.0, "headroom": 5.0, "tint": [1.0, 1.0, 1.0]}
```

对应理论映射：

| 原始 HDR 峰值 | 保护后的峰值 |
|---:|---:|
| 0.5 | 0.5 |
| 1.0 | 1.0 |
| 2.0 | 1.83 |
| 5.0 | 3.22 |
| 10.0 | 4.21 |
| 50.0 | 5.54 |
| 100.0 | 5.76 |
| 无限增大 | 趋近 6.0 |

这样可以避免 UE 中非常高的 Emissive 数值直接进入 Minecraft 后，造成纯白过曝。

而且这一层和我们现在新增的艺术后处理是不同的职责：

| 层级 | 目的 |
|---|---|
| 材质 HDR 保护 | 防止原始发光能量失控 |
| Niagara Style | 艺术调色 |
| Bloom | 光学泛光 |
| Post Pipeline | 控制效果执行顺序 |
| Complementary V7 | 光影环境下还原特效表现 |

所以以后不需要为了调整色相，就去修改 Publisher 中的高亮保护计算。

### 2. electric 的专用材质如何处理

你的本地资源库已经存在：

```text
LumenFX-ShaderBake/
└── gerc-profiles/
    ├── libraries.json
    ├── profiles.json
    └── electric/
        ├── material_0.fsh
        ├── material_1.fsh
        └── material_2.fsh
```

本次附件中确实找到了这三个文件：

| 文件 | 大小 |
|---|---:|
| material_0.fsh | 6185 字节 |
| material_1.fsh | 6696 字节 |
| material_2.fsh | 6333 字节 |

而 Publisher 的实际逻辑是：

```powershell
if ($Profile.preset) {
    $PresetRoot = Join-Path $ProfileRoot $Profile.preset
    $PresetPath = Join-Path $PresetRoot $MaterialName
    if (Test-Path -LiteralPath $PresetPath) {
        $Text = [IO.File]::ReadAllText($PresetPath)
        $PresetApplied = $true
    }
}
```

随后：

```powershell
if (-not $PresetApplied) {
    $Text = New-GercProtectedShader ...
}
```

因此整个发布逻辑是：

```text
发现 material_x.fsh
    ↓
读取对应特效 Profile
    ↓
是否有专用材质预设？
    ├─ 是 → 寻找同名文件
    │       ├─ 匹配成功 → 专用材质
    │       └─ 否 → 通用高亮保护
    └─ 否 → 通用高亮保护
```

这意味着：

当前 electric 使用：

```text
gerc-profiles/electric/material_0.fsh
gerc-profiles/electric/material_1.fsh
gerc-profiles/electric/material_2.fsh
```

以后新增的 water、fire、ice 等特效，如果没有专用 Profile，则进入通用材质保护流程。

以后某个特效确实需要独立修正，可以增加：

```text
gerc-profiles/
└── water/
    ├── material_0.fsh
    └── material_1.fsh
```

并在 `profiles.json` 中绑定相应的 `preset`。

不过不要为了每个普通特效都创建专用材质。

只在通用转换确实无法满足要求的时候再使用。

还有一个注意事项：如果未来你在 UE 中大幅重构了 electric 的发射器，导致材质顺序、材质数量或者 Shader 输入结构改变，现有 `material_0～2.fsh` 的对应关系也需要重新确认，不能认为同名就永远兼容。

---

## 三、最终版 UE5.5 导出操作手册

下面这一部分可以作为以后长期保存的使用说明。

### 1. 环境路径

| 项目 | 目录 |
|---|---|
| UE 工程 | `E:\CZone\ABN\AN\AN.2\UE5\project\Effects` |
| UE 插件 | `Effects\Plugins\LumenFxExporter` |
| LumenFX 本地仓库 | `E:\CZone\ABN\AN\AN.2\UE5\asset\libs\LumenFX` |
| 定制 UAssetExport | `E:\CZone\ABN\AN\AN.2\UE5\asset\LumenFX-UAssetExport` |
| ShaderBake | `E:\CZone\ABN\AN\AN.2\UE5\asset\LumenFX-ShaderBake` |
| UE 预览资源包 | `E:\CZone\ABN\AN\AN.2\UE5\asset\mcue_preview` |
| 资源库 ID | `effects` |
| PowerShell | `pwsh.exe` |
| 推荐 Java | `Temurin 17` |

### 2. UE 编辑器中导出

制作完成后：

- 保存 Niagara System。
- 保存所有关联材质及纹理。
- 打开你的 LumenFX 导出窗口。
- 使用已经修改过的 LumenFxExporter。
- 确认资源命名空间为 `genshinerc`。
- 确认 GERC Library 为 `effects`。
- 确认导出资源包目录为 `mcue_preview`。

以后建议特效命名：

```text
NS_GERC_PostTest_01
NS_SlashTrail_Water_MC
NS_SlashTrail_Fire_MC
NS_SlashTrail_Ice_MC
NS_ElementalBurst_Lightning_MC
```

相应 Minecraft 资源 ID 采用小写，例如：

```text
genshinerc:effects/ns_gerc_posttest_01
genshinerc:effects/ns_slashtrail_water_mc
genshinerc:effects/ns_slashtrail_fire_mc
```

最终以导出器实际生成的 JSON 相对路径为准。

### 3. 编辑器的四种操作究竟有什么区别

这次已经读取了完整的 `Invoke-GercEditorExport.ps1`。

现在可以确定实际的入口映射。

| 编辑器功能 | Editor 脚本模式 | 统一工作流模式 | 是否正式写入 GERC |
|---|---|---|---|
| 原始 Export | 不经过新增集成阶段 | — | 否 |
| Export + Check | Validate | Plan | 否 |
| Export + Bake | Bake | Bake | 否 |
| Export + Publish | BakePublish | BakePublish | 是 |

实际映射代码：

```powershell
switch ($Mode) {
    "Validate" { $arguments.Mode = "Plan" }
    "Bake" { $arguments.Mode = "Bake" }
    "BakePublish" { $arguments.Mode = "BakePublish" }
}
```

因此：

如果 UE 编辑器中的 `Export + Publish` 已经正常运行完成，就不需要再手动执行一次命令行 `BakePublish`。

只有编辑器功能未正常工作，或者你希望单独重新烘焙、重新发布时，才需要下面的命令行。

---

## 四、一个非常重要的发现：当前是整库发布，不是单特效发布

你的 Editor 入口中虽然传递了：

```text
-ExpectedEffects
```

但它的实际作用是检查：

```powershell
if (!$actualEffects.ContainsKey($expected)) {
    throw "Expected effect not found in export: $expected"
}
```

它只是验证本次准备导出的特效存在。

而 Baker 则会执行：

```powershell
Get-ChildItem `
    -LiteralPath $EffectRoot `
    -Recurse `
    -File `
    -Filter "*.json"
```

因此如果你的 `mcue_preview` 里面将来存在：

```text
electric.json
water.json
fire.json
ice.json
```

你在 UE 中只选择了 water 导出，后置 Bake 和 Publish 仍然是以实际留在该预览包中的整个资源库为处理单位。

不是仅仅处理 water。

这对你以后的工作意味着什么：

当前可以维持：

```text
effects
    ├── electric
    ├── water
    ├── fire
    └── ice
```

但未来资源量大了，最好采用不同用途的资源库：

```text
weapon_trails
    ├── electric
    ├── water
    └── fire

elemental_skills
    ├── skill_001
    └── skill_002

elemental_bursts
    ├── burst_001
    └── burst_002

environment
    ├── ambient_001
    └── ambient_002
```

这样每次重新发布时，不需要将整个项目数百个特效全部重新烘焙。

这只是后续资源管理建议，当前不修改已经建立的 `effects` 工作流。

---

## 五、日常命令行速查表

以后你只需要记住下面几个命令。

所有命令都使用 PowerShell 7，并且避免了外层 `&` 运算符调用问题。

### ① 查看资源库

```powershell
pwsh -NoProfile -File "E:\CZone\ABN\AN\AN.2\UE5\asset\LumenFX-ShaderBake\Invoke-GercNiagaraLibrary.ps1" -Mode List
```

### ② 检查烘焙计划

```powershell
pwsh -NoProfile -File "E:\CZone\ABN\AN\AN.2\UE5\asset\LumenFX-ShaderBake\Invoke-GercNiagaraLibrary.ps1" -Mode Plan -Library effects -JavaExe "C:\Users\ShiHaomiao\.jdks\temurin-17.0.20.1\bin\java.exe"
```

### ③ 单独烘焙，不发布

```powershell
pwsh -NoProfile -File "E:\CZone\ABN\AN\AN.2\UE5\asset\LumenFX-ShaderBake\Invoke-GercNiagaraLibrary.ps1" -Mode Bake -Library effects -JavaExe "C:\Users\ShiHaomiao\.jdks\temurin-17.0.20.1\bin\java.exe"
```

### ④ 已烘焙资源发布预检

```powershell
pwsh -NoProfile -File "E:\CZone\ABN\AN\AN.2\UE5\asset\LumenFX-ShaderBake\Invoke-GercNiagaraLibrary.ps1" -Mode Audit -Library effects
```

### ⑤ 发布已经成功烘焙的资源

这条会修改 Minecraft 工程资源。

```powershell
pwsh -NoProfile -File "E:\CZone\ABN\AN\AN.2\UE5\asset\LumenFX-ShaderBake\Invoke-GercNiagaraLibrary.ps1" -Mode Publish -Library effects -WriteCandidates
```

### ⑥ 一键烘焙、矫正、正式发布

以后正式制作特效，最常用的命令应该就是这一条。

```powershell
pwsh -NoProfile -File "E:\CZone\ABN\AN\AN.2\UE5\asset\LumenFX-ShaderBake\Invoke-GercNiagaraLibrary.ps1" -Mode BakePublish -Library effects -JavaExe "C:\Users\ShiHaomiao\.jdks\temurin-17.0.20.1\bin\java.exe" -WriteCandidates
```

对应：

```text
UE 已经导出资源
    ↓
Bake
    ↓
验证烘焙结果
    ↓
Publisher 预检
    ↓
通用 HDR 矫正或专用材质
    ↓
正式写入 GERC
    ↓
生成 ABI 候选
```

---

## 六、首次接入新 UE 特效：ABI 审核

你之前开发的工具已经具备独立审核入口：

```text
Approve-GercNiagara.ps1
```

本次核实了参数：

```powershell
[ValidateSet("List", "Review", "Approve", "Generate")]
[string]$Mode = "List"
[string[]]$Effect
[string]$ExpectedCandidateSha256
[switch]$ReplaceApproved
```

### 1. 查看已批准的特效

```powershell
pwsh -NoProfile -File "E:\CZone\ABN\AN\AN.2\UE5\asset\LumenFX-ShaderBake\Approve-GercNiagara.ps1" -Mode List
```

### 2. 查看新的 ABI 候选

执行 Publish 或 BakePublish 并传递 `-WriteCandidates` 后，会生成：

```text
LumenFX-ShaderBake/
└── gerc-profiles/
    └── abi-candidates.json
```

Publisher 会输出：

```text
ABI candidates written: ...
Candidate SHA256: ...
```

然后可以使用：

```powershell
pwsh -NoProfile -File "E:\CZone\ABN\AN\AN.2\UE5\asset\LumenFX-ShaderBake\Approve-GercNiagara.ps1" -Mode Review -Effect "genshinerc:effects/ns_gerc_posttest_01"
```

这里的特效 ID 替换成你实际导出的新资源。

### 3. 审核无误后批准

参数形式是：

```powershell
pwsh -NoProfile -File "E:\CZone\ABN\AN\AN.2\UE5\asset\LumenFX-ShaderBake\Approve-GercNiagara.ps1" -Mode Approve -Effect "genshinerc:effects/ns_gerc_posttest_01" -ExpectedCandidateSha256 "审核确认过的候选文件SHA256"
```

不要将最后的占位符直接执行。

正确顺序是：

- 确认候选属于你刚刚导出的 UE 资产。
- 确认 Pipeline 和依赖文件通过验证。
- 确认当前 Runtime 为 `0.4.1+hotfix2`。
- 使用本次审核时输出的实际 SHA256。
- 再执行批准。

如果新特效仅仅复用了已经支持的 Pipeline，也应根据 Review 实际输出决定是否还需要新增批准记录。

当前 electric 有独立的 Builtin 处理，不需要重新批准。

### 4. 正式 Java 注册

工具中已经存在：

```text
Generate-Registration
```

目标文件：

```text
GercNiagaraApprovedBundles.java
```

还有独立的：

```powershell
pwsh -NoProfile -File "E:\CZone\ABN\AN\AN.2\UE5\asset\LumenFX-ShaderBake\Approve-GercNiagara.ps1" -Mode Generate
```

本次导出的 Approve 脚本正文在后半段被截断，因此还不能确定 Approve 成功后是否已经自动调用 `Generate-Registration`，不需要现在额外运行 Generate。

首次实际审核时看输出和 Git 变动再判断即可。

---

## 七、当前工具链有四个值得注意的问题

### OBS-002：没有成功烘焙标记

你此次 `temp5.txt` 最后显示：

```text
SUCCESSFUL BAKE MARKERS
```

下面没有任何文件。

同时也没有输出：

```text
effects.json
```

当前统一工作流的 Baker 预期位置是：

```text
gerc-profiles/
└── successful/
    └── effects.json
```

而 `Invoke-GercNiagaraLibrary.ps1` 的 Audit、Publish 模式依赖这个成功记录。

因此当前直接运行 Audit、Publish 很可能提示：

```text
No successful bake result for effects
```

如果发生了这个提示，不需要立刻修复代码。

先执行一次正式的 Bake，再检查是否生成固定成功标记。

之前 electric 已经有真实可用的 GPU 产物，这和新统一工具是否生成成功标记是两个不同的问题。

### OBS-003：当前 Bake 默认使用 JDK24

`Bake-GercNiagara.ps1` 的实际默认参数：

```powershell
[string]$JavaExe = "E:\CZone\JDK\bin\java.exe"
```

而此前已经确认：

```text
E:\CZone\JDK
```

是 JDK24。

你以前成功编译 ShaderBake 使用的则是：

```text
C:\Users\ShiHaomiao\.jdks\temurin-17.0.20.1
```

因此当前建议命令行继续显式指定 JDK17。

这并不意味着旧脚本在 JDK24 下必然运行失败，只是避免引入尚未验证的版本差异。

UE 插件使用 Editor 入口时，如果没有传入 `JavaExe`，最终可能仍然采用默认 Java 路径。

等第一次实际运行编辑器集成工作流之后，再判断是否统一改为 JDK17。

### OBS-004：不要用系统自带 DXC 替换当前工具

你之前已经遇到过 Windows SDK 的 DXC 虽然列出了 `-spirv`，但是实际不支持 SPIR-V CodeGen 的情况。

当前工具链存在：

```text
dxc\v1.8.2505.1
current-dxc.txt
current-classes.txt
UE55ShaderSnapshot
manifest\emitter-ue55.json
```

所以不要为了整理文件夹而删除这些资源。

尤其是：

```text
current-dxc.txt
current-classes.txt
```

属于工具使用的路径入口。

### OBS-005：没有发现持久化的 UE 插件配置项

本次输出：

```text
UE PLUGIN CONFIG
```

下面为空。

可能是：

- 当前使用插件源码提供的默认值。
- 配置尚未保存到项目 Config。
- 实际值保存到了其他配置目录。
- 新版插件尚未在编辑器中完成首次运行。

这并不能直接判定插件存在 Bug。

启动编辑器后检查：

```text
Project Settings → Plugins → LumenFX Exporter
```

确认：

```text
GercPowerShell
GercWorkflowScript
GercLibraryConfig
```

以及：

```text
CompilerDllPath
UAssetExportDllPath
```

即可。