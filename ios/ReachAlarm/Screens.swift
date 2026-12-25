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
                .buttonStyle(.bordered)
                Button { ringer.stop() } label: {
                    Text("Stop").font(.title.bold()).frame(maxWidth: .infinity, minHeight: 76)
                }
                .buttonStyle(.borderedProminent).foregroundStyle(Color(.systemBackground)).accessibilityIdentifier("stop")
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
    var saved: () -> Void = {}
    @State private var problem: String?

    private var when: Date { alarm.from ?? Date().addingTimeInterval(3600) }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("What to remind you", text: $alarm.text).accessibilityIdentifier("what")
                } footer: {
                    Text(alarm.kind == .arrive ? "When you arrive at \(alarm.place)"
                         : alarm.kind == .leave ? "When you leave \(alarm.place)" : alarm.place)
                }
                Section {
                    if alarm.kind != .time {
                        Toggle("Only on one day", isOn: .init(get: { alarm.date != nil }, set: {
                            alarm.set(day: $0 ? Date() : nil)
                            if $0 { alarm.repeats = false }
                        }))
                    }
                    if alarm.date != nil {
                        DatePicker("Day", selection: .init(get: { when }, set: { alarm.set(day: $0) }), displayedComponents: .date)
                        if alarm.kind == .time || alarm.time != nil {
                            DatePicker(alarm.kind == .time ? "Time" : "From", selection: .init(get: { when }, set: { alarm.set(clock: $0) }),
                                       displayedComponents: .hourAndMinute)
                        } else {
                            Button("Only after a time") { alarm.set(clock: Date()) }
                        }
                    }
                    if alarm.kind == .time || alarm.date == nil {
                        Toggle(alarm.kind == .time ? "Repeat every day" : "Every time", isOn: $alarm.repeats)
                    }
                } header: { Text("When") } footer: {
                    if alarm.date != nil && alarm.timeZone.secondsFromGMT() != TimeZone.current.secondsFromGMT() {
                        Text("Clock time in \(Words.name(alarm.timeZone))")
                    }
                }
                .environment(\.timeZone, alarm.timeZone)
                SoundPicker(sound: $alarm.sound, vibration: $alarm.vibration)
                if let problem { Text(problem).foregroundStyle(.red) }
            }
            .navigationTitle("Reminder").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("Save", action: save).accessibilityIdentifier("save") }
            }
        }
        .onAppear {
            guard alarm.kind == .time, alarm.date == nil else { return }
            let soon = Date().addingTimeInterval(3600)
            alarm.set(day: soon)
            alarm.set(clock: soon)
        }
    }


    private func save() {
        alarm.text = alarm.text.trimmingCharacters(in: .whitespaces)
        alarm.on = true
        alarm.lastRang = nil
        guard !alarm.text.isEmpty else { problem = "Type what to remind you."; return }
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
        store.remember(SavedPlace(name: alarm.place, lat: alarm.lat, lng: alarm.lng))
        saved()
        dismiss()
    }
}

struct AlarmList: View {
    @EnvironmentObject var store: Store
    @EnvironmentObject var tracker: Tracker
    @Environment(\.dismiss) private var dismiss
    @AppStorage("language") private var language = ""
    let edit: (Alarm) -> Void
    let begin: (Alarm) -> Void

    var body: some View {
        NavigationStack {
            List {
                if store.alarms.isEmpty {
                    Text("No alarms yet. Choose a place on the map, or tap the microphone and say “Wake me up 10 minutes before Majestic” or “Remind me to buy milk when I reach Indiranagar”.")
                        .foregroundStyle(.secondary)
                }
                ForEach(store.alarms) { a in
                    HStack {
                        Button { dismiss(); edit(a) } label: {
                            VStack(alignment: .leading) {
                                Text(a.title).lineLimit(1)
                                Text(Words.summary(a)).font(.subheadline).foregroundStyle(.secondary)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading).contentShape(Rectangle())
                        }
                        .foregroundStyle(.primary)
                        if a.kind == .travel {
                            let running = tracker.journey?.id == a.id
                            Button(running ? "Stop" : "Start") {
                                dismiss()
                                running ? tracker.stopJourney() : begin(a)
                            }
                            .buttonStyle(.bordered)
                        } else {
                            Toggle(a.title, isOn: .init(get: { a.on }, set: { turn(a, $0) })).labelsHidden()
                        }
                    }
                    .buttonStyle(.borderless)
                }
                .onDelete { rows in
                    for a in rows.map({ store.alarms[$0] }) {
                        if tracker.journey?.id == a.id { tracker.stopJourney() }
                        tracker.disarm(a)
                        store.alarms.removeAll { $0.id == a.id }
                    }
                }
                Section("Settings") {
                    Picker("Voice language", selection: $language) {
                        ForEach(Speech.languages, id: \.0) { Text($0.1).tag($0.0) }
                    }
                }
                AdSlot()
            }
            .navigationTitle("My alarms").navigationBarTitleDisplayMode(.inline)
            .toolbar { Button("Done") { dismiss() } }
        }
    }

    private func turn(_ a: Alarm, _ on: Bool) {
        var a = a
        a.on = on
        if on && a.isOver { // needs a new day first
            dismiss()
            edit(a)
            return
        }
        store.put(a)
        tracker.arm(a)
    }
}
