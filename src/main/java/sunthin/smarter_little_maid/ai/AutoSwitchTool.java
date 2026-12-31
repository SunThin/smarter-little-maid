package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.api.event.MaidTickEvent;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.item.ItemExtinguisher;
import com.github.tartaricacid.touhoulittlemaid.item.ItemHakureiGohei;
import com.github.tartaricacid.touhoulittlemaid.util.TaskEquipUtil;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.config.AiConfigData;
import sunthin.smarter_little_maid.config.AiConfigRegistry;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * 主动切换工具：女仆切换工作模式后，自动从背包拿出该模式需要的工具切到主手；
 * 缺工具且开了主动聊天时，报告给主人。
 */
@Mod.EventBusSubscriber(modid = Smarter_little_maid.MODID)
public final class AutoSwitchTool {

    private static final String FEATURE = "tool_report";
    private static final int REPORT_COOLDOWN_SECONDS = 60;

    /** 女仆 UUID → 上次记录的工作模式 UID */
    private static final Map<UUID, ResourceLocation> PREV_TASK = new ConcurrentHashMap<>();

    private AutoSwitchTool() {
    }

    @SubscribeEvent
    public static void onMaidTick(MaidTickEvent event) {
        EntityMaid maid = event.getMaid();
        if (maid.level().isClientSide || !maid.isAlive()) {
            return;
        }
        if (maid.level().getGameTime() % 20 != 0) {
            return; // 每秒查一次，避免每 tick 都解析配置
        }
        AiConfigData config = AiConfigRegistry.resolve(maid);
        if (config == null || !config.autoSwitchTool) {
            return;
        }
        ResourceLocation current = maid.getTask().getUid();
        ResourceLocation prev = PREV_TASK.put(maid.getUUID(), current);
        if (prev == null || current.equals(prev)) {
            return; // 首次见到或没切换
        }

        ItemStack icon = maid.getTask().getIcon();
        if (icon.isEmpty() || !isTool(icon.getItem())) {
            return; // 不是工具类工作模式，跳过
        }
        Predicate<ItemStack> predicate = item -> !item.isEmpty()
                && icon.getItem().getClass().isInstance(item.getItem());
        boolean equipped = TaskEquipUtil.tryEquipFromBackpack(maid, predicate);
        if (!equipped && config.proactiveChat) {
            reportMissingTool(maid, config, icon);
        }
    }

    /** 只把「工具类」图标当作需要切换的工具；空闲（羽毛）、喂动物（小麦）等非工具图标跳过。 */
    static boolean isTool(Item item) {
        return item instanceof DiggerItem
                || item instanceof SwordItem
                || item instanceof BowItem
                || item instanceof CrossbowItem
                || item instanceof FishingRodItem
                || item instanceof ShearsItem
                || item instanceof TridentItem
                || item instanceof ItemHakureiGohei
                || item instanceof ItemExtinguisher;
    }

    private static void reportMissingTool(EntityMaid maid, AiConfigData config, ItemStack icon) {
        if (!AutoChatCooldown.ready(FEATURE, maid.getUUID())) {
            return;
        }
        AutoChatCooldown.mark(FEATURE, maid.getUUID(), REPORT_COOLDOWN_SECONDS);
        String toolName = icon.getDisplayName().getString();
        ChatRoute route = config.privateChat ? ChatRoute.PRIVATE : ChatRoute.OWNER_ONLY;
        MaidChatRouter.send(maid,
                "（系统：你切换了工作模式，但背包里没有需要的工具「" + toolName + "」，请主动告诉你的主人缺少这个工具。只输出你要说的话本身。）",
                route);
    }
}
