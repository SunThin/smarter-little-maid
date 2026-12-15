package sunthin.smarter_little_maid.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.inventory.ModMenuTypes;

/**
 * 客户端初始化：注册自定义容器的界面（NeoForge 1.21 用 RegisterMenuScreensEvent，不是旧版 MenuScreens.register）。
 */
@EventBusSubscriber(modid = Smarter_little_maid.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class ModClientSetup {

    private ModClientSetup() {
    }

    @SubscribeEvent
    public static void onRegisterMenuScreens(RegisterMenuScreensEvent event) {
        event.register(ModMenuTypes.CHECKLIST.get(), ChecklistScreen::new);
        event.register(ModMenuTypes.ORDER_MENU.get(), OrderScreen::new);
    }
}
