package sunthin.smarter_little_maid.config;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.Locale;

/**
 * 单个 AI 配置的「结构化」部分（连接信息 + 名称 + token 阈值 + 各开关）。
 * 文本类内容（人设/对话倾向/记忆）不放在这里，而是作为同文件夹下的 .md 文件。
 */
public final class AiConfigData {
    public static final String DEFAULT_PERSONA =
            "你是一位女仆，称呼玩家为「主人」。"
                    + "你说话简短、亲切、带一点可爱的语气。"
                    + "你乐于帮主人做事。";

    public static final String DEFAULT_PERSONA_EN =
            "You are a maid, and you address the player as \"Master\". "
                    + "You speak briefly and warmly, with a slightly cute tone. "
                    + "You are happy to help your master.";

    /** 女仆对玩家的默认称呼（中文 / 英文） */
    public static final String DEFAULT_ADDRESS_OWNER_ZH = "主人";
    public static final String DEFAULT_ADDRESS_OWNER_EN = "Master";
    /** 运行日志默认最多记录的行数 */
    public static final int DEFAULT_RUN_LOG_MAX_LINES = 500;
    /** 女仆聊天默认间隔（分钟） */
    public static final int DEFAULT_CHAT_INTERVAL_MINUTES = 3;

    /** 按玩家语言返回女仆对玩家的默认称呼。 */
    public static String defaultAddressOwner(String language) {
        return (language != null && language.toLowerCase(Locale.ROOT).startsWith("zh"))
                ? DEFAULT_ADDRESS_OWNER_ZH : DEFAULT_ADDRESS_OWNER_EN;
    }

    public boolean aiChatEnabled = false;
    /** 私聊功能：开启后聊天栏自动带 /msgmaid，主动回复改为私聊 */
    public boolean privateChat = false;
    public String provider = ModelProviders.DEFAULT_PROVIDER;
    public String apiAddress = ModelProviders.defaultAddress(ModelProviders.DEFAULT_PROVIDER);
    public String apiKey = "";
    public String model = ModelProviders.defaultModel(ModelProviders.DEFAULT_PROVIDER);
    public String maidName = "";
    /** 玩家对女仆的称呼（用于「仅被呼叫」匹配） */
    public String addressMaid = "";
    /** 叫名字：私聊关闭时，只有说出对女仆的称呼才回复 */
    public boolean callByName = false;
    /** 女仆对玩家的称呼（空则运行时按语言取默认） */
    public String addressOwner = "";
    /** 聊天历史 token 阈值，单位 K（1K=1024 token），默认 48K */
    public int historyTokenThreshold = 48;
    public boolean proactiveChat = false;
    public boolean chatWithPlayers = false;
    public boolean onlyWhenCalled = false;
    public boolean maidCare = false;
    public boolean chatWithMaids = false;
    /** 更复杂的女仆AI：允许女仆根据主人指令行动（工具调用），会消耗更多 token */
    public boolean complexAi = false;
    /** 更智能的种地：补种时识别耕地上原本的作物 */
    public boolean smartFarming = false;
    /** 运行日志最多记录的行数 */
    public int runLogMaxLines = DEFAULT_RUN_LOG_MAX_LINES;
    /** 女仆间聊天的冷却间隔（分钟） */
    public int chatIntervalMinutes = DEFAULT_CHAT_INTERVAL_MINUTES;
    /** 主动切换工具：切换工作模式后，从背包拿出需要的工具切到主手 */
    public boolean autoSwitchTool = false;
    /** 血债血偿：主人被生物杀死时，女仆秒杀该生物复仇 */
    public boolean bloodRevenge = false;
    /** 女仆仓管：使用仓库簿和点货单配合女仆管理仓库 */
    public boolean warehouseManagement = false;
    /** 女仆厨师：使用厨房簿和点菜单配合女仆做菜 */
    public boolean chef = false;
    /** 女仆测量：与测量学联动的开关（仅装了测量学模组时在界面显示） */
    public boolean maidMeasure = false;
    /** 女仆大厨：与森罗物语：厨房联动的开关（仅装了该模组时在界面显示） */
    public boolean maidCook = false;

    public AiConfigData() {
    }

    public static AiConfigData defaults() {
        return new AiConfigData();
    }

    /** 按玩家语言返回默认人设（中文用中文版，其它用英文版）。 */
    public static String defaultPersona(String language) {
        return (language != null && language.toLowerCase(Locale.ROOT).startsWith("zh"))
                ? DEFAULT_PERSONA : DEFAULT_PERSONA_EN;
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, AiConfigData> STREAM_CODEC = StreamCodec.of(
            (buf, d) -> {
                buf.writeBoolean(d.aiChatEnabled);
                buf.writeBoolean(d.privateChat);
                buf.writeUtf(d.provider);
                buf.writeUtf(d.apiAddress);
                buf.writeUtf(d.apiKey);
                buf.writeUtf(d.model);
                buf.writeUtf(d.maidName);
                buf.writeUtf(d.addressMaid);
                buf.writeBoolean(d.callByName);
                buf.writeUtf(d.addressOwner);
                buf.writeInt(d.historyTokenThreshold);
                buf.writeBoolean(d.proactiveChat);
                buf.writeBoolean(d.chatWithPlayers);
                buf.writeBoolean(d.onlyWhenCalled);
                buf.writeBoolean(d.maidCare);
                buf.writeBoolean(d.chatWithMaids);
                buf.writeBoolean(d.complexAi);
                buf.writeBoolean(d.smartFarming);
                buf.writeInt(d.runLogMaxLines);
                buf.writeInt(d.chatIntervalMinutes);
                buf.writeBoolean(d.autoSwitchTool);
                buf.writeBoolean(d.bloodRevenge);
                buf.writeBoolean(d.warehouseManagement);
                buf.writeBoolean(d.chef);
                buf.writeBoolean(d.maidMeasure);
                buf.writeBoolean(d.maidCook);
            },
            buf -> {
                AiConfigData d = new AiConfigData();
                d.aiChatEnabled = buf.readBoolean();
                d.privateChat = buf.readBoolean();
                d.provider = buf.readUtf();
                d.apiAddress = buf.readUtf();
                d.apiKey = buf.readUtf();
                d.model = buf.readUtf();
                d.maidName = buf.readUtf();
                d.addressMaid = buf.readUtf();
                d.callByName = buf.readBoolean();
                d.addressOwner = buf.readUtf();
                d.historyTokenThreshold = buf.readInt();
                d.proactiveChat = buf.readBoolean();
                d.chatWithPlayers = buf.readBoolean();
                d.onlyWhenCalled = buf.readBoolean();
                d.maidCare = buf.readBoolean();
                d.chatWithMaids = buf.readBoolean();
                d.complexAi = buf.readBoolean();
                d.smartFarming = buf.readBoolean();
                d.runLogMaxLines = buf.readInt();
                d.chatIntervalMinutes = buf.readInt();
                d.autoSwitchTool = buf.readBoolean();
                d.bloodRevenge = buf.readBoolean();
                d.warehouseManagement = buf.readBoolean();
                d.chef = buf.readBoolean();
                d.maidMeasure = buf.readBoolean();
                d.maidCook = buf.readBoolean();
                return d;
            }
    );
}
