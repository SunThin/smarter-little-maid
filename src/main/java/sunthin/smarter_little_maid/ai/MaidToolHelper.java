package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import sunthin.smarter_little_maid.config.AiConfigRegistry;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 工具共用的辅助方法：在女仆附近按名称找最近的活实体等。
 */
public final class MaidToolHelper {

    public static final double FIND_RADIUS = 64.0;
    /** 女仆移动速度：对齐前置「走到某处做事」的速度（拾取/吃饭/上床/攻击接近都用 0.6f） */
    public static final double MOVE_SPEED = 0.6;

    private MaidToolHelper() {
    }

    /** 按名称扫描女仆附近（radius 格）的活实体，返回按距离排序的列表（大小写不敏感）。 */
    public static List<LivingEntity> scanNearbyEntities(EntityMaid maid, String name, double radius) {
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        List<LivingEntity> candidates = maid.level().getEntitiesOfClass(
                LivingEntity.class, maid.getBoundingBox().inflate(radius),
                e -> e != maid && e.isAlive());
        candidates.sort(java.util.Comparator.comparingDouble(maid::distanceToSqr));
        List<LivingEntity> result = new ArrayList<>();
        for (LivingEntity e : candidates) {
            if (lower.isEmpty() || matches(e, lower)) {
                result.add(e);
            }
        }
        return result;
    }

    /** 在女仆附近按名称/类型找最近的活实体（大小写不敏感）。 */
    public static LivingEntity findNearestEntity(EntityMaid maid, String name, double radius) {
        List<LivingEntity> found = scanNearbyEntities(maid, name, radius);
        return found.isEmpty() ? null : found.get(0);
    }

    /** 在女仆附近按名称找最近的玩家或女仆（女仆还会匹配配置里的「女仆名称」）。 */
    public static LivingEntity findNearestPlayerOrMaid(EntityMaid maid, String name, double radius) {
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        AABB area = maid.getBoundingBox().inflate(radius);
        List<LivingEntity> candidates = maid.level().getEntitiesOfClass(
                LivingEntity.class, area,
                e -> e != maid && e.isAlive() && (e instanceof Player || e instanceof EntityMaid));
        LivingEntity nearest = null;
        double nearestDist = Double.MAX_VALUE;
        for (LivingEntity e : candidates) {
            if (matchesPlayerOrMaid(e, lower)) {
                double d = e.distanceToSqr(maid);
                if (d < nearestDist) {
                    nearestDist = d;
                    nearest = e;
                }
            }
        }
        return nearest;
    }

    private static boolean matchesPlayerOrMaid(LivingEntity e, String lower) {
        if (lower.isEmpty()) {
            return true;
        }
        if (e.getName().getString().toLowerCase(Locale.ROOT).contains(lower)) {
            return true;
        }
        if (e.getCustomName() != null && e.getCustomName().getString().toLowerCase(Locale.ROOT).contains(lower)) {
            return true;
        }
        if (e instanceof EntityMaid maid) {
            String display = AiConfigRegistry.displayName(maid);
            return display != null && display.toLowerCase(Locale.ROOT).contains(lower);
        }
        return false;
    }

    private static boolean matches(LivingEntity e, String lower) {
        if (lower.isEmpty()) {
            return true;
        }
        if (e.getName().getString().toLowerCase(Locale.ROOT).contains(lower)) {
            return true;
        }
        if (e.getType().getDescriptionId().toLowerCase(Locale.ROOT).contains(lower)) {
            return true;
        }
        return e.getCustomName() != null
                && e.getCustomName().getString().toLowerCase(Locale.ROOT).contains(lower);
    }

    /** 目标描述是否是「主人」。 */
    public static boolean isOwnerKeyword(String name) {
        if (name == null) {
            return false;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.equals("owner") || lower.equals("master") || lower.equals("主人") || lower.equals("主人大人");
    }
}
