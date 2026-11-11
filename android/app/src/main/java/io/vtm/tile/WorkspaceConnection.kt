package io.vtm.tile

import android.content.Context
import android.os.Build
import java.io.File

object LocalConnection {
    fun unavailable(context: Context): String? = when {
        Build.VERSION.SDK_INT < 28 -> "需要 Android 9 或更高版本"
        !File(context.applicationInfo.nativeLibraryDir, "libvtm_directvt.so").isFile -> "当前 APK 未包含 DirectVT 原生库"
        else -> null
    }
}
