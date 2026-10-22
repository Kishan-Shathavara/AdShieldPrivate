package com.kishan.adshield.util

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

object AutoStartHelper {

    fun openAutoStartPermission(context: Context): Boolean {
        val brand = Build.BRAND.lowercase()
        val manufacturer = Build.MANUFACTURER.lowercase()

        val intents = mutableListOf<Intent>()

        // Xiaomi / Redmi / POCO (MIUI / HyperOS)
        if (brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco") || manufacturer.contains("xiaomi")) {
            intents.add(Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")))
            intents.add(Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartActivity")))
        }

        // OPPO / Realme / OnePlus (ColorOS / Realme UI / OxygenOS)
        if (brand.contains("oppo") || brand.contains("realme") || brand.contains("oneplus") || manufacturer.contains("oppo")) {
            intents.add(Intent().setComponent(ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity")))
            intents.add(Intent().setComponent(ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity")))
            intents.add(Intent().setComponent(ComponentName("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity")))
        }

        // Vivo / iQOO (Funtouch OS / OriginOS)
        if (brand.contains("vivo") || brand.contains("iqoo") || manufacturer.contains("vivo")) {
            intents.add(Intent().setComponent(ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity")))
            intents.add(Intent().setComponent(ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity")))
            intents.add(Intent().setComponent(ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager")))
        }

        // Huawei / Honor (EMUI / MagicOS)
        if (brand.contains("huawei") || brand.contains("honor") || manufacturer.contains("huawei")) {
            intents.add(Intent().setComponent(ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity")))
            intents.add(Intent().setComponent(ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity")))
        }

        // Samsung (One UI)
        if (brand.contains("samsung") || manufacturer.contains("samsung")) {
            intents.add(Intent().setComponent(ComponentName("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity")))
            intents.add(Intent().setComponent(ComponentName("com.samsung.android.sm", "com.samsung.android.sm.ui.battery.BatteryActivity")))
        }

        // Universal fallbacks: Battery optimization & App settings
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            intents.add(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:${context.packageName}")
            })
            intents.add(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        intents.add(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        })

        for (intent in intents) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (intent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(intent)
                    return true
                }
            } catch (_: Exception) {}
        }
        return false
    }

    fun isCustomOem(): Boolean {
        val brand = Build.BRAND.lowercase()
        val manufacturer = Build.MANUFACTURER.lowercase()
        return brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco") ||
               brand.contains("oppo") || brand.contains("realme") || brand.contains("oneplus") ||
               brand.contains("vivo") || brand.contains("iqoo") || brand.contains("huawei") ||
               brand.contains("honor") || manufacturer.contains("xiaomi") || manufacturer.contains("oppo") ||
               manufacturer.contains("vivo") || manufacturer.contains("samsung")
    }

    fun getOemName(): String {
        val brand = Build.BRAND.lowercase()
        return when {
            brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco") -> "Xiaomi / HyperOS"
            brand.contains("oppo") || brand.contains("realme") || brand.contains("oneplus") -> "ColorOS / OnePlus"
            brand.contains("vivo") || brand.contains("iqoo") -> "Vivo / FuntouchOS"
            brand.contains("samsung") -> "Samsung / One UI"
            brand.contains("huawei") || brand.contains("honor") -> "Huawei / Honor"
            else -> "System"
        }
    }
}
