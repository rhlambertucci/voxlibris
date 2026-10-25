package br.com.voxlibris

import android.app.Activity

/** Disposable check for issue #50: the Android CI must reject a lint error. */
@Suppress("unused")
fun requireModernWindow(activity: Activity) {
    activity.window.setDecorFitsSystemWindows(false)
}
