package sunthin.smarter_little_maid.config;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import org.jetbrains.annotations.Nullable;
import sunthin.smarter_little_maid.data.MaidUuid;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 服务端保存的「每个玩家 → 语言 + AI 配置 + 女仆绑定」快照。
 * 玩家登录时由客户端通过 {@code AiConfigSyncPayload} 同步到这里。
 */
public final class AiConfigRegistry {

    /** 玩家 UUID → 客户端语言（如 zh_cn / en_us） */
    private static final Map<UUID, String> LANGUAGES = new ConcurrentHashMap<>();
    /** 玩家 UUID → (配置名 → 完整配置) */
    private static final Map<UUID, Map<String, ConfigBundle>> CONFIGS = new ConcurrentHashMap<>();
    /** 玩家 UUID → (女仆 UUID → 配置名) */
    private static final Map<UUID, Map<UUID, String>> BINDINGS = new ConcurrentHashMap<>();

    private AiConfigRegistry() {
    }

    public static void put(UUID player, Map<String, ConfigBundle> configs, Map<UUID, String> bindings, String language) {
        CONFIGS.put(player, configs);
        BINDINGS.put(player, bindings);
        LANGUAGES.put(player, language);
    }

    /** 玩家下线时清理其配置快照，避免内存随登录人数累积。 */
    public static void remove(UUID player) {
        LANGUAGES.remove(player);
        CONFIGS.remove(player);
        BINDINGS.remove(player);
    }

    /** 女仆绑定的配置名；无主人 / 未绑定 / 未同步时返回 null。 */
    @Nullable
    public static String resolveConfigName(EntityMaid maid) {
        UUID ownerId = maid.getOwnerUUID();
        if (ownerId == null) {
            return null;
        }
        UUID maidUuid = MaidUuid.get(maid);
        if (maidUuid == null) {
            return null;
        }
        String name = BINDINGS.getOrDefault(ownerId, Map.of()).get(maidUuid);
        return (name == null || name.isBlank()) ? null : name;
    }

    /** 女仆绑定的完整配置（结构化 + 人设 + 对话倾向）；未绑定时返回 null。 */
    @Nullable
    public static ConfigBundle resolveBundle(EntityMaid maid) {
        String name = resolveConfigName(maid);
        if (name == null) {
            return null;
        }
        UUID ownerId = maid.getOwnerUUID();
        if (ownerId == null) {
            return null;
        }
        return CONFIGS.getOrDefault(ownerId, Map.of()).get(name);
    }

    /** 女仆绑定的结构化配置；未绑定时返回 null。 */
    @Nullable
    public static AiConfigData resolve(EntityMaid maid) {
        ConfigBundle bundle = resolveBundle(maid);
        return bundle != null ? bundle.config : null;
    }

    /** 女仆的对话语言：前置里单独设过则用它，否则用主人的客户端语言。 */
    public static String chatLanguage(EntityMaid maid) {
        String lang = maid.getAiChatManager().chatLanguage;
        if (lang != null && !lang.isBlank()) {
            return lang;
        }
        UUID ownerId = maid.getOwnerUUID();
        if (ownerId != null) {
            String ownerLang = LANGUAGES.get(ownerId);
            if (ownerLang != null && !ownerLang.isBlank()) {
                return ownerLang;
            }
        }
        return "en_us";
    }

    /** 女仆的显示名：配置里填了「女仆名称」则用它，否则用实体名。 */
    public static String displayName(EntityMaid maid) {
        AiConfigData config = resolve(maid);
        if (config != null && config.maidName != null && !config.maidName.isBlank()) {
            return config.maidName;
        }
        return maid.getName().getString();
    }
}
