package sunthin.smarter_little_maid.network;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import sunthin.smarter_little_maid.ai.Maintenance;
import sunthin.smarter_little_maid.config.AiConfigData;
import sunthin.smarter_little_maid.config.AiConfigManager;
import sunthin.smarter_little_maid.config.AiConfigRegistry;
import sunthin.smarter_little_maid.config.ConfigBundle;
import sunthin.smarter_little_maid.data.MaidUuid;
import sunthin.smarter_little_maid.inventory.ChecklistMenu;
import sunthin.smarter_little_maid.inventory.OrderMenu;
import sunthin.smarter_little_maid.item.WarehouseBookItem;
import sunthin.smarter_little_maid.item.KitchenBookItem;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 注册网络包并处理同步。{@link #register} 在主类构造器里通过 {@code modEventBus.addListener} 订阅。
 */
public final class NetworkHandler {

    private NetworkHandler() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(
                AiConfigSyncPayload.TYPE,
                AiConfigSyncPayload.STREAM_CODEC,
                NetworkHandler::handleAiConfigSync
        );
        event.registrar("1").playToServer(
                MemorySyncPayload.TYPE,
                MemorySyncPayload.STREAM_CODEC,
                NetworkHandler::handleMemorySync
        );
        event.registrar("1").playToClient(
                ConfigTextUpdatePayload.TYPE,
                ConfigTextUpdatePayload.STREAM_CODEC,
                NetworkHandler::handleConfigTextUpdate
        );
        event.registrar("1").playToClient(
                RunLogPayload.TYPE,
                RunLogPayload.STREAM_CODEC,
                NetworkHandler::handleRunLog
        );
        event.registrar("1").playToServer(
                ConfirmChecklistPayload.TYPE,
                ConfirmChecklistPayload.STREAM_CODEC,
                NetworkHandler::handleConfirmChecklist
        );
        event.registrar("1").playToServer(
                ScrollChecklistPayload.TYPE,
                ScrollChecklistPayload.STREAM_CODEC,
                NetworkHandler::handleScrollChecklist
        );
        event.registrar("1").playToServer(
                ScrollOrderMenuPayload.TYPE,
                ScrollOrderMenuPayload.STREAM_CODEC,
                NetworkHandler::handleScrollOrderMenu
        );
        event.registrar("1").playToServer(
                ConfirmOrderPayload.TYPE,
                ConfirmOrderPayload.STREAM_CODEC,
                NetworkHandler::handleConfirmOrder
        );
        event.registrar("1").playToServer(
                BinderModePayload.TYPE,
                BinderModePayload.STREAM_CODEC,
                NetworkHandler::handleBinderMode
        );
    }

    private static void handleAiConfigSync(AiConfigSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                Map<String, ConfigBundle> configs = new HashMap<>();
                for (AiConfigSyncPayload.Entry e : payload.configs()) {
                    configs.put(e.name(), new ConfigBundle(e.data(), e.persona(), e.dialogueTendency(), e.workConventions()));
                }
                Map<UUID, String> bindings = new HashMap<>();
                for (AiConfigSyncPayload.Binding b : payload.bindings()) {
                    bindings.put(b.maidUuid(), b.configName());
                }
                AiConfigRegistry.put(player.getUUID(), configs, bindings, payload.language());
            }
        });
    }

    private static void handleMemorySync(MemorySyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                List<EntityMaid> maids = player.level().getEntitiesOfClass(
                        EntityMaid.class, player.getBoundingBox().inflate(64), m -> true);
                for (EntityMaid maid : maids) {
                    if (!player.getUUID().equals(maid.getOwnerUUID())) {
                        continue; // 只能同步自己的女仆
                    }
                    UUID stable = MaidUuid.get(maid);
                    if (stable != null && stable.equals(payload.maidUuid())) {
                        Maintenance.syncMemory(maid);
                        break;
                    }
                }
            }
        });
    }

    private static void handleConfigTextUpdate(ConfigTextUpdatePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            switch (payload.field()) {
                case PERSONA -> AiConfigManager.saveText(payload.configName(), AiConfigManager.PERSONA_FILE, payload.text());
                case DIALOGUE_TENDENCY ->
                        AiConfigManager.saveText(payload.configName(), AiConfigManager.DIALOGUE_TENDENCY_FILE, payload.text());
            }
        });
    }

    private static void handleRunLog(RunLogPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> AiConfigManager.appendLog(payload.configName(), payload.line()));
    }

    private static void handleConfirmChecklist(ConfirmChecklistPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player
                    && player.containerMenu instanceof ChecklistMenu menu
                    && menu.containerId == payload.containerId()) {
                menu.confirm(player);
            }
        });
    }

    private static void handleScrollChecklist(ScrollChecklistPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player
                    && player.containerMenu instanceof ChecklistMenu menu) {
                menu.scrollBy(payload.mainDelta(), payload.keepDelta());
            }
        });
    }

    private static void handleScrollOrderMenu(ScrollOrderMenuPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player
                    && player.containerMenu instanceof OrderMenu menu) {
                menu.scrollBy(payload.mainDelta(), payload.keepDelta());
            }
        });
    }

    private static void handleConfirmOrder(ConfirmOrderPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player
                    && player.containerMenu instanceof OrderMenu menu
                    && menu.containerId == payload.containerId()) {
                menu.confirm(player);
            }
        });
    }

    private static void handleBinderMode(BinderModePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                ItemStack stack = player.getMainHandItem();
                if (stack.getItem() instanceof WarehouseBookItem) {
                    WarehouseBookItem.writeMode(stack, payload.mode());
                } else if (stack.getItem() instanceof KitchenBookItem) {
                    KitchenBookItem.writeMode(stack, payload.mode());
                }
                player.getInventory().setChanged();
                player.containerMenu.broadcastChanges();
            }
        });
    }

    /** 把一行运行日志发给女仆的主人（由客户端写进自己的 AI 配置文件夹），并打码 API key。 */
    public static void sendRunLog(EntityMaid maid, String configName, String content) {
        if (configName == null || !(maid.level() instanceof ServerLevel level)) {
            return;
        }
        AiConfigData config = AiConfigRegistry.resolve(maid);
        if (config != null && config.apiKey != null && !config.apiKey.isBlank()) {
            content = content.replace(config.apiKey, "***");
        }
        UUID ownerId = maid.getOwnerUUID();
        if (ownerId == null) {
            return;
        }
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(ownerId);
        if (owner != null) {
            PacketDistributor.sendToPlayer(owner, new RunLogPayload(configName, content));
        }
    }
}
