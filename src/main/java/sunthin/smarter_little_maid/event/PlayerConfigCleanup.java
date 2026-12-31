package sunthin.smarter_little_maid.event;

import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.config.AiConfigRegistry;

/**
 * 玩家下线时清理服务端缓存的该玩家 AI 配置快照，避免内存随登录人数累积。
 */
@Mod.EventBusSubscriber(modid = Smarter_little_maid.MODID)
public final class PlayerConfigCleanup {

    private PlayerConfigCleanup() {
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        AiConfigRegistry.remove(event.getEntity().getUUID());
    }
}
