package com.sitelog.app.settings

import android.content.SharedPreferences

/** The six models of the study: each family as a baseline and as an FGD-distilled student. */
enum class DetectorModel(val label: String, val distilled: Boolean) {
    YOLOV6N("YOLOv6n baseline", false),
    YOLOV6N_FGD("YOLOv6n with FGD", true),
    YOLO11N("YOLO11n baseline", false),
    YOLO11N_FGD("YOLO11n with FGD", true),
    YOLO26N("YOLO26n baseline", false),
    YOLO26N_FGD("YOLO26n with FGD", true),
}

data class AppSettings(
    val location: String = "",
    val model: DetectorModel = DetectorModel.YOLO11N,
    val timeFilter: Boolean = true,
    val intervalMs: Int = 100,
    val regionFilter: Boolean = true,
    val regionPercent: Int = 70,
    val areaFilter: Boolean = true,
    val areaPercent: Int = 5,
) {
    companion object {
        val INTERVALS = listOf(50, 75, 100, 150, 200)
    }
}

class SettingsStore(private val preferences: SharedPreferences) {
    fun load(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            location = preferences.getString("location", d.location).orEmpty(),
            model = DetectorModel.entries.firstOrNull { it.name == preferences.getString("model", null) } ?: d.model,
            timeFilter = preferences.getBoolean("timeFilter", d.timeFilter),
            intervalMs = preferences.getInt("intervalMs", d.intervalMs),
            regionFilter = preferences.getBoolean("regionFilter", d.regionFilter),
            regionPercent = preferences.getInt("regionPercent", d.regionPercent),
            areaFilter = preferences.getBoolean("areaFilter", d.areaFilter),
            areaPercent = preferences.getInt("areaPercent", d.areaPercent),
        )
    }

    fun save(s: AppSettings) {
        preferences.edit()
            .putString("location", s.location)
            .putString("model", s.model.name)
            .putBoolean("timeFilter", s.timeFilter)
            .putInt("intervalMs", s.intervalMs)
            .putBoolean("regionFilter", s.regionFilter)
            .putInt("regionPercent", s.regionPercent)
            .putBoolean("areaFilter", s.areaFilter)
            .putInt("areaPercent", s.areaPercent)
            .apply()
    }
}
