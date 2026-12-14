package com.dsp2.genshinerc.client.debug.studio;

import com.dsp2.genshinerc.client.render.vfx.lumenfx.post.GercEffectPostProfiles;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.commands.CommandSourceStack;
import net.minecraftforge.client.ClientCommandHandler;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class GercCommandWorkspace {

    public record Step(
            CommandNode<CommandSourceStack> node,
            String text
    ) {
    }

    public record Result(
            boolean success,
            String message
    ) {
    }

    private final List<Step> steps = new ArrayList<>();

    private final List<String> queue = new ArrayList<>();

    private static boolean executing;

    private static String feedback = "";

    public static boolean executing() {
        return executing;
    }

    public static void captureFeedback(String text) {
        if (executing && text != null) {
            feedback = text;
        }
    }

    public static CommandDispatcher<CommandSourceStack> dispatcher() {
        return ClientCommandHandler.getDispatcher();
    }

    public List<CommandNode<CommandSourceStack>> children() {
        var dispatcher = dispatcher();

        if (dispatcher == null) return List.of();

        CommandNode<CommandSourceStack> node =
                steps.isEmpty()
                        ? dispatcher.getRoot()
                        : steps.get(steps.size() - 1).node();

        int redirects = 0;

        while (node.getRedirect() != null && redirects++ < 12) {
            node = node.getRedirect();
        }

        var source = ClientCommandHandler.getSource();

        List<CommandNode<CommandSourceStack>> result =
                new ArrayList<>();

        for (var child : node.getChildren()) {
            if (steps.isEmpty()
                    && child.getName().equals("d")) {
                continue;
            }

            try {
                if (child.canUse(source)) {
                    result.add(child);
                }
            } catch (RuntimeException ignored) {
            }
        }

        result.sort(
                Comparator.comparingInt(
                        (CommandNode<CommandSourceStack> item) ->
                                item.getName().startsWith("gerc")
                                        ? 0
                                        : 1
                ).thenComparing(CommandNode::getName)
        );

        return result;
    }

    public void select(
            CommandNode<CommandSourceStack> node,
            String value
    ) {
        boolean argument =
                node instanceof ArgumentCommandNode<?, ?>;

        String text = argument
                ? value.trim()
                : node.getName();

        if (text.isEmpty()) {
            throw new IllegalArgumentException(
                    "请填写参数"
            );
        }

        if (argument) {
            var reader = new com.mojang.brigadier.StringReader(text);

            try {
                var arg = (ArgumentCommandNode<?, ?>) node;

                arg.getType().parse(reader);

                if (reader.canRead()) {
                    throw new IllegalArgumentException(
                            "参数包含多余内容"
                    );
                }
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException error) {
                throw new IllegalArgumentException(
                        error.getRawMessage().getString()
                );
            }
        }

        steps.add(new Step(node, text));
    }

    public void back() {
        if (!steps.isEmpty()) {
            steps.remove(steps.size() - 1);
        }
    }

    public void clearSteps() {
        steps.clear();
    }

    public String command() {
        return String.join(
                " ",
                steps.stream().map(Step::text).toList()
        );
    }

    public List<String> queue() {
        return queue;
    }

    public void load(List<String> commands) {
        queue.clear();

        if (commands != null) {
            queue.addAll(commands);
        }
    }

    public void add(String command) {
        String text = normalize(command);

        if (text.isBlank()) {
            throw new IllegalArgumentException("指令为空");
        }

        if (queue.size() >= 64) {
            throw new IllegalArgumentException("队列最多保存 64 项");
        }

        queue.add(text);
    }

    public static String normalize(String command) {
        if (command == null) return "";

        String text = command.trim();

        if (text.startsWith("/")) {
            text = text.substring(1).trim();
        }

        return text;
    }

    public static Result execute(List<String> commands) {
        if (executing) {
            return new Result(false, "禁止嵌套执行");
        }

        if (commands == null || commands.isEmpty()) {
            return new Result(false, "没有可以执行的指令");
        }

        if (commands.size() > 64) {
            return new Result(false, "组合最多 64 项");
        }

        var dispatcher = dispatcher();

        if (dispatcher == null) {
            return new Result(false, "客户端指令尚未注册");
        }

        var source = ClientCommandHandler.getSource();

        int index = 0;

        feedback = "";

        try {
            executing = true;

            for (String raw : List.copyOf(commands)) {
                index++;

                String text = normalize(raw);

                if (text.isBlank()
                        || text.equals("d")
                        || text.startsWith("d ")
                        || text.contains("\n")
                        || text.contains("\r")) {
                    return new Result(
                            false,
                            "第 " + index + " 项无效"
                    );
                }

                if (text.startsWith("gercbloom ")
                        && !text.equals("gercbloom status")) {
                    GercEffectPostProfiles.manual();
                }

                int result = dispatcher.execute(text, source);

                if (result <= 0) {
                    return new Result(
                            false,
                            "第 " + index + " 项未成功 " + feedback
                    );
                }
            }

            return new Result(
                    true,
                    "已执行 " + index + " 项"
            );
        } catch (Exception | LinkageError error) {
            String message = error.getMessage();

            return new Result(
                    false,
                    "第 " + index + " 项失败 "
                            + (message == null
                            ? error.getClass().getSimpleName()
                            : message)
            );
        } finally {
            executing = false;
        }
    }

    public static Result execute(String command) {
        return execute(List.of(command));
    }
}