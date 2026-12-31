package sunthin.smarter_little_maid.compat;

import net.minecraftforge.fml.loading.LoadingModList;

/**
 * 单向兼容模组的检测结果：在主类构造器（mod 加载时）检测一次并缓存，
 * 之后各界面直接读缓存，不运行时反复查询。
 */
public final class CompatMods {

    /** 是否装了测量学（surveying）模组 */
    public static boolean surveying = false;
    /** 是否装了森罗物语：厨房（kaleidoscope_cookery）模组 */
    public static boolean kaleidoscopeCookery = false;

    private CompatMods() {
    }

    /** 在主类构造器调用一次，检测所有单向兼容模组。 */
    public static void init() {
        surveying = LoadingModList.get().getModFileById("surveying") != null;
        kaleidoscopeCookery = LoadingModList.get().getModFileById("kaleidoscope_cookery") != null;
    }
}
