package sunthin.smarter_little_maid.compat;

import com.github.tartaricacid.touhoulittlemaid.ai.agent.context.AbstractMaidContext;
import com.github.tartaricacid.touhoulittlemaid.ai.agent.context.GameContextRegister;
import com.github.tartaricacid.touhoulittlemaid.ai.agent.tool.ToolRegister;
import com.github.tartaricacid.touhoulittlemaid.api.ILittleMaid;
import com.github.tartaricacid.touhoulittlemaid.api.LittleMaidExtension;
import com.github.tartaricacid.touhoulittlemaid.entity.data.TaskDataRegister;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.task.TaskManager;
import com.github.tartaricacid.touhoulittlemaid.item.bauble.BaubleManager;
import sunthin.smarter_little_maid.ai.AttackCommandTask;
import sunthin.smarter_little_maid.ai.AttackTargetTool;
import sunthin.smarter_little_maid.ai.EquipItemTool;
import sunthin.smarter_little_maid.ai.FindBlockTool;
import sunthin.smarter_little_maid.ai.FindEntityTool;
import sunthin.smarter_little_maid.ai.GiveItemTool;
import sunthin.smarter_little_maid.ai.MaidFoodHelper;
import sunthin.smarter_little_maid.ai.MoveToTool;
import sunthin.smarter_little_maid.ai.SitDownTool;
import sunthin.smarter_little_maid.ai.SmartChefTask;
import sunthin.smarter_little_maid.ai.SmartCookTask;
import sunthin.smarter_little_maid.ai.SmartFarmTask;
import sunthin.smarter_little_maid.ai.SmartSurveyingTask;
import sunthin.smarter_little_maid.ai.SmartWarehouseTask;
import sunthin.smarter_little_maid.ai.StandUpTool;
import sunthin.smarter_little_maid.ai.StoreItemTool;
import sunthin.smarter_little_maid.data.MaidUuid;
import sunthin.smarter_little_maid.item.ModItems;
import sunthin.smarter_little_maid.item.WarehouseBookBauble;
import sunthin.smarter_little_maid.item.KitchenBookBauble;

/**
 * 本模组的扩展入口，通过 {@link LittleMaidExtension} 注解被前置车万女仆自动发现并实例化。
 * 未装前置时本类不会被加载（软依赖）。
 */
@LittleMaidExtension
public class SmarterMaidExtension implements ILittleMaid {

    public SmarterMaidExtension() {
    }

    @Override
    public void registerTaskData(TaskDataRegister register) {
        MaidUuid.register(register);
    }

    @Override
    public void registerAITool(ToolRegister register) {
        register.register(new FindEntityTool());
        register.register(new FindBlockTool());
        register.register(new AttackTargetTool());
        register.register(new MoveToTool());
        register.register(new GiveItemTool());
        register.register(new EquipItemTool());
        register.register(new StoreItemTool());
        register.register(new StandUpTool());
        register.register(new SitDownTool());
    }

    @Override
    public void registerAIMaidContext(GameContextRegister register) {
        register.registerCategory("smarter_status", "Maid self hunger and food", true);
        register.registerContext("smarter_status", new AbstractMaidContext("hunger", "Self hunger") {
            @Override
            public String getValue(EntityMaid maid) {
                if (MaidFoodHelper.hasFood(maid)) {
                    return "not hungry (has food in backpack)";
                }
                return maid.getHunger() < 6 ? "hungry (no food in backpack)" : "not hungry";
            }
        });
    }

    @Override
    public void addMaidTask(TaskManager manager) {
        manager.add(new SmartFarmTask());
        manager.add(new SmartWarehouseTask());
        manager.add(new SmartChefTask());
        manager.add(new SmartCookTask());
        manager.add(new SmartSurveyingTask());
        manager.add(AttackCommandTask.INSTANCE);
    }

    @Override
    public void bindMaidBauble(BaubleManager manager) {
        manager.bind(ModItems.WAREHOUSE_BOOK, new WarehouseBookBauble());
        manager.bind(ModItems.KITCHEN_BOOK, new KitchenBookBauble());
    }
}
