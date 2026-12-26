package io.github.cmdjulian.tippkurve

/** Starts the app when the user signs in to the computer, and keeps it running without a window. */
internal interface Autostart {
    val isOn: Boolean

    /** True if the system has refused the last switch. */
    val failed: Boolean

    fun switch(on: Boolean)
}

/** Null where the system decides by itself what runs in the background, and if the app is not installed. */
internal expect fun autostart(): Autostart?
