package com.dsp2.genshinerc.client.debug.studio;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercEffectPostProfiles;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraBloom;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class GercStudioScreen extends Screen {

    private static final int BASE = 0xEC101822;
    private static final int PANEL = 0xE51A2635;
    private static final int LINE = 0xFF30485E;
    private static final int ACCENT = 0xFF4BDAC4;
    private static final int TEXT = 0xFFE2EAF3;
    private static final int MUTED = 0xFF91A8BE;

    private static final String[] PARAMETERS = {
            "intensity",
            "threshold",
            "knee",
            "radius",
            "scatter",
            "saturation",
            "limit",
            "anamorphic",
            "red",
            "green",
            "blue"
    };

    private static final String[] LABELS = {
            "泛光强度",
            "亮度阈值",
            "柔和阈值",
            "模糊半径",
            "远光扩散",
            "颜色饱和度",
            "高亮保护",
            "横向泛光",
            "红色倍率",
            "绿色倍率",
            "蓝色倍率"
    };

    private static final float[] STEPS = {
            0.10F,
            0.05F,
            0.05F,
            0.10F,
            0.10F,
            0.05F,
            0.50F,
            0.10F,
            0.05F,
            0.05F,
            0.05F
    };

    private static final GercCommandWorkspace WORKSPACE =
            new GercCommandWorkspace();

    private static int rememberedTab;

    private final List<ResourceLocation> effects =
            new ArrayList<>();

    private int tab;
    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;
    private int bottom;
    private int split;

    private int nodePage;
    private int queuePage;
    private int presetPage;
    private int effectPage;
    private int parameterPage;
    private int quickPage;

    private int selectedQueue = -1;

    private String commandText = "";
    private String argumentText = "";
    private String presetName = "";

    private String info = "点击指令节点，或选择组合预设";
    private boolean success = true;

    private EditBox commandInput;
    private EditBox argumentInput;
    private EditBox presetInput;

    private ResourceLocation selectedEffect;

    private GercEffectPostProfiles.Profile editing;

    private final List<TextLabel> labels = new ArrayList<>();

    private record TextLabel(
            String text,
            int x,
            int y,
            int color,
            int maxWidth
    ) {
    }

    public GercStudioScreen() {
        super(Component.literal("GERC Developer Studio"));

        tab = rememberedTab;

        commandText = WORKSPACE.command();

        editing = GercEffectPostProfiles.current();
    }

    @Override
    protected void init() {
        panelWidth = Math.min(650, width - 14);
        panelHeight = Math.min(390, height - 12);

        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;

        bottom = top + panelHeight;

        split = left + panelWidth / 2;

        effects.clear();
        effects.addAll(GercEffectPostProfiles.available());

        rebuild();
    }

    private void rebuild() {
        clearWidgets();

        commandInput = null;
        argumentInput = null;
        presetInput = null;

        labels.clear();

        int tabWidth = (panelWidth - 20) / 4;

        String[] tabs = {
                "指令积木",
                "组合预设",
                "特效调色",
                "快捷操作"
        };

        for (int i = 0; i < tabs.length; i++) {
            int index = i;

            Button button = button(
                    left + 10 + i * tabWidth,
                    top + 25,
                    tabWidth - 3,
                    18,
                    tabs[i],
                    () -> {
                        tab = index;
                        rememberedTab = index;

                        if (tab == 2) {
                            editing = GercEffectPostProfiles.current();
                        }

                        rebuild();
                    }
            );

            button.active = tab != i;
        }

        button(
                left + panelWidth - 24,
                top + 4,
                18,
                16,
                "X",
                this::onClose
        );

        switch (tab) {
            case 0 -> buildCommands();
            case 1 -> buildPresets();
            case 2 -> buildProfiles();
            case 3 -> buildQuick();
        }
    }

    private void buildCommands() {
        int start = top + 60;
        int column = split - left - 16;

        int rows = Math.max(
                1,
                (panelHeight - 158) / 20
        );

        var nodes = WORKSPACE.children();

        int pages = pageCount(nodes.size(), rows);

        nodePage = Mth.clamp(
                nodePage,
                0,
                pages - 1
        );

        label(
                WORKSPACE.command().isBlank()
                        ? "已注册客户端指令"
                        : "下一块",
                left + 12,
                top + 48,
                ACCENT,
                column
        );

        label(
                "组合队列  " + WORKSPACE.queue().size(),
                split + 6,
                top + 48,
                ACCENT,
                column
        );

        for (int i = 0; i < rows; i++) {
            int index = nodePage * rows + i;

            if (index >= nodes.size()) break;

            var node = nodes.get(index);

            boolean argument =
                    node instanceof ArgumentCommandNode<?, ?>;

            String name = argument
                    ? "<" + node.getName() + ">"
                    : node.getName();

            button(
                    left + 10,
                    start + i * 20,
                    column,
                    18,
                    fit(name, column - 10),
                    () -> {
                        try {
                            WORKSPACE.select(
                                    node,
                                    argumentText
                            );

                            commandText = WORKSPACE.command();
                            argumentText = "";
                            nodePage = 0;

                            setInfo("已添加 " + name, true);

                            rebuild();
                        } catch (RuntimeException error) {
                            setInfo(error.getMessage(), false);

                            if (argumentInput != null) {
                                setFocused(argumentInput);
                            }
                        }
                    }
            );
        }

        int queuePages = pageCount(
                WORKSPACE.queue().size(),
                rows
        );

        queuePage = Mth.clamp(
                queuePage,
                0,
                queuePages - 1
        );

        for (int i = 0; i < rows; i++) {
            int index = queuePage * rows + i;

            if (index >= WORKSPACE.queue().size()) {
                break;
            }

            String value = WORKSPACE.queue().get(index);

            int selected = index;

            String text =
                    (selectedQueue == index ? "> " : "")
                            + (index + 1) + " "
                            + value;

            button(
                    split + 5,
                    start + i * 20,
                    column,
                    18,
                    fit(text, column - 10),
                    () -> {
                        selectedQueue = selected;
                        commandText = value;

                        setInfo(
                                "已选择第 " + (selected + 1) + " 项",
                                true
                        );

                        rebuild();
                    }
            );
        }

        int pageY = bottom - 97;

        pager(
                left + 10,
                pageY,
                column,
                nodePage,
                pages,
                value -> nodePage = value
        );

        pager(
                split + 5,
                pageY,
                column,
                queuePage,
                queuePages,
                value -> queuePage = value
        );

        int argWidth = Math.max(68, column - 67);

        argumentInput = input(
                left + 10,
                bottom - 76,
                argWidth,
                argumentText,
                "在这里填写参数"
        );

        argumentInput.setResponder(
                value -> argumentText = value
        );

        button(
                left + 14 + argWidth,
                bottom - 76,
                29,
                17,
                "返回",
                () -> {
                    WORKSPACE.back();
                    commandText = WORKSPACE.command();

                    nodePage = 0;

                    rebuild();
                }
        );

        button(
                left + 46 + argWidth,
                bottom - 76,
                26,
                17,
                "清空",
                () -> {
                    WORKSPACE.clearSteps();

                    commandText = "";
                    argumentText = "";

                    nodePage = 0;

                    rebuild();
                }
        );

        int editWidth = (column - 6) / 4;

        String[] operations = {
                "上移",
                "下移",
                "删除",
                "替换"
        };

        for (int i = 0; i < 4; i++) {
            int operation = i;

            button(
                    split + 5 + i * (editWidth + 2),
                    bottom - 76,
                    editWidth,
                    17,
                    operations[i],
                    () -> editQueue(operation)
            );
        }

        commandInput = input(
                left + 10,
                bottom - 55,
                panelWidth - 20,
                commandText,
                "可编辑完整指令"
        );

        commandInput.setMaxLength(512);

        commandInput.setResponder(
                value -> commandText = value
        );

        String[] actions = {
                "直接执行",
                "加入队列",
                "执行全部",
                "保存组合",
                "清空队列"
        };

        int actionWidth = (panelWidth - 28) / 5;

        for (int i = 0; i < actions.length; i++) {
            int action = i;

            button(
                    left + 10 + i * (actionWidth + 2),
                    bottom - 34,
                    actionWidth,
                    18,
                    actions[i],
                    () -> performAction(action)
            );
        }
    }

    private void editQueue(int operation) {
        List<String> queue = WORKSPACE.queue();

        if (selectedQueue < 0
                || selectedQueue >= queue.size()) {
            setInfo("先选择队列中的一项", false);
            return;
        }

        if (operation == 0 && selectedQueue > 0) {
            Collections.swap(
                    queue,
                    selectedQueue,
                    selectedQueue - 1
            );

            selectedQueue--;
        }

        if (operation == 1
                && selectedQueue < queue.size() - 1) {
            Collections.swap(
                    queue,
                    selectedQueue,
                    selectedQueue + 1
            );

            selectedQueue++;
        }

        if (operation == 2) {
            queue.remove(selectedQueue);
            selectedQueue = -1;
        }

        if (operation == 3) {
            String value =
                    GercCommandWorkspace.normalize(commandText);

            if (value.isBlank()) {
                setInfo("指令不能为空", false);
                return;
            }

            queue.set(selectedQueue, value);
        }

        rebuild();
    }

    private void performAction(int action) {
        try {
            switch (action) {
                case 0 -> result(
                        GercCommandWorkspace.execute(commandText)
                );

                case 1 -> {
                    WORKSPACE.add(commandText);

                    selectedQueue =
                            WORKSPACE.queue().size() - 1;

                    setInfo("已加入队列", true);

                    rebuild();
                }

                case 2 -> result(
                        GercCommandWorkspace.execute(
                                WORKSPACE.queue()
                        )
                );

                case 3 -> {
                    tab = 1;
                    rememberedTab = 1;

                    rebuild();

                    if (presetInput != null) {
                        setFocused(presetInput);
                    }
                }

                case 4 -> {
                    WORKSPACE.queue().clear();

                    selectedQueue = -1;
                    queuePage = 0;

                    rebuild();
                }
            }
        } catch (RuntimeException error) {
            setInfo(error.getMessage(), false);
        }
    }

    private void buildPresets() {
        int rows = Math.max(
                1,
                (panelHeight - 134) / 22
        );

        List<String> names =
                GercStudioPresets.names();

        int pages = pageCount(names.size(), rows);

        presetPage = Mth.clamp(
                presetPage,
                0,
                pages - 1
        );

        label(
                "内置与自定义组合",
                left + 12,
                top + 49,
                ACCENT,
                panelWidth - 24
        );

        for (int i = 0; i < rows; i++) {
            int index = presetPage * rows + i;

            if (index >= names.size()) break;

            String name = names.get(index);

            List<String> commands =
                    GercStudioPresets.get(name);

            int y = top + 62 + i * 22;

            int nameWidth = panelWidth - 157;

            label(
                    fit(
                            name + "  [" + commands.size() + "]",
                            nameWidth
                    ),
                    left + 14,
                    y + 5,
                    TEXT,
                    nameWidth
            );

            int x = left + panelWidth - 141;

            button(
                    x,
                    y,
                    42,
                    18,
                    "执行",
                    () -> result(
                            GercCommandWorkspace.execute(commands)
                    )
            );

            button(
                    x + 44,
                    y,
                    42,
                    18,
                    "编辑",
                    () -> {
                        WORKSPACE.load(commands);

                        presetName = name;
                        selectedQueue = -1;
                        queuePage = 0;

                        tab = 0;
                        rememberedTab = 0;

                        setInfo("已载入组合 " + name, true);

                        rebuild();
                    }
            );

            Button delete = button(
                    x + 88,
                    y,
                    42,
                    18,
                    "删除",
                    () -> {
                        try {
                            GercStudioPresets.remove(name);
                            setInfo("已删除 " + name, true);
                            rebuild();
                        } catch (RuntimeException error) {
                            setInfo(error.getMessage(), false);
                        }
                    }
            );

            delete.active = GercStudioPresets.custom(name);
        }

        pager(
                left + 10,
                bottom - 65,
                panelWidth - 20,
                presetPage,
                pages,
                value -> presetPage = value
        );

        presetInput = input(
                left + 10,
                bottom - 39,
                panelWidth - 119,
                presetName,
                "输入自定义组合名称"
        );

        presetInput.setMaxLength(40);

        presetInput.setResponder(
                value -> presetName = value
        );

        button(
                left + panelWidth - 105,
                bottom - 39,
                95,
                18,
                "保存当前队列",
                () -> {
                    try {
                        GercStudioPresets.put(
                                presetName,
                                WORKSPACE.queue()
                        );

                        setInfo("组合已保存", true);

                        rebuild();
                    } catch (RuntimeException error) {
                        setInfo(error.getMessage(), false);
                    }
                }
        );
    }

    private void buildProfiles() {
        int rows = Math.max(
                1,
                (panelHeight - 143) / 21
        );

        int effectCount = effects.size() + 1;

        effectPage = Mth.clamp(
                effectPage,
                0,
                effectCount - 1
        );

        selectedEffect = effectPage == 0
                ? null
                : effects.get(effectPage - 1);

        String effectName = selectedEffect == null
                ? "基础预设 / 所有未注册特效"
                : selectedEffect.toString();

        button(
                left + 10,
                top + 49,
                24,
                18,
                "<",
                () -> selectEffect(-1)
        );

        button(
                left + panelWidth - 34,
                top + 49,
                24,
                18,
                ">",
                () -> selectEffect(1)
        );

        label(
                effectName,
                left + 40,
                top + 54,
                ACCENT,
                panelWidth - 80
        );

        int pages = pageCount(
                PARAMETERS.length,
                rows
        );

        parameterPage = Mth.clamp(
                parameterPage,
                0,
                pages - 1
        );

        for (int i = 0; i < rows; i++) {
            int index = parameterPage * rows + i;

            if (index >= PARAMETERS.length) break;

            int y = top + 73 + i * 21;

            String key = PARAMETERS[index];

            int right = left + panelWidth - 10;

            label(
                    LABELS[index],
                    left + 14,
                    y + 5,
                    TEXT,
                    78
            );

            if (panelWidth >= 440) {
                label(
                        key,
                        left + 103,
                        y + 5,
                        MUTED,
                        100
                );
            }

            float value = editing.get(key);

            button(
                    right - 175,
                    y,
                    29,
                    18,
                    "--",
                    () -> adjust(index, -5)
            );

            button(
                    right - 144,
                    y,
                    24,
                    18,
                    "-",
                    () -> adjust(index, -1)
            );

            label(
                    String.format(
                            Locale.ROOT,
                            "%.2f",
                            value
                    ),
                    right - 112,
                    y + 5,
                    ACCENT,
                    49
            );

            button(
                    right - 55,
                    y,
                    24,
                    18,
                    "+",
                    () -> adjust(index, 1)
            );

            button(
                    right - 29,
                    y,
                    29,
                    18,
                    "++",
                    () -> adjust(index, 5)
            );
        }

        pager(
                left + 10,
                bottom - 64,
                panelWidth - 20,
                parameterPage,
                pages,
                value -> parameterPage = value
        );

        int buttonWidth = (panelWidth - 28) / 5;

        String[] actions = {
                "保存配置",
                "设为基础",
                "读取当前",
                "自动应用",
                "恢复默认"
        };

        for (int i = 0; i < actions.length; i++) {
            int operation = i;

            button(
                    left + 10 + i * (buttonWidth + 2),
                    bottom - 39,
                    buttonWidth,
                    18,
                    actions[i],
                    () -> profileAction(operation)
            );
        }
    }

    private void selectEffect(int delta) {
        effectPage = Math.floorMod(
                effectPage + delta,
                effects.size() + 1
        );

        selectedEffect = effectPage == 0
                ? null
                : effects.get(effectPage - 1);

        editing = GercEffectPostProfiles.resolve(
                selectedEffect
        );

        GercEffectPostProfiles.preview(
                selectedEffect,
                editing
        );

        parameterPage = 0;

        setInfo("已切换配置并实时预览", true);

        rebuild();
    }

    private void adjust(int parameter, int multiplier) {
        String name = PARAMETERS[parameter];

        float value = editing.get(name)
                + STEPS[parameter] * multiplier;

        editing = editing.with(name, value);

        GercEffectPostProfiles.preview(
                selectedEffect,
                editing
        );

        setInfo(
                LABELS[parameter] + " "
                        + String.format(
                        Locale.ROOT,
                        "%.2f",
                        editing.get(name)
                ),
                true
        );

        rebuild();
    }

    private void profileAction(int operation) {
        try {
            switch (operation) {
                case 0 -> {
                    if (selectedEffect == null) {
                        GercEffectPostProfiles.saveBase(editing);
                    } else {
                        GercEffectPostProfiles.saveEffect(
                                selectedEffect,
                                editing
                        );
                    }

                    setInfo("配置已保存", true);
                }

                case 1 -> {
                    GercEffectPostProfiles.saveBase(editing);

                    setInfo(
                            "已保存为所有新特效的基础配置",
                            true
                    );
                }

                case 2 -> {
                    editing = GercEffectPostProfiles.current();

                    setInfo("已读取当前渲染参数", true);
                }

                case 3 -> {
                    GercEffectPostProfiles.automatic();

                    GercEffectPostProfiles.base().apply();

                    setInfo("已恢复自动配置选择", true);
                }

                case 4 -> {
                    editing = GercEffectPostProfiles.base();

                    GercEffectPostProfiles.preview(
                            selectedEffect,
                            editing
                    );

                    setInfo("已载入基础参数，尚未保存", true);
                }
            }

            rebuild();
        } catch (RuntimeException error) {
            setInfo(error.getMessage(), false);
        }
    }

    private void buildQuick() {
        String[][] actions = {
                {"纯 UE", "gerclayer solo ue"},
                {"纯 AAA", "gerclayer solo aaa"},
                {"纯原生", "gerclayer solo native"},
                {"纯网格", "gerclayer solo mesh"},
                {"UE + 网格", "gerclayer hybrid"},
                {"全部开启", "gerclayer all"},
                {"全部关闭", "gerclayer none"},
                {"恢复分层", "gerclayer reset"},
                {"跟随特效", "gercfx follow"},
                {"原地播放", "gercfx play"},
                {"持续播放", "gercfx persistent"},
                {"实体附着", "gercfx attach"},
                {"模拟挥舞", "gercfx swing"},
                {"停止预览", "gercfx stop"},
                {"开启泛光", "gercbloom on"},
                {"关闭泛光", "gercbloom off"},
                {"近光缓冲", "gercbloom debug near"},
                {"远光缓冲", "gercbloom debug far"},
                {"发光缓冲", "gercbloom debug glow"},
                {"正常画面", "gercbloom debug off"},
                {"动态光开启", "gerclayer light on"},
                {"动态光关闭", "gerclayer light off"},
                {"网格纹理 A", "gercmesh ribbon"},
                {"网格纹理 B", "gercmesh ribbon_alt"},
                {"网格棋盘", "gercmesh checker"},
                {"网格线框", "gercmesh wire"},
                {"刷新缓冲", "gercresize refresh"},
                {"重载泛光", "gercbloom reload"}
        };

        int columns = panelWidth >= 490 ? 4 : 3;

        int rows = Math.max(
                1,
                (panelHeight - 105) / 24
        );

        int capacity = rows * columns;

        int pages = pageCount(
                actions.length,
                capacity
        );

        quickPage = Mth.clamp(
                quickPage,
                0,
                pages - 1
        );

        int size = (panelWidth - 20) / columns;

        label(
                "点击立即执行，游戏世界保持运行",
                left + 12,
                top + 49,
                ACCENT,
                panelWidth - 24
        );

        for (int i = 0; i < capacity; i++) {
            int index = quickPage * capacity + i;

            if (index >= actions.length) break;

            String[] action = actions[index];

            int x = left + 10 + (i % columns) * size;

            int y = top + 63 + (i / columns) * 24;

            button(
                    x,
                    y,
                    size - 4,
                    21,
                    action[0],
                    () -> result(
                            GercCommandWorkspace.execute(
                                    action[1]
                            )
                    )
            );
        }

        pager(
                left + 10,
                bottom - 39,
                panelWidth - 20,
                quickPage,
                pages,
                value -> quickPage = value
        );
    }

    private void result(
            GercCommandWorkspace.Result result
    ) {
        setInfo(
                result.message(),
                result.success()
        );
    }

    private Button button(
            int x,
            int y,
            int w,
            int h,
            String title,
            Runnable action
    ) {
        return addRenderableWidget(
                Button.builder(
                        Component.literal(title),
                        button -> action.run()
                ).bounds(
                        x,
                        y,
                        Math.max(10, w),
                        h
                ).build()
        );
    }

    private EditBox input(
            int x,
            int y,
            int w,
            String value,
            String hint
    ) {
        EditBox edit = new EditBox(
                font,
                x,
                y,
                Math.max(20, w),
                17,
                Component.literal(hint)
        );

        edit.setMaxLength(512);
        edit.setValue(value);
        edit.setHint(Component.literal(hint));

        return addRenderableWidget(edit);
    }

    private void pager(
            int x,
            int y,
            int w,
            int current,
            int pages,
            java.util.function.IntConsumer select
    ) {
        Button previous = button(
                x,
                y,
                24,
                17,
                "<",
                () -> {
                    select.accept(current - 1);
                    rebuild();
                }
        );

        previous.active = current > 0;

        Button next = button(
                x + w - 24,
                y,
                24,
                17,
                ">",
                () -> {
                    select.accept(current + 1);
                    rebuild();
                }
        );

        next.active = current + 1 < pages;

        String text = (current + 1) + " / " + pages;

        label(
                text,
                x + (w - font.width(text)) / 2,
                y + 5,
                MUTED,
                w - 50
        );
    }

    private int pageCount(int size, int rows) {
        return Math.max(
                1,
                (size + rows - 1) / rows
        );
    }

    private void label(
            String text,
            int x,
            int y,
            int color,
            int maxWidth
    ) {
        labels.add(
                new TextLabel(
                        text,
                        x,
                        y,
                        color,
                        maxWidth
                )
        );
    }

    private String fit(String value, int maxWidth) {
        if (value == null) return "";

        if (font.width(value) <= maxWidth) {
            return value;
        }

        return font.plainSubstrByWidth(
                value,
                Math.max(1, maxWidth - font.width("..."))
        ) + "...";
    }

    private void setInfo(
            String message,
            boolean success
    ) {
        this.info = message == null
                ? "未知错误"
                : message;

        this.success = success;
    }

    @Override
    public void tick() {
        if (commandInput != null) {
            commandInput.tick();
        }

        if (argumentInput != null) {
            argumentInput.tick();
        }

        if (presetInput != null) {
            presetInput.tick();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float partialTick
    ) {
        graphics.fill(
                0,
                0,
                width,
                height,
                0x35000000
        );

        graphics.fill(
                left - 1,
                top - 1,
                left + panelWidth + 1,
                bottom + 1,
                LINE
        );

        graphics.fill(
                left,
                top,
                left + panelWidth,
                bottom,
                BASE
        );

        graphics.fill(
                left,
                top,
                left + panelWidth,
                top + 2,
                ACCENT
        );

        graphics.fill(
                left + 6,
                top + 46,
                left + panelWidth - 6,
                bottom - 14,
                PANEL
        );

        graphics.drawString(
                font,
                "GERC",
                left + 10,
                top + 9,
                ACCENT,
                false
        );

        graphics.drawString(
                font,
                "DEVELOPER STUDIO",
                left + 46,
                top + 9,
                TEXT,
                false
        );

        if (panelWidth >= 420) {
            graphics.drawString(
                    font,
                    GercNiagaraBloom.enabled()
                            ? "BLOOM V2  ON"
                            : "BLOOM V2  OFF",
                    left + panelWidth - 122,
                    top + 9,
                    GercNiagaraBloom.enabled()
                            ? ACCENT
                            : MUTED,
                    false
            );
        }

        if (tab == 0) {
            graphics.fill(
                    split - 2,
                    top + 48,
                    split - 1,
                    bottom - 57,
                    LINE
            );
        }

        for (TextLabel label : labels) {
            graphics.drawString(
                    font,
                    fit(label.text(), label.maxWidth()),
                    label.x(),
                    label.y(),
                    label.color(),
                    false
            );
        }

        String status = info;

        if (tab == 2
                && GercEffectPostProfiles.activeKinds() > 1) {
            status = "多个特效共用当前 HDR 配置 "
                    + GercEffectPostProfiles.activeProfile();
        }

        graphics.drawString(
                font,
                fit(status, panelWidth - 20),
                left + 10,
                bottom - 11,
                success ? ACCENT : 0xFFFF7777,
                false
        );

        super.render(
                graphics,
                mouseX,
                mouseY,
                partialTick
        );
    }
}