import AudioToolbox
import AVFoundation
import UserNotifications

enum Vibration: String, Codable, CaseIterable, Identifiable {
    case strong, fast, heartbeat, off
    var id: String { rawValue }
    var name: String {
        switch self {
        case .strong: "Strong"
        case .fast: "Fast"
        case .heartbeat: "Heartbeat"
        case .off: "Off"
        }
    }
    /// Seconds from one buzz to the next, repeated.
    var gaps: [Double] {
        switch self {
        case .strong: [0.9]
        case .fast: [0.5]
        case .heartbeat: [0.5, 1.2]
        case .off: []
        }
    }
}

/// The app's own tones, and music files the user added. iPhone doesn't let apps read its built-in ringtones.
enum Sounds {
    static let standard = "Classic.wav", silent = ""
    static let bundled = ["Classic.wav", "Bells.wav", "Siren.wav", "Beeps.wav"]

    /// Notifications can only play files from here.
    static var folder: URL {
        FileManager.default.urls(for: .libraryDirectory, in: .userDomainMask)[0].appendingPathComponent("Sounds")
    }

    static var added: [String] {
        ((try? FileManager.default.contentsOfDirectory(atPath: folder.path)) ?? []).sorted()
    }

    static func name(_ file: String) -> String {
        file.isEmpty ? "Silent" : (file as NSString).deletingPathExtension
    }

    static func url(_ file: String) -> URL? {
        let own = folder.appendingPathComponent(file)
        if !file.isEmpty, FileManager.default.fileExists(atPath: own.path) { return own }
        return Bundle.main.url(forResource: (file as NSString).deletingPathExtension, withExtension: "wav")
    }

    static func add(_ source: URL) throws -> String {
        let open = source.startAccessingSecurityScopedResource()
        defer { if open { source.stopAccessingSecurityScopedResource() } }
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        let to = folder.appendingPathComponent(source.lastPathComponent)
        try? FileManager.default.removeItem(at: to)
        try FileManager.default.copyItem(at: source, to: to)
        return source.lastPathComponent
    }
}

/// Plays sound and vibration until answered, even with the silent switch on, and backs it up with notifications.
final class Ringer: NSObject, ObservableObject {
    struct Ringing: Equatable {
        let alarm: Alarm
        let message: String
    }

    @Published private(set) var ringing: Ringing?
    @Published private(set) var testing = false
    private(set) var isPlaying = false

    private var player: AVAudioPlayer?
    private var buzz: Timer?
    private var giveUp: Timer?

    static func snoozeMinutes(_ a: Alarm) -> Int { a.kind == .travel ? 2 : 10 }

    func ring(_ a: Alarm, _ message: String) {
        ringing = Ringing(alarm: a, message: message)
        play(a.sound, a.vibration)
        // If iPhone refuses to start sound in the background, these still make noise.
        for i in 0..<4 { notify(a, message, after: Double(i) * 30 + 0.1, id: "ring-\(i)", quiet: isPlaying) }
        giveUp?.invalidate()
        giveUp = Timer.scheduledTimer(withTimeInterval: 600, repeats: false) { [weak self] _ in self?.stop() }
    }

    func stop() {
        ringing = nil
        giveUp?.invalidate()
        silence()
        let ids = (0..<4).map { "ring-\($0)" }
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: ids)
        UNUserNotificationCenter.current().removeDeliveredNotifications(withIdentifiers: ids)
    }

    func snooze() {
        guard let r = ringing else { return }
        stop()
        for i in 0..<3 {
            notify(r.alarm, r.message, after: Double(Ringer.snoozeMinutes(r.alarm)) * 60 + Double(i) * 30,
                   id: "snooze-\(r.alarm.id)-\(i)", quiet: false)
        }
    }

    func test(_ sound: String, _ vibration: Vibration) {
        play(sound, vibration)
        testing = true
        giveUp?.invalidate()
        giveUp = Timer.scheduledTimer(withTimeInterval: 6, repeats: false) { [weak self] _ in self?.stopTest() }
    }

    func stopTest() {
        guard testing else { return }
        giveUp?.invalidate()
        silence()
    }

    private func play(_ sound: String, _ vibration: Vibration) {
        silence()
        if sound != Sounds.silent {
            for file in [sound, Sounds.standard] { // a file that can't be played must not mean silence
                guard let url = Sounds.url(file), let p = try? AVAudioPlayer(contentsOf: url) else { continue }
                let session = AVAudioSession.sharedInstance()
                // Mixing is what allows an app in the background to start sound; ducking makes it stand out.
                try? session.setCategory(.playback, mode: .default, options: [.mixWithOthers, .duckOthers])
                try? session.setActive(true)
                p.numberOfLoops = -1
                p.volume = 1
                guard p.play() else { continue }
                player = p
                isPlaying = true
                break
            }
        }
        shake(vibration.gaps, 0)
    }

    private func shake(_ gaps: [Double], _ i: Int) {
        guard !gaps.isEmpty else { return }
        AudioServicesPlaySystemSound(kSystemSoundID_Vibrate)
        buzz = Timer.scheduledTimer(withTimeInterval: gaps[i], repeats: false) { [weak self] _ in
            self?.shake(gaps, (i + 1) % gaps.count)
        }
    }

    private func silence() {
        testing = false
        buzz?.invalidate()
        buzz = nil
        player?.stop()
        player = nil
        if isPlaying { try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation) }
        isPlaying = false
    }

    // MARK: Notifications

    static func content(_ a: Alarm, _ message: String, quiet: Bool = false) -> UNMutableNotificationContent {
        let n = UNMutableNotificationContent()
        n.title = a.title
        n.body = message
        n.userInfo = ["alarm": a.id.uuidString]
        n.interruptionLevel = .timeSensitive
        if !quiet && a.sound != Sounds.silent { n.sound = UNNotificationSound(named: .init(a.sound)) }
        return n
    }

    private func notify(_ a: Alarm, _ message: String, after: Double, id: String, quiet: Bool) {
        UNUserNotificationCenter.current().add(UNNotificationRequest(
            identifier: id, content: Ringer.content(a, message, quiet: quiet),
            trigger: UNTimeIntervalNotificationTrigger(timeInterval: max(0.1, after), repeats: false)))
    }
}
