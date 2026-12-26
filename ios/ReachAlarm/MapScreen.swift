import MapKit
import SwiftUI

/// Map under a pin: plan and follow a journey, or choose the place of a reminder.
struct MapScreen: View {
    static let minutes = [1, 2, 3, 5, 7, 10, 12, 15, 20, 25, 30, 35, 40, 45, 60, 75, 90, 120]
    static let metres = [300, 500, 750, 1000, 1500, 2000, 2500, 3000, 4000, 5000, 6000, 8000, 10000, 15000, 20000,
                         30000, 40000, 50000]
    static let radii = [100, 150, 200, 250, 300, 400, 500, 750, 1000, 1500, 2000, 3000, 4000, 5000, 7500, 10000,
                        15000, 20000]

    /// The reminder that needs a place; nil for a journey.
    var picking: Alarm?
    /// A saved journey to open.
    var trip: Alarm?
    var heard: Voice?
    var find = ""
    var placed: (Alarm) -> Void = { _ in }
    /// Takes sentences that aren't about a journey.
    var handOver: (String) -> Void = { _ in }

    init(trip: Alarm?, heard: Voice?, handOver: @escaping (String) -> Void) {
        self.trip = trip
        self.heard = heard
        self.handOver = handOver
    }

    init(picking: Alarm, find: String, placed: @escaping (Alarm) -> Void) {
        self.picking = picking
        self.find = find
        self.placed = placed
        _radius = State(initialValue: picking.radius)
    }

    @Environment(\.dismiss) private var dismiss
    @EnvironmentObject var store: Store
    @EnvironmentObject var tracker: Tracker
    @StateObject private var speech = Speech()
    @StateObject private var finder = Finder()

    @State private var camera = MapCameraPosition.region(.init(center: .init(latitude: 12.9763, longitude: 77.5929),
                                                               latitudinalMeters: 6000, longitudinalMeters: 6000))
    @State private var point = CLLocationCoordinate2D(latitude: 12.9763, longitude: 77.5929)
    @State private var known: SavedPlace?
    @State private var moving = false
    @State private var opened = false
    @AppStorage("byDistance") private var byDistance = false
    @AppStorage("minutes") private var minutes = 10
    @AppStorage("metres") private var metres = 2000
    @AppStorage("sound") private var sound = Sounds.standard
    @AppStorage("vibration") private var vibration = Vibration.strong
    @AppStorage("satellite") private var satellite = false
    @State private var radius = 200
    @State private var query = ""
    @FocusState private var searching: Bool
    @State private var showSound = false
    @State private var naming = false
    @State private var newName = ""
    @State private var note: String?
    @State private var centred = false

    private var remind: Bool { picking != nil }
    private var kind: Alarm.Kind { picking?.kind ?? .travel }
    private var following: Bool { tracker.journey != nil && !remind }
    private var name: String { known?.name ?? finder.name ?? "Selected point" }
    private var saved: SavedPlace? { store.places.first { Eta.metres($0.lat, $0.lng, point.latitude, point.longitude) < 12 } }

    var body: some View {
        VStack(spacing: 0) {
            map
            panel
        }
        .overlay(alignment: .top) { searchBar }
        .ignoresSafeArea(.keyboard)
        .background(Color(.systemBackground))
        .sheet(isPresented: $showSound) {
            NavigationStack {
                Form { SoundPicker(sound: $sound, vibration: $vibration) }
                    .navigationTitle("Sound and vibration").navigationBarTitleDisplayMode(.inline)
                    .toolbar { Button("Done") { showSound = false } }
            }
        }
        .alert("Save place", isPresented: $naming) {
            TextField("Name", text: $newName)
            Button("Save") {
                store.places.append(SavedPlace(name: newName.isEmpty ? name : newName, lat: point.latitude, lng: point.longitude))
                known = store.places.last
            }
            Button("Cancel", role: .cancel) {}
        }
        .alert(note ?? "", isPresented: .init(get: { note != nil }, set: { if !$0 { note = nil } })) { Button("OK") {} }
        .onChange(of: speech.problem) { _, p in
            if let p { note = p; speech.problem = nil }
        }
        .onChange(of: tracker.here) { old, l in
            guard let l else { return }
            if !centred && !following { centred = true; go(l.coordinate, nil) }
            if old == nil { look() }
        }
        .onChange(of: tracker.journey) { _, j in if j != nil { showJourney() } }
        .onAppear {
            if tracker.access == .notDetermined { tracker.askLocation() }
            open()
            look()
        }
    }

    private func open() {
        guard !opened else { return }
        opened = true
        if following {
            centred = true
            showJourney()
        } else if let a = picking ?? trip, !a.place.isEmpty {
            centred = true
            if a.kind == .travel { lead(a) }
            choose(SavedPlace(name: a.place, lat: a.lat, lng: a.lng))
        } else if let heard {
            centred = true
            take(heard)
        } else if !find.isEmpty {
            centred = true
            locate(find)
        } else if let h = tracker.here {
            centred = true
            go(h.coordinate, nil)
        }
    }

    // MARK: Map

    private var map: some View {
        ZStack {
            Map(position: $camera, interactionModes: [.pan, .zoom]) {
                UserAnnotation()
                if let j = tracker.journey, following {
                    Marker(j.place, coordinate: .init(latitude: j.lat, longitude: j.lng)).tint(Look.ink)
                }
                if area > 0 {
                    MapCircle(center: following ? .init(latitude: tracker.journey!.lat, longitude: tracker.journey!.lng) : point,
                              radius: Double(area))
                        .foregroundStyle(Look.board.opacity(0.28)).stroke(Color("AccentColor"), lineWidth: 2)
                }
            }
            .tint(.blue) // the dot that shows where you are
            .mapStyle(satellite ? .hybrid : .standard)
            .mapControls { MapCompass() }
            .onMapCameraChange(frequency: .continuous) { c in
                guard !following else { return }
                point = c.region.center
                if let k = known, Eta.metres(k.lat, k.lng, point.latitude, point.longitude) > max(15, c.region.span.latitudeDelta * 1500) {
                    known = nil
                }
                moving = true
            }
            .onMapCameraChange(frequency: .onEnd) { _ in
                moving = false
                if !following { look() }
            }
            if !following {
                Image(systemName: "mappin").font(.system(size: 44, weight: .bold)).foregroundStyle(Color("AccentColor"))
                    .shadow(radius: 2, y: 1)
                    .offset(y: moving ? -32 : -22).animation(.spring(duration: 0.25), value: moving)
                    .allowsHitTesting(false).accessibilityHidden(true)
            }
        }
        .overlay(alignment: .bottomTrailing) {
            VStack(spacing: 10) {
                round(satellite ? "map" : "globe.asia.australia", "Map type") { satellite.toggle() }
                round("location", "Go to my location") {
                    if following { showJourney() } else if let h = tracker.here { go(h.coordinate, nil) } else { askAccess() }
                }
            }
            .padding(12)
        }
    }

    private var area: Int {
        if following { return tracker.journey?.metres ?? 0 }
        return remind ? (kind == .time ? 0 : radius) : byDistance ? metres : 0
    }

    private func round(_ icon: String, _ label: String, _ act: @escaping () -> Void) -> some View {
        Button(action: act) {
            Image(systemName: icon).font(.system(size: 20, weight: .medium)).frame(width: 50, height: 50)
                .background(.regularMaterial, in: Circle()).shadow(radius: 2, y: 1)
        }
        .foregroundStyle(.primary).accessibilityLabel(label)
    }

    private func go(_ c: CLLocationCoordinate2D, _ place: SavedPlace?) {
        known = place
        point = c
        withAnimation(.easeInOut(duration: 0.6)) {
            camera = .region(.init(center: c, latitudinalMeters: 3000, longitudinalMeters: 3000))
        }
        look()
    }

    private func showJourney() {
        guard let j = tracker.journey else { return }
        guard let h = tracker.here else { return go(.init(latitude: j.lat, longitude: j.lng), nil) }
        let a = h.coordinate, b = CLLocationCoordinate2D(latitude: j.lat, longitude: j.lng)
        withAnimation {
            let tall = max(0.01, abs(a.latitude - b.latitude) * 2)
            // A little north of the middle, so that neither end hides under the search bar.
            camera = .region(.init(center: .init(latitude: (a.latitude + b.latitude) / 2 + tall * 0.1,
                                                 longitude: (a.longitude + b.longitude) / 2),
                                   span: .init(latitudeDelta: tall,
                                               longitudeDelta: max(0.01, abs(a.longitude - b.longitude) * 1.8))))
        }
    }

    private func look() { finder.look(point, from: tracker.here?.coordinate) }

    // MARK: Search and voice

    private var searchBar: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack {
                Button { dismiss() } label: { Image(systemName: "chevron.left").fontWeight(.semibold).frame(width: 32, height: 44) }
                    .accessibilityLabel("Back").accessibilityIdentifier("back")
                TextField(speech.listening ? "Listening…" : "Search a place", text: $query)
                    .focused($searching).submitLabel(.search).autocorrectionDisabled().accessibilityIdentifier("search")
                    .onSubmit { understand(query) }
                    .onChange(of: query) { _, q in finder.search(q, near: tracker.here?.coordinate ?? point) }
                if !query.isEmpty || searching {
                    Button { closeSearch() } label: { Image(systemName: "xmark").frame(width: 40, height: 44) }
                        .accessibilityLabel("Clear search")
                } else {
                    Button {
                        if speech.listening { speech.finish() } else { speech.start(understand) }
                    } label: {
                        Image(systemName: speech.listening ? "waveform" : "mic.fill").frame(width: 40, height: 44)
                            .symbolEffect(.variableColor, isActive: speech.listening)
                    }
                    .accessibilityLabel("Speak")
                }
            }
            .padding(.horizontal, 14).frame(height: 52)
            if speech.listening {
                Text(speech.heard.isEmpty ? "Try “Wake me up 10 minutes before Majestic”" : speech.heard)
                    .font(.subheadline).foregroundStyle(.secondary).padding([.horizontal, .bottom], 16)
            }
            if searching && query.isEmpty { mine }
            if !query.isEmpty {
                ForEach(finder.results) { r in
                    row("mappin.circle", r.place.name, r.detail) { closeSearch(); choose(r.place) }
                }
                if finder.nothing { Text("No places found").foregroundStyle(.secondary).padding(16) }
            }
        }
        .foregroundStyle(.primary)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16)).shadow(radius: 3, y: 1)
        .padding(.horizontal, 12).padding(.top, 6)
    }

    @ViewBuilder private var mine: some View {
        ForEach(store.places) { p in
            row("star.fill", p.name, "", delete: { store.places.removeAll { $0.id == p.id } }) { closeSearch(); choose(p) }
        }
        ForEach(store.recent) { p in
            row("clock", p.name, "", delete: { store.recent.removeAll { $0.id == p.id } }) { closeSearch(); choose(p) }
        }
    }

    private func row(_ icon: String, _ title: String, _ detail: String, delete: (() -> Void)? = nil,
                     _ act: @escaping () -> Void) -> some View {
        HStack {
            Button(action: act) {
                HStack(spacing: 12) {
                    Image(systemName: icon).foregroundStyle(.secondary).frame(width: 24)
                    VStack(alignment: .leading) {
                        Text(title).lineLimit(1)
                        if !detail.isEmpty { Text(detail).font(.footnote).foregroundStyle(.secondary).lineLimit(1) }
                    }
                    Spacer(minLength: 0)
                }
                .contentShape(Rectangle())
            }
            .accessibilityIdentifier("result")
            if let delete {
                Button(action: delete) { Image(systemName: "xmark").font(.footnote).frame(width: 44, height: 44) }
                    .foregroundStyle(.secondary).accessibilityLabel("Remove \(title)")
            }
        }
        .padding(.horizontal, 14).frame(minHeight: 50)
    }

    private func closeSearch() {
        query = ""
        searching = false
    }

    private func choose(_ p: SavedPlace) { go(.init(latitude: p.lat, longitude: p.lng), p) }

    /// Fills in the screen from a sentence. Nothing starts until the user taps the button.
    private func understand(_ said: String) {
        let v = Voice.parse(said)
        if v.kind == .search {
            query = v.place
            return
        }
        closeSearch()
        if remind { return v.place.isEmpty ? () : locate(v.place) }
        guard v.kind == .travel else { return handOver(said) }
        take(v)
    }

    /// Sets the page from a spoken journey.
    private func take(_ v: Voice) {
        if v.kind == .travel {
            if v.minutes > 0 { minutes = nearest(Self.minutes, v.minutes); byDistance = false }
            if v.metres > 0 { metres = nearest(Self.metres, v.metres); byDistance = true }
        }
        if v.place.isEmpty { note = "Choose the place on the map." } else { locate(v.place) }
    }

    private func locate(_ place: String) {
        if let p = store.places.first(where: { $0.name.caseInsensitiveCompare(place) == .orderedSame }) { return choose(p) }
        finder.best(place, near: tracker.here?.coordinate ?? point) { p in
            if let p { choose(p) } else { note = "Couldn't find “\(place)”. Choose the place on the map." }
        }
    }

    private func nearest(_ list: [Int], _ value: Int) -> Int { list.min { abs($0 - value) < abs($1 - value) } ?? value }

    // MARK: Panel

    private var panel: some View {
        VStack(alignment: .leading, spacing: 10) {
            if tracker.access == .denied || tracker.access == .restricted {
                Button("Location is off. Tap to allow it in Settings.") { openSettings() }.font(.subheadline)
            }
            if following { live } else { plan }
        }
        .padding(16)
        .background(Color(.systemBackground))
    }

    @ViewBuilder private var live: some View {
        if let j = tracker.journey, let e = tracker.eta {
            VStack(alignment: .leading, spacing: 2) {
                Text("Travelling to \(j.place)").foregroundStyle(.secondary).lineLimit(1)
                Text(e.straight < 0 ? "…" : e.eta < 0 ? Words.distance(e.road) : Words.minutes(e.eta))
                    .font(.system(size: 36, weight: .bold)).monospacedDigit().accessibilityIdentifier("left")
                Text(tracker.lost ? "No location signal. It will still ring by estimate."
                     : e.straight < 0 ? "Finding your location…" : e.eta < 0 ? "Waiting for you to move"
                     : "\(Words.distance(e.road)) to go · \(Int((e.speed * 3.6).rounded())) km/h average · arrive about "
                       + Words.clock(Date().addingTimeInterval(e.eta), j.timeZone))
                    .font(.subheadline)
                Text(e.ringIn < 0 ? "Rings \(Words.lead(j))" : "Rings in about \(Words.minutes(e.ringIn))")
                    .font(.subheadline.bold()).foregroundStyle(Color("AccentColor"))
            }
            Button { tracker.stopJourney(); dismiss() } label: { Text("Stop this alarm").font(.headline).frame(maxWidth: .infinity, minHeight: 40) }
                .buttonStyle(.bordered).tint(.red).accessibilityIdentifier("primary")
        }
    }


    @ViewBuilder private var plan: some View {
        HStack {
            VStack(alignment: .leading) {
                Text(name).font(.title3.bold()).lineLimit(1).accessibilityIdentifier("place")
                Text(finder.address).font(.footnote).foregroundStyle(.secondary).lineLimit(1)
            }
            Spacer()
            Button {
                if let s = saved { store.places.removeAll { $0.id == s.id } } else { newName = name; naming = true }
            } label: { Image(systemName: saved == nil ? "star" : "star.fill").font(.title3).frame(width: 44, height: 44) }
                .accessibilityLabel(saved == nil ? "Save place" : "Remove saved place")
        }
        if remind {
            if kind != .time { steps("Within \(Words.distance(Double(radius)))", Self.radii, $radius) }
        } else {
            HStack {
                Picker("Ring", selection: $byDistance) {
                    Text("By time").tag(false)
                    Text("By distance").tag(true)
                }
                .pickerStyle(.segmented)
                Button { showSound = true } label: { Image(systemName: "speaker.wave.2").frame(width: 44, height: 36) }
                    .accessibilityLabel("Sound")
            }
            if byDistance { steps("\(Words.distance(Double(metres))) before", Self.metres, $metres) }
            else { steps("\(Words.minutes(Double(minutes) * 60)) before", Self.minutes, $minutes) }
        }
        Text(info).font(.footnote).foregroundStyle(tooClose && !remind ? .red : .secondary)
        Button(remind ? "Use this place" : "Start travel alarm") { remind ? usePlace() : startTravel() }
            .buttonStyle(MainButton()).accessibilityIdentifier("primary")
    }

    private func steps(_ label: String, _ list: [Int], _ value: Binding<Int>) -> some View {
        HStack {
            Text(label).font(.subheadline.bold()).monospacedDigit().frame(width: 120, alignment: .leading)
            Slider(value: .init(get: { Double(list.firstIndex(of: value.wrappedValue) ?? 0) },
                                set: { value.wrappedValue = list[Int($0.rounded())] }), in: 0...Double(list.count - 1), step: 1)
                .accessibilityLabel(label)
        }
    }

    private var straight: Double? {
        tracker.here.map { Eta.metres($0.coordinate.latitude, $0.coordinate.longitude, point.latitude, point.longitude) }
    }
    private var tooClose: Bool { (straight ?? .infinity) <= (byDistance ? Double(metres) : Eta.hereMetres) }

    private var info: String {
        if remind {
            switch kind {
            case .arrive: return "Rings when you come within \(Words.distance(Double(radius))) of this place"
            case .leave: return "Rings when you go more than \(Words.distance(Double(radius))) from this place"
            default: return "Rings by the clock at this place: \(Words.name(finder.zone))"
            }
        }
        guard let s = straight else { return " " }
        if tooClose { return "You are already within \(Words.distance(byDistance ? Double(metres) : Eta.hereMetres)) of this place." }
        guard let r = finder.road else { return "\(Words.distance(s)) away in a straight line" }
        let base = "\(Words.distance(r.metres)) away · about \(Words.minutes(r.seconds)) by road"
        return !byDistance && r.seconds < Double(minutes) * 60 ? base + ". It will ring soon after you start." : base
    }

    // MARK: Actions

    private func openSettings() {
        if let u = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(u) }
    }

    private func askAccess() { tracker.access == .notDetermined ? tracker.askLocation() : openSettings() }

    private func blank() -> Alarm {
        var a = Alarm()
        a.sound = sound
        a.vibration = vibration
        return a
    }

    private func place(_ a: Alarm) -> Alarm {
        var a = a
        a.place = name
        a.lat = point.latitude
        a.lng = point.longitude
        a.zone = finder.zone.identifier
        return a
    }

    private func startTravel() {
        guard tracker.allowed else { return askAccess() }
        guard !tooClose else {
            note = "You are already close to this place."
            return
        }
        var a = place(blank())
        a.minutes = byDistance ? 0 : minutes
        a.metres = byDistance ? metres : 0
        if let old = store.alarms.first(where: { $0.kind == .travel && Eta.metres($0.lat, $0.lng, a.lat, a.lng) < 50 }) { a.id = old.id }
        store.put(a)
        store.remember(SavedPlace(name: a.place, lat: a.lat, lng: a.lng))
        begin(a)
    }

    private func begin(_ a: Alarm) {
        tracker.askNotifications { ok in
            tracker.start(a)
            if !ok { note = "Allow notifications in Settings, so the alarm can be shown on the lock screen." }
        }
    }

    private func usePlace() {
        var a = place(picking ?? blank())
        a.radius = radius
        placed(a)
        dismiss()
    }

    private func lead(_ a: Alarm) {
        byDistance = a.metres > 0
        if byDistance { metres = a.metres } else { minutes = a.minutes }
    }
}

/// Place names, search results, road distance and time zone, all from Apple Maps.
final class Finder: ObservableObject {
    struct Result: Identifiable {
        let id = UUID()
        let place: SavedPlace
        let detail: String
    }

    @Published private(set) var name: String?
    @Published private(set) var address = ""
    @Published private(set) var road: (metres: Double, seconds: Double)?
    @Published private(set) var zone = TimeZone.current
    @Published private(set) var results: [Result] = []
    @Published private(set) var nothing = false

    private let geocoder = CLGeocoder()
    private var looking: DispatchWorkItem?
    private var typing: DispatchWorkItem?
    private var running: MKLocalSearch?

    func look(_ p: CLLocationCoordinate2D, from: CLLocationCoordinate2D?) {
        looking?.cancel()
        road = nil
        let work = DispatchWorkItem { [weak self] in
            guard let self else { return }
            self.geocoder.cancelGeocode()
            self.geocoder.reverseGeocodeLocation(CLLocation(latitude: p.latitude, longitude: p.longitude)) { marks, _ in
                guard let m = marks?.first else { return }
                self.name = m.name
                self.address = [m.thoroughfare, m.subLocality, m.locality, m.administrativeArea].compactMap { $0 }
                    .filter { $0 != m.name }.joined(separator: ", ")
                if let z = m.timeZone { self.zone = z }
            }
            guard let from else { return }
            let asked = self.looking
            Tracker.road(from: from, to: p) { metres, seconds in
                if asked === self.looking { self.road = (metres, seconds) }
            }
        }
        looking = work
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.4, execute: work)
    }

    func search(_ q: String, near: CLLocationCoordinate2D) {
        typing?.cancel()
        nothing = false
        guard q.trimmingCharacters(in: .whitespaces).count >= 2 else {
            results = []
            return
        }
        let work = DispatchWorkItem { [weak self] in
            self?.find(q, near) { list in
                self?.results = Array(list.prefix(6))
                self?.nothing = list.isEmpty
            }
        }
        typing = work
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.3, execute: work)
    }

    func best(_ q: String, near: CLLocationCoordinate2D, _ done: @escaping (SavedPlace?) -> Void) {
        find(q, near) { done($0.first?.place) }
    }

    private func find(_ q: String, _ near: CLLocationCoordinate2D, _ done: @escaping ([Result]) -> Void) {
        running?.cancel()
        let r = MKLocalSearch.Request()
        r.naturalLanguageQuery = q
        r.region = .init(center: near, latitudinalMeters: 60_000, longitudinalMeters: 60_000)
        let s = MKLocalSearch(request: r)
        running = s
        s.start { answer, error in
            if (error as? MKError)?.code == .loadingThrottled { return }
            done((answer?.mapItems ?? []).map { i in
                Result(place: SavedPlace(name: i.name ?? q, lat: i.placemark.coordinate.latitude, lng: i.placemark.coordinate.longitude),
                       detail: i.placemark.title ?? "")
            })
        }
    }
}
