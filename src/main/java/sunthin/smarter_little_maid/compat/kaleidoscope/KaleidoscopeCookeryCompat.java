package sunthin.smarter_little_maid.compat.kaleidoscope;

import net.minecraft.resources.ResourceLocation;
import sunthin.smarter_little_maid.ai.cook.CookCapabilityRegistry;
import sunthin.smarter_little_maid.ai.cook.SpecialRecipe;
import sunthin.smarter_little_maid.ai.cook.SpecialRecipeRegistry;

/**
 * 森罗物语：厨房的单向兼容入口。只在装了该模组时由主类调用（见 {@code Smarter_little_maid}），
 * 注册各个烹饪方块的 capability 和特殊配方。本包内所有类都直接引用 kaleidoscope 类型，未装该模组时绝不加载。
 */
public final class KaleidoscopeCookeryCompat {

    private KaleidoscopeCookeryCompat() {
    }

    public static void init() {
        CookCapabilityRegistry.register(new PotCapability());
        CookCapabilityRegistry.register(new StockpotCapability());
        CookCapabilityRegistry.register(new SteamerCapability());
        CookCapabilityRegistry.register(new ChoppingBoardCapability());
        CookCapabilityRegistry.register(new TeapotCapability());
        CookCapabilityRegistry.register(new MillstoneCapability());

        // 餐桌交付：让大厨/厨师把成品放到森罗物语的餐桌上
        TablePlacerImpl.register();
        // 厨架：让女仆把厨架当普通存储方块读写（它不暴露标准 ItemHandler 能力）
        KitchenShelfAccess.register();

        // 特殊配方：拿面团长按右键 → 拉成面条（RawDoughItem.releaseUsing 的硬编码转换）。
        // 用 ResourceLocation 存，运行时懒解析，避免在此处访问 kaleidoscope 尚未注册的物品。
        SpecialRecipeRegistry.register(new SpecialRecipe(
                ResourceLocation.fromNamespaceAndPath("kaleidoscope_cookery", "raw_dough"),
                ResourceLocation.fromNamespaceAndPath("kaleidoscope_cookery", "raw_noodles"),
                1));
    }
}
