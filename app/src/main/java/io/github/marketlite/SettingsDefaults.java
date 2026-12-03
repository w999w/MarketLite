package io.github.marketlite;

/** Defaults apply only when a preference has not been explicitly saved. */
final class SettingsDefaults {
    private SettingsDefaults() {}
    static boolean enabled(String key) {
        switch (key) {
            case "display_master": case "splash": case "detail": case "download": case "update":
            case "orchard": case "featured": case "search_ad": case "search_history_only":
            case "short_drama": case "mini_games": case "games": case "mine_recommend":
            case "home_essential": case "home_vip": case "home_award": case "home_video":
                return true;
            default: return false;
        }
    }
}
