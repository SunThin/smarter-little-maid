package sunthin.smarter_little_maid.config;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.ArrayList;
import java.util.List;

/**
 * 客户端配置：储存「每个女仆 → AI 配置 ID」的绑定（按女仆单独绑定）。
 * 存在 config/smarter_little_maid-client.toml（客户端本地）。
 * <p>
 * 存储形式：一个字符串列表，每个元素为 "{女仆UUID}={AI配置ID}"。
 */
public final class ClientConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> BINDINGS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> SELECTIONS;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        BINDINGS = builder.defineListAllowEmpty("bindings", List.of(), o -> o instanceof String);
        SELECTIONS = builder.defineListAllowEmpty("selections", List.of(), o -> o instanceof String);
        SPEC = builder.build();
    }

    private ClientConfig() {
    }

    public static String getAiConfigId(String maidUuid) {
        String prefix = maidUuid + "=";
        for (String binding : BINDINGS.get()) {
            if (binding.startsWith(prefix)) {
                return binding.substring(prefix.length());
            }
        }
        return "";
    }

    public static void setAiConfigId(String maidUuid, String aiConfigId) {
        String prefix = maidUuid + "=";
        List<String> list = new ArrayList<>(BINDINGS.get());
        list.removeIf(binding -> binding.startsWith(prefix));
        if (!aiConfigId.isEmpty()) {
            list.add(maidUuid + "=" + aiConfigId);
        }
        BINDINGS.set(list);
        SPEC.save();
    }

    /** 每个女仆在配置界面里「选择」的 AI 配置（与绑定分开，仅界面记忆）。 */
    public static String getSelectedAiConfigId(String maidUuid) {
        String prefix = maidUuid + "=";
        for (String s : SELECTIONS.get()) {
            if (s.startsWith(prefix)) {
                return s.substring(prefix.length());
            }
        }
        return "";
    }

    public static void setSelectedAiConfigId(String maidUuid, String aiConfigId) {
        String prefix = maidUuid + "=";
        List<String> list = new ArrayList<>(SELECTIONS.get());
        list.removeIf(s -> s.startsWith(prefix));
        if (!aiConfigId.isEmpty()) {
            list.add(maidUuid + "=" + aiConfigId);
        }
        SELECTIONS.set(list);
        SPEC.save();
    }
}
