package sunthin.smarter_little_maid.inventory;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import sunthin.smarter_little_maid.Smarter_little_maid;

/**
 * 本模组的 MenuType 注册。
 */
public final class ModMenuTypes {

    public static final DeferredRegister<MenuType<?>> MENU_TYPES =
            DeferredRegister.create(Registries.MENU, Smarter_little_maid.MODID);

    public static final DeferredHolder<MenuType<?>, MenuType<ChecklistMenu>> CHECKLIST =
            MENU_TYPES.register("checklist", () -> new MenuType<>(ChecklistMenu::new, FeatureFlags.DEFAULT_FLAGS));

    public static final DeferredHolder<MenuType<?>, MenuType<OrderMenu>> ORDER_MENU =
            MENU_TYPES.register("order_menu", () -> new MenuType<>(OrderMenu::new, FeatureFlags.DEFAULT_FLAGS));

    private ModMenuTypes() {
    }
}
