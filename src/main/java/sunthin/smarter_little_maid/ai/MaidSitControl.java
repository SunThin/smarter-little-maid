package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.entity.item.EntityChair;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 女仆「站起/坐下」状态控制：坐垫的被动骑乘（pushEntities）和坐垫脑行为会让女仆被强制坐下，
 * 光 {@code stopRiding} 会立刻被坐垫重新骑乘。这里记一个「站立」标记让坐垫行为跳过，并临时禁用坐垫的被动骑乘。
 */
public final class MaidSitControl {

    private static final Set<UUID> STANDING = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, EntityChair> DISABLED_CHAIRS = new ConcurrentHashMap<>();

    private MaidSitControl() {
    }

    public static boolean isStanding(EntityMaid maid) {
        return STANDING.contains(maid.getUUID());
    }

    /** 让女仆从坐垫上下来并保持站立。 */
    public static void standUp(EntityMaid maid) {
        EntityChair chair = maid.getVehicle() instanceof EntityChair c ? c : null;
        if (maid.isPassenger()) {
            maid.stopRiding();
        }
        if (chair != null) {
            chair.setTameableCanRide(false);
            DISABLED_CHAIRS.put(maid.getUUID(), chair);
        }
        STANDING.add(maid.getUUID());
    }

    /** 让女仆重新回坐垫坐下（恢复坐垫被动骑乘，坐垫行为会把它带回去坐）。 */
    public static void sitDown(EntityMaid maid) {
        STANDING.remove(maid.getUUID());
        EntityChair chair = DISABLED_CHAIRS.remove(maid.getUUID());
        if (chair != null && !chair.isRemoved()) {
            chair.setTameableCanRide(true);
        }
    }
}
