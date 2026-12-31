package sunthin.smarter_little_maid.config;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * AI 配置管理。存储结构：
 * <pre>
 * config/smarter_little_maid/ai_configs/
 *   ├─ new_config/            ← 一个 AI 配置 = 一个子文件夹
 *   │    ├─ config.json       ← 结构化配置（连接/名称/token阈值/开关）
 *   │    ├─ persona.md        ← 人设（文本）
 *   │    ├─ dialogue_tendency.md ← 对话倾向（文本）
 *   │    └─ memory.md         ← 记忆（文本，摘要）
 *   └─ ...
 * </pre>
 */
public final class AiConfigManager {
    private static final Path DIR = FMLPaths.CONFIGDIR.get().resolve("smarter_little_maid/ai_configs");
    private static final String CONFIG_FILE = "config.json";
    public static final String PERSONA_FILE = "persona.md";
    public static final String DIALOGUE_TENDENCY_FILE = "dialogue_tendency.md";
    public static final String WORK_CONVENTIONS_FILE = "work_conventions.md";
    public static final String MEMORY_FILE = "memory.md";
    private static final String BASE_NAME = "new_config";
    private static final Gson GSON = new Gson();
    private static final String LOG_FILE = "run.log";
    private static final DateTimeFormatter LOG_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private AiConfigManager() {
    }

    /** 列出所有配置名（子文件夹名），按名称排序 */
    public static List<String> listNames() {
        ensureDir();
        List<String> names = new ArrayList<>();
        try (Stream<Path> stream = Files.list(DIR)) {
            stream.filter(Files::isDirectory)
                    .map(p -> p.getFileName().toString())
                    .sorted()
                    .forEach(names::add);
        } catch (IOException ignored) {
        }
        return names;
    }

    /** 确保至少有一个配置：空则创建 new_config，返回第一个名字 */
    public static String ensureBase() {
        List<String> names = listNames();
        if (names.isEmpty()) {
            return createNew();
        }
        return names.get(0);
    }

    /** 创建下一个 new_config（副本递增），返回名字 */
    public static String createNew() {
        String name = nextNewName();
        create(name);
        return name;
    }

    private static String nextNewName() {
        List<String> names = listNames();
        if (!names.contains(BASE_NAME)) {
            return BASE_NAME;
        }
        String copy = BASE_NAME + " - 副本";
        if (!names.contains(copy)) {
            return copy;
        }
        int i = 2;
        while (names.contains(copy + " (" + i + ")")) {
            i++;
        }
        return copy + " (" + i + ")";
    }

    /** 创建一个配置（空子文件夹） */
    public static void create(String name) {
        String safe = safeName(name);
        if (safe.isEmpty()) {
            return;
        }
        ensureDir();
        try {
            Files.createDirectories(DIR.resolve(safe));
        } catch (IOException ignored) {
        }
    }

    /** 重命名一个配置（移动整个子文件夹） */
    public static void rename(String oldName, String newName) {
        String safeOld = safeName(oldName);
        String safeNew = safeName(newName);
        if (safeOld.isEmpty() || safeNew.isEmpty() || safeOld.equals(safeNew)) {
            return;
        }
        try {
            Files.move(DIR.resolve(safeOld), DIR.resolve(safeNew));
        } catch (IOException ignored) {
        }
    }

    /** 读取结构化配置；config.json 缺失/为空/解析失败时返回默认值。 */
    public static AiConfigData load(String name) {
        Path dir = dirOf(name);
        if (dir == null) {
            return AiConfigData.defaults();
        }
        Path file = dir.resolve(CONFIG_FILE);
        try {
            String content = Files.readString(file);
            if (content.isBlank()) {
                return AiConfigData.defaults();
            }
            AiConfigData data = GSON.fromJson(content, AiConfigData.class);
            return data == null ? AiConfigData.defaults() : data;
        } catch (IOException | JsonSyntaxException e) {
            return AiConfigData.defaults();
        }
    }

    /** 保存结构化配置。 */
    public static void save(String name, AiConfigData data) {
        Path dir = dirOf(name);
        if (dir == null) {
            return;
        }
        try {
            Files.createDirectories(dir);
            Files.writeString(dir.resolve(CONFIG_FILE), GSON.toJson(data));
        } catch (IOException ignored) {
        }
    }

    /** 读取一个文本文件（如 persona.md）；缺失/为空时返回 fallback。 */
    public static String loadText(String name, String fileName, String fallback) {
        Path dir = dirOf(name);
        if (dir == null) {
            return fallback;
        }
        Path file = dir.resolve(fileName);
        try {
            String content = Files.readString(file);
            return content == null || content.isBlank() ? fallback : content;
        } catch (IOException e) {
            return fallback;
        }
    }

    /** 写入一个文本文件（如 persona.md）。 */
    public static void saveText(String name, String fileName, String text) {
        Path dir = dirOf(name);
        if (dir == null) {
            return;
        }
        try {
            Files.createDirectories(dir);
            Files.writeString(dir.resolve(fileName), text == null ? "" : text);
        } catch (IOException ignored) {
        }
    }

    /** 追加一行运行日志到该配置的 run.log，只保留最近 runLogMaxLines 行。 */
    public static synchronized void appendLog(String name, String line) {
        Path dir = dirOf(name);
        if (dir == null) {
            return;
        }
        int maxLines = load(name).runLogMaxLines;
        if (maxLines <= 0) {
            maxLines = AiConfigData.DEFAULT_RUN_LOG_MAX_LINES;
        }
        try {
            Files.createDirectories(dir);
            Path file = dir.resolve(LOG_FILE);
            List<String> lines = new ArrayList<>();
            if (Files.exists(file)) {
                lines.addAll(Files.readAllLines(file, StandardCharsets.UTF_8));
            }
            String clean = line.replace('\r', ' ').replace('\n', ' ');
            lines.add("[" + LocalDateTime.now().format(LOG_TIME) + "] " + clean);
            if (lines.size() > maxLines) {
                lines = new ArrayList<>(lines.subList(lines.size() - maxLines, lines.size()));
            }
            Files.write(file, lines, StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }
    }

    private static Path dirOf(String name) {
        String safe = safeName(name);
        if (safe.isEmpty()) {
            return null;
        }
        return DIR.resolve(safe);
    }

    private static String safeName(String name) {
        if (name == null) {
            return "";
        }
        return name.trim().replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    private static void ensureDir() {
        try {
            Files.createDirectories(DIR);
        } catch (IOException ignored) {
        }
    }
}
