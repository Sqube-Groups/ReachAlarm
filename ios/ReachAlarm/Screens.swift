import SwiftUI
import UniformTypeIdentifiers

/// Full screen while an alarm rings. Never shows ads.
struct RingScreen: View {
    @EnvironmentObject var ringer: Ringer

    var body: some View {
        VStack(spacing: 12) {
            Spacer()
            Image(systemName: "alarm.waves.left.and.right.fill").font(.system(size: 64)).foregroundStyle(Color("AccentColor"))
                .symbolEffect(.pulse).padding(.bottom, 16)
            if let r = ringer.ringing {
                Text(r.alarm.title).font(.system(size: 34, weight: .bold)).multilineTextAlignment(.center)
                Text(r.message).font(.title3).foregroundStyle(.secondary).multilineTextAlignment(.center)
                Spacer()
                Button { ringer.snooze() } label: {
                    Text("Ring again in \(Ringer.snoozeMinutes(r.alarm)) min").frame(maxWidth: .infinity, minHeight: 48)
                }
                .buttonStyle(.bordered).tint(.primary)
                Button { ringer.stop() } label: {
                    Text("Stop").font(.title.bold()).frame(minHeight: 88)
                }
                .buttonStyle(MainButton()).accessibilityIdentifier("stop")
            }
        }
        .padding(24).frame(maxWidth: .infinity, maxHeight: .infinity).background(Color(.systemBackground))
    }
}

struct SoundPicker: View {
    @EnvironmentObject var ringer: Ringer
    @Binding var sound: String
    @Binding var vibration: Vibration
    @State private var adding = false
    @State private var added = Sounds.added
    @State private var failed = false

    var body: some View {
        Section("Sound") {
            Picker("Ringtone", selection: $sound) {
                ForEach(Sounds.bundled + added, id: \.self) { Text(Sounds.name($0)).tag($0) }
                Text("Silent").tag(Sounds.silent)
            }
            Picker("Vibration", selection: $vibration) { ForEach(Vibration.allCases) { Text($0.name).tag($0) } }
            Button("Add a music file") { adding = true }
            Button(ringer.testing ? "Stop test" : "Test") {
                ringer.testing ? ringer.stopTest() : ringer.test(sound, vibration)
            }
        }
        .onDisappear { ringer.stopTest() }
        .fileImporter(isPresented: $adding, allowedContentTypes: [.audio]) { r in
            guard case .success(let url) = r else { return }
            do {
                sound = try Sounds.add(url)
                added = Sounds.added
            } catch { failed = true }
        }
        .alert("That file couldn't be added.", isPresented: $failed) { Button("OK") {} }
    }
}

struct ReminderForm: View {
    @EnvironmentObject var store: Store
    @EnvironmentObject var tracker: Tracker
    @Environment(\.dismiss) private var dismiss
    @AppStorage("sound") private var lastSound = Sounds.standard
    @AppStorage("vibration") private var lastVibration = Vibration.strong
    @State var alarm: Alarm
    /// A place that was spoken and still has to be found on the map.
    var find = ""
    @State private var choosingPlace = false
    @State private var asked = false
    @State private var deleting = false
    @State private var problem: String?

    private var clock: Bool { alarm.kind == .time }
    private var old: Bool { store.alarms.contains { $0.id == alarm.id } }
    /// The set time today, for the picker.
    private var time: Date {
        let c = alarm.clock ?? (9, 0)
        return alarm.calendar.date(bySettingHour: c.hour, minute: c.minute, second: 0, of: Date()) ?? Date()
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("What to remind you", text: $alarm.text).accessibilityIdentifier("what")
                    Picker("When", selection: $alarm.kind) {
                        Text("At a time").tag(Alarm.Kind.time)
                        Text("I arrive").tag(Alarm.Kind.arrive)
                        Text("I leave").tag(Alarm.Kind.leave)
                    }
                    .pickerStyle(.segmented)
                    if !clock {
                        Button { choosingPlace = true } label: {
                            Label(alarm.place.isEmpty ? "Choose the place" : "\(alarm.place) · within \(Words.distance(Double(alarm.radius)))",
                                  systemImage: "mappin.and.ellipse")
                        }
                        .accessibilityIdentifier("place-row")
                    }
                }
                Section {
                    Picker("Repeat", selection: $alarm.every) {
                        Text("Once").tag(Alarm.Every.once)
                        Text(clock ? "Daily" : "Every time").tag(Alarm.Every.daily)
                        Text("Days").tag(Alarm.Every.weekly)
                        if clock { Text("Monthly").tag(Alarm.Every.monthly) }
                    }
                    .pickerStyle(.segmented)
                    if alarm.every == .weekly { weekdays }
                    if clock || alarm.time != nil {
                        DatePicker(clock ? "Time" : "Only after", selection: .init(get: { time }, set: { alarm.set(clock: $0) }),
                                   displayedComponents: .hourAndMinute)
                    }
                    if !clock && (alarm.repeats || alarm.date != nil) {
                        Button(alarm.time == nil ? "Only after a time" : "At any time") { alarm.time = alarm.time == nil ? "09:00" : nil }
                    }
                    if alarm.date != nil {
                        DatePicker(alarm.every == .monthly ? "Day of the month" : "Day", selection: .init(
                            get: { alarm.from ?? Date() }, set: { alarm.set(day: $0) }), displayedComponents: .date)
                    }
                    if !clock && !alarm.repeats {
                        Button(alarm.date == nil ? "Only on one day" : "On any day") { alarm.set(day: alarm.date == nil ? Date() : nil) }
                    }
                } header: { Text("Repeat and time") } footer: {
                    if let next = moved.next(after: Date()) {
                        Text("Next: \(Words.day(next, alarm.timeZone)), \(Words.until(next))")
                    }
                }
                .environment(\.timeZone, alarm.timeZone)
                SoundPicker(sound: $alarm.sound, vibration: $alarm.vibration)
                if clock {
                    Section("Time zone") {
                        Button(alarm.place.isEmpty ? "Phone's time" : "\(alarm.place) · \(Words.name(alarm.timeZone))") { choosingPlace = true }
                        if !alarm.place.isEmpty { Button("Use the phone's time") { alarm.place = "" } }
                    }
                }
                if old { Button("Delete", role: .destructive) { deleting = true } }
            }
            .safeAreaInset(edge: .bottom) {
                VStack(spacing: 8) {
                    if let problem { Text(problem).font(.subheadline).foregroundStyle(.red) }
                    Button("Save reminder", action: save).buttonStyle(MainButton()).accessibilityIdentifier("save")
                }
                .padding(.horizontal, 20).padding(.vertical, 10).background(.bar)
            }
            .navigationTitle(old ? "Edit reminder" : "New reminder").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
            .alert("Delete “\(alarm.title)”?", isPresented: $deleting) {
                Button("Delete", role: .destructive) { tracker.delete(alarm); dismiss() }
                Button("Cancel", role: .cancel) {}
            }
        }
        .fullScreenCover(isPresented: $choosingPlace) {
            MapScreen(picking: alarm, find: asked ? "" : find) { placed in
                alarm.place = placed.place
                alarm.lat = placed.lat
                alarm.lng = placed.lng
                alarm.zone = placed.zone
                alarm.radius = placed.radius
            }
            .onDisappear { asked = true }
        }
        .onChange(of: alarm.kind) { was, now in
            if (was == .time) == (now == .time) { return }
            alarm.date = nil // "today" for a clock, "any day" for a place
            alarm.time = nil
            if now == .time { alarm.place = "" } else if alarm.every == .monthly { alarm.every = .once }
            fill()
        }
        .onChange(of: alarm.every) { _, now in
            if now == .weekly && alarm.days == 0 { alarm.days = Alarm.weekdays }
            if now == .daily || now == .weekly || !clock { alarm.date = nil }
            fill()
        }
        .onAppear {
            fill()
            if !find.isEmpty && !asked { choosingPlace = true }
        }
    }

    private var weekdays: some View {
        HStack(spacing: 6) {
            ForEach(0..<7, id: \.self) { i in
                let on = alarm.days >> i & 1 == 1
                Button(Calendar.current.veryShortWeekdaySymbols[(i + 1) % 7]) { alarm.days ^= 1 << i }
                    .font(.subheadline.bold()).frame(maxWidth: .infinity, minHeight: 42)
                    .foregroundStyle(on ? Look.ink : .primary)
                    .background(on ? Look.board : Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 10))
                    .buttonStyle(.borderless)
                    .accessibilityLabel(Calendar.current.weekdaySymbols[(i + 1) % 7]).accessibilityAddTraits(on ? .isSelected : [])
            }
        }
    }

    /// A clock always needs a time, and a day unless it repeats by itself.
    private func fill() {
        guard clock else { return }
        if alarm.time == nil { alarm.set(clock: Date().addingTimeInterval(3600)) }
        if alarm.date == nil && (alarm.every == .once || alarm.every == .monthly) { alarm.set(day: Date()) }
    }

    /// "Today, 7 am" chosen at 9 am can only mean tomorrow.
    private var moved: Alarm {
        var a = alarm
        if clock && !a.repeats, let from = a.from, from <= Date(), a.calendar.isDateInToday(from) { a.set(day: from.addingTimeInterval(86_400)) }
        return a
    }

    private func save() {
        alarm.text = alarm.text.trimmingCharacters(in: .whitespaces)
        alarm.on = true
        alarm = moved
        alarm.lastRang = nil
        guard !alarm.text.isEmpty else { problem = "Type what to remind you."; return }
        guard clock || !alarm.place.isEmpty else { choosingPlace = true; return }
        guard alarm.every != .weekly || alarm.days != 0 else { problem = "Choose at least one day."; return }
        guard !alarm.isOver else { problem = "That time has already passed."; return }
        tracker.askNotifications { ok in
            guard ok else { problem = "Allow notifications in Settings first."; return }
            if alarm.kind != .time && tracker.access != .authorizedAlways {
                tracker.askAlways()
                problem = "Choose “Always” for location in Settings. Otherwise the reminder may not ring while the app is closed."
                if store.alarms.first(where: { $0.id == alarm.id }) != nil { return finish() }
            }
            finish()
        }
    }

    private func finish() {
        let before = store.alarms
        store.put(alarm)
        guard tracker.arm(alarm) else {
            store.alarms = before
            problem = "iPhone can watch 20 places at a time. Switch another reminder off first."
            return
        }
        lastSound = alarm.sound
        lastVibration = alarm.vibration
        if !alarm.place.isEmpty { store.remember(SavedPlace(name: alarm.place, lat: alarm.lat, lng: alarm.lng)) }
        dismiss()
    }
}

