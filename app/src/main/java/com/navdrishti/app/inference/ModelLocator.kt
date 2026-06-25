package com.navdrishti.app.inference

import android.content.Context
import android.os.Environment
import java.io.File

/**
 * Finds the on-device Gemma 3n model file. The model is large (~3 GB) and is
 * NOT bundled in the APK — it is pushed to the device separately (see README).
 *
 * Search order (first existing match wins):
 *   1. App-private files dir:        /data/data/<pkg>/files/models/<name>
 *   2. App-private external files:   /sdcard/Android/data/<pkg>/files/models/<name>
 *   3. Public Downloads:             /sdcard/Download/<name>
 *
 * Path 2 is the recommended adb push target — no root required.
 */
object ModelLocator {

    /** Default file name. Override via [candidateNames] if you ship a different build. */
    val candidateNames = listOf(
        "gemma-3n-E2B-it-int4.task",
        "gemma-3n-E4B-it-int4.task",
        "model.task"
    )

    fun resolve(context: Context): File? {
        val dirs = buildList {
            add(File(context.filesDir, "models"))
            context.getExternalFilesDir(null)?.let { add(File(it, "models")) }
            @Suppress("DEPRECATION")
            add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS))
        }
        for (dir in dirs) {
            for (name in candidateNames) {
                val f = File(dir, name)
                if (f.exists() && f.length() > 0) return f
            }
        }
        return null
    }

    /** Human-readable hint shown when no model is found. */
    fun expectedPathHint(context: Context): String {
        val ext = context.getExternalFilesDir(null)?.let { File(it, "models") }
        return ext?.absolutePath ?: "/sdcard/Android/data/${context.packageName}/files/models"
    }
}
