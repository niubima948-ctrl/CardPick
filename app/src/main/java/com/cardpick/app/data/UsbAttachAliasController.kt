package com.cardpick.app.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Dynamically enables/disables the manifest `.UsbAttachAlias` static USB attach filter
 * so it is active only in USB Direct mode.
 *
 * Uses idempotent state comparison before calling `setComponentEnabledSetting` to avoid
 * unnecessary `PACKAGE_CHANGED` broadcasts on cold start (which can clear MIUI/HyperOS
 * "Always allow" USB permission memory).
 */
object UsbAttachAliasController {
    const val USB_ATTACH_ALIAS_CLASS_SUFFIX = ".UsbAttachAlias"

    fun computeDesiredAliasComponentState(enableUsbDirectDrive: Boolean): Int {
        return if (enableUsbDirectDrive) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
    }

    fun shouldChangeAliasComponentState(currentState: Int, enableUsbDirectDrive: Boolean): Boolean {
        // Manifest declares android:enabled="false", so DEFAULT is effectively disabled.
        val currentlyEnabled = currentState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        return currentlyEnabled != enableUsbDirectDrive
    }

    fun sync(context: Context, enableUsbDirectDrive: Boolean): Boolean {
        val appCtx = context.applicationContext
        val pm = appCtx.packageManager
        val component = ComponentName(appCtx.packageName, "${appCtx.packageName}$USB_ATTACH_ALIAS_CLASS_SUFFIX")
        return runCatching {
            val currentState = pm.getComponentEnabledSetting(component)
            if (!shouldChangeAliasComponentState(currentState, enableUsbDirectDrive)) {
                return@runCatching false
            }
            pm.setComponentEnabledSetting(
                component,
                computeDesiredAliasComponentState(enableUsbDirectDrive),
                PackageManager.DONT_KILL_APP
            )
            true
        }.getOrDefault(false)
    }
}
