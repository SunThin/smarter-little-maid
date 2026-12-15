package sunthin.smarter_little_maid.config;

import java.util.List;

/**
 * 常用模型提供商及其默认 API 地址、默认模型。
 */
public final class ModelProviders {

    /** 默认提供商 */
    public static final String DEFAULT_PROVIDER = "DeepSeek";
    /** 自定义提供商标识（选择后由玩家在 API 地址栏填自定义地址） */
    public static final String CUSTOM = "自定义";

    public static final List<String> NAMES = List.of(
            "DeepSeek",
            "通义千问（阿里云）",
            "SiliconFlow",
            "智谱AI",
            "Moonshot（Kimi）",
            "OpenAI",
            CUSTOM
    );

    private ModelProviders() {
    }

    /** 提供商默认 API 地址；未知 / 自定义返回空串。 */
    public static String defaultAddress(String provider) {
        return switch (provider) {
            case "DeepSeek" -> "https://api.deepseek.com";
            case "通义千问（阿里云）" -> "https://dashscope.aliyuncs.com/compatible-mode/v1";
            case "SiliconFlow" -> "https://api.siliconflow.cn/v1";
            case "智谱AI" -> "https://open.bigmodel.cn/api/paas/v4";
            case "Moonshot（Kimi）" -> "https://api.moonshot.cn/v1";
            case "OpenAI" -> "https://api.openai.com/v1";
            default -> "";
        };
    }

    /** 提供商默认模型名；未知 / 自定义返回通用默认（暂无模型字段，后续可加）。 */
    public static String defaultModel(String provider) {
        return switch (provider) {
            case "DeepSeek" -> "deepseek-chat";
            case "通义千问（阿里云）" -> "qwen-plus";
            case "SiliconFlow" -> "deepseek-ai/DeepSeek-V3";
            case "智谱AI" -> "glm-4-plus";
            case "Moonshot（Kimi）" -> "moonshot-v1-8k";
            case "OpenAI" -> "gpt-4o-mini";
            default -> "deepseek-chat";
        };
    }
}
