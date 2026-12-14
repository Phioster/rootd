package org.phioster.rootd.crash

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import org.phioster.rootd.core.pickFallback

private fun homeIntent() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)

fun findFallback(context: Context): ComponentName? = runCatching {
    @Suppress("DEPRECATION")
    val homes = context.packageManager.queryIntentActivities(homeIntent(), 0)
        .map { it.activityInfo }
        .filter { it.enabled && it.applicationInfo.enabled }
        .map { it.packageName to it.name }
    pickFallback(homes, context.packageName)?.let { (pkg, cls) -> ComponentName(pkg, cls) }
}.getOrNull()

fun launchFallback(context: Context): Boolean {
    val target = findFallback(context) ?: return false
    return runCatching {
        context.startActivity(
            homeIntent().setComponent(target)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        )
    }.isSuccess
}
