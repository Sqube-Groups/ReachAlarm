import CoreLocation
import MapKit
import UserNotifications

/// Follows a journey and watches reminder places, also with the screen locked or the app closed.
final class Tracker: NSObject, ObservableObject, CLLocationManagerDelegate, UNUserNotificationCenterDelegate {
    @Published private(set) var journey: Alarm?
    @Published private(set) var eta: Eta?
    @Published private(set) var here: CLLocation?
    @Published private(set) var access = CLAuthorizationStatus.notDetermined
    @Published private(set) var lost = false

    let store: Store
    let ringer: Ringer
    private let manager = CLLocationManager()
    private let center = UNUserNotificationCenter.current()
    private var lastFix = Date.distantPast
    private var roadAsked = Date.distantPast
    private var safetySet = Date.distantPast
    private var watchdog: Timer?
    private static let safety = "safety"
    private static let maxPlaces = 20 // iPhone watches no more than this for one app

    init(store: Store, ringer: Ringer) {
        self.store = store
        self.ringer = ringer
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyBest
        manager.pausesLocationUpdatesAutomatically = false // a red light is not the end of the journey
        center.delegate = self
        access = manager.authorizationStatus
        if let id = UserDefaults.standard.string(forKey: "journey"),
           let a = store.alarms.first(where: { $0.id.uuidString == id }) { start(a) } // iPhone had closed the app
    }

    // MARK: Permission

    func askLocation() { manager.requestWhenInUseAuthorization() }
    func askAlways() { manager.requestAlwaysAuthorization() }
    func askNotifications(_ done: @escaping (Bool) -> Void = { _ in }) {
        center.requestAuthorization(options: [.alert, .sound, .badge]) { ok, _ in DispatchQueue.main.async { done(ok) } }
    }

    var allowed: Bool { access == .authorizedAlways || access == .authorizedWhenInUse }

    func locationManagerDidChangeAuthorization(_ m: CLLocationManager) {
        access = m.authorizationStatus
        if allowed {
            m.startUpdatingLocation()
            armAll()
        }
    }

    // MARK: Journey

    func start(_ a: Alarm) {
        ringer.stop()
        journey = a
        eta = Eta(lat: a.lat, lng: a.lng, leadSeconds: a.metres > 0 ? 0 : Double(a.minutes) * 60, leadMetres: Double(a.metres))
        UserDefaults.standard.set(a.id.uuidString, forKey: "journey")
        lastFix = Date()
        roadAsked = .distantPast
        safetySet = .distantPast
        lost = false
        manager.allowsBackgroundLocationUpdates = true
        manager.showsBackgroundLocationIndicator = true
        manager.startUpdatingLocation()
        watchdog?.invalidate()
        watchdog = Timer.scheduledTimer(withTimeInterval: 15, repeats: true) { [weak self] _ in
            guard let self else { return }
            self.lost = Date().timeIntervalSince(self.lastFix) > 90
        }
    }

    func stopJourney() {
        journey = nil
        eta = nil
        lost = false
        watchdog?.invalidate()
        UserDefaults.standard.removeObject(forKey: "journey")
        manager.allowsBackgroundLocationUpdates = false
        center.removePendingNotificationRequests(withIdentifiers: [Tracker.safety])
    }

    func locationManager(_ m: CLLocationManager, didUpdateLocations list: [CLLocation]) {
        for l in list where l.horizontalAccuracy >= 0 && abs(l.timestamp.timeIntervalSinceNow) < 30 {
            here = l
            guard let a = journey, let e = eta else { continue }
            lastFix = Date()
            lost = false
            let r = e.update(t: l.timestamp.timeIntervalSinceReferenceDate, lat: l.coordinate.latitude,
                             lng: l.coordinate.longitude, accuracy: l.horizontalAccuracy)
            if r != .no {
                let message: String
                switch r {
                case .time: message = "About \(Words.minutes(e.eta)) left, \(Words.distance(e.road)) to go"
                case .passed: message = "You may have passed your stop"
                default: message = "You are \(Words.distance(e.straight)) away"
                }
                stopJourney()
                ringer.ring(a, message)
                return
            }
            setSafety(a, e)
            askRoad(l, e)
        }
        objectWillChange.send() // the numbers inside eta changed
    }

    func locationManager(_ m: CLLocationManager, didFailWithError error: Error) {}

    /// Rings by estimate if the signal is lost or iPhone closes the app. Moved further away with every fix.
    private func setSafety(_ a: Alarm, _ e: Eta) {
        guard e.ringIn >= 0 else { return }
        let at = Date().addingTimeInterval(e.ringIn + 120)
        guard abs(at.timeIntervalSince(safetySet)) > 30 else { return }
        safetySet = at
        let n = Ringer.content(a, "Location signal was lost. You should be close now, please check.")
        center.add(UNNotificationRequest(identifier: Tracker.safety, content: n,
            trigger: UNTimeIntervalNotificationTrigger(timeInterval: e.ringIn + 120, repeats: false)))
    }

    /// Roads bend: every few minutes, ask how long the rest of the road really is.
    private func askRoad(_ l: CLLocation, _ e: Eta) {
        guard Date().timeIntervalSince(roadAsked) > 180, e.straight > 500 else { return }
        roadAsked = Date()
        Tracker.road(from: l.coordinate, to: .init(latitude: e.lat, longitude: e.lng)) { metres, _ in
            e.setRoad(fromLat: l.coordinate.latitude, fromLng: l.coordinate.longitude, metres: metres)
        }
    }

    static func road(from: CLLocationCoordinate2D, to: CLLocationCoordinate2D, _ done: @escaping (Double, Double) -> Void) {
        let r = MKDirections.Request()
        r.source = MKMapItem(placemark: MKPlacemark(coordinate: from))
        r.destination = MKMapItem(placemark: MKPlacemark(coordinate: to))
        r.transportType = .automobile
        MKDirections(request: r).calculateETA { answer, _ in
            if let answer { done(answer.distance, answer.expectedTravelTime) }
        }
    }

    // MARK: Reminders

    /// False when iPhone can't watch another place.
    @discardableResult func arm(_ a: Alarm) -> Bool {
        disarm(a)
        guard a.on, !a.isOver else { return true }
        if a.kind == .time {
            guard let parts = a.parts, a.time != nil else { return false }
            var when = parts
            if a.repeats { when = DateComponents(timeZone: a.timeZone, hour: parts.hour, minute: parts.minute) }
            for i in 0..<3 { // one notification rings for at most half a minute
                when.second = i * 30 % 60
                if i == 2 { when.minute = ((parts.minute ?? 0) + 1) % 60 }
                if i == 2 && parts.minute == 59 { continue }
                center.add(UNNotificationRequest(identifier: "\(a.id)-\(i)", content: Ringer.content(a, a.place),
                    trigger: UNCalendarNotificationTrigger(dateMatching: when, repeats: a.repeats)))
            }
            return true
        }
        guard a.kind != .travel else { return true }
        guard manager.monitoredRegions.count < Tracker.maxPlaces else { return false }
        let radius = min(Double(a.radius), manager.maximumRegionMonitoringDistance)
        let r = CLCircularRegion(center: .init(latitude: a.lat, longitude: a.lng), radius: radius, identifier: a.id.uuidString)
        r.notifyOnEntry = true
        r.notifyOnExit = true
        manager.startMonitoring(for: r)
        return true
    }

    func disarm(_ a: Alarm) {
        center.removePendingNotificationRequests(withIdentifiers:
            (0..<3).flatMap { ["\(a.id)-\($0)", "snooze-\(a.id)-\($0)"] } + ["later-\(a.id)"])
        for r in manager.monitoredRegions where r.identifier == a.id.uuidString { manager.stopMonitoring(for: r) }
    }

    private func armAll() {
        for a in store.alarms where a.kind != .travel && a.on {
            if !manager.monitoredRegions.contains(where: { $0.identifier == a.id.uuidString }) { arm(a) }
        }
    }

    func locationManager(_ m: CLLocationManager, didEnterRegion region: CLRegion) { crossed(region, entered: true) }
    func locationManager(_ m: CLLocationManager, didExitRegion region: CLRegion) { crossed(region, entered: false) }

    private func crossed(_ region: CLRegion, entered: Bool) {
        guard var a = store.alarms.first(where: { $0.id.uuidString == region.identifier }), a.on else {
            manager.stopMonitoring(for: region)
            return
        }
        let later = "later-\(a.id)"
        if !entered { center.removePendingNotificationRequests(withIdentifiers: [later]) }
        guard a.kind == (entered ? .arrive : .leave), !a.isOver else { return }
        let message = entered ? "You are at \(a.place)" : "You left \(a.place)"
        if let from = a.from, from > Date() {
            // Here before its time: ring when the time comes, unless you leave again first.
            if entered, let parts = a.parts {
                center.add(UNNotificationRequest(identifier: later, content: Ringer.content(a, message),
                    trigger: UNCalendarNotificationTrigger(dateMatching: parts, repeats: false)))
            }
            return
        }
        if let last = a.lastRang, Date().timeIntervalSince(last) < 600 { return } // walking along the edge
        a.lastRang = Date()
        if !a.repeats {
            a.on = false
            manager.stopMonitoring(for: region)
        }
        store.put(a)
        ringer.ring(a, message)
    }

    // MARK: Notifications while the app is open, and taps on them

    func userNotificationCenter(_ c: UNUserNotificationCenter, willPresent n: UNNotification) async
        -> UNNotificationPresentationOptions {
        await MainActor.run { () -> UNNotificationPresentationOptions in
            if self.ringer.ringing != nil { return [] } // already ringing on screen
            self.answer(n)
            return []
        }
    }

    func userNotificationCenter(_ c: UNUserNotificationCenter, didReceive r: UNNotificationResponse) async {
        await MainActor.run {
            if self.ringer.ringing == nil { self.finish(r.notification) }
        }
    }

    private func alarm(of n: UNNotification) -> Alarm? {
        let id = n.request.content.userInfo["alarm"] as? String
        return store.alarms.first { $0.id.uuidString == id }
    }

    private func answer(_ n: UNNotification) {
        guard let a = alarm(of: n) else { return }
        if n.request.identifier == Tracker.safety && !lost { return } // the signal is fine; the journey is in charge
        finish(n)
        ringer.ring(a, n.request.content.body)
    }

    private func finish(_ n: UNNotification) {
        guard var a = alarm(of: n) else { return }
        if a.kind == .travel {
            if journey?.id == a.id && n.request.identifier == Tracker.safety { stopJourney() }
            return
        }
        a.lastRang = Date()
        if !a.repeats {
            a.on = false
            disarm(a)
        }
        store.put(a)
    }
}

enum Words {
    static func distance(_ m: Double) -> String {
        if m < 950 { return "\(max(10, Int((m / 10).rounded()) * 10)) m" }
        return m < 9950 ? String(format: "%.1f km", m / 1000) : "\(Int((m / 1000).rounded())) km"
    }

    static func minutes(_ s: Double) -> String {
        let m = max(1, Int((s / 60).rounded()))
        return m < 60 ? "\(m) min" : "\(m / 60) h \(m % 60) min"
    }

    static func lead(_ a: Alarm) -> String { "\(a.metres > 0 ? distance(Double(a.metres)) : minutes(Double(a.minutes) * 60)) before" }

    /// Clock time at the destination, with the zone named when it isn't the phone's own.
    static func clock(_ d: Date, _ zone: TimeZone) -> String {
        var f = Date.FormatStyle(date: .omitted, time: .shortened)
        f.timeZone = zone
        let t = d.formatted(f)
        return zone.secondsFromGMT(for: d) == TimeZone.current.secondsFromGMT(for: d) ? t : "\(t) (\(name(zone)))"
    }

    static func name(_ z: TimeZone) -> String {
        "\(z.identifier.split(separator: "/").last.map { $0.replacingOccurrences(of: "_", with: " ") } ?? z.identifier) time"
    }

    static func summary(_ a: Alarm) -> String {
        if a.kind == .travel { return lead(a) }
        var parts: [String] = []
        if a.kind == .arrive { parts.append("Arrive at \(a.place)") }
        if a.kind == .leave { parts.append("Leave \(a.place)") }
        if let from = a.from {
            var f = Date.FormatStyle(date: .abbreviated, time: .omitted)
            f.timeZone = a.timeZone
            let day = a.kind == .time && a.repeats ? "Every day" : from.formatted(f)
            parts.append(a.time == nil ? day : "\(day), \(a.kind == .time ? "" : "from ")\(clock(from, a.timeZone))")
        }
        if a.repeats && a.kind != .time { parts.append("Every time") }
        return parts.joined(separator: " · ")
    }
}
