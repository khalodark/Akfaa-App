import SwiftUI
import ProviderApp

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
