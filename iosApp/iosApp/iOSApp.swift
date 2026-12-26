import SwiftUI
import Shared

@main
struct iOSApp: App {
    var body: some Scene {
        WindowGroup {
            ContentView()
        }
        .backgroundTask(.appRefresh("io.github.cmdjulian.tippkurve.reminders")) {
            try? await checkRemindersInBackground()
        }
    }
}

@MainActor
private func checkRemindersInBackground() async throws {
    try await ReminderDelivery_iosKt.checkReminders()
}
