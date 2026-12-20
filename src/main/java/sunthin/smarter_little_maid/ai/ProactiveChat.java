package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.api.event.MaidTickEvent;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.items.IItemHandler;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.config.AiConfigData;
import sunthin.smarter_little_maid.config.AiConfigRegistry;

import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 主动聊天：主人在线时，女仆在早上/中午/晚上主动打招呼，低血量或饿了时主动表示。
 */
@EventBusSubscriber(modid = Smarter_little_maid.MODID)
public final class ProactiveChat {

    private static final String FEATURE = "proactive";
    private static final int MIN_COOLDOWN_SECONDS = 180;
    private static final int MAX_COOLDOWN_SECONDS = 360;
    private static final Random RANDOM = new Random();

    private static final String GREETING_PROMPT =
            "（系统：请主动对你的主人打一句招呼，说一句简短的话。只输出你要说的话本身。）";
    private static final String LOW_HEALTH_PROMPT =
            "（系统：你现在身体不太舒服，请主动告诉你的主人。只输出你要说的话本身。）";
    private static final String LOW_HUNGER_PROMPT =
            "（系统：你现在饿了，请主动告诉你的主人。只输出你要说的话本身。）";
    private static final String BACKPACK_FULL_PROMPT =
            "（系统：你的背包已经装满了，请主动告诉你的主人背包满了。只输出你要说的话本身。）";
    private static final String WAREHOUSE_NO_BINDER_PROMPT =
            "（系统：你现在处于仓管模式，但饰品栏里没有仓库簿，无法读取仓库坐标。请主动告诉你的主人，让他把仓库簿放进你的饰品栏。只输出你要说的话本身。）";
    private static final String CHEF_NO_BINDER_PROMPT =
            "（系统：你现在处于厨师模式，但饰品栏里没有厨房簿，无法读取烹饪方块和坐垫坐标。请主动告诉你的主人，让他把厨房簿放进你的饰品栏。只输出你要说的话本身。）";
    private static final String COOK_NO_BINDER_PROMPT =
            "（系统：你现在处于大厨模式，但饰品栏里没有厨房簿，无法读取烹饪方块和坐垫坐标。请主动告诉你的主人，让他把厨房簿放进你的饰品栏。只输出你要说的话本身。）";

    /** 一个游戏日 = 24000 tick */
    private static final long DAY_TICKS = 24000;
    /** 女仆 UUID → 上一次检查时背包是否满（边沿触发用） */
    private static final Map<UUID, Boolean> WAS_FULL = new ConcurrentHashMap<>();
    /** 女仆 UUID → 上一次报告背包满的游戏日（一天只报一次） */
    private static final Map<UUID, Long> LAST_REPORT_DAY = new ConcurrentHashMap<>();
    /** 女仆 UUID → 上一次报告「仓管模式无绑定器」的游戏日（一天只报一次） */
    private static final Map<UUID, Long> LAST_NO_BINDER_DAY = new ConcurrentHashMap<>();
    /** 女仆 UUID → 上一次报告「厨师模式无绑定器」的游戏日（一天只报一次） */
    private static final Map<UUID, Long> LAST_CHEF_NO_BINDER_DAY = new ConcurrentHashMap<>();
    /** 女仆 UUID → 上一次报告「大厨模式无绑定器」的游戏日（一天只报一次） */
    private static final Map<UUID, Long> LAST_COOK_NO_BINDER_DAY = new ConcurrentHashMap<>();

    private ProactiveChat() {
    }

    @SubscribeEvent
    public static void onMaidTick(MaidTickEvent event) {
        EntityMaid maid = event.getMaid();
        if (maid.level().isClientSide) {
            return;
        }
        if (maid.level().getGameTime() % 20 != 0) {
            return; // 每秒检查一次，避免每 tick 解析配置
        }
        if (!(maid.getOwner() instanceof ServerPlayer)) {
            return; // 主人不在线，跳过
        }
        AiConfigData config = AiConfigRegistry.resolve(maid);
        if (config == null || !config.aiChatEnabled || !config.proactiveChat) {
            return;
        }
        // 背包满报告：独立的边沿触发机制，不受主动聊天的冷却影响
        checkBackpackFull(maid, config);
        // 仓管模式无绑定器报告：独立机制，一天只报一次
        checkWarehouseNoBinder(maid, config);
        // 厨师模式无绑定器报告：独立机制，一天只报一次
        checkChefNoBinder(maid, config);
        // 大厨模式无绑定器报告：独立机制，一天只报一次
        checkCookNoBinder(maid, config);

        if (!AutoChatCooldown.ready(FEATURE, maid.getUUID())) {
            return;
        }

        String prompt;
        if (maid.getHealth() < maid.getMaxHealth() * 0.4f) {
            prompt = LOW_HEALTH_PROMPT;
        } else if (maid.getHunger() < 6 && !MaidFoodHelper.hasFood(maid)) {
            prompt = LOW_HUNGER_PROMPT;
        } else if (isGreetingTime(maid.level().getDayTime())) {
            prompt = GREETING_PROMPT;
        } else {
            return; // 不是问候时间、也不低血/饿，不触发
        }

        int cooldown = MIN_COOLDOWN_SECONDS + RANDOM.nextInt(MAX_COOLDOWN_SECONDS - MIN_COOLDOWN_SECONDS + 1);
        AutoChatCooldown.mark(FEATURE, maid.getUUID(), cooldown);
        ChatRoute route = config.privateChat ? ChatRoute.PRIVATE : ChatRoute.OWNER_ONLY;
        MaidChatRouter.send(maid, prompt, route);
    }

    /** 早上（0-2000）、中午（5500-6500）、晚上（11500-1300）算问候时间。 */
    private static boolean isGreetingTime(long dayTime) {
        long t = dayTime % 24000;
        return t < 2000 || (t >= 5500 && t < 6500) || (t >= 11500 && t < 13000);
    }

    /** 背包从「有空」变成「满」时报告，每个游戏日最多一次。 */
    private static void checkBackpackFull(EntityMaid maid, AiConfigData config) {
        boolean isFull = isBackpackFull(maid);
        boolean wasFull = WAS_FULL.getOrDefault(maid.getUUID(), Boolean.FALSE);
        WAS_FULL.put(maid.getUUID(), isFull);
        if (!isFull || wasFull) {
            return; // 没满，或一直满（没发生「有空 → 满」的边沿）
        }
        long day = maid.level().getDayTime() / DAY_TICKS;
        Long last = LAST_REPORT_DAY.get(maid.getUUID());
        if (last != null && last == day) {
            return; // 这个游戏日已经报告过
        }
        LAST_REPORT_DAY.put(maid.getUUID(), day);
        ChatRoute route = config.privateChat ? ChatRoute.PRIVATE : ChatRoute.OWNER_ONLY;
        MaidChatRouter.send(maid, BACKPACK_FULL_PROMPT, route);
    }

    /** 背包没有空槽位 = 满。 */
    private static boolean isBackpackFull(EntityMaid maid) {
        IItemHandler inv = maid.getAvailableBackpackInv();
        for (int slot = 0; slot < inv.getSlots(); slot++) {
            if (inv.getStackInSlot(slot).isEmpty()) {
                return false; // 还有空槽
            }
        }
        return true;
    }

    /** 仓管模式下饰品栏没有仓库簿时报告，每个游戏日最多一次。 */
    private static void checkWarehouseNoBinder(EntityMaid maid, AiConfigData config) {
        if (!MaidWarehouse.isWarehouseMode(maid)) {
            return;
        }
        if (!MaidWarehouse.findBinder(maid).isEmpty()) {
            return; // 有绑定器，正常
        }
        long day = maid.level().getDayTime() / DAY_TICKS;
        Long last = LAST_NO_BINDER_DAY.get(maid.getUUID());
        if (last != null && last == day) {
            return; // 这个游戏日已经报告过
        }
        LAST_NO_BINDER_DAY.put(maid.getUUID(), day);
        ChatRoute route = config.privateChat ? ChatRoute.PRIVATE : ChatRoute.OWNER_ONLY;
        MaidChatRouter.send(maid, WAREHOUSE_NO_BINDER_PROMPT, route);
    }

    /** 厨师模式下饰品栏没有厨房簿时报告，每个游戏日最多一次。 */
    private static void checkChefNoBinder(EntityMaid maid, AiConfigData config) {
        if (!MaidChef.isChefMode(maid)) {
            return;
        }
        if (!MaidChef.findBinder(maid).isEmpty()) {
            return; // 有绑定器，正常
        }
        long day = maid.level().getDayTime() / DAY_TICKS;
        Long last = LAST_CHEF_NO_BINDER_DAY.get(maid.getUUID());
        if (last != null && last == day) {
            return; // 这个游戏日已经报告过
        }
        LAST_CHEF_NO_BINDER_DAY.put(maid.getUUID(), day);
        ChatRoute route = config.privateChat ? ChatRoute.PRIVATE : ChatRoute.OWNER_ONLY;
        MaidChatRouter.send(maid, CHEF_NO_BINDER_PROMPT, route);
    }

    /** 大厨模式下饰品栏没有厨房簿时报告，每个游戏日最多一次。 */
    private static void checkCookNoBinder(EntityMaid maid, AiConfigData config) {
        if (!MaidChef.isCookMode(maid)) {
            return;
        }
        if (!MaidChef.findBinder(maid).isEmpty()) {
            return; // 有绑定器，正常
        }
        long day = maid.level().getDayTime() / DAY_TICKS;
        Long last = LAST_COOK_NO_BINDER_DAY.get(maid.getUUID());
        if (last != null && last == day) {
            return; // 这个游戏日已经报告过
        }
        LAST_COOK_NO_BINDER_DAY.put(maid.getUUID(), day);
        ChatRoute route = config.privateChat ? ChatRoute.PRIVATE : ChatRoute.OWNER_ONLY;
        MaidChatRouter.send(maid, COOK_NO_BINDER_PROMPT, route);
    }
}
