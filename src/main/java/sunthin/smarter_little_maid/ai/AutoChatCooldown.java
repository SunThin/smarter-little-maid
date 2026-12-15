package sunthin.smarter_little_maid.ai;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 内存冷却表，防止女仆自动发言刷屏。按功能分区各自独立冷却，重启即清空。
 */
public final class AutoChatCooldown {

    private static final Map<Key, Long> NEXT = new ConcurrentHashMap<>();

    private AutoChatCooldown() {
    }

    public static boolean ready(String feature, UUID maidId) {
        Key key = new Key(feature, maidId);
        Long t = NEXT.get(key);
        if (t == null) {
            return true;
        }
        if (System.currentTimeMillis() >= t) {
            NEXT.remove(key); // 已过期，顺手清理
            return true;
        }
        return false;
    }

    public static void mark(String feature, UUID maidId, int seconds) {
        NEXT.put(new Key(feature, maidId), System.currentTimeMillis() + seconds * 1000L);
    }

    private record Key(String feature, UUID maidId) {
    }
}
