package xyz.liecosys.papertabs.support

import android.content.Context
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.AppStorage

fun introWasSeen(app: PaperTabsApp) {
    app.getSharedPreferences(AppStorage.PREFS_NAME, Context.MODE_PRIVATE).edit().putInt("onboarding_version", 1).commit()
}
