package sunthin.smarter_little_maid.config;

/**
 * 一个 AI 配置的完整内容：结构化配置（{@link AiConfigData}）+ 文本内容（人设/对话倾向/工作约定）。
 * 这些文本内容都是 .md 文件，不放在 config.json 里，这里做运行时合并。
 */
public final class ConfigBundle {
    public AiConfigData config;
    public String persona;
    public String dialogueTendency;
    public String workConventions;

    public ConfigBundle() {
    }

    public ConfigBundle(AiConfigData config, String persona, String dialogueTendency, String workConventions) {
        this.config = config;
        this.persona = persona;
        this.dialogueTendency = dialogueTendency;
        this.workConventions = workConventions;
    }
}
