import SwiftUI
import CustomerApp

/// iOS entry point of the Customer app: starts the shared Kotlin app (Koin) once, then shows `ContentView`.
@main
struct iOSApp: App {
    init() {
        MainViewControllerKt.startCustomerApp()
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}
