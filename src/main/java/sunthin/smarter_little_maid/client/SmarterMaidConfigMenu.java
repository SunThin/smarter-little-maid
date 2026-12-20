package sunthin.smarter_little_maid.client;

import com.github.tartaricacid.touhoulittlemaid.api.event.client.AddClothConfigEvent;
import com.github.tartaricacid.touhoulittlemaid.api.event.client.MaidContainerGuiEvent;
import com.github.tartaricacid.touhoulittlemaid.compat.cloth.ClothConfigCompat;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import me.shedaniel.clothconfig2.gui.entries.DropdownBoxEntry;
import me.shedaniel.clothconfig2.impl.builders.SubCategoryBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.compat.CompatMods;
import sunthin.smarter_little_maid.config.AiConfigData;
import sunthin.smarter_little_maid.config.AiConfigManager;
import sunthin.smarter_little_maid.config.ClientConfig;
import sunthin.smarter_little_maid.config.ModelProviders;
import sunthin.smarter_little_maid.data.MaidUuid;
import sunthin.smarter_little_maid.event.AiSettingsSync;
import sunthin.smarter_little_maid.network.MemorySyncPayload;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 通过前置提供的 {@link AddClothConfigEvent} 事件，在 Cloth Config 全局设置界面里
 * 添加「更聪明的女仆设置」分类（与「全局 AI 设定」同级），
 * 其中包含「女仆AI配置」「AI配置选择」「AI配置修改」三个子分类。
 */
@EventBusSubscriber(modid = Smarter_little_maid.MODID, value = Dist.CLIENT)
public final class SmarterMaidConfigMenu {

    private static final List<DropdownBoxEntry<String>> dropdowns = new ArrayList<>();
    private static final Set<DropdownBoxEntry<String>> expandedBeforeClick = new HashSet<>();
    private static String currentMaidUuid = "";
    // 模型提供商下拉框 + 正在编辑的配置名 + 上次提供商值（用于检测选择变化并重启界面）
    private static DropdownBoxEntry<String> providerDropdown;
    private static String editingConfigName = "";
    private static String lastProviderValue = "";

    private SmarterMaidConfigMenu() {
    }

    @SubscribeEvent
    public static void onMaidGuiInit(MaidContainerGuiEvent.Init event) {
        EntityMaid maid = event.getGui().getMaid();
        if (maid != null) {
            UUID uuid = MaidUuid.get(maid);
            currentMaidUuid = uuid != null ? uuid.toString() : "";
        }
    }

    @SubscribeEvent
    public static void onAddClothConfig(AddClothConfigEvent event) {
        ConfigBuilder root = event.getRoot();
        ConfigEntryBuilder entryBuilder = event.getEntryBuilder();
        dropdowns.clear();
        providerDropdown = null;

        ConfigCategory category = root.getOrCreateCategory(Component.translatable("config.smarter_little_maid.category"));

        // 子分类一：女仆AI配置
        SubCategoryBuilder aiConfig = entryBuilder.startSubCategory(Component.translatable("config.smarter_little_maid.ai_config"));
        aiConfig.setExpanded(true);
        aiConfig.add(entryBuilder.startTextDescription(Component.translatable("config.smarter_little_maid.ai_config.bind")).build());
        aiConfig.add(entryBuilder.startTextDescription(
                Component.translatable("config.smarter_little_maid.ai_config.maid_uuid")
                        .append(": ")
                        .append(Component.literal(currentMaidUuid))
        ).build());
        String aiConfigId = ClientConfig.getAiConfigId(currentMaidUuid);
        DropdownBoxEntry<String> aiConfigIdDropdown = entryBuilder.startStringDropdownMenu(
                        Component.translatable("config.smarter_little_maid.ai_config.ai_config_id"),
                        aiConfigId,
                        Component::literal,
                        new DropdownBoxEntry.DefaultSelectionCellCreator<>(Component::literal)
                )
                .setSelections(AiConfigManager.listNames())
                .setDefaultValue("")
                .setSaveConsumer(v -> ClientConfig.setAiConfigId(currentMaidUuid, v))
                .build();
        aiConfig.add(aiConfigIdDropdown);
        dropdowns.add(aiConfigIdDropdown);
        category.addEntry(aiConfig.build());

        // 子分类二：AI配置选择
        SubCategoryBuilder aiConfigSetting = entryBuilder.startSubCategory(Component.translatable("config.smarter_little_maid.ai_config_setting"));
        aiConfigSetting.setExpanded(true);

        String defaultName = AiConfigManager.ensureBase();
        String selected = ClientConfig.getSelectedAiConfigId(currentMaidUuid);
        if (selected.isEmpty() || !AiConfigManager.listNames().contains(selected)) {
            selected = defaultName;
            ClientConfig.setSelectedAiConfigId(currentMaidUuid, selected);
        }
        final String originalName = selected;

        // 第一行：新建AI配置 + 新建按钮
        aiConfigSetting.add(new NewAiConfigButtonEntry(
                Component.translatable("config.smarter_little_maid.ai_config_setting.new_config"),
                Component.translatable("config.smarter_little_maid.ai_config_setting.new_button"),
                () -> {
                    ClientConfig.setSelectedAiConfigId(currentMaidUuid, AiConfigManager.createNew());
                    ClothConfigCompat.openConfigScreen();
                }
        ));

        // 第二行：选择AI配置 + 下拉框（带清除按钮，无新增项）
        DropdownBoxEntry<String> selectDropdown = new ClearableDropdownBoxEntry(
                Component.translatable("config.smarter_little_maid.ai_config_setting.select"),
                originalName,
                () -> Optional.empty(),
                false,
                () -> "",
                v -> ClientConfig.setSelectedAiConfigId(currentMaidUuid, v),
                AiConfigManager.listNames(),
                Component.translatable("config.smarter_little_maid.ai_config_setting.clear"),
                () -> ClientConfig.setSelectedAiConfigId(currentMaidUuid, "")
        );
        aiConfigSetting.add(selectDropdown);
        dropdowns.add(selectDropdown);

        // AI配置更新（刷新按钮，同步女仆记忆）
        aiConfigSetting.add(new NewAiConfigButtonEntry(
                Component.translatable("config.smarter_little_maid.ai_config_setting.sync_memory"),
                Component.translatable("config.smarter_little_maid.ai_config_setting.sync_button"),
                Component.translatable("config.smarter_little_maid.ai_config_setting.sync_memory.tooltip"),
                () -> {
                    if (!currentMaidUuid.isEmpty()) {
                        try {
                            UUID maidUuid = UUID.fromString(currentMaidUuid);
                            Minecraft.getInstance().getConnection().send(new MemorySyncPayload(maidUuid));
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                }
        ));

        category.addEntry(aiConfigSetting.build());

        // 子分类三：AI配置修改
        SubCategoryBuilder aiConfigEdit = entryBuilder.startSubCategory(Component.translatable("config.smarter_little_maid.ai_config_edit"));
        aiConfigEdit.setExpanded(true);

        // 第一行：AI配置文件名称（改名）
        aiConfigEdit.add(entryBuilder.startStrField(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.name"),
                        originalName
                )
                .setDefaultValue(originalName)
                .setSaveConsumer(v -> {
                    if (v != null && !v.isBlank() && !v.equals(editingConfigName)) {
                        AiConfigManager.rename(editingConfigName, v);
                        editingConfigName = v; // 同步更新，后续内容字段写到新名字
                    }
                })
                .build());

        editingConfigName = originalName;
        String clientLanguage = Minecraft.getInstance().getLanguageManager().getSelected();
        AiConfigData editData = AiConfigManager.load(originalName);
        String personaText = AiConfigManager.loadText(originalName, AiConfigManager.PERSONA_FILE, AiConfigData.defaultPersona(clientLanguage));
        String tendencyText = AiConfigManager.loadText(originalName, AiConfigManager.DIALOGUE_TENDENCY_FILE, "");
        String workConventionsText = AiConfigManager.loadText(originalName, AiConfigManager.WORK_CONVENTIONS_FILE, "");
        String addressOwnerText = (editData.addressOwner == null || editData.addressOwner.isBlank())
                ? AiConfigData.defaultAddressOwner(clientLanguage)
                : editData.addressOwner;

        // 运行日志上限行
        int runLogMaxLines = editData.runLogMaxLines > 0
                ? editData.runLogMaxLines : AiConfigData.DEFAULT_RUN_LOG_MAX_LINES;
        aiConfigEdit.add(entryBuilder.startIntField(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.run_log_max_lines"),
                        runLogMaxLines
                )
                .setDefaultValue(AiConfigData.DEFAULT_RUN_LOG_MAX_LINES)
                .setMin(1)
                .setMax(100000)
                .setTooltip(Component.translatable("config.smarter_little_maid.ai_config_edit.run_log_max_lines.tooltip"))
                .setSaveConsumer(v -> {
                    AiConfigData data = AiConfigManager.load(editingConfigName);
                    data.runLogMaxLines = v;
                    AiConfigManager.save(editingConfigName, data);
                })
                .build());

        // 第二行：模型提供商
        DropdownBoxEntry<String> provider = entryBuilder.startStringDropdownMenu(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.provider"),
                        editData.provider,
                        Component::literal,
                        new DropdownBoxEntry.DefaultSelectionCellCreator<>(Component::literal)
                )
                .setSelections(ModelProviders.NAMES)
                .setDefaultValue(AiConfigData.defaults().provider)
                .setSaveConsumer(v -> {
                    AiConfigData data = AiConfigManager.load(editingConfigName);
                    data.provider = v;
                    if (!ModelProviders.CUSTOM.equals(v)) {
                        data.apiAddress = ModelProviders.defaultAddress(v);
                        data.model = ModelProviders.defaultModel(v);
                    }
                    AiConfigManager.save(editingConfigName, data);
                })
                .build();
        aiConfigEdit.add(provider);
        dropdowns.add(provider);
        providerDropdown = provider;
        lastProviderValue = provider.getValue() != null ? provider.getValue() : "";

        // 模型
        aiConfigEdit.add(entryBuilder.startStrField(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.model"),
                        editData.model
                )
                .setDefaultValue(AiConfigData.defaults().model)
                .setSaveConsumer(v -> {
                    AiConfigData data = AiConfigManager.load(editingConfigName);
                    data.model = v;
                    AiConfigManager.save(editingConfigName, data);
                })
                .build());

        // 第三行：API地址
        var addressField = entryBuilder.startStrField(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.api_address"),
                        editData.apiAddress
                )
                .setDefaultValue(editData.apiAddress)
                .setSaveConsumer(v -> {
                    AiConfigData data = AiConfigManager.load(editingConfigName);
                    data.apiAddress = v;
                    AiConfigManager.save(editingConfigName, data);
                })
                .build();
        aiConfigEdit.add(addressField);

        // 第四行：API密钥
        var keyField = entryBuilder.startStrField(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.api_key"),
                        editData.apiKey
                )
                .setDefaultValue(editData.apiKey)
                .setTooltip(Component.translatable("config.smarter_little_maid.ai_config_edit.api_key.tooltip"))
                .setSaveConsumer(v -> {
                    AiConfigData data = AiConfigManager.load(editingConfigName);
                    data.apiKey = v;
                    AiConfigManager.save(editingConfigName, data);
                })
                .build();
        aiConfigEdit.add(keyField);

        // 第五行：测试API连接
        aiConfigEdit.add(new NewAiConfigButtonEntry(
                Component.translatable("config.smarter_little_maid.ai_config_edit.test_api"),
                Component.translatable("config.smarter_little_maid.ai_config_edit.test_button"),
                () -> testApiConnection(addressField.getValue(), keyField.getValue())
        ));

        // 女仆对话设置（子类别）
        SubCategoryBuilder dialogueSettings = entryBuilder.startSubCategory(Component.translatable("config.smarter_little_maid.ai_config_edit.dialogue_settings"));
        dialogueSettings.setExpanded(true);

        // AI对话功能开关
        dialogueSettings.add(entryBuilder.startBooleanToggle(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.ai_chat"),
                        editData.aiChatEnabled
                )
                .setDefaultValue(true)
                .setSaveConsumer(v -> {
                    AiConfigData data = AiConfigManager.load(editingConfigName);
                    data.aiChatEnabled = v;
                    AiConfigManager.save(editingConfigName, data);
                })
                .build());

        // 私聊功能
        dialogueSettings.add(entryBuilder.startBooleanToggle(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.private_chat"),
                        editData.privateChat
                )
                .setDefaultValue(false)
                .setTooltip(Component.translatable("config.smarter_little_maid.ai_config_edit.private_chat.tooltip"))
                .setSaveConsumer(v -> {
                    AiConfigData data = AiConfigManager.load(editingConfigName);
                    data.privateChat = v;
                    AiConfigManager.save(editingConfigName, data);
                })
                .build());

        // 女仆名称
        dialogueSettings.add(entryBuilder.startStrField(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.maid_name"),
                        editData.maidName
                )
                .setDefaultValue("")
                .setSaveConsumer(v -> {
                    AiConfigData data = AiConfigManager.load(editingConfigName);
                    data.maidName = v;
                    AiConfigManager.save(editingConfigName, data);
                })
                .build());

        // 对女仆称呼
        dialogueSettings.add(entryBuilder.startStrField(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.address_maid"),
                        editData.addressMaid
                )
                .setDefaultValue("")
                .setTooltip(Component.translatable("config.smarter_little_maid.ai_config_edit.address_maid.tooltip"))
                .setSaveConsumer(v -> {
                    AiConfigData data = AiConfigManager.load(editingConfigName);
                    data.addressMaid = v;
                    AiConfigManager.save(editingConfigName, data);
                })
                .build());

        // 叫名字
        dialogueSettings.add(entryBuilder.startBooleanToggle(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.call_by_name"),
                        editData.callByName
                )
                .setDefaultValue(false)
                .setTooltip(Component.translatable("config.smarter_little_maid.ai_config_edit.call_by_name.tooltip"))
                .setSaveConsumer(v -> {
                    AiConfigData data = AiConfigManager.load(editingConfigName);
                    data.callByName = v;
                    AiConfigManager.save(editingConfigName, data);
                })
                .build());

        // 被女仆称呼
        dialogueSettings.add(entryBuilder.startStrField(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.address_owner"),
                        addressOwnerText
                )
                .setDefaultValue(AiConfigData.defaultAddressOwner(clientLanguage))
                .setTooltip(Component.translatable("config.smarter_little_maid.ai_config_edit.address_owner.tooltip"))
                .setSaveConsumer(v -> {
                    AiConfigData data = AiConfigManager.load(editingConfigName);
                    data.addressOwner = v;
                    AiConfigManager.save(editingConfigName, data);
                })
                .build());

        // 人设（大文本框）
        dialogueSettings.add(entryBuilder.startTextField(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.persona"),
                        personaText
                )
                .setDefaultValue(AiConfigData.defaultPersona(clientLanguage))
                .setTooltip(Component.translatable("config.smarter_little_maid.ai_config_edit.persona.tooltip"))
                .setSaveConsumer(v -> {
                    AiConfigManager.saveText(editingConfigName, AiConfigManager.PERSONA_FILE, v);
                    AiSettingsSync.sendSync();
                })
                .build());

        // 女仆对话倾向（大文本框）
        dialogueSettings.add(entryBuilder.startTextField(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.dialogue_tendency"),
                        tendencyText
                )
                .setDefaultValue("")
                .setTooltip(Component.translatable("config.smarter_little_maid.ai_config_edit.dialogue_tendency.tooltip"))
                .setSaveConsumer(v -> {
                    AiConfigManager.saveText(editingConfigName, AiConfigManager.DIALOGUE_TENDENCY_FILE, v);
                    AiSettingsSync.sendSync();
                })
                .build());

        // 女仆记忆设置（标题）
        dialogueSettings.add(entryBuilder.startTextDescription(
                Component.translatable("config.smarter_little_maid.ai_config_edit.memory_settings")
        ).build());

        // 女仆聊天历史token阈值（K）
        dialogueSettings.add(entryBuilder.startIntField(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.history_token_threshold"),
                        editData.historyTokenThreshold
                )
                .setDefaultValue(48)
                .setMin(1)
                .setMax(1024)
                .setTooltip(Component.translatable("config.smarter_little_maid.ai_config_edit.history_token_threshold.tooltip"))
                .setSaveConsumer(v -> {
                    AiConfigData data = AiConfigManager.load(editingConfigName);
                    data.historyTokenThreshold = v;
                    AiConfigManager.save(editingConfigName, data);
                })
                .build());

        // 主动聊天
        dialogueSettings.add(entryBuilder.startBooleanToggle(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.proactive_chat"),
                        editData.proactiveChat
                )
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.smarter_little_maid.ai_config_edit.proactive_chat.tooltip"))
                .setSaveConsumer(v -> {
                    AiConfigData data = AiConfigManager.load(editingConfigName);
                    data.proactiveChat = v;
                    AiConfigManager.save(editingConfigName, data);
                })
                .build());

        // 与其他玩家聊天
        dialogueSettings.add(entryBuilder.startBooleanToggle(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.chat_with_players"),
                        editData.chatWithPlayers
                )
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.smarter_little_maid.ai_config_edit.chat_with_players.tooltip"))
                .setSaveConsumer(v -> {
                    AiConfigData data = AiConfigManager.load(editingConfigName);
                    data.chatWithPlayers = v;
                    AiConfigManager.save(editingConfigName, data);
                })
                .build());

        // 仅女仆被呼叫
        dialogueSettings.add(entryBuilder.startBooleanToggle(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.only_when_called"),
                        editData.onlyWhenCalled
                )
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.smarter_little_maid.ai_config_edit.only_when_called.tooltip"))
                .setSaveConsumer(v -> {
                    AiConfigData data = AiConfigManager.load(editingConfigName);
                    data.onlyWhenCalled = v;
                    AiConfigManager.save(editingConfigName, data);
                })
                .build());

        // 女仆关怀
        dialogueSettings.add(entryBuilder.startBooleanToggle(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.maid_care"),
                        editData.maidCare
                )
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.smarter_little_maid.ai_config_edit.maid_care.tooltip"))
                .setSaveConsumer(v -> {
                    AiConfigData data = AiConfigManager.load(editingConfigName);
                    data.maidCare = v;
                    AiConfigManager.save(editingConfigName, data);
                })
                .build());

        // 与其他女仆聊天
        dialogueSettings.add(entryBuilder.startBooleanToggle(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.chat_with_maids"),
                        editData.chatWithMaids
                )
                .setDefaultValue(true)
                .setTooltip(Component.translatable("config.smarter_little_maid.ai_config_edit.chat_with_maids.tooltip"))
                .setSaveConsumer(v -> {
                    AiConfigData data = AiConfigManager.load(editingConfigName);
                    data.chatWithMaids = v;
                    AiConfigManager.save(editingConfigName, data);
                })
                .build());

        // 女仆聊天间隔/分钟
        dialogueSettings.add(entryBuilder.startIntField(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.chat_interval_minutes"),
                        editData.chatIntervalMinutes > 0 ? editData.chatIntervalMinutes : AiConfigData.DEFAULT_CHAT_INTERVAL_MINUTES
                )
                .setDefaultValue(AiConfigData.DEFAULT_CHAT_INTERVAL_MINUTES)
                .setMin(1)
                .setMax(10080)
                .setTooltip(Component.translatable("config.smarter_little_maid.ai_config_edit.chat_interval_minutes.tooltip"))
                .setSaveConsumer(v -> {
                    AiConfigData data = AiConfigManager.load(editingConfigName);
                    data.chatIntervalMinutes = v;
                    AiConfigManager.save(editingConfigName, data);
                })
                .build());

        aiConfigEdit.add(dialogueSettings.build());

        // 女仆行为设置（子类别）
        SubCategoryBuilder behaviorSettings = entryBuilder.startSubCategory(Component.translatable("config.smarter_little_maid.ai_config_edit.behavior_settings"));
        behaviorSettings.setExpanded(true);

        // 更复杂的女仆AI
        behaviorSettings.add(entryBuilder.startBooleanToggle(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.complex_ai"),
                        editData.complexAi
                )
                .setDefaultValue(false)
                .setTooltip(Component.translatable("config.smarter_little_maid.ai_config_edit.complex_ai.tooltip"))
                .setSaveConsumer(v -> {
                    AiConfigData data = AiConfigManager.load(editingConfigName);
                    data.complexAi = v;
                    AiConfigManager.save(editingConfigName, data);
                })
                .build());

        // 工作约定（大文本框）
        behaviorSettings.add(entryBuilder.startTextField(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.work_conventions"),
                        workConventionsText
                )
                .setDefaultValue("")
                .setTooltip(Component.translatable("config.smarter_little_maid.ai_config_edit.work_conventions.tooltip"))
                .setSaveConsumer(v -> {
                    AiConfigManager.saveText(editingConfigName, AiConfigManager.WORK_CONVENTIONS_FILE, v);
                    AiSettingsSync.sendSync();
                })
                .build());

        // 主动切换工具
        behaviorSettings.add(entryBuilder.startBooleanToggle(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.auto_switch_tool"),
                        editData.autoSwitchTool
                )
                .setDefaultValue(false)
                .setTooltip(Component.translatable("config.smarter_little_maid.ai_config_edit.auto_switch_tool.tooltip"))
                .setSaveConsumer(v -> {
                    AiConfigData data = AiConfigManager.load(editingConfigName);
                    data.autoSwitchTool = v;
                    AiConfigManager.save(editingConfigName, data);
                })
                .build());

        // 更聪明的种地
        behaviorSettings.add(entryBuilder.startBooleanToggle(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.smart_farming"),
                        editData.smartFarming
                )
                .setDefaultValue(false)
                .setTooltip(Component.translatable("config.smarter_little_maid.ai_config_edit.smart_farming.tooltip"))
                .setSaveConsumer(v -> {
                    AiConfigData data = AiConfigManager.load(editingConfigName);
                    data.smartFarming = v;
                    AiConfigManager.save(editingConfigName, data);
                })
                .build());

        // 女仆仓管
        behaviorSettings.add(entryBuilder.startBooleanToggle(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.warehouse_management"),
                        editData.warehouseManagement
                )
                .setDefaultValue(false)
                .setTooltip(Component.translatable("config.smarter_little_maid.ai_config_edit.warehouse_management.tooltip"))
                .setSaveConsumer(v -> {
                    AiConfigData data = AiConfigManager.load(editingConfigName);
                    data.warehouseManagement = v;
                    AiConfigManager.save(editingConfigName, data);
                })
                .build());

        // 女仆厨师
        behaviorSettings.add(entryBuilder.startBooleanToggle(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.chef"),
                        editData.chef
                )
                .setDefaultValue(false)
                .setTooltip(Component.translatable("config.smarter_little_maid.ai_config_edit.chef.tooltip"))
                .setSaveConsumer(v -> {
                    AiConfigData data = AiConfigManager.load(editingConfigName);
                    data.chef = v;
                    AiConfigManager.save(editingConfigName, data);
                })
                .build());

        // 血债血偿
        behaviorSettings.add(entryBuilder.startBooleanToggle(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.blood_revenge"),
                        editData.bloodRevenge
                )
                .setDefaultValue(false)
                .setTooltip(Component.translatable("config.smarter_little_maid.ai_config_edit.blood_revenge.tooltip"))
                .setSaveConsumer(v -> {
                    AiConfigData data = AiConfigManager.load(editingConfigName);
                    data.bloodRevenge = v;
                    AiConfigManager.save(editingConfigName, data);
                })
                .build());

        aiConfigEdit.add(behaviorSettings.build());

        // 单向兼容：测量学（装了测量学模组才显示这个子类别）
        if (CompatMods.surveying) {
            SubCategoryBuilder surveyingSettings = entryBuilder.startSubCategory(
                    Component.translatable("config.smarter_little_maid.ai_config_edit.compat_surveying"));
            surveyingSettings.setExpanded(true);
            surveyingSettings.add(entryBuilder.startBooleanToggle(
                            Component.translatable("config.smarter_little_maid.ai_config_edit.maid_measure"),
                            editData.maidMeasure
                    )
                    .setDefaultValue(false)
                    .setTooltip(Component.translatable("config.smarter_little_maid.ai_config_edit.maid_measure.tooltip"))
                    .setSaveConsumer(v -> {
                        AiConfigData data = AiConfigManager.load(editingConfigName);
                        data.maidMeasure = v;
                        AiConfigManager.save(editingConfigName, data);
                    })
                    .build());
            aiConfigEdit.add(surveyingSettings.build());
        }

        // 单向兼容：森罗物语：厨房（装了该模组才显示这个子类别）
        if (CompatMods.kaleidoscopeCookery) {
            SubCategoryBuilder cookerySettings = entryBuilder.startSubCategory(
                    Component.translatable("config.smarter_little_maid.ai_config_edit.compat_kaleidoscope_cookery"));
            cookerySettings.setExpanded(true);
            cookerySettings.add(entryBuilder.startBooleanToggle(
                            Component.translatable("config.smarter_little_maid.ai_config_edit.maid_cook"),
                            editData.maidCook
                    )
                    .setDefaultValue(false)
                    .setTooltip(Component.translatable("config.smarter_little_maid.ai_config_edit.maid_cook.tooltip"))
                    .setSaveConsumer(v -> {
                        AiConfigData data = AiConfigManager.load(editingConfigName);
                        data.maidCook = v;
                        AiConfigManager.save(editingConfigName, data);
                    })
                    .build());
            aiConfigEdit.add(cookerySettings.build());
        }

        category.addEntry(aiConfigEdit.build());

        // 保存配置后立即同步到服务端，避免行为开关（如「更智能的种地」）在服务端滞后一拍
        root.setSavingRunnable(AiSettingsSync::sendSync);
    }

    @SubscribeEvent
    public static void onMousePressedPre(ScreenEvent.MouseButtonPressed.Pre event) {
        expandedBeforeClick.clear();
        for (DropdownBoxEntry<String> dropdown : dropdowns) {
            if (dropdown.getMorePossibleHeight() > -1) {
                expandedBeforeClick.add(dropdown);
            }
        }
    }

    @SubscribeEvent
    public static void onMousePressedPost(ScreenEvent.MouseButtonPressed.Post event) {
        // 点击前展开、点击后仍展开：说明点的是选项或空白处（都没真正收起），主动收起。
        for (DropdownBoxEntry<String> dropdown : dropdowns) {
            if (expandedBeforeClick.contains(dropdown) && dropdown.getMorePossibleHeight() > -1) {
                dropdown.setFocused(null);
            }
        }
        // 模型提供商选择变化：保存并重启界面刷新 API 地址显示
        if (providerDropdown != null) {
            String v = providerDropdown.getValue();
            if (v == null) {
                v = "";
            }
            if (!v.equals(lastProviderValue)) {
                lastProviderValue = v;
                AiConfigData data = AiConfigManager.load(editingConfigName);
                data.provider = v;
                if (!ModelProviders.CUSTOM.equals(v)) {
                    data.apiAddress = ModelProviders.defaultAddress(v);
                    data.model = ModelProviders.defaultModel(v);
                }
                AiConfigManager.save(editingConfigName, data);
                ClothConfigCompat.openConfigScreen();
            }
        }
    }

    /** 测试 API 连接：GET {地址}/models，验证地址可达 + 密钥有效。 */
    private static void testApiConnection(String address, String key) {
        Minecraft mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null) {
            return;
        }
        if (address == null || address.isBlank()) {
            player.displayClientMessage(
                    Component.translatable("config.smarter_little_maid.ai_config_edit.test_result_no_address")
                            .withStyle(ChatFormatting.RED), false);
            return;
        }
        player.displayClientMessage(
                Component.translatable("config.smarter_little_maid.ai_config_edit.test_result_pending")
                        .withStyle(ChatFormatting.YELLOW), false);

        String base = address.endsWith("/") ? address : address + "/";
        String modelsUrl = base + "models";

        CompletableFuture.runAsync(() -> {
            try {
                HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
                HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(modelsUrl))
                        .timeout(Duration.ofSeconds(15))
                        .GET();
                if (key != null && !key.isBlank()) {
                    builder.header("Authorization", "Bearer " + key);
                }
                HttpResponse<String> resp = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
                int code = resp.statusCode();
                Component msg;
                if (code >= 200 && code < 300) {
                    msg = Component.translatable("config.smarter_little_maid.ai_config_edit.test_result_ok")
                            .withStyle(ChatFormatting.GREEN);
                } else if (code == 401 || code == 403) {
                    msg = Component.translatable("config.smarter_little_maid.ai_config_edit.test_result_bad_key")
                            .withStyle(ChatFormatting.RED);
                } else {
                    msg = Component.translatable("config.smarter_little_maid.ai_config_edit.test_result_error", code)
                            .withStyle(ChatFormatting.RED);
                }
                mc.execute(() -> player.displayClientMessage(msg, false));
            } catch (Exception e) {
                mc.execute(() -> player.displayClientMessage(
                        Component.translatable("config.smarter_little_maid.ai_config_edit.test_result_unreachable")
                                .withStyle(ChatFormatting.RED), false));
            }
        });
    }
}
