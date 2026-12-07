import SwiftUI
import ProviderApp

/// iOS entry point of the Provider app: starts the shared Kotlin app (Koin) once, then shows `ContentView`.
@main
struct iOSApp: App {
    init() {
        MainViewControllerKt.startProviderApp()
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}
