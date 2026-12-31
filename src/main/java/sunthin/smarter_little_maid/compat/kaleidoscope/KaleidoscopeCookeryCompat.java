package sunthin.smarter_little_maid.compat.kaleidoscope;

import net.minecraft.resources.ResourceLocation;
import sunthin.smarter_little_maid.ai.cook.CookCapabilityRegistry;
import sunthin.smarter_little_maid.ai.cook.SpecialRecipe;
import sunthin.smarter_little_maid.ai.cook.SpecialRecipeRegistry;

/**
 * 妫綏鐗╄锛氬帹鎴跨殑鍗曞悜鍏煎鍏ュ彛銆傚彧鍦ㄨ浜嗚妯＄粍鏃剁敱涓荤被璋冪敤锛堣 {@code Smarter_little_maid}锛夛紝
 * 娉ㄥ唽鍚勪釜鐑归オ鏂瑰潡鐨?capability 鍜岀壒娈婇厤鏂广€傛湰鍖呭唴鎵€鏈夌被閮界洿鎺ュ紩鐢?kaleidoscope 绫诲瀷锛屾湭瑁呰妯＄粍鏃剁粷涓嶅姞杞姐€?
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

        // 椁愭浜や粯锛氳澶у帹/鍘ㄥ笀鎶婃垚鍝佹斁鍒版．缃楃墿璇殑椁愭涓?
        TablePlacerImpl.register();
        // 鍘ㄦ灦锛氳濂充粏鎶婂帹鏋跺綋鏅€氬瓨鍌ㄦ柟鍧楄鍐欙紙瀹冧笉鏆撮湶鏍囧噯 ItemHandler 鑳藉姏锛?
        KitchenShelfAccess.register();

        // 鐗规畩閰嶆柟锛氭嬁闈㈠洟闀挎寜鍙抽敭 鈫?鎷夋垚闈㈡潯锛圧awDoughItem.releaseUsing 鐨勭‖缂栫爜杞崲锛夈€?
        // 鐢?ResourceLocation 瀛橈紝杩愯鏃舵噿瑙ｆ瀽锛岄伩鍏嶅湪姝ゅ璁块棶 kaleidoscope 灏氭湭娉ㄥ唽鐨勭墿鍝併€?
        SpecialRecipeRegistry.register(new SpecialRecipe(
                new ResourceLocation("kaleidoscope_cookery", "raw_dough"),
                new ResourceLocation("kaleidoscope_cookery", "raw_noodles"),
                1));
    }
}
