package com.dsp2.genshinerc.client.render.entity.player.epicfight;

import com.dsp2.genshinerc.GenshinERC;
import com.dsp2.genshinerc.client.render.entity.player.epicfight.api.EpicFightPlayerModelRegistry;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;

@Mod.EventBusSubscriber(modid = GenshinERC.MODID, value = Dist.CLIENT)
public final class PlayerModelCommands {
    private PlayerModelCommands() {}

    @SubscribeEvent
    public static void register(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("gercnacho").executes(ctx -> select(ctx.getSource(),
                GercPlayerModels.NACHONEKO.equals(EpicFightPlayerModelRegistry.selected()) ? null : GercPlayerModels.NACHONEKO)));
        event.getDispatcher().register(Commands.literal("gercmodel")
                .then(Commands.literal("off").executes(ctx -> select(ctx.getSource(), null)))
                .then(Commands.argument("model", ResourceLocationArgument.id())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggestResource(
                                EpicFightPlayerModelRegistry.modelIds(), builder))
                        .executes(ctx -> select(ctx.getSource(), ResourceLocationArgument.getId(ctx, "model")))));
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        EpicFightPlayerModelRegistry.disconnect();
    }

    private static int select(CommandSourceStack source, @Nullable ResourceLocation id) {
        if (!EpicFightPlayerModelRegistry.select(id)) {
            source.sendFailure(Component.literal("未注册的 EF 玩家模型：" + id));
            return 0;
        }
        source.sendSuccess(() -> Component.literal(id == null ? "已恢复 EF 原模型" : "已选择 EF 模型：" + id), false);
        return 1;
    }
}
