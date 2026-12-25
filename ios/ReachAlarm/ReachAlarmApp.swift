import SwiftUI

@main
struct ReachAlarmApp: App {
    @StateObject private var store: Store
    @StateObject private var ringer: Ringer
    @StateObject private var tracker: Tracker

    init() {
        if ProcessInfo.processInfo.arguments.contains("-fresh"), let id = Bundle.main.bundleIdentifier {
            UserDefaults.standard.removePersistentDomain(forName: id) // UI tests start clean
        }
        // Made at launch, not with the first screen: iPhone may start the app in the background at a place.
        let store = Store(), ringer = Ringer()
        _store = StateObject(wrappedValue: store)
        _ringer = StateObject(wrappedValue: ringer)
        _tracker = StateObject(wrappedValue: Tracker(store: store, ringer: ringer))
    }

    var body: some Scene {
        WindowGroup {
            MapScreen()
                .environmentObject(store).environmentObject(ringer).environmentObject(tracker)
                .tint(Color("AccentColor"))
        }
    }
}
