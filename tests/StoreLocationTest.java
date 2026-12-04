package io.github.marketlite;

/** Module-only actions have no store location. Unknown keys must not be given a guessed location. */
public final class StoreLocationTest {
    public static void main(String[] args) {
        for(String key:new String[]{null,"", "display_master","home_order","home_start","launcher_icon","theme","quick_app_tool","future_setting"}) {
            if(StoreLocation.forFeature(key)!=null)throw new AssertionError(key);
        }
        String localStores="splash detail download update orchard featured search_ad search_history_only search_end short_drama games mini_games mine_recommend ad_back_float mine_install_history mine_reservation mine_official mine_dual_apps mine_app_lock mine_permissions mine_interconnect mine_security_compact";
        for(String key:localStores.split(" ")){
            String path=StoreLocation.forFeature(key);
            if(path==null || path.trim().isEmpty() || path.contains("模块") || path.contains("商店轻享"))throw new AssertionError(key);
        }
        System.out.println("StoreLocation: store locations only; module-only and unknown keys have no hint");
    }
}
