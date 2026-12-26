import Foundation

/// One travel alarm or reminder.
struct Alarm: Codable, Identifiable, Equatable {
    enum Kind: String, Codable, CaseIterable { case travel, arrive, leave, time }
    /// How often. For places daily means every visit, and monthly isn't offered.
    enum Every: String, Codable, CaseIterable { case once, daily, weekly, monthly }
    static let weekdays = 0b0011111, weekend = 0b1100000, allDays = 0b1111111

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
    var every = Every.once
    /// Weekly: chosen days, bit 0 is Monday.
    var days = 0
    var on = true
    var sound = Sounds.standard
    var vibration = Vibration.strong
    var lastRang: Date?

    var title: String { text.isEmpty ? place : text }
    /// Without a place the phone's own clock counts, wherever it travels.
    var timeZone: TimeZone { place.isEmpty ? .current : TimeZone(identifier: zone) ?? .current }
    var repeats: Bool { every != .once }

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
        if kind == .time { return next(after: Date()) == nil }
        return (until ?? .distantFuture) <= Date()
    }

    var clock: (hour: Int, minute: Int)? {
        let t = (time ?? "").split(separator: ":").compactMap { Int($0) }
        return t.count == 2 ? (t[0], t[1]) : nil
    }

    var monthDay: Int? { date.flatMap { Int($0.suffix(2)) } }

    /// Whether a weekday is chosen; 0 is Monday.
    func has(day i: Int) -> Bool { days & (1 << i) != 0 }

    private func falls(on day: Date) -> Bool {
        let c = calendar
        switch every {
        case .weekly: return has(day: (c.component(.weekday, from: day) + 5) % 7)
        case .monthly:
            guard let want = monthDay, let long = c.range(of: .day, in: .month, for: day)?.count else { return false }
            return c.component(.day, from: day) == min(want, long)
        default: return true
        }
    }

    /// Next ring of a reminder by the clock; nil when it is over.
    func next(after now: Date) -> Date? {
        guard kind == .time, let clock else { return nil }
        if !repeats { return from.flatMap { $0 > now ? $0 : nil } }
        let c = calendar
        var day = c.startOfDay(for: now)
        if let from, from > day { day = c.startOfDay(for: from) }
        for _ in 0..<40 { // a month and a little covers every rule
            if falls(on: day), let at = c.date(bySettingHour: clock.hour, minute: clock.minute, second: 0, of: day), at > now { return at }
            guard let tomorrow = c.date(byAdding: .day, value: 1, to: day) else { return nil }
            day = tomorrow
        }
        return nil
    }

    /// Whether reaching or leaving the place at this moment should ring.
    func counts(at now: Date) -> Bool {
        if let from, now < from { return false }
        if let until, now >= until { return false }
        guard repeats else { return true }
        guard falls(on: now) else { return false }
        guard let clock else { return true }
        let t = calendar.dateComponents([.hour, .minute], from: now)
        return t.hour! * 60 + t.minute! >= clock.hour * 60 + clock.minute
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

extension Alarm {
    private enum Old: String, CodingKey { case repeats }

    /// Every value has a default, so that alarms saved by an older version are never lost.
    init(from decoder: Decoder) throws {
        self.init()
        let c = try decoder.container(keyedBy: CodingKeys.self)
        func read<T: Decodable>(_ key: CodingKeys, _ value: inout T) throws { value = try c.decodeIfPresent(T.self, forKey: key) ?? value }
        try read(.id, &id)
        try read(.kind, &kind)
        try read(.text, &text)
        try read(.place, &place)
        try read(.lat, &lat)
        try read(.lng, &lng)
        try read(.minutes, &minutes)
        try read(.metres, &metres)
        try read(.radius, &radius)
        date = try c.decodeIfPresent(String.self, forKey: .date)
        time = try c.decodeIfPresent(String.self, forKey: .time)
        try read(.zone, &zone)
        try read(.days, &days)
        try read(.on, &on)
        try read(.sound, &sound)
        try read(.vibration, &vibration)
        lastRang = try c.decodeIfPresent(Date.self, forKey: .lastRang)
        // Version 1.0 had a yes/no.
        let old = try decoder.container(keyedBy: Old.self).decodeIfPresent(Bool.self, forKey: .repeats) ?? false
        every = try c.decodeIfPresent(Every.self, forKey: .every) ?? (old ? .daily : .once)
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
