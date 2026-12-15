package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.config.AiConfigRegistry;

import java.util.ArrayList;
import java.util.List;

/**
 * /msgmaid：主人私聊自己的女仆。
 * 默认发给所有自己的女仆；第一段匹配到某个女仆名时，只发给那一位。
 */
@EventBusSubscriber(modid = Smarter_little_maid.MODID)
public final class MsgMaidCommand {

    /** Tab 补全：只在输入第一个词时提示自己的女仆名称。 */
    private static final SuggestionProvider<CommandSourceStack> MAID_NAMES = (ctx, builder) -> {
        if (builder.getRemaining().contains(" ")) {
            return builder.buildFuture(); // 已在输入消息，不提示
        }
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) {
            return builder.buildFuture();
        }
        for (EntityMaid maid : findOwnMaids(player)) {
            builder.suggest(AiConfigRegistry.displayName(maid));
        }
        return builder.buildFuture();
    };

    private MsgMaidCommand() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("msgmaid")
                        .then(Commands.argument("message", StringArgumentType.greedyString())
                                .suggests(MAID_NAMES)
                                .executes(ctx -> execute(
                                        ctx.getSource(),
                                        StringArgumentType.getString(ctx, "message"))))
        );
    }

    private static int execute(CommandSourceStack source, String raw) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return 0;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            source.sendFailure(Component.translatable("command.smarter_little_maid.msgmaid.empty"));
            return 0;
        }
        List<EntityMaid> own = findOwnMaids(player);
        if (own.isEmpty()) {
            source.sendFailure(Component.translatable("command.smarter_little_maid.msgmaid.no_maid"));
            return 0;
        }

        List<EntityMaid> targets = own;
        String message = trimmed;
        int idx = trimmed.indexOf(' ');
        if (idx > 0) {
            String maybeName = trimmed.substring(0, idx);
            for (EntityMaid maid : own) {
                if (matchesName(maid, maybeName)) {
                    message = trimmed.substring(idx + 1).trim();
                    targets = List.of(maid);
                    break;
                }
            }
        }
        if (message.isEmpty()) {
            source.sendFailure(Component.translatable("command.smarter_little_maid.msgmaid.empty"));
            return 0;
        }

        for (EntityMaid maid : targets) {
            MaidChatRouter.send(maid, message, ChatRoute.PRIVATE);
        }

        int count = targets.size();
        final String content = message;
        if (count == 1) {
            String name = AiConfigRegistry.displayName(targets.get(0));
            source.sendSuccess(() -> Component.translatable(
                    "command.smarter_little_maid.msgmaid.sent_one", name, content)
                    .withStyle(ChatFormatting.GRAY), false);
        } else {
            source.sendSuccess(() -> Component.translatable(
                    "command.smarter_little_maid.msgmaid.sent", count, content)
                    .withStyle(ChatFormatting.GRAY), false);
        }
        return count;
    }

    private static boolean matchesName(EntityMaid maid, String name) {
        String display = AiConfigRegistry.displayName(maid);
        if (display != null && display.equalsIgnoreCase(name)) {
            return true;
        }
        return maid.getName().getString().equalsIgnoreCase(name);
    }

    private static List<EntityMaid> findOwnMaids(ServerPlayer player) {
        List<EntityMaid> result = new ArrayList<>();
        for (EntityMaid maid : player.level().getEntitiesOfClass(EntityMaid.class,
                player.getBoundingBox().inflate(1024), EntityMaid::isAlive)) {
            // 只收绑定了 AI 配置的女仆，没绑定的收了也发不出去
            if (player.getUUID().equals(maid.getOwnerUUID()) && AiConfigRegistry.resolve(maid) != null) {
                result.add(maid);
            }
        }
        return result;
    }
}
