package com.dsp2.genshinerc.client.debug.studio;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraBloom;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercNiagaraScenePolicy;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraGroupRouter;
import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.gpu.GercNiagaraTransmissionRenderer;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.ClientCommandHandler;
import org.slf4j.Logger;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class GercStudioSequence {

    private static final Logger LOGGER =
            LogUtils.getLogger();

    private static final int MAX_STEPS = 256;

    private static final int MAX_LENGTH = 32768;

    private static final Pattern DURATION = Pattern.compile(
            "([0-9]+(?:\\.[0-9]+)?)(ms|s|t|f)",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern COUNTER = Pattern.compile(
            "(?:^|\\s)([A-Za-z][A-Za-z0-9]*)=(\\d+)(?=\\s|$)"
    );

    private static final List<String> TESTS = List.of(
            "comp",
            "fx",
            "hdr",
            "groups"
    );

    private static final String DIAGNOSTICS =
            "gerchdr scene;"
                    + "gercshaderpack;"
                    + "gercgroups;"
                    + "gerclayers;"
                    + "gerchdr post;"
                    + "gerchdr receipts;"
                    + "gercbloom status;";

    private static final String COMP =
            "mark COMP_BEGIN;"
                    + "gercfx stopall;"
                    + "gercgroups on;"
                    + "gerclayers force off;"
                    + "wait 500ms;"
                    + "gercfx persistent;"
                    + "wait 1s;"
                    + "sample A;"
                    + "wait 3s;"
                    + "delta A;"
                    + DIAGNOSTICS
                    + "pause A：默认光影，请截图，然后输入 /d next;"
                    + "mark COMP_FORCE;"
                    + "gerclayers force on;"
                    + "wait 500ms;"
                    + "sample B;"
                    + "wait 3s;"
                    + "delta B;"
                    + DIAGNOSTICS
                    + "pause B：强制图层，请截图，然后输入 /d next;"
                    + "mark COMP_BASELINE;"
                    + "gerclayers force off;"
                    + "gercgroups off;"
                    + "wait 500ms;"
                    + "sample C;"
                    + "wait 3s;"
                    + "delta C;"
                    + DIAGNOSTICS
                    + "pause C：关闭分组，请截图，然后输入 /d next;"
                    + "gercgroups on;"
                    + "gerclayers force off;"
                    + "gercfx stopall;"
                    + "mark COMP_END";

    private static final String FX =
            "mark FX_BEGIN;"
                    + "gercfx check;"
                    + "gercfxaudit;"
                    + "gercabi;"
                    + "gercfx stopall;"
                    + "wait 500ms;"
                    + "gercfx persistent;"
                    + "wait 3s;"
                    + "gercfx list;"
                    + "gerchdr scene;"
                    + "gerchdr post;"
                    + "mark FX_END";

    private static final String HDR =
            "mark HDR_BEGIN;"
                    + "gerchdr status;"
                    + "gerchdr scene;"
                    + "gercshaderpack;"
                    + "gerchdr post;"
                    + "gerchdr receipts;"
                    + "gercbloom status;"
                    + "gercstyle status;"
                    + "mark HDR_END";

    private static final String GROUPS =
            "mark GROUPS_BEGIN;"
                    + "gercfx stopall;"
                    + "gercgroups on;"
                    + "gerclayers force on;"
                    + "wait 500ms;"
                    + "gercfx persistent;"
                    + "wait 1s;"
                    + "sample GROUPS;"
                    + "wait 3s;"
                    + "delta GROUPS;"
                    + DIAGNOSTICS
                    + "gercgroups owners;"
                    + "gercgroups plan;"
                    + "gerclayers pool;"
                    + "gerclayers force off;"
                    + "mark GROUPS_END";

    private static Task active;

    private static String previous;

    private static String previousName;

    private static long renderedFrames;

    private static long clientTicks;

    private static long serial;

    private static String lastResult = "尚未执行任务";

    private GercStudioSequence() {
    }

    private enum Kind {
        COMMAND,
        WAIT_TIME,
        WAIT_TICKS,
        WAIT_FRAMES,
        PAUSE,
        MARK,
        SAMPLE,
        DELTA
    }

    private record Step(
            Kind kind,
            String text,
            long amount
    ) {
    }

    private static final class Task {

        private final long id;
        private final String name;
        private final List<Step> steps;

        private final Object level;
        private final Object connection;

        private final long started;

        private final boolean restoreGroups;

        private final boolean initialGroups;
        private final boolean initialForce;

        private final Map<String, Map<String, Long>> samples =
                new LinkedHashMap<>();

        private int index;
        private int commands;
        private boolean paused;

        private long deadline;
        private long targetTick;
        private long targetFrame;

        private String waiting = "";

        private Task(
                long id,
                String name,
                List<Step> steps,
                boolean restoreGroups
        ) {
            Minecraft mc = Minecraft.getInstance();

            this.id = id;
            this.name = name;
            this.steps = steps;
            this.level = mc.level;
            this.connection = mc.getConnection();
            this.started = System.nanoTime();
            this.restoreGroups = restoreGroups;
            this.initialGroups = GercNiagaraGroupRouter.enabled();
            this.initialForce = GercNiagaraGroupRouter.forceTransmission();
        }

        private boolean sameSession() {
            Minecraft mc = Minecraft.getInstance();

            return mc.level != null
                    && mc.player != null
                    && mc.level == level
                    && mc.getConnection() == connection;
        }

        private boolean waiting() {
            if (paused) {
                return true;
            }

            if (deadline != 0L
                    && System.nanoTime() - deadline < 0L) {
                return true;
            }

            if (targetTick > clientTicks) {
                return true;
            }

            if (targetFrame > renderedFrames) {
                return true;
            }

            deadline = 0L;
            targetTick = 0L;
            targetFrame = 0L;
            waiting = "";

            return false;
        }

        private String progress() {
            return "#" + id
                    + " " + name
                    + " " + index
                    + "/" + steps.size()
                    + " 已执行命令=" + commands
                    + (paused
                    ? " 已暂停"
                    : waiting.isEmpty()
                    ? " 执行中"
                    : " " + waiting);
        }
    }

    public static List<String> tests() {
        return TESTS;
    }

    public static int unknownPreset(
            String name
    ) {
        return error(
                "未找到预设：" + name
                        + "，单条调试命令请使用 /d seq"
        );
    }

    public static int test(
            String name
    ) {
        return switch (name) {
            case "comp" -> begin(
                    "COMP",
                    COMP,
                    true
            );
            case "fx" -> begin(
                    "FX",
                    FX,
                    false
            );
            case "hdr" -> begin(
                    "HDR",
                    HDR,
                    false
            );
            case "groups" -> begin(
                    "GROUPS",
                    GROUPS,
                    true
            );
            default -> error("未知测试：" + name);
        };
    }

    public static int start(
            String text
    ) {
        return begin(
                "SEQ",
                text,
                false
        );
    }

    public static int repeat() {
        if (previous == null) {
            return error("没有可以重复的任务");
        }

        return begin(
                previousName,
                previous,
                "COMP".equals(previousName)
                        || "GROUPS".equals(previousName)
        );
    }

    private static int begin(
            String name,
            String text,
            boolean restoreGroups
    ) {
        Minecraft mc = Minecraft.getInstance();

        if (active != null) {
            return error(
                    "已有任务运行，请先执行 /d stop"
            );
        }

        if (mc.player == null
                || mc.level == null
                || mc.getConnection() == null) {
            return error("请先进入游戏世界");
        }

        try {
            List<Step> steps = parse(text);

            validate(steps);

            Task task = new Task(
                    ++serial,
                    name,
                    steps,
                    restoreGroups
            );

            active = task;

            previous = text;
            previousName = name;

            LOGGER.info(
                    "[GERC-Sequence] BEGIN id={} name={} steps={}",
                    task.id,
                    task.name,
                    task.steps.size()
            );

            message(
                    "开始 " + task.name
                            + "，共 " + task.steps.size()
                            + " 个步骤"
            );

            return 1;
        } catch (RuntimeException | LinkageError error) {
            LOGGER.warn(
                    "[GERC-Sequence] Start failed",
                    error
            );

            return error(
                    "任务创建失败：" + reason(error)
            );
        }
    }

    private static void validate(
            List<Step> steps
    ) {
        var dispatcher =
                ClientCommandHandler.getDispatcher();

        for (Step step : steps) {
            if (step.kind() != Kind.COMMAND) {
                continue;
            }

            String command = step.text();

            int space = command.indexOf(' ');

            String root = space < 0
                    ? command
                    : command.substring(0, space);

            if (root.equalsIgnoreCase("d")) {
                throw new IllegalArgumentException(
                        "禁止嵌套执行 /d"
                );
            }

            if (dispatcher.getRoot().getChild(root) == null) {
                throw new IllegalArgumentException(
                        "未注册的客户端指令：/" + root
                );
            }

            var source = ClientCommandHandler.getSource();

            if (source == null) {
                throw new IllegalStateException(
                        "客户端指令上下文不可用"
                );
            }

            var parsed = dispatcher.parse(
                    command,
                    source
            );

            if (parsed.getReader().canRead()
                    || parsed.getContext()
                    .getLastChild()
                    .getCommand() == null) {
                throw new IllegalArgumentException(
                        "指令语法错误：/" + command
                );
            }
        }
    }

    private static List<Step> parse(
            String text
    ) {
        if (text == null
                || text.isBlank()
                || text.length() > MAX_LENGTH) {
            throw new IllegalArgumentException(
                    "任务为空或长度超限"
            );
        }

        List<String> parts = split(text);

        List<Step> steps = new ArrayList<>();

        for (String raw : parts) {
            String part = raw.trim();

            if (part.isEmpty()) {
                continue;
            }

            if (part.startsWith("/")) {
                part = part.substring(1).trim();
            }

            if (part.isEmpty()) {
                throw new IllegalArgumentException(
                        "存在空命令"
                );
            }

            int space = part.indexOf(' ');

            String key = (
                    space < 0
                            ? part
                            : part.substring(0, space)
            ).toLowerCase(Locale.ROOT);

            String argument = space < 0
                    ? ""
                    : part.substring(space + 1).trim();

            Step step = switch (key) {
                case "wait" -> duration(argument);
                case "pause" -> new Step(
                        Kind.PAUSE,
                        argument,
                        0L
                );
                case "mark" -> new Step(
                        Kind.MARK,
                        argument,
                        0L
                );
                case "sample" -> new Step(
                        Kind.SAMPLE,
                        argument.isBlank() ? "DEFAULT" : argument,
                        0L
                );
                case "delta" -> new Step(
                        Kind.DELTA,
                        argument.isBlank() ? "DEFAULT" : argument,
                        0L
                );
                default -> new Step(
                        Kind.COMMAND,
                        part,
                        0L
                );
            };

            steps.add(step);

            if (steps.size() > MAX_STEPS) {
                throw new IllegalArgumentException(
                        "任务最多允许 " + MAX_STEPS + " 个步骤"
                );
            }
        }

        if (steps.isEmpty()) {
            throw new IllegalArgumentException(
                    "没有可执行步骤"
            );
        }

        return List.copyOf(steps);
    }

    private static List<String> split(
            String text
    ) {
        List<String> result = new ArrayList<>();

        StringBuilder current = new StringBuilder();

        char quote = 0;

        boolean escaped = false;

        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);

            if (escaped) {
                current.append(c);
                escaped = false;
                continue;
            }

            if (c == '\\' && quote != 0) {
                current.append(c);
                escaped = true;
                continue;
            }

            if (quote != 0) {
                current.append(c);

                if (c == quote) {
                    quote = 0;
                }

                continue;
            }

            if (c == '"' || c == '\'') {
                quote = c;
                current.append(c);
                continue;
            }

            if (c == ';' || c == '；') {
                result.add(current.toString());
                current.setLength(0);
                continue;
            }

            current.append(c);
        }

        if (quote != 0) {
            throw new IllegalArgumentException(
                    "引号未闭合"
            );
        }

        if (!current.isEmpty()) {
            result.add(current.toString());
        }

        return result;
    }

    private static Step duration(
            String text
    ) {
        Matcher matcher = DURATION.matcher(text);

        if (!matcher.matches()) {
            throw new IllegalArgumentException(
                    "等待格式应为 500ms、2s、20t 或 60f"
            );
        }

        BigDecimal number = new BigDecimal(
                matcher.group(1)
        );

        if (number.signum() <= 0) {
            throw new IllegalArgumentException(
                    "等待时间必须大于零"
            );
        }

        String unit = matcher.group(2)
                .toLowerCase(Locale.ROOT);

        if (unit.equals("t") || unit.equals("f")) {
            long count = number.longValueExact();

            long limit = unit.equals("t")
                    ? 12000L
                    : 120000L;

            if (count > limit) {
                throw new IllegalArgumentException(
                        "等待数量超限"
                );
            }

            return new Step(
                    unit.equals("t")
                            ? Kind.WAIT_TICKS
                            : Kind.WAIT_FRAMES,
                    text,
                    count
            );
        }

        BigDecimal nanoseconds = number.multiply(
                unit.equals("s")
                        ? BigDecimal.valueOf(1000000000L)
                        : BigDecimal.valueOf(1000000L)
        );

        long amount = nanoseconds
                .setScale(0, RoundingMode.CEILING)
                .longValueExact();

        if (amount > 600000000000L) {
            throw new IllegalArgumentException(
                    "单次等待不能超过10分钟"
            );
        }

        return new Step(
                Kind.WAIT_TIME,
                text,
                amount
        );
    }

    public static int resume() {
        Task task = active;

        if (task == null) {
            return error("当前没有任务");
        }

        if (!task.paused) {
            return error("任务没有处于人工暂停状态");
        }

        task.paused = false;
        task.waiting = "";

        LOGGER.info(
                "[GERC-Sequence] RESUME id={} step={}",
                task.id,
                task.index
        );

        message("继续 " + task.name);

        return 1;
    }

    public static int stop() {
        Task task = active;

        if (task == null) {
            return error("当前没有任务");
        }

        finish(
                task,
                false,
                "用户停止"
        );

        return 1;
    }

    public static int status() {
        Task task = active;

        message(
                task == null
                        ? lastResult
                        : task.progress()
        );

        return 1;
    }

    public static void renderTick() {
        Minecraft mc = Minecraft.getInstance();

        if (mc.level != null
                && mc.player != null
                && !mc.isPaused()) {
            renderedFrames++;
        }
    }

    public static void tick() {
        Task task = active;

        if (task == null) {
            return;
        }

        if (!task.sameSession()) {
            finish(
                    task,
                    false,
                    "游戏世界或连接已改变"
            );

            return;
        }

        Minecraft mc = Minecraft.getInstance();

        if (mc.isPaused()) {
            return;
        }

        clientTicks++;

        if (task.waiting()) {
            return;
        }

        if (task.index >= task.steps.size()) {
            finish(
                    task,
                    true,
                    "执行完成"
            );

            return;
        }

        Step step = task.steps.get(
                task.index++
        );

        try {
            run(task, step);
        } catch (RuntimeException | LinkageError error) {
            LOGGER.error(
                    "[GERC-Sequence] FAILED id={} step={} input={}",
                    task.id,
                    task.index,
                    step.text(),
                    error
            );

            finish(
                    task,
                    false,
                    "第 " + task.index
                            + " 步失败：" + reason(error)
            );
        }
    }

    private static void run(
            Task task,
            Step step
    ) {
        LOGGER.info(
                "[GERC-Sequence] STEP id={} index={}/{} type={} text={}",
                task.id,
                task.index,
                task.steps.size(),
                step.kind(),
                step.text()
        );

        switch (step.kind()) {
            case WAIT_TIME -> {
                task.deadline =
                        System.nanoTime() + step.amount();

                task.waiting = "等待 " + step.text();
            }

            case WAIT_TICKS -> {
                task.targetTick =
                        clientTicks + step.amount();

                task.waiting = "等待 " + step.text();
            }

            case WAIT_FRAMES -> {
                task.targetFrame =
                        renderedFrames + step.amount();

                task.waiting = "等待 " + step.text();
            }

            case PAUSE -> {
                task.paused = true;

                task.waiting = step.text();

                message(
                        step.text().isBlank()
                                ? "任务暂停，请输入 /d next 继续"
                                : step.text()
                );
            }

            case MARK -> {
                LOGGER.info(
                        "[GERC-Sequence] MARK id={} {}",
                        task.id,
                        step.text()
                );
            }

            case SAMPLE -> {
                Map<String, Long> values =
                        counters();

                task.samples.put(
                        step.text(),
                        values
                );

                LOGGER.info(
                        "[GERC-Sequence] SAMPLE id={} name={} values={}",
                        task.id,
                        step.text(),
                        values
                );
            }

            case DELTA -> {
                Map<String, Long> before =
                        task.samples.get(step.text());

                if (before == null) {
                    throw new IllegalStateException(
                            "没有对应的 sample：" + step.text()
                    );
                }

                Map<String, Long> now =
                        counters();

                Map<String, Long> delta =
                        new LinkedHashMap<>();

                for (var entry : now.entrySet()) {
                    Long previous =
                            before.get(entry.getKey());

                    if (previous != null) {
                        delta.put(
                                entry.getKey(),
                                entry.getValue() - previous
                        );
                    }
                }

                LOGGER.info(
                        "[GERC-Sequence] DELTA id={} name={} values={}",
                        task.id,
                        step.text(),
                        delta
                );

                diagnostics(task);
            }

            case COMMAND -> {
                var result =
                        GercCommandWorkspace.execute(
                                step.text()
                        );

                LOGGER.info(
                        "[GERC-Sequence] RESULT id={} step={} success={} message={}",
                        task.id,
                        task.index,
                        result.success(),
                        result.message()
                );

                if (!result.success()) {
                    throw new IllegalStateException(
                            String.valueOf(result.message())
                    );
                }

                task.commands++;
            }
        }
    }

    private static Map<String, Long> counters() {
        Map<String, Long> values =
                new LinkedHashMap<>();

        collect(
                values,
                "group.",
                GercNiagaraGroupRouter.status()
        );

        collect(
                values,
                "layer.",
                GercNiagaraTransmissionRenderer.status()
        );

        collect(
                values,
                "external.",
                GercNiagaraScenePolicy.particleLayerStatus()
        );

        values.put(
                "bloom.completed",
                (long) GercNiagaraBloom.completedComposites()
        );

        return values;
    }

    private static void collect(
            Map<String, Long> destination,
            String prefix,
            String text
    ) {
        Matcher matcher = COUNTER.matcher(text);

        while (matcher.find()) {
            destination.putIfAbsent(
                    prefix + matcher.group(1),
                    Long.parseLong(matcher.group(2))
            );
        }
    }

    private static void diagnostics(
            Task task
    ) {
        LOGGER.info(
                "[GERC-Sequence] SCENE id={} {}",
                task.id,
                GercNiagaraScenePolicy.status()
        );

        LOGGER.info(
                "[GERC-Sequence] PARTICLE id={} {}",
                task.id,
                GercNiagaraScenePolicy.particleLayerStatus()
        );

        LOGGER.info(
                "[GERC-Sequence] GROUP id={} {}",
                task.id,
                GercNiagaraGroupRouter.status()
        );

        LOGGER.info(
                "[GERC-Sequence] LAYER id={} {}",
                task.id,
                GercNiagaraTransmissionRenderer.status()
        );
    }

    private static void finish(
            Task task,
            boolean success,
            String reason
    ) {
        if (active != task) {
            return;
        }

        active = null;

        boolean sameSession = task.sameSession();

        if (task.restoreGroups && sameSession) {
            try {
                if (GercNiagaraGroupRouter.enabled()
                        != task.initialGroups) {
                    GercNiagaraGroupRouter.setEnabled(
                            task.initialGroups
                    );
                }

                GercNiagaraGroupRouter.setForceTransmission(
                        task.initialForce
                );
            } catch (RuntimeException | LinkageError error) {
                LOGGER.warn(
                        "[GERC-Sequence] Restore failed",
                        error
                );
            }
        }

        long elapsed =
                (System.nanoTime() - task.started)
                        / 1000000L;

        lastResult =
                "#" + task.id
                        + " " + task.name
                        + " " + reason
                        + "，命令 " + task.commands
                        + "，耗时 " + elapsed + "ms";

        LOGGER.info(
                "[GERC-Sequence] END id={} success={} commands={} elapsedMs={} reason={}",
                task.id,
                success,
                task.commands,
                elapsed,
                reason
        );

        if (sameSession) {
            message(lastResult);
        }
    }

    private static String reason(
            Throwable error
    ) {
        String message = error.getMessage();

        return message == null || message.isBlank()
                ? error.getClass().getSimpleName()
                : message;
    }

    private static int error(
            String text
    ) {
        message("错误：" + text);

        return 0;
    }

    private static void message(
            String text
    ) {
        Minecraft mc = Minecraft.getInstance();

        if (mc.player != null) {
            mc.player.displayClientMessage(
                    Component.literal(
                            "[GERC-Test] " + text
                    ),
                    false
            );
        }
    }
}
