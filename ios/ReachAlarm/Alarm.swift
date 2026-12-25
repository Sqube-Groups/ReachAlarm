import Foundation

/// One travel alarm or reminder.
struct Alarm: Codable, Identifiable, Equatable {
    enum Kind: String, Codable, CaseIterable { case travel, arrive, leave, time }

    var id = UUID()
    var kind = Kind.travel
    var text = ""
    var place = ""
    var lat = 0.0
    var lng = 0.0
    /// Travel: ring this many minutes, or metres, before. One of them is zero.
    var minutes = 10
    var metres = 0
    var radius = 200
    /// Reminders: only on this day, from this time, as read on a clock at the place.
    var date: String?
    var time: String?
    /// Time zone of the place.
    var zone = TimeZone.current.identifier
    var repeats = false
    var on = true
    var sound = Sounds.standard
    var vibration = Vibration.strong
    var lastRang: Date?

    var title: String { text.isEmpty ? place : text }
    var timeZone: TimeZone { TimeZone(identifier: zone) ?? .current }

    var calendar: Calendar {
        var c = Calendar(identifier: .gregorian)
        c.timeZone = timeZone
        return c
    }

    var parts: DateComponents? {
        guard let date else { return nil }
        let d = date.split(separator: "-").compactMap { Int($0) }
        let t = (time ?? "00:00").split(separator: ":").compactMap { Int($0) }
        guard d.count == 3, t.count == 2 else { return nil }
        return DateComponents(timeZone: timeZone, year: d[0], month: d[1], day: d[2], hour: t[0], minute: t[1])
    }

    /// When a dated reminder starts to count; nil for any time.
    var from: Date? { parts.flatMap { calendar.date(from: $0) } }

    /// End of the chosen day; nil for never.
    var until: Date? { from.flatMap { calendar.date(byAdding: .day, value: 1, to: calendar.startOfDay(for: $0)) } }

    var isOver: Bool {
        if kind == .time { return !repeats && (from ?? .distantPast) <= Date() }
        return (until ?? .distantFuture) <= Date()
    }

    mutating func set(day: Date?) {
        date = day.map {
            let c = calendar.dateComponents([.year, .month, .day], from: $0)
            return String(format: "%04d-%02d-%02d", c.year!, c.month!, c.day!)
        }
        if day == nil { time = nil }
    }

    mutating func set(clock: Date?) {
        time = clock.map {
            let c = calendar.dateComponents([.hour, .minute], from: $0)
            return String(format: "%02d:%02d", c.hour!, c.minute!)
        }
    }
}

struct SavedPlace: Codable, Identifiable, Equatable {
    var id = UUID()
    var name: String
    var lat: Double
    var lng: Double
}

/// Everything the app remembers. It stays on the phone.
final class Store: ObservableObject {
    @Published var alarms: [Alarm] { didSet { save(alarms, "alarms") } }
    @Published var places: [SavedPlace] { didSet { save(places, "places") } }
    @Published var recent: [SavedPlace] { didSet { save(recent, "recent") } }

    private let box: UserDefaults

    init(_ box: UserDefaults = .standard) {
        self.box = box
        alarms = Store.load(box, "alarms")
        places = Store.load(box, "places")
        recent = Store.load(box, "recent")
    }

    func put(_ a: Alarm) {
        if let i = alarms.firstIndex(where: { $0.id == a.id }) { alarms[i] = a } else { alarms.insert(a, at: 0) }
    }

    func remember(_ p: SavedPlace) {
        recent.removeAll { Eta.metres($0.lat, $0.lng, p.lat, p.lng) < 20 }
        recent.insert(p, at: 0)
        if recent.count > 6 { recent.removeLast(recent.count - 6) }
    }

    private static func load<T: Decodable>(_ box: UserDefaults, _ key: String) -> [T] {
        box.data(forKey: key).flatMap { try? JSONDecoder().decode([T].self, from: $0) } ?? []
    }

    private func save<T: Encodable>(_ list: [T], _ key: String) { box.set(try? JSONEncoder().encode(list), forKey: key) }
}
