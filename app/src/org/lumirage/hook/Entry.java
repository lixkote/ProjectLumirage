package org.lumirage.hook;

import org.lumirage.Const;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class Entry implements IXposedHookLoadPackage {
    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) throws Throwable {
        if (!lp.isFirstApplication) return;
        try {
            switch (lp.packageName) {
                case Const.PKG_SYSTEMUI: SystemUIHooks.init(lp); break;
                case Const.PKG_THEMEPICKER: ThemePickerHooks.init(lp); break;
                case Const.PKG_LAUNCHER: LauncherHooks.init(lp); break;
                case Const.PKG_SETTINGS: SettingsHooks.init(lp); break;
                default: break;
            }
        } catch (Throwable t) {
            H.log("init failed for " + lp.packageName, t);
        }
    }
}
