import SwiftUI
import CustomerApp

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
