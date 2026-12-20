package sunthin.smarter_little_maid.ai.cook;

/** 单个烹饪步骤推进一次的结果。 */
public enum CookResult {
    /** 进行中，还没完成。 */
    PROGRESS,
    /** 本步骤完成（成品已产出到女仆）。 */
    DONE,
    /** 缺料/异常，需放弃或重新规划。 */
    INTERRUPTED,
    /** 缺少做菜工具（菜刀/锅铲等）。 */
    MISSING_TOOL,
    /** 缺少盛具（碗/碟等）。 */
    MISSING_CARRIER
}
