package sunthin.smarter_little_maid.client;

import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.inventory.ModMenuTypes;

/**
 * 客户端初始化：注册自定义容器的界面。
 * Forge 1.20.1 没有 RegisterMenuScreensEvent，在 FMLClientSetupEvent 里调用原版 MenuScreens.register。
 */
@Mod.EventBusSubscriber(modid = Smarter_little_maid.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ModClientSetup {

    private ModClientSetup() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            MenuScreens.register(ModMenuTypes.CHECKLIST.get(), ChecklistScreen::new);
            MenuScreens.register(ModMenuTypes.ORDER_MENU.get(), OrderScreen::new);
        });
    }
}
