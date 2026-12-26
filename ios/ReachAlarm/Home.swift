import SwiftUI

/// Black on yellow, like the name boards at Indian railway stations.
enum Look {
    static let board = Color(red: 1, green: 0.776, blue: 0.161)
    static let ink = Color(red: 0.102, green: 0.106, blue: 0.114)
}

/// The one main action of a page.
struct MainButton: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.font(.headline).foregroundStyle(Look.ink).frame(maxWidth: .infinity, minHeight: 56)
            .background(Look.board, in: RoundedRectangle(cornerRadius: 16)).opacity(configuration.isPressed ? 0.7 : 1)
    }
}

/// First page: what rings next, then every alarm, grouped by when or where it rings.
struct HomeScreen: View {
    private enum Filter: String, CaseIterable {
        case all = "All", repeating = "Repeating", places = "Places", trips = "Trips"

        func takes(_ a: Alarm) -> Bool {
            switch self {
            case .all: return true
            case .repeating: return a.repeats
            case .places: return a.kind == .arrive || a.kind == .leave
            case .trips: return a.kind == .travel
            }
        }
    }

    private struct Form: Identifiable {
        let id = UUID()
        var alarm: Alarm
        var find = ""
    }

    private struct Trip: Identifiable {
        let id = UUID()
        var alarm: Alarm?
        var heard: Voice?
    }

    @EnvironmentObject var store: Store
    @EnvironmentObject var tracker: Tracker
    @StateObject private var speech = Speech()
    @AppStorage("sound") private var sound = Sounds.standard
    @AppStorage("vibration") private var vibration = Vibration.strong
    @State private var filter = Filter.all
    @State private var form: Form?
    @State private var trip: Trip?
    @State private var choosing = false
    @State private var chosen: Alarm.Kind?
    @State private var settings = false
    @State private var handed: String? // a sentence typed on the map that belongs here
    @State private var deleting: Alarm?
    @State private var note: String?

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Text("Reach Alarm").font(.title.bold()).accessibilityAddTraits(.isHeader)
                Spacer()
                Button { settings = true } label: { Image(systemName: "slider.horizontal.3").font(.title3).frame(width: 44, height: 44) }
                    .foregroundStyle(.primary).accessibilityLabel("Settings")
            }
            .padding(.leading, 20).padding(.trailing, 8).padding(.vertical, 6)
            TimelineView(.everyMinute) { _ in list } // "in 5 min" must not go stale
            AdSlot()
            bar
        }
        .background(Color(.systemGroupedBackground))
        .sheet(isPresented: $choosing, onDismiss: {
            guard let k = chosen else { return }
            chosen = nil
            if k == .travel { trip = Trip() } else { form = Form(alarm: blank(k)) }
        }) {
            NewSheet { chosen = $0; choosing = false }
        }
        .sheet(item: $form) { f in ReminderForm(alarm: f.alarm, find: f.find) }
        .sheet(isPresented: $settings) { SettingsScreen() }
        .fullScreenCover(item: $trip, onDismiss: {
            if let h = handed { handed = nil; understand(h) }
        }) { t in
            MapScreen(trip: t.alarm, heard: t.heard) { said in
                handed = said
                trip = nil
            }
        }
        .alert(note ?? "", isPresented: .init(get: { note != nil }, set: { if !$0 { note = nil } })) { Button("OK") {} }
        .alert("Delete “\(deleting?.title ?? "")”?", isPresented: .init(get: { deleting != nil }, set: { if !$0 { deleting = nil } })) {
            Button("Delete", role: .destructive) { if let a = deleting { tracker.delete(a) } }
            Button("Cancel", role: .cancel) {}
        }
        .onChange(of: speech.problem) { _, p in
            if let p { note = p; speech.problem = nil }
        }
    }

    // MARK: List

    private var list: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 8) {
                hero
                if store.alarms.isEmpty {
                    Text("Try saying:\n“Remind me to drink water every day at 8 am”\n“Remind me to buy milk when I reach Indiranagar”\n“Wake me up 10 minutes before Majestic”")
                        .foregroundStyle(.secondary).lineSpacing(4).padding(.top, 16).padding(.horizontal, 4)
                } else {
                    filters
                    let g = groups
                    if g.isEmpty { Text("Nothing here yet.").foregroundStyle(.secondary).padding(.top, 16).padding(.horizontal, 4) }
                    ForEach(g, id: \.0) { name, alarms in
                        Text(name).font(.subheadline).foregroundStyle(.secondary).padding(.top, 12).padding(.leading, 4)
                            .accessibilityAddTraits(.isHeader)
                        ForEach(alarms) { row($0, off: name == "Off", later: name == "Coming up") }
                    }
                }
            }
            .padding(.horizontal, 16).padding(.bottom, 16)
        }
    }

    private var groups: [(String, [Alarm])] {
        let now = Date()
        var today: [(Alarm, Date)] = [], later: [(Alarm, Date)] = [], places: [Alarm] = [], trips: [Alarm] = [], off: [Alarm] = []
        for a in store.alarms where filter.takes(a) {
            if a.kind == .travel { trips.append(a) }
            else if !a.on || a.isOver { off.append(a) }
            else if let next = a.next(after: now) {
                if Calendar.current.isDateInToday(next) { today.append((a, next)) } else { later.append((a, next)) }
            } else { places.append(a) }
        }
        return [("Today", today.sorted { $0.1 < $1.1 }.map(\.0)), ("Coming up", later.sorted { $0.1 < $1.1 }.map(\.0)),
                ("At places", places), ("Trips", trips), ("Off", off)].filter { !$0.1.isEmpty }
    }

    private var filters: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(Filter.allCases, id: \.self) { f in
                    Button("\(f.rawValue) \(store.alarms.filter(f.takes).count)") { filter = f }
                        .font(.subheadline.weight(.medium)).padding(.horizontal, 14).frame(height: 38)
                        .foregroundStyle(filter == f ? Look.ink : .primary)
                        .background(filter == f ? Look.board : Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 10))
                        .accessibilityIdentifier("filter-\(f.rawValue)").accessibilityAddTraits(filter == f ? .isSelected : [])
                }
            }
        }
        .padding(.top, 8)
    }

    /// The yellow board.
    private var hero: some View {
        let h = heroText
        return Button(action: h.act) {
            VStack(alignment: .leading, spacing: 2) {
                Text(h.label).font(.subheadline).opacity(0.75)
                Text(h.big).font(.system(size: 38, weight: .bold)).monospacedDigit().lineLimit(1).minimumScaleFactor(0.6)
                Text(h.name).multilineTextAlignment(.leading).lineLimit(2)
            }
            .foregroundStyle(Look.ink).padding(18).frame(maxWidth: .infinity, alignment: .leading)
            .background(Look.board, in: RoundedRectangle(cornerRadius: 20))
        }
        .buttonStyle(.plain).accessibilityIdentifier("hero")
    }

    private var heroText: (label: String, big: String, name: String, act: () -> Void) {
        if let j = tracker.journey, let e = tracker.eta {
            return ("Travelling to \(j.place)", e.straight < 0 ? "…" : e.eta < 0 ? Words.distance(e.road) : Words.minutes(e.eta),
                    e.straight < 0 ? "Finding your location…" : tracker.lost ? "No location signal. It will still ring by estimate."
                    : e.eta < 0 ? "Waiting for you to move" : "Rings in about \(Words.minutes(e.ringIn))", { trip = Trip(alarm: j) })
        }
        let now = Date(), on = store.alarms.filter { $0.on && !$0.isOver }
        let timed = on.compactMap { a in a.next(after: now).map { (a, $0) } }
        if let (a, at) = timed.min(by: { $0.1 < $1.1 }) {
            let day = Words.day(at, .current)
            return ("Next alarm, \(Words.until(at))", at.formatted(date: .omitted, time: .shortened),
                    day == "Today" ? a.title : "\(day) · \(a.title)", { form = Form(alarm: a) })
        }
        let places = on.filter { $0.kind == .arrive || $0.kind == .leave }.count
        if places > 0 {
            return ("Nothing set by time", places == 1 ? "1 place" : "\(places) places", "Will ring when you arrive or leave", {})
        }
        return ("Ready when you are", "No alarms yet", "Add one below, or tap the microphone and say it.", { choosing = true })
    }

    private func row(_ a: Alarm, off: Bool, later: Bool) -> some View {
        HStack(spacing: 12) {
            Button { edit(a) } label: {
                HStack(spacing: 14) {
                    Image(systemName: a.kind == .travel ? "tram.fill" : a.kind == .arrive ? "arrow.right.to.line"
                          : a.kind == .leave ? "arrow.right.square" : "alarm")
                        .font(.system(size: 19, weight: .medium)).frame(width: 44, height: 44)
                        .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 12)).accessibilityHidden(true)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(a.title).font(.headline).lineLimit(1).foregroundStyle(off ? .secondary : .primary)
                        Text(line(a, later)).font(.subheadline).foregroundStyle(.secondary).lineLimit(2)
                        if a.repeats {
                            Label(Words.every(a), systemImage: "repeat").font(.subheadline)
                                .foregroundStyle(off ? Color.secondary : Color("AccentColor")).lineLimit(1)
                        }
                    }
                    Spacer(minLength: 0)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            if a.kind == .travel {
                let running = tracker.journey?.id == a.id
                Button(running ? "Stop" : "Start") {
                    if running { tracker.stopJourney() } else { begin(a) }
                }
                .font(.subheadline.bold()).foregroundStyle(Look.ink).padding(.horizontal, 16).frame(height: 40)
                .background(Look.board, in: RoundedRectangle(cornerRadius: 12))
            } else {
                Toggle(a.title, isOn: .init(get: { a.on && !off }, set: { turn(a, $0) })).labelsHidden().tint(Look.board)
            }
            Menu {
                Button(a.kind == .travel ? "Open" : "Edit") { edit(a) }
                Button("Delete", role: .destructive) { deleting = a }
            } label: { Image(systemName: "ellipsis").rotationEffect(.degrees(90)).frame(width: 32, height: 44).contentShape(Rectangle()) }
                .foregroundStyle(.secondary).accessibilityLabel("More for \(a.title)")
        }
        .padding(.leading, 14).padding(.trailing, 6).padding(.vertical, 12)
        .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 16))
    }

    /// "Every day" needs no date; for chosen days it saves counting.
    private func line(_ a: Alarm, _ later: Bool) -> String {
        guard later, a.repeats, a.every != .daily, let next = a.next(after: Date()) else { return Words.whereLine(a) }
        return "\(Words.whereLine(a)) · \(Words.day(next, a.timeZone))"
    }

    // MARK: Bottom bar

    private var bar: some View {
        VStack(alignment: .leading, spacing: 10) {
            if speech.listening {
                Text(speech.heard.isEmpty ? "Listening…" : speech.heard).foregroundStyle(.secondary).padding(.horizontal, 4)
            }
            HStack(spacing: 12) {
                Button { choosing = true } label: { Label("New alarm", systemImage: "plus") }
                    .buttonStyle(MainButton()).accessibilityIdentifier("add")
                Button {
                    if speech.listening { speech.finish() } else { speech.start(understand) }
                } label: {
                    Image(systemName: speech.listening ? "waveform" : "mic.fill").font(.title3).frame(width: 56, height: 56)
                        .symbolEffect(.variableColor, isActive: speech.listening)
                        .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 16))
                }
                .foregroundStyle(.primary).accessibilityLabel("Speak")
            }
        }
        .padding(.horizontal, 16).padding(.vertical, 10)
    }

    // MARK: Actions

    private func blank(_ kind: Alarm.Kind) -> Alarm {
        var a = Alarm()
        a.kind = kind
        a.sound = sound
        a.vibration = vibration
        return a
    }

    private func edit(_ a: Alarm) {
        if a.kind == .travel { trip = Trip(alarm: a) } else { form = Form(alarm: a) }
    }

    private func begin(_ a: Alarm) {
        guard tracker.allowed else {
            if tracker.access == .notDetermined { tracker.askLocation() } else { note = "Allow location for Reach Alarm in Settings first." }
            return
        }
        tracker.askNotifications { ok in
            tracker.start(a)
            if ok { trip = Trip(alarm: a) } else { note = "Allow notifications in Settings, so the alarm can be shown on the lock screen." }
        }
    }

    private func turn(_ a: Alarm, _ on: Bool) {
        var a = a
        a.on = on
        if on && a.isOver { return edit(a) } // needs a new day first
        store.put(a)
        guard tracker.arm(a) else {
            a.on = false
            store.put(a)
            note = "iPhone can watch 20 places at a time. Switch another reminder off first."
            return
        }
    }

    /// Fills in a page from a sentence. Nothing starts until the user taps the button.
    private func understand(_ said: String) {
        let v = Voice.parse(said)
        if v.kind == .travel || v.kind == .search {
            trip = Trip(heard: v)
            return
        }
        var a = blank(v.kind == .leave ? .leave : v.kind == .time ? .time : .arrive)
        a.text = v.text
        a.date = v.date
        a.time = v.time
        a.every = v.every
        a.days = v.days
        if let p = store.places.first(where: { $0.name.caseInsensitiveCompare(v.place) == .orderedSame }) {
            a.place = p.name
            a.lat = p.lat
            a.lng = p.lng
            form = Form(alarm: a)
        } else {
            form = Form(alarm: a, find: v.place)
        }
    }
}

struct NewSheet: View {
    let choose: (Alarm.Kind) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text("What do you need?").font(.title2.bold()).padding(.bottom, 8).accessibilityAddTraits(.isHeader)
            row("alarm", "Ring at a time", "Once, daily, on chosen days or monthly", .time)
            row("mappin.and.ellipse", "Ring at a place", "When you arrive or leave", .arrive)
            row("tram.fill", "Wake me before my stop", "For a bus, train or car journey", .travel)
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 20).padding(.top, 28)
        .presentationDetents([.height(340)]).presentationDragIndicator(.visible)
    }

    private func row(_ icon: String, _ title: String, _ detail: String, _ kind: Alarm.Kind) -> some View {
        Button { choose(kind) } label: {
            HStack(spacing: 16) {
                Image(systemName: icon).font(.title3).frame(width: 48, height: 48)
                    .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 12))
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(.headline)
                    Text(detail).font(.subheadline).foregroundStyle(.secondary)
                }
                Spacer(minLength: 0)
            }
            .frame(minHeight: 72).contentShape(Rectangle())
        }
        .buttonStyle(.plain).accessibilityIdentifier("new-\(kind.rawValue)")
    }
}

struct SettingsScreen: View {
    @Environment(\.dismiss) private var dismiss
    @AppStorage("language") private var language = ""

    var body: some View {
        NavigationStack {
            Form {
                Picker("Voice language", selection: $language) {
                    ForEach(Speech.languages, id: \.0) { Text($0.1).tag($0.0) }
                }
            }
            .navigationTitle("Settings").navigationBarTitleDisplayMode(.inline)
            .toolbar { Button("Done") { dismiss() } }
        }
    }
}
