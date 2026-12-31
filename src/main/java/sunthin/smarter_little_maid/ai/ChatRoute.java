package sunthin.smarter_little_maid.ai;

/**
 * 女仆发言的投递范围。
 */
public enum ChatRoute {
    /** 只发给主人（前置默认行为：头顶气泡 + 主人聊天栏灰字） */
    OWNER_ONLY,
    /** 广播给全体玩家 */
    BROADCAST,
    /** 广播给女仆附近的玩家 */
    NEARBY,
    /** 私聊：以 /tell 私聊格式只发给主人 */
    PRIVATE
}
