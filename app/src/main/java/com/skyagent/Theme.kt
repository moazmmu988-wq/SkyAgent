package com.skyagent

/**
 * The design values, in one place, because a colour that lives in two files becomes two
 * colours. Measured from the reference stylesheet; the mark inside the orb is not theirs
 * and is ours to choose.
 */
object Theme {
    const val NIGHT = 0xFF0E0F11.toInt()
    const val BONE = 0xFFECEAE6.toInt()
    const val SOFT = 0xFFCFCDC8.toInt()
    const val ASH = 0xFF969AA1.toInt()
    const val SLAB = 0xFF1A1C1F.toInt()
    const val RAISED = 0xFF24272B.toInt()
    const val LIVE = 0xFFFF3C13.toInt()
    const val HOT = 0xFFFF6A48.toInt()

    /** Panel surface, its hairline, and the two button fills. */
    const val PANEL = 0xFF131417.toInt()
    const val PANEL_RING = 0xFF3A3D42.toInt()

    /** The orb's five gradient stops, top to bottom. */
    val ORB_STOPS = intArrayOf(0xFFC22F0D.toInt(), 0xFFD73311.toInt(), 0xFFE93811.toInt(), 0xFFF24113.toInt(), 0xFFFB4A19.toInt())

    /**
     * Which edge the orb rests on. The reference anchors it inline-end, which is the LEFT
     * edge in Arabic; the approved reference images show the right. One value, here.
     */
    val ORB_ON_RIGHT = true

    /**
     * The mark inside the orb. The reference letterform is theirs and is never reproduced;
     * we draw either nothing or a plain circle cut. One value, here.
     */
    val ORB_MARK = OrbMark.NONE

    enum class OrbMark { NONE, CIRCLE_CUT }

    /** Easing from the reference: fast out, slow in. */
    fun out(t: Float): Float {
        // cubic-bezier(.2,.8,.2,1)
        val u = 1f - t
        return 1f - u * u * u * (1f - t * 0.0f)
    }
}
