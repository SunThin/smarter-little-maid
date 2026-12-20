package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.entity.ai.brain.task.MaidCheckRateTask;
import com.github.tartaricacid.touhoulittlemaid.entity.item.EntityChair;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.google.common.collect.ImmutableMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * 仓管模式的「坐垫」行为：读取绑定器记录的坐垫坐标，找到那格上的坐垫实体，走过去坐下。
 * 走到后坐垫会自动让附近的女仆骑乘（{@link EntityChair#pushEntities}），所以只需把走路目标设到坐垫即可。
 */
public class SmartWarehouseSitTask extends MaidCheckRateTask {

    private static final int MAX_DELAY_TIME = 12;
    private final float speedModifier;
    private EntityChair sitChair;

    public SmartWarehouseSitTask(float speedModifier) {
        super(ImmutableMap.of(MemoryModuleType.WALK_TARGET, MemoryStatus.VALUE_ABSENT));
        this.speedModifier = speedModifier;
        this.setMaxCheckRate(MAX_DELAY_TIME);
    }

    @Override
    protected boolean checkExtraStartConditions(ServerLevel level, EntityMaid maid) {
        return super.checkExtraStartConditions(level, maid)
                && maid.getVehicle() == null
                && !MaidSitControl.isStanding(maid) // 被命令站起时别去坐
                && !WarehouseTransferManager.isTransferring(maid); // 搬运时别抢导航去坐垫
    }

    @Override
    protected void start(ServerLevel level, EntityMaid maid, long gameTime) {
        this.sitChair = null;
        BlockPos sit = MaidWarehouse.sitPosition(maid);
        if (sit == null) {
            return;
        }
        List<EntityChair> chairs = level.getEntitiesOfClass(EntityChair.class,
                new AABB(sit), e -> e.getPassengers().isEmpty());
        if (chairs.isEmpty()) {
            return;
        }
        this.sitChair = chairs.get(0);
        BehaviorUtils.setWalkAndLookTargetMemories(maid, this.sitChair, this.speedModifier, 0);
        if (this.sitChair.closerThan(maid, 2.0) && this.sitChair.getPassengers().isEmpty()) {
            maid.startRiding(this.sitChair, true);
            this.sitChair = null;
        }
    }
}
