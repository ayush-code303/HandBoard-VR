package com.handboardvr.app.core

data class ViewerPreset(
    val name: String,
    val ipdOffset: Float,
    val distortionK1: Float,
    val distortionK2: Float
)

object ViewerPresets {
    val all = listOf(
        ViewerPreset("Generic VR Box", 0.00f, 0.20f, 0.05f),
        ViewerPreset("Shinecon G10", 0.01f, 0.18f, 0.04f),
        ViewerPreset("Cardboard v1", -0.02f, 0.44f, 0.18f),
        ViewerPreset("Cardboard v2", 0.00f, 0.34f, 0.12f),
        ViewerPreset("Low Distortion", 0.00f, 0.08f, 0.02f)
    )

    fun find(name: String): ViewerPreset = all.find { it.name == name } ?: all.first()
}
