# 用 PowerShell 自动搭建 UE 5.5 Niagara 特效节点图

## 1. 目标与结论

我想通过纯文本的方式让你间接操作我的 UE 5.5 Niagara 系统制作特效，有没有通过脚本方式或者其他方式，你给出 PowerShell 脚本，我直接运行就能搭建节点图。

可以，而且可以把它做成一套长期使用的 **UE 5.5 Niagara 纯文本自动化特效制作工作流**。你不需要每次按照我给出的教程一个节点一个节点地手动搭建。我们可以让 PowerShell 作为中间层，由我负责生成节点数据、运算逻辑、参数和连接关系，你负责在本地执行和反馈效果。最终甚至可以做到你只描述特效，我就给你生成对应的搭建脚本。

例如：

> 制作一个蓝紫色雷电环绕特效，粒子沿螺旋轨迹上升，随机产生分叉闪电，末端逐渐消散，暴露半径、颜色、速度、密度参数。

然后我给你一份 PowerShell 脚本，你运行后，在 UE 中生成对应的节点图。

不过要实现这个目标，需要先区分 Niagara 的几种编辑机制。

---

## 一、目前有四种可行的技术路线

| 方案 | 自动搭建节点 | 自动连接 | 自动创建发射器 | 开发成本 | 推荐程度 |
|---|---|---|---|---|---|
| PowerShell + 剪贴板节点数据 | ✅ | ✅ | 有限制 | 极低 | ★★★★★ |
| PowerShell + UE Python | 部分支持 | 部分支持 | 取决于接口 | 较低 | ★★★★ |
| PowerShell + C++ 编辑器插件 | ✅ | ✅ | ✅ | 较高 | ★★★★★ |
| PowerShell + 模拟鼠标键盘 | 可以 | 可以 | 可以 | 中等 | ★★ |

**我建议先从第一种开始，验证成功后，再逐步向第三种发展。** 这样我们不需要一开始就搭建复杂的开发环境。

---

## 二、方案一：直接生成 UE 能识别的节点文本

这是最适合我们当前交流方式的方案。

实际上，UE 编辑器中的很多节点，在你按下 `Ctrl+C` 的时候，并不是复制了一张图片，而是复制了一段包含节点信息的序列化文本。结构大致如下：

```text
Begin Object Class=/Script/NiagaraEditor.NiagaraNodeOp
   Name="NiagaraNodeOp_0"
   OpName="Numeric::Multiply"
   NodePosX=320
   NodePosY=128
   NodeGuid=...
   CustomProperties Pin (...)
   CustomProperties Pin (...)
   CustomProperties Pin (...)
End Object
```

上面只是结构示意，不是可以直接粘贴的完整节点。

这些文本可以包含：

- 节点类型
- 节点名称
- 节点坐标
- 输入引脚
- 输出引脚
- 数据类型
- 参数默认值
- 节点唯一标识符
- 引脚连接关系
- 模块资源引用
- 自定义 HLSL 代码

因此，我可以按照 UE 需要的格式生成这些文本，再通过 PowerShell 写入你的剪贴板。你只需要在 UE 中按下 `Ctrl+V`。

工作流程：

```text
你描述想要的特效
        ↓
我设计粒子运动和视觉表现
        ↓
我生成 Niagara 节点序列化文本
        ↓
我将文本封装为 PowerShell 脚本
        ↓
你运行 PowerShell
        ↓
节点数据自动写入剪贴板
        ↓
你在 UE 编辑器中 Ctrl+V
        ↓
生成节点、参数、连接关系和布局
        ↓
编译并预览
```

这个方案的优势是：

- 不需要安装第三方插件
- 不需要开启 Python
- 不需要编译 C++
- 不需要我直接访问你的电脑
- 不需要远程控制
- 不需要直接修改 `.uasset`
- 可以继续手动编辑生成的节点
- 可以利用 UE 自身的撤销功能

我也查到了已有的开源实现，采用相同思路生成 Niagara 和材质节点的剪贴板文本，说明这条路线有实际可行性。

参考：[Unreal Graph Skills](https://github.com/HaJH/unreal-graph-skills)

不过我们仍需要使用你的 UE 5.5 实际导出的文本来校准格式，不能直接假设其他版本的节点数据完全兼容。

---

## 三、Niagara 有三个不同的编辑区域

这里非常重要，因为它们并不是同一种节点系统。

### 1. Niagara System 系统概览

也就是你打开 Niagara System 后看到的发射器结构。

```text
NS_LightningStorm
│
├── System Spawn
├── System Update
│
├── NE_MainLightning
├── NE_ElectricArc
├── NE_Sparks
├── NE_ShockWave
└── NE_Glow
```

这个区域负责组织多个发射器。可以尝试通过复制发射器来分析其数据结构，但不能直接套用普通节点图的粘贴格式。

### 2. Niagara 发射器模块堆栈（Stack）

例如：

```text
Emitter Properties
│
├── Emitter Spawn
│
├── Emitter Update
│   ├── Emitter State
│   └── Spawn Rate
│
├── Particle Spawn
│   ├── Initialize Particle
│   ├── Shape Location
│   ├── Add Velocity
│   └── Initial Mesh Orientation
│
├── Particle Update
│   ├── Particle State
│   ├── Gravity Force
│   ├── Curl Noise Force
│   ├── Drag
│   ├── Solve Forces and Velocity
│   ├── Scale Color
│   └── Scale Sprite Size
│
└── Render
    └── Sprite Renderer
```

这是我们制作 Niagara 特效时最常用的区域。这个区域使用 Niagara 自己的模块堆栈以及剪贴板机制。**它和普通蓝图节点的复制格式并不完全一样。**

我们需要单独测试：

- 能否复制单个模块为纯文本
- 能否复制多个模块
- 能否保留输入参数
- 能否保留动态输入
- 能否保留曲线
- 能否保留资源引用
- 能否跨发射器粘贴

如果这些测试通过，我们就可以直接生成大量模块配置。

### 3. Niagara Scratch Pad（暂存区模块）

**这是我目前最看好、也是最适合通过纯文本生成的区域。**

例如我们可以生成这样一个螺旋运动模块：

```text
Particles.NormalizedAge
          │
          ▼
       Multiply ◄──── Module.Speed
          │
          ▼
         Add ◄─────── Particles.RandomPhase
          │
     ┌────┴────┐
     ▼         ▼
    Sin       Cos
     │         │
     ▼         ▼
 Multiply   Multiply
     ▲         ▲
     └────┬────┘
          │
    Module.Radius
          │
          ▼
     Make Vector ◄──── Module.Height × Age
          │
          ▼
         Add ◄──────── InitialPosition
          │
          ▼
    Map Set Position
          │
          ▼
        Output
```

这里我可以负责设计：

- 三角函数
- 向量运算
- 噪声
- 空间变换
- 颜色插值
- 生命周期控制
- 自定义粒子属性
- 参数读取与写入
- 自定义 HLSL
- 节点自动布局

最终生成真正可以继续编辑的 Niagara 节点，而不是仅仅给你一段数学公式。这一部分很适合我们共同制作复杂特效。

---

## 四、我们先进行第一次实际测试

我先给你一份 PowerShell 脚本。这份脚本的目的，是读取你的 UE 5.5 复制出来的节点数据，保存成文本文件，并分析基本结构。**它不会修改你的 UE 工程，也不会修改任何资产。**

### 第一步：打开 UE 5.5

新建或者打开任意一个 Niagara System。然后：

1. 新建一个 Scratch Pad Module。
2. 进入模块的节点编辑界面。
3. 创建一个 `Multiply` 节点。
4. 创建一个 `Add` 节点。
5. 将 Multiply 的输出连接到 Add 的输入。
6. 框选这两个节点。
7. 按下 `Ctrl+C`。

类似这样：

```text
┌──────────────┐        ┌──────────────┐
│   Multiply   │        │     Add      │
│              │        │              │
│ A          ●─┼────────┼─● A          │
│ B            │        │   B        ● │
└──────────────┘        └──────────────┘
```

### 第二步：运行 PowerShell 脚本

注意：**请先把下面的脚本保存成 `.ps1` 文件，再回到 UE 复制节点，最后运行脚本。** 否则复制脚本本身会覆盖节点剪贴板。

文件名：

```text
UE55_ExportClipboard.ps1
```

```powershell
$ErrorActionPreference = "Stop"

# ==========================================
# UE 5.5 Niagara Clipboard Exporter
# Version 0.1
# ==========================================

$Desktop = [Environment]::GetFolderPath("Desktop")
$Root = Join-Path $Desktop "UE55_NiagaraBridge"
$ExportDir = Join-Path $Root "Exports"

New-Item -ItemType Directory `
    -Path $ExportDir `
    -Force | Out-Null

Write-Host ""
Write-Host "========================================" -ForegroundColor Cyan
Write-Host " UE 5.5 Niagara Clipboard Exporter" -ForegroundColor Cyan
Write-Host "========================================" -ForegroundColor Cyan
Write-Host ""

try {
    $Data = Get-Clipboard -Raw -Format Text
}
catch {
    Write-Host "Cannot read clipboard." -ForegroundColor Red
    Read-Host "Press Enter to exit"
    return
}

if ([string]::IsNullOrWhiteSpace($Data)) {
    Write-Host "No plain text found in clipboard." -ForegroundColor Yellow
    Write-Host "Copy nodes in Unreal Engine first."
    Read-Host "Press Enter to exit"
    return
}

$Time = Get-Date -Format "yyyyMMdd_HHmmss"
$FileName = "Niagara_$Time.txt"
$FilePath = Join-Path $ExportDir $FileName
$UTF8 = New-Object System.Text.UTF8Encoding($false)

[System.IO.File]::WriteAllText(
    $FilePath,
    $Data,
    $UTF8
)

# Analyze serialized data

$ObjectCount = [regex]::Matches(
    $Data,
    '(?m)^\s*Begin Object\b'
).Count

$PinCount = [regex]::Matches(
    $Data,
    'CustomProperties Pin'
).Count

$LinkCount = [regex]::Matches(
    $Data,
    'LinkedTo\s*='
).Count

$GuidCount = [regex]::Matches(
    $Data,
    'NodeGuid\s*='
).Count

$Classes = [regex]::Matches(
    $Data,
    'Begin Object Class=([^\s]+)'
) | ForEach-Object {
    $_.Groups[1].Value
} | Group-Object

Write-Host ""
Write-Host "Export completed." -ForegroundColor Green
Write-Host ""
Write-Host "File:" -ForegroundColor Cyan
Write-Host $FilePath
Write-Host ""
Write-Host "Characters : $($Data.Length)"
Write-Host "Objects    : $ObjectCount"
Write-Host "Pins       : $PinCount"
Write-Host "LinkFields : $LinkCount"
Write-Host "NodeGUIDs  : $GuidCount"
Write-Host ""
Write-Host "Object Classes:" -ForegroundColor Cyan

foreach ($Class in $Classes) {
    Write-Host "  $($Class.Count) x $($Class.Name)"
}

if ($Data -match "NiagaraNode") {
    Write-Host ""
    Write-Host "Detected Niagara Graph Data." -ForegroundColor Green
}
elseif ($Data -match "NiagaraClipboard") {
    Write-Host ""
    Write-Host "Detected Niagara Clipboard Data." -ForegroundColor Green
}
elseif ($Data -match "MaterialExpression") {
    Write-Host ""
    Write-Host "Detected Material Graph Data." -ForegroundColor Green
}
elseif ($Data -match "K2Node") {
    Write-Host ""
    Write-Host "Detected Blueprint Graph Data." -ForegroundColor Green
}
else {
    Write-Host ""
    Write-Host "Unknown clipboard structure." -ForegroundColor Yellow
}

Write-Host ""
Write-Host "Opening exported text..."

Start-Process notepad.exe -ArgumentList "`"$FilePath`""

Write-Host ""
Read-Host "Press Enter to exit"
```

### 第三步：执行脚本

可以直接右键使用 PowerShell 运行。如果受到执行策略限制，可以在脚本所在目录打开终端，执行：

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File ".\UE55_ExportClipboard.ps1"
```

这里的执行策略仅作用于本次启动的 PowerShell 进程，不需要永久修改系统设置。

执行后，桌面会出现：

```text
桌面
└── UE55_NiagaraBridge
    └── Exports
        └── Niagara_20261217_013000.txt
```

并且自动打开记事本。将里面的节点文本发给我即可。如果包含不想公开的本地工程路径，可以先替换掉。

---

## 五、如果你想更简单，甚至不需要保存脚本

其实我们第一次测试还可以更直接。先在 PowerShell 中执行下面这段代码：

```powershell
Write-Host "Copy Niagara nodes in UE, then press Enter here."
Read-Host

$data = Get-Clipboard -Raw -Format Text

if ($data) {
    $path = Join-Path `
        ([Environment]::GetFolderPath("Desktop")) `
        "NiagaraNodes.txt"

    [IO.File]::WriteAllText(
        $path,
        $data,
        [Text.UTF8Encoding]::new($false)
    )

    notepad.exe $path
} else {
    Write-Host "No clipboard text found."
}
```

执行顺序：

1. 把代码复制到 PowerShell。
2. 运行。
3. 等待 PowerShell 提示。
4. 切换到 UE。
5. 复制 Niagara 节点。
6. 切回 PowerShell。
7. 按回车。
8. 把弹出的记事本文本发给我。

这样就不会出现复制 PowerShell 代码覆盖节点剪贴板的问题。**第一次测试我更推荐这个简化版本。**

---

## 六、验证成功后，我如何反向生成节点？

假设我们已经获取了你 UE 5.5 的真实节点格式。那么后续我给你的脚本就会类似下面这样。以下是生成机制示意，尚未填入真实节点数据。

```powershell
# UE 5.5 Niagara Graph Generator

$Graph = @'
[这里由我生成完整的 Niagara 节点序列化数据]
[包含节点、引脚、参数、连接关系和节点坐标]
'@

Set-Clipboard -Value $Graph

Write-Host ""
Write-Host "Niagara Graph Ready!" -ForegroundColor Green
Write-Host "Press Ctrl+V in Niagara Editor."
```

你直接把我生成的完整代码粘贴到 PowerShell 中执行。运行结束后，你的剪贴板就已经变成了 Niagara 节点数据。回到 UE：

```text
Ctrl + V
```

就可以尝试生成节点图。

甚至后续我们可以把数学节点、类型定义、引脚生成、连接关系等封装成 PowerShell 函数。例如我希望最终实现这种写法：

```powershell
$Graph = New-NiagaraGraph

$Age = Add-NiagaraParameter `
    -Graph $Graph `
    -Name "Particles.NormalizedAge" `
    -Type "Float"

$Speed = Add-NiagaraParameter `
    -Graph $Graph `
    -Name "Module.Speed" `
    -Type "Float" `
    -Default 5.0

$Multiply = Add-NiagaraNode `
    -Graph $Graph `
    -Type "Multiply"

$Sin = Add-NiagaraNode `
    -Graph $Graph `
    -Type "Sin"

Connect-NiagaraPins $Age "Value" $Multiply "A"
Connect-NiagaraPins $Speed "Value" $Multiply "B"
Connect-NiagaraPins $Multiply "Result" $Sin "A"

Export-NiagaraClipboard $Graph
```

这里的 `New-NiagaraGraph` 等函数是我们计划开发的封装，并不是 Windows 自带的命令。

当这些函数实现以后，我就不需要每次重新生成成千上万字符的底层节点数据。我们可以建立自己的 Niagara 节点生成库。

---

## 七、除了 Niagara，还可以自动制作材质

这一点我认为非常有价值。因为一个完整特效通常不仅涉及 Niagara，还涉及：

- 粒子材质
- 溶解材质
- 扭曲材质
- UV 流动
- 遮罩
- 菲涅尔
- 深度衰减
- 动态参数
- 自定义 HLSL
- 颜色渐变
- 噪声扰动
- 极坐标变换

材质编辑器同样支持节点文本复制。因此我们可以同时建立：

```text
UE55_NiagaraBridge
│
├── Core
│   ├── Clipboard.ps1
│   ├── Guid.ps1
│   ├── Graph.ps1
│   ├── Pin.ps1
│   └── Layout.ps1
│
├── Niagara
│   ├── MathNodes.ps1
│   ├── VectorNodes.ps1
│   ├── ParameterMap.ps1
│   ├── CustomHLSL.ps1
│   ├── DynamicInput.ps1
│   └── StackModules.ps1
│
├── Material
│   ├── MathNodes.ps1
│   ├── TextureNodes.ps1
│   ├── UVNodes.ps1
│   ├── ParameterNodes.ps1
│   └── CustomHLSL.ps1
│
├── Templates
│   ├── Effects
│   ├── Materials
│   └── Modules
│
├── Exports
│
└── Generate.ps1
```

不过前期调试阶段，我建议不急着拆分成这么多文件，先将功能集中在一个脚本里，便于我们不断修正。等格式稳定后再模块化整理。

---

## 八、如果你希望完全不需要 Ctrl+V

那么我们最终可以开发一个专门的 UE 5.5 编辑器插件。我认为这是长期最值得实现的方案。

架构设计：

```text
                 ChatGPT
                    │
              生成特效描述数据
                    │
                    ▼
             PowerShell 脚本
                    │
              写入 JSON 文件
                    │
                    ▼
       UE5.5 NiagaraBridge 插件
                    │
          读取并解析特效描述
                    │
       ┌────────────┼─────────────┐
       ▼            ▼             ▼
  创建 Niagara   创建材质      创建模块
       │            │             │
       ▼            ▼             ▼
  配置发射器     搭建节点       连接引脚
       │            │             │
       └────────────┼─────────────┘
                    ▼
              编译并刷新资产
                    │
                    ▼
                预览特效
```

这个插件可以只作为编辑器插件存在，不参与游戏运行时。

UE 的 NiagaraEditor 模块本身就存在用于操作模块堆栈的 C++ 接口，例如：

```cpp
FNiagaraStackGraphUtilities
```

其中有添加脚本模块到堆栈的相关方法：

```cpp
AddScriptModuleToStack
```

参考：[Epic 官方 NiagaraEditor API](https://dev.epicgames.com/documentation/en-us/unreal-engine/API/Plugins/NiagaraEditor/FNiagaraStackGraphUtilities__Add-)

具体哪些接口在 UE 5.5 中可以直接从外部插件调用，还需要结合本地引擎头文件及导出情况确认。而 Python 虽然可以辅助资产操作，但我不建议单纯依赖 UE 5.5 的 Python API 来实现全部 Niagara 节点编辑，因为其公开接口并不完整。

最终我们可以做到这种程度。你只需要运行：

```powershell
.\GenerateFX.ps1
```

而我负责生成类似下面的特效描述文件。

```json
{
  "System": "NS_ArcaneVortex",
  "Path": "/Game/VFX/Arcane/",

  "UserParameters": {
    "Radius": 150,
    "Height": 300,
    "Speed": 4,
    "Intensity": 8,
    "ParticleCount": 500,
    "MainColor": [0.1, 0.35, 1.0, 1.0],
    "SecondaryColor": [0.65, 0.1, 1.0, 1.0]
  },

  "Emitters": [
    {
      "Name": "NE_Core",
      "Renderer": "Sprite",
      "SpawnRate": 30,
      "Lifetime": 1.5
    },
    {
      "Name": "NE_Vortex",
      "Renderer": "Sprite",
      "SpawnRate": 300,
      "Lifetime": 2.0,
      "Modules": [
        "InitializeParticle",
        "SpiralMotion",
        "NoiseOffset",
        "FadeByAge"
      ]
    },
    {
      "Name": "NE_Trail",
      "Renderer": "Ribbon",
      "SpawnRate": 100,
      "Lifetime": 1.2
    },
    {
      "Name": "NE_Sparks",
      "Renderer": "Sprite",
      "SpawnRate": 80,
      "Lifetime": 0.6
    }
  ]
}
```

这里是我们可以自行设计的描述协议，不是 UE 原生支持的 JSON 格式，需要由我们开发的插件负责解析。

然后由插件自动创建：

```text
/Game/VFX/Arcane/
│
├── NS_ArcaneVortex
│
├── Emitters
│   ├── NE_Core
│   ├── NE_Vortex
│   ├── NE_Trail
│   └── NE_Sparks
│
├── Materials
│   ├── M_ArcaneCore
│   ├── M_ArcaneParticle
│   └── M_ArcaneTrail
│
└── Modules
    ├── NM_SpiralMotion
    ├── NM_NoiseOffset
    └── NM_FadeByAge
```

如果我们再实现反向导出功能，你甚至可以把当前 Niagara 系统的结构、参数、编译错误导出给我，我再进行增量调整，而不是每次全部重新搭建。这样就形成一个完整的纯文本反馈闭环。

---

## 九、现在我们先做兼容性测试

我希望你先给我以下几组原始数据，不需要截图，直接发复制出来的文本即可。

| 编号 | 复制对象 | 用途 |
|---|---|---|
| 01 | Scratch Pad 中一个 Multiply 节点 | 分析节点结构 |
| 02 | 相互连接的 Multiply 和 Add | 分析引脚连接关系 |
| 03 | Scratch Pad 中的 Map Get | 分析参数和数据类型 |
| 04 | Scratch Pad 中的 Map Set | 分析粒子属性写入 |
| 05 | 发射器中的 Initialize Particle 模块 | 分析模块堆栈数据 |
| 06 | 发射器中的 Spawn Rate 模块 | 分析模块参数 |
| 07 | 一个完整的发射器 | 分析发射器复制机制 |
| 08 | 材质编辑器中两个相连的节点 | 分析材质节点格式 |

不必一次全部提供。

**我们先从第 02 项开始，也就是 Scratch Pad 中两个相互连接的数学节点。**

甚至你可以先不运行任何脚本，直接在 UE 中选中节点，按 `Ctrl+C`，然后回到我们的聊天输入框按 `Ctrl+V`，看看能否直接粘贴出文本。如果可以，你就直接发送给我。

我拿到真实格式之后，下一步就不是继续给你讲原理了，而是直接给你编写第一份能够反向生成 Niagara 节点及其连接关系的 PowerShell 测试脚本。