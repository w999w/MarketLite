package io.github.marketlite;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Bundle;

/** Read the local APK's own metadata; never detect a framework based on installed managers. */
final class ModuleEdition {
    private ModuleEdition() {}
    static String installed(Context context) {
        try {
            Bundle meta=context.getPackageManager().getApplicationInfo(context.getPackageName(),PackageManager.GET_META_DATA).metaData;
            String value=meta==null?null:meta.getString("io.github.marketlite.protocol");
            if("api102".equals(value)||"legacy82".equals(value))return value;
        }catch(PackageManager.NameNotFoundException ignored){}
        return "unknown";
    }
    static String display(String protocol){
        return "api102".equals(protocol)?"libxposed API 102":"legacy82".equals(protocol)?"传统 Xposed API 82":"未报告入口";
    }
}
