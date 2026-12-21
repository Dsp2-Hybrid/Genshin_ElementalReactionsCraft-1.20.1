# Epic YSM 建模绑骨与 Epic Fight 武器招式动画开发工作流

## 【执行原则】

AI 在编写任何脚本前，应自由选择适合当前工作的 skills，自行搜索、吸收并学习相关工作流与规范，再开始脚本编写；不局限于本文已列方案，可按当前任务自由选择合适工具链。

## 【问题】

安装 Epic YSM 的情况下，能不能在 Blockbench 里面建模，然后绑骨，再做一些武器的，然后采用 Epic Fight 官方框架下的 Blender 里面进行武器招式动作开发？理想情况下，在骨骼绑骨权重正常的情况下，Blender 导出的动作数据能够套用到 YSM 身上，实现流畅的 EF 附属开发。这样的工作流能不能实现？

## 【结论】

可以，而且这条工作流适合后续长期开发 Epic Fight 武器附属。已查阅 EpicYSM 开源仓库以及 Epic Fight 官方 Blender 导出插件。从技术架构上来说，你设想的工作流是成立的。

但有一个地方需要调整：**不应该让 YSM 的骨骼直接兼容 Blender 的动作数据，而应该让 Epic Fight 的官方骨骼作为整个动作开发流程的统一标准，再由 EpicYSM 完成运行时的骨骼映射。** 这样制作一套武器动作，就可以让不同的 YSM 角色复用，而不需要为每个角色重新制作动画。

---

## 一、整个开发工作流

```text
                 角色概念设计
                      │
                      ▼
             Blockbench 角色建模
                      │
             骨骼划分 / UV / 贴图
                      │
                      ▼
                YSM 角色模型
                      │
            ┌─────────┴─────────┐
            │                   │
            ▼                   ▼
      YSM 游戏内加载       Blender 预览模型
            │                   │
            │             自动骨骼重定向
            │                   │
            │                   ▼
            │           Epic Fight 官方骨架
            │                   │
            │         ┌─────────┴─────────┐
            │         │                   │
            │    BB 武器模型          Blender 动作制作
            │         │                   │
            │         └─────────┬─────────┘
            │                   │
            │                   ▼
            │           EF 官方 JSON 导出器
            │                   │
            │                   ▼
            │            Java 附属模组开发
            │                   │
            │         技能 / 连招 / 判定 / 特效
            │                   │
            └─────────┬─────────┘
                      │
                      ▼
                  EpicYSM
                      │
                      ▼
              游戏内完整战斗表现
```

三个相互独立的资产体系：

| 资产体系 | 制作工具 | 负责内容 |
|---|---|---|
| 角色资产 | Blockbench | 角色外观、骨骼、服装、贴图 |
| 武器资产 | Blockbench | 武器模型、贴图、握持位置 |
| 动作资产 | Blender | 普攻、技能、闪避、架势、连招 |
| 战斗逻辑 | Java + Epic Fight | 判定、伤害、技能、元素反应 |
| 兼容层 | EpicYSM | 将 EF 战斗动作应用到 YSM 角色 |

最大好处是**资产解耦**：换角色不需要重新做动作，换武器不需要重新绑角色骨骼，修改技能逻辑也不需要重新导出角色模型。

---

## 二、EpicYSM 实际能否实现这样的兼容？

根据 [EpicYSM 开源仓库](https://github.com/Argorice/EpicYSM)，它目前已经实现两种处理方式。

### 1. 未加密的 YSM 模型

对于包含 `main.json` 的可读取模型，EpicYSM 可以在运行时：

- 读取 YSM 模型几何结构。
- 将几何体转换为 Epic Fight Mesh。
- 根据角色自身比例构建 Epic Fight 骨架。
- 使用 Epic Fight 的渲染系统驱动模型。
- 支持武器、盔甲、拖尾及附属模组的渲染效果。

### 2. 加密的 YSM 模型

对于 `.ysm` 加密模型，它采用另一种方式：

- 保留 YSM 的原始渲染。
- 获取运行中的 YSM 骨骼结构。
- 计算 EF 骨骼与 YSM 骨骼的对应关系。
- 在渲染前将 EF 的动作姿态写入 YSM 骨骼。

也就是说，它本身就在做我们所需要的**动画重定向（Animation Retargeting）**。其项目说明明确提到了对其他 Epic Fight 武器附属的支持。

因此，我们的动作资产理论上只需要遵循 Epic Fight 的官方规范，不需要再额外导出一套 YSM 战斗动画。上述具体机制来自项目当前主分支说明，最终还需要按照实际使用的 Minecraft 和 EpicYSM 版本核对实现。

---

## 三、能不能直接在 Blockbench 里面建模？

**可以通过脚本实现，而且不需要依赖 AI 直接操作鼠标。** Blockbench 本身提供了 JavaScript 插件开发接口，可以编写一个专门服务于我们的建模插件，例如：

```text
EF_AssetStudio.js
```

安装到 Blockbench 之后，由 AI 生成建模数据和执行脚本，你在本地执行。

### 1. 角色建模

可以程序化生成：

- 角色头部
- 五官结构
- 分层头发
- 刘海
- 后发
- 身体
- 上臂
- 前臂
- 手部
- 大腿
- 小腿
- 靴子
- 外套
- 裙摆
- 披风
- 饰品
- 发饰
- 武器挂点

并设置：

- 几何体尺寸
- 几何体位置
- 旋转角度
- 旋转中心
- 父子层级
- UV 坐标
- 材质分组
- 镜像关系
- 骨骼名称

最终生成可继续手动编辑的 `.bbmodel` 工程。

### 2. 武器建模

同样可以通过程序化方式制作原创游戏武器资产。例如一把幻想风格长剑：

```text
WeaponRoot
├── Grip
│   ├── GripBase
│   ├── GripDecoration
│   └── Pommel
├── Guard
│   ├── Guard_L
│   ├── Guard_R
│   └── Core
├── Blade
│   ├── BladeBase
│   ├── BladeMiddle
│   ├── BladeTip
│   └── BladeDecoration
└── Effects
    ├── Glow
    └── FloatingParts
```

这里说的是游戏模型的美术层级。甚至可以在 Blockbench 中建立统一的资产规范，让所有武器都使用相同的坐标约定、预览挂点和材质命名。

### 3. 美术质量方面

需要实事求是：

| 工作内容 | 自动化可行性 |
|---|---|
| 基础人体建模 | 很高 |
| 方块风格角色建模 | 很高 |
| 骨骼层级构建 | 很高 |
| 武器几何结构 | 很高 |
| UV 自动展开与分区 | 较高 |
| 基础像素贴图 | 较高 |
| 复杂发型 | 可以，需要迭代 |
| 精致二次元面部 | 需要视觉反馈 |
| 高质量手绘服装纹理 | 需要多轮美术调整 |
| 最终商业级美术质量 | 不能保证一次生成 |

最大的限制并不是能不能写出模型，而是 AI 目前不能直接实时观察你本地 Blockbench 的视口。因此需要采用：

**生成模型 → 你运行 → 返回多角度截图 → AI 修改脚本或模型数据 → 再次生成。**

这个过程可以形成稳定的协作模式。

---

## 四、骨骼绑定是整个工作流的核心

这里需要重点纠正一个容易产生误解的地方。

### Blockbench 的绑骨不完全等于 Blender 的蒙皮权重

常规 YSM 方块模型，主要采用骨骼层级和刚性几何体归属。例如：

```text
上臂骨骼
└── 上臂几何体

前臂骨骼
└── 前臂几何体
```

而 Blender 中常规的骨骼蒙皮更接近：

```text
某个顶点
├── 上臂骨骼权重 0.65
└── 前臂骨骼权重 0.35
```

两者不能简单地视为完全相同的东西。因此，即使 Blender 中的权重非常完美，也不代表 YSM 游戏内一定能够得到完全一致的形变。

真正需要解决的是以下五个问题：

1. 骨骼对应关系。
2. 骨骼父子层级。
3. 骨骼旋转中心。
4. 骨骼初始姿态与局部坐标轴。
5. 角色身体比例。

### 建议建立一套标准角色骨架规范

下面是概念层级示意，并非最终的 YSM 或 EF 官方骨骼名称：

```text
Root
└── Pelvis
    ├── Torso
    │   ├── Chest
    │   │   ├── Neck
    │   │   │   └── Head
    │   │   │       ├── HairFront
    │   │   │       ├── HairBack
    │   │   │       └── HairSide
    │   │   │
    │   │   ├── Shoulder_L
    │   │   │   └── UpperArm_L
    │   │   │       └── Forearm_L
    │   │   │           └── Hand_L
    │   │   │
    │   │   └── Shoulder_R
    │   │       └── UpperArm_R
    │   │           └── Forearm_R
    │   │               └── Hand_R
    │   │
    │   └── Cape
    │
    ├── Thigh_L
    │   └── Calf_L
    │       └── Foot_L
    │
    └── Thigh_R
        └── Calf_R
            └── Foot_R
```

具体名称和结构，要根据 EpicYSM 对骨骼的识别逻辑来确定，而不是想当然地命名。

可以专门制作骨骼映射配置文件：

```text
bone_mapping.json
```

负责维护：

```text
YSM 骨骼
    ↕
内部标准骨骼语义
    ↕
Epic Fight 官方骨骼
    ↕
Blender 动画控制骨骼
```

以后所有原创角色按照这套规范制作，就可以大幅减少适配成本。

---

## 五、Blender 中的 Epic Fight 动作开发

这一部分也完全可以通过脚本进行。Epic Fight 官方已经提供 Blender JSON 导入导出插件：

- [Epic Fight 官方 Blender 导出插件](https://github.com/Antikythera-Studios/blender-json-addon)
- [Epic Fight Blender 3.6 动画制作文档](https://epicfight-docs.readthedocs.io/Guides/page2)

不需要重新发明 Epic Fight 的动画格式。**直接使用官方骨架、官方导出器，在其基础上开发自己的动画辅助工具。**

### Blender 工程结构

```text
EF_Animation_Master.blend
│
├── 00_EF_Official
│   ├── EF_Armature
│   └── EF_Default_Model
│
├── 01_Character
│   ├── YSM_Preview_Model
│   └── YSM_Preview_Armature
│
├── 02_Weapon
│   ├── Weapon_Model
│   └── Weapon_Preview
│
├── 03_Controls
│   ├── Body_Control
│   ├── Hand_IK
│   ├── Foot_IK
│   └── Weapon_Control
│
├── 04_Actions
│   ├── Idle
│   ├── Attack_01
│   ├── Attack_02
│   ├── Attack_03
│   ├── Attack_04
│   ├── Skill_E
│   ├── Skill_R
│   └── Skill_Q
│
└── 05_Preview
    ├── Camera
    ├── Ground
    └── Motion_Path
```

其中 `04_Actions` 是动作资产的逻辑分类，实际使用 Blender Action 数据块管理。

### 非常重要的一点

**可以在 Blender 中增加任意辅助控制器，但尽量不修改 EF 官方导出骨架。**

例如：

- IK 手臂控制器
- IK 腿部控制器
- 身体重心控制器
- 武器动画控制器
- 辅助手部约束
- 视线控制器

这些都是为了方便动画制作。最终导出前，将控制器产生的动作烘焙到 EF 官方骨骼，再交给官方插件导出：

```text
动画控制器
     ↓
IK / FK / Constraints
     ↓
Bake Action
     ↓
EF 官方变形骨骼
     ↓
官方 JSON 导出器
```

这样可以最大程度避免自定义控制骨骼导致的兼容性问题。

---

## 六、能不能直接制作 Blender 动作？

可以，采用 Blender Python API，也就是 `bpy`。可以编写脚本完成：

- 自动创建 Action。
- 自动寻找骨骼。
- 自动设置关键帧。
- 自动设置骨骼旋转。
- 自动设置骨骼位移。
- 自动配置动画曲线。
- 自动创建 IK 约束。
- 自动烘焙动画。
- 自动生成动作轨迹预览。
- 批量导出动作。
- 自动生成多角度预览视频或序列帧。

例如设计一套原创的冰元素单手剑游戏连招，动作资产可以分为：

| 动作名称 | 动作表现 | 初步时长 |
|---|---|---:|
| Idle | 持剑待机 | 2.4s |
| Attack_01 | 快速起手横斩 | 0.55s |
| Attack_02 | 反向回旋斩 | 0.65s |
| Attack_03 | 转身上挑 | 0.78s |
| Attack_04 | 腾空回旋 | 0.95s |
| Attack_05 | 冰晶落地终结 | 1.20s |
| DashAttack | 残影突进 | 0.70s |
| AirAttack | 空中下落攻击 | 0.85s |
| Skill_E | 冰元素战技 | 1.10s |
| Skill_R | 特殊架势 | 0.60s |
| Skill_Q | 元素爆发演出 | 3.50s |

每个动作都是一个独立的 Blender Action，然后通过脚本管理它们。

不过，动作制作也有质量层面的区别。**程序生成关键帧不等于自动获得高质量的战斗动画。** 真正决定动作观感的是：

- 动作节奏
- 重心变化
- 身体协调
- 动作弧线
- 姿态剪影
- 预备与收势
- 身体各部分的时间差
- 动作之间的过渡
- 游戏动画中的夸张表现

所以需要通过预览动画进行多轮调整，而不是机械地生成几个骨骼旋转数值就认为完成。

---

## 七、能不能在 Blender 里面直接看到 YSM 角色执行招式？

**可以，这也是最值得专门开发的功能。**

如果只是在 EF 默认的 Steve 模型上制作动作，然后进入游戏查看 YSM 效果，开发效率会比较低。更倾向于给 Blender 增加一套 **YSM 预览重定向系统**：

```text
           EF 官方骨架
                │
                │ 同一套 Action
                │
       ┌────────┴────────┐
       ▼                 ▼
   EF 默认模型        YSM 预览模型
       │                 │
       ▼                 ▼
   官方动作效果       角色实际视觉效果
```

在 Blender 视口中，能够同时观察：

- 默认 EF 角色。
- 制作的 YSM 角色。
- 当前装备的武器。
- 动作轨迹。
- 身体与衣物的穿模情况。
- 不同比例角色的动作差异。

还可以做成切换按钮：

```text
┌──────────────────────────────┐
│       EF Animation Studio    │
├──────────────────────────────┤
│ [ 导入 YSM 模型 ]             │
│ [ 导入 BB 武器 ]              │
│ [ 读取 EF 官方骨架 ]          │
│ [ 自动建立骨骼映射 ]          │
│ [ 检查骨骼完整性 ]            │
├──────────────────────────────┤
│ 显示模式                      │
│ ○ EF 默认角色                 │
│ ● YSM 角色                    │
│ ○ 双模型对照                  │
├──────────────────────────────┤
│ 当前动作：Attack_01           │
│ [ 播放 ] [ 重置 ] [ 烘焙 ]    │
├──────────────────────────────┤
│ [ 导出当前动作 ]              │
│ [ 批量导出全部动作 ]          │
│ [ 生成预览 ]                  │
└──────────────────────────────┘
```

这个面板可以通过 Blender Python 插件实现。但要做到 Blender 预览和游戏内完全一致，还需要参考 EpicYSM 源码中的实际姿态变换算法，尤其是骨骼轴向、比例和关节位置的处理。不是简单添加几个 Copy Rotation 约束就能保证一致的。

---

## 八、最终接入现有 EF 武器附属

结合之前已经实现的元素反应底层，可以进一步把整个项目做成数据驱动的开发体系。例如一把武器：

```text
frostblade/
│
├── source/
│   ├── character.bbmodel
│   ├── weapon.bbmodel
│   ├── animation.blend
│   └── textures/
│
├── animations/
│   ├── idle.json
│   ├── attack_01.json
│   ├── attack_02.json
│   ├── attack_03.json
│   ├── attack_04.json
│   ├── attack_05.json
│   ├── skill_e.json
│   ├── skill_r.json
│   └── skill_q.json
│
├── config/
│   ├── weapon.json
│   ├── animation_timing.json
│   ├── bone_mapping.json
│   └── effects.json
│
└── scripts/
    ├── build_model.js
    ├── build_rig.py
    ├── build_animation.py
    ├── export_animation.py
    └── build.ps1
```

这是自己的开发源资产目录，并非 EF 强制要求的资源目录。最终由构建脚本部署到对应版本要求的位置。

然后由 Java 侧负责：

- 武器注册。
- Weapon Capability。
- 动画注册。
- 普攻连段。
- 技能释放。
- 动作取消。
- 攻击判定。
- 游戏伤害倍率。
- 元素附着。
- 调用现有元素反应系统。
- 粒子特效触发。
- 音效触发。
- 天赋效果。
- 冷却与资源消耗。

这样之后设计武器时，就能够从单纯的技能设计，发展为完整的资产开发：

```text
武器设计文案
      ↓
武器模型制作
      ↓
角色动作制作
      ↓
动作 JSON 导出
      ↓
Java 技能实现
      ↓
元素系统接入
      ↓
特效与音效
      ↓
游戏内测试
```

---

## 九、哪些问题需要提前解决？

不能因为安装了 EpicYSM，就认为所有兼容问题都消失了。真正可能影响开发效率的问题：

| 问题 | 风险 | 解决方向 |
|---|---|---|
| YSM 骨骼名称不规范 | 高 | 按 EpicYSM 识别规则建模 |
| 角色手臂长度不同 | 高 | 多角色预览及比例测试 |
| 双手持握出现脱手 | 高 | 检查重定向与双手约束 |
| 肘部、膝盖弯曲异常 | 高 | 规范关节位置与分段 |
| Blender 和游戏坐标系不同 | 中 | 使用官方导出器并校验 |
| 武器显示偏移 | 中 | 统一游戏模型挂点规范 |
| Root Motion 位移异常 | 高 | 核对 EF 动作位移处理 |
| 长发与裙摆穿模 | 中高 | 独立附属骨骼与动态表现 |
| YSM 表情在战斗中丢失 | 中 | 核对 EpicYSM 渲染模式 |
| 发光材质表现不一致 | 中 | 针对渲染模式测试 |
| 特殊附属动作不兼容 | 中高 | 检查自定义骨骼及渲染逻辑 |

尤其是头发、裙摆、尾巴、披风这类 EF 官方人体骨骼之外的结构，不能期待官方动作自动提供完整的次级动画。它们需要单独处理。

---

## 十、建议直接开发一套自己的工具链

暂定名称：**EF Asset Studio**。不做成新的 Minecraft 模组，而是作为自己的开发工具集合。

```text
EF_Asset_Studio/
│
├── Blockbench/
│   ├── EF_ModelBuilder.js
│   ├── EF_RigBuilder.js
│   └── EF_ModelValidator.js
│
├── Blender/
│   ├── __init__.py
│   ├── ysm_importer.py
│   ├── bbmodel_importer.py
│   ├── bone_mapper.py
│   ├── rig_builder.py
│   ├── animation_builder.py
│   ├── animation_baker.py
│   ├── animation_exporter.py
│   └── preview_panel.py
│
├── Config/
│   ├── bone_mapping.json
│   ├── model_standard.json
│   └── project_config.json
│
├── Templates/
│   ├── Character/
│   ├── Weapon/
│   └── Animation/
│
└── Tools/
    ├── Install.ps1
    ├── Build.ps1
    ├── Export.ps1
    └── Validate.ps1
```

可以按照之前采用的纯文本协作方式，尽可能使用 PowerShell、JavaScript、Python 自动化整个流程。不需要手动逐个创建骨骼、逐个输入关键帧、逐个配置约束。

后续甚至可以做到：

```powershell
.\Build.ps1 -Project FrostBlade
```

自动执行：

1. 检查源资产。
2. 检查骨骼映射。
3. 调用 Blender 后台模式。
4. 构建或更新动画工程。
5. 烘焙动画。
6. 调用 EF 官方导出插件。
7. 检查导出数据。
8. 部署到附属模组资源目录。
9. 输出构建报告。

这是可以实现的目标，具体自动化程度取决于官方导出器版本提供的接口。

---

## 十一、应该如何开始？

不建议第一步就制作高精度二次元角色，再做一整套五段普攻和三个技能。因为如果底层映射存在问题，后面的美术工作很可能需要返工。建议按四个阶段推进。

### 第一阶段：打通最小技术闭环

- 一个简单的原创 YSM 测试角色。
- 一把简单的游戏武器模型。
- 一套官方 EF 骨架。
- 一个待机动作。
- 一个基础攻击动作。
- Blender 导出 JSON。
- 游戏内通过 EpicYSM 验证。

这一阶段只关注技术正确性。

### 第二阶段：建立自动化工具

- Blockbench 自动建模。
- 自动骨骼划分。
- Blender 自动导入。
- YSM 预览重定向。
- 自动烘焙。
- 批量导出。
- PowerShell 一键部署。

### 第三阶段：验证复杂动画

- 多段连续攻击。
- 大幅度旋转。
- 空中动作。
- 双手持握。
- 武器特殊演出。
- 技能过渡。
- 根骨骼移动。
- 不同身体比例的角色适配。

### 第四阶段：正式资产开发

开始制作高质量原创角色、武器、整套战斗动画和技能表现。

---

## 十二、正式开始前需要提供的东西

| 文件或信息 | 用途 |
|---|---|
| Minecraft 版本 | 确定开发环境 |
| Forge 或 NeoForge 版本 | 确定模组加载环境 |
| Epic Fight 的具体版本 | 确定动画 API 与骨架规范 |
| YSM 的具体版本 | 确定模型格式 |
| EpicYSM 的具体版本或 JAR | 研究实际骨骼映射逻辑 |
| Blender 版本 | 确定 Python API |
| Blockbench 版本 | 确定插件接口 |
| EF 官方动画 `.blend` 模板 | 作为动作开发基准 |
| EF 官方 Blender 导出插件 | 确定导出接口 |
| 一个可编辑的 YSM 示例模型 | 用于兼容性验证 |

如果现在没有准备好这么多东西，也可以先从**使用的 Epic Fight、YSM、EpicYSM 三个模组的具体版本，以及官方 Blender 模板**开始。

---

## 【最终判断】

技术路线成立，而且值得投入时间搭建。AI 能承担建模数据生成、Blockbench 插件开发、骨骼构建、Blender 脚本开发、动作关键帧设计、动画重定向、EF 数据导出、Java 附属开发以及自动化工具链建设。

当前对话环境下，AI 不能直接接管本地 Blender 和 Blockbench，也不能在没有实际运行的情况下宣称资产已经验证通过。但可以将这些操作尽量转化为本地能够直接运行的脚本，通过截图、动画预览和运行日志进行迭代。

**最终目标应该不是仅仅做出一把武器，而是建立一套能够持续生产原创角色、武器和战斗动画的 EF 附属开发管线。** 一旦第一把武器完整跑通，第二把开始就能大量复用前面的基础设施。