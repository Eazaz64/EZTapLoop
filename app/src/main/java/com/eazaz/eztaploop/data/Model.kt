package com.eazaz.eztaploop.data

enum class ClickMode { FIND_ICON, TAP_AFTER_TIME }

/**
 * One click in a script. All positions are in screen pixels of the screenshot it was
 * captured from (screenW x screenH).
 */
data class Click(
    val id: String,
    val mode: ClickMode = ClickMode.FIND_ICON,
    val waitMs: Long = 2_000,
    val giveUpMs: Long = 60_000,
    /** 0 = normal tap; more = press and hold this long. */
    val holdMs: Long = 0,
    val tapX: Int,
    val tapY: Int,
    val cropLeft: Int,
    val cropTop: Int,
    val cropWidth: Int,
    val cropHeight: Int,
    val screenW: Int,
    val screenH: Int,
)

data class Script(
    val id: String,
    val name: String,
    val repeat: Int = 1,
    val loopWaitMs: Long = 5_000,
    val clicks: List<Click> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
)
