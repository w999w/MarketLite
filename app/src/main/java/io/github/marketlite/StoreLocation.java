package io.github.marketlite;

/** Only verified locations in the store. Module preferences and unknown keys have no location hint. */
final class StoreLocation {
    private StoreLocation() {}
    static String forFeature(String key){
        if(key==null)return null;
        switch(key){
        case "ad_back_float":return "商店 → 返回第三方应用的推广浮窗";
        case "splash":return "打开应用商店 → 开屏";
        case "detail":return "首页或搜索结果 → 应用详情 → 广告与推荐";
        case "download":return "首页 → 下载管理 → 推荐";
        case "update":return "我的 → 应用升级 → 推荐";
        case "orchard":return "商店首页 → 搜索框左侧活动入口（如「种果树」）";
        case "featured":return "应用详情 → 精选按钮";
        case "search_ad":return "首页 → 搜索栏 → 搜索结果 → 顶部广告";
        case "search_history_only":return "首页 → 搜索栏 → 搜索引导页";
        case "search_end":return "首页 → 搜索栏 → 搜索引导页 → 底部";
        case "short_drama":return "首页 → 底部导航 → 短剧";
        case "mini_games":return "首页 → 底部导航 → 小游戏";
        case "games":return "首页 → 底部导航 → 游戏";
        case "mine_recommend":return "我的 → 页面底部 → 推荐";
        case "mine_install_history":return "我的 → 安装记录";
        case "mine_reservation":return "我的 → 预约游戏";
        case "mine_official":return "我的 → 官方应用";
        case "mine_dual_apps":return "我的 → 快捷入口 → 应用双开";
        case "mine_app_lock":return "我的 → 快捷入口 → 应用锁";
        case "mine_permissions":return "我的 → 快捷入口 → 权限管理";
        case "mine_interconnect":return "我的 → 快捷入口 → 互联升级";
        case "mine_security_compact":return "我的 → 应用安全检测 → 状态展示";
        default:return null;
    }}
}
