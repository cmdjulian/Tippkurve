package io.github.cmdjulian.tippkurve

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.russhwolf.settings.Settings
import dev.nucleusframework.autolaunch.AutoLaunch
import dev.nucleusframework.autolaunch.AutoLaunchResult
import dev.nucleusframework.autolaunch.AutoLaunchState
import io.github.cmdjulian.tippkurve.kicktipp.WebKicktippRepository
import io.github.cmdjulian.tippkurve.reminder.ChatNews
import io.github.cmdjulian.tippkurve.reminder.Reminders
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** What the desktop app does while its window is closed. */
object BackgroundApp {
    /** Started from the IDE, the system would start a bare Java later. */
    val isInstalled: Boolean = System.getProperty("jpackage.app-path") != null

    /** True if closing the window leaves the app running. */
    var isOn: Boolean by mutableStateOf(isInstalled && AutoLaunch.isEnabled())
        private set

    /** True if the system has refused the last [switch]. */
    var failed: Boolean by mutableStateOf(false)
        private set

    /** Called when the user clicks a notification. */
    @Volatile
    var onOpen: () -> Unit = {}

    fun switch(on: Boolean) {
        val result = if (on) AutoLaunch.enable() else AutoLaunch.disable()
        // The user has forbidden it in the system settings, and can only allow it there.
        if (on && result == AutoLaunchResult.BLOCKED_BY_USER) AutoLaunch.openSystemSettings()
        isOn = AutoLaunch.isEnabled()
        failed = isOn != on
    }

    /** Reminders and chat messages, for as long as the app runs. */
    suspend fun run(): Unit = coroutineScope {
        val settings = Settings()
        val repository = WebKicktippRepository()
        launch { Reminders(settings, repository).run() }
        launch { ChatNews(settings, repository).run() }
    }
}

internal actual fun autostart(): Autostart? = DesktopAutostart.takeIf { BackgroundApp.isInstalled && AutoLaunch.state() != AutoLaunchState.UNSUPPORTED }

private object DesktopAutostart : Autostart {
    override val isOn: Boolean get() = BackgroundApp.isOn

    override val failed: Boolean get() = BackgroundApp.failed

    override fun switch(on: Boolean) = BackgroundApp.switch(on)
}
