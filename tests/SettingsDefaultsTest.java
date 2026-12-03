package io.github.marketlite;

public final class SettingsDefaultsTest {
    public static void main(String[] args) {
        String on="display_master splash detail download update orchard featured search_ad search_history_only short_drama games mini_games mine_recommend home_essential home_vip home_award home_video";
        String off="ad_back_float search_end mine_install_history mine_reservation mine_official mine_dual_apps mine_app_lock mine_permissions mine_interconnect mine_security_compact home_recommend home_rank home_category home_apps unrecognized";
        for(String key : on.split(" ")) if(!SettingsDefaults.enabled(key)) throw new AssertionError(key);
        for(String key : off.split(" ")) if(SettingsDefaults.enabled(key)) throw new AssertionError(key);
        System.out.println("SettingsDefaults: 30 presentation flags, master and unknown key passed");
    }
}
