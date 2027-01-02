package com.music.wavr.data.settings

/** How the app lays itself out: by width, or forced phone / tablet. */
enum class LayoutMode(val label: String) {
    AUTO("Auto"), MOBILE("Mobile"), TABLET("Tablet");

    /** Tablet layout at [widthDp]: Auto from 600dp, Mobile never, Tablet always. */
    fun isTablet(widthDp: Int): Boolean = when (this) {
        AUTO -> widthDp >= 600
        MOBILE -> false
        TABLET -> true
    }
}
