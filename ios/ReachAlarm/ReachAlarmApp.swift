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
            HomeScreen()
                .environmentObject(store).environmentObject(ringer).environmentObject(tracker)
                .tint(Color("AccentColor"))
                .onAppear {
                    if tracker.access == .notDetermined { tracker.askLocation() }
                    RingWindow.shared.show(ringer)
                }
                .onChange(of: ringer.ringing) { _, _ in RingWindow.shared.show(ringer) }
        }
    }
}

/// A window of its own, so that an alarm is on top whatever page or sheet is open.
final class RingWindow {
    static let shared = RingWindow()
    private var window: UIWindow?

    func show(_ ringer: Ringer) {
        guard ringer.ringing != nil else {
            window?.isHidden = true
            window = nil
            return
        }
        guard window == nil, let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first else { return }
        let w = UIWindow(windowScene: scene)
        w.windowLevel = .alert + 1
        w.rootViewController = UIHostingController(rootView: RingScreen().environmentObject(ringer).tint(Color("AccentColor")))
        w.isHidden = false
        window = w
    }
}
