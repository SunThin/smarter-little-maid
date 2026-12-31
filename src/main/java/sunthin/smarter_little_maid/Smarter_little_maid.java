package sunthin.smarter_little_maid;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModContainer;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;
import sunthin.smarter_little_maid.ai.cook.CookCapabilityRegistry;
import sunthin.smarter_little_maid.ai.cook.CraftingCapability;
import sunthin.smarter_little_maid.ai.cook.SpecialRecipe;
import sunthin.smarter_little_maid.ai.cook.SpecialRecipeRegistry;
import sunthin.smarter_little_maid.compat.CompatMods;
import sunthin.smarter_little_maid.compat.kaleidoscope.KaleidoscopeCookeryCompat;
import sunthin.smarter_little_maid.config.ClientConfig;
import sunthin.smarter_little_maid.inventory.ModMenuTypes;
import sunthin.smarter_little_maid.item.ModItems;
import sunthin.smarter_little_maid.network.NetworkHandler;

// The value here should match an entry in the META-INF/mods.toml file
@Mod(Smarter_little_maid.MODID)
public class Smarter_little_maid {
    // Define mod id in a common place for everything to reference
    public static final String MODID = "smarter_little_maid";
    // Directly reference a slf4j logger
    private static final Logger LOGGER = LogUtils.getLogger();

    // Forge 1.20.1 的 @Mod 构造器只认无参构造
    public Smarter_little_maid() {
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();
        // 启动时检测单向兼容模组并缓存（之后界面直接读缓存，不运行时反复查询）
        CompatMods.init();
        // 合成台能力（原版，始终注册，让女仆能合成中间产物）
        CookCapabilityRegistry.register(new CraftingCapability());
        // 空桶打水（通用特殊转换，始终注册）：女仆拿着空桶走到水源旁装满
        SpecialRecipeRegistry.register(new SpecialRecipe(
                new ResourceLocation("minecraft", "bucket"),
                new ResourceLocation("minecraft", "water_bucket"),
                1,
                true));
        // 装了森罗物语：厨房时注册大厨烹饪能力（只在装了该模组时才加载 compat 类，避免 NoClassDefFoundError）
        if (CompatMods.kaleidoscopeCookery) {
            KaleidoscopeCookeryCompat.init();
        }
        // 客户端配置：女仆 AI 配置绑定 + AI 开关（存客户端本地）
        ModContainer container = ModLoadingContext.get().getActiveContainer();
        ClientConfig.CONFIG = new ModConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC, container);
        container.addConfig(ClientConfig.CONFIG);
        // 物品注册
        ModItems.ITEMS.register(modEventBus);
        // 菜单注册
        ModMenuTypes.MENU_TYPES.register(modEventBus);
        // 创造模式物品栏
        modEventBus.addListener(ModItems::onBuildCreativeTabContents);
        // 网络包注册（SimpleChannel）
        NetworkHandler.register();
    }
}
