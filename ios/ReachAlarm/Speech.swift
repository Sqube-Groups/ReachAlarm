import AVFoundation
import Speech

/// Listens until the speaker pauses.
final class Speech: ObservableObject {
    static let languages = [("", "Same as phone"), ("en-IN", "English"), ("kn-IN", "ಕನ್ನಡ"), ("hi-IN", "हिन्दी"),
                            ("ta-IN", "தமிழ்"), ("te-IN", "తెలుగు"), ("ml-IN", "മലയാളം"), ("mr-IN", "मराठी")]

    @Published private(set) var listening = false
    @Published private(set) var heard = ""
    @Published var problem: String?

    private let engine = AVAudioEngine()
    private var task: SFSpeechRecognitionTask?
    private var request: SFSpeechAudioBufferRecognitionRequest?
    private var pause: Timer?
    private var done: ((String) -> Void)?

    func start(_ done: @escaping (String) -> Void) {
        self.done = done
        SFSpeechRecognizer.requestAuthorization { speech in
            AVAudioApplication.requestRecordPermission { mic in
                DispatchQueue.main.async {
                    if speech == .authorized && mic { self.listen() }
                    else { self.problem = "Allow the microphone and speech recognition in Settings to speak." }
                }
            }
        }
    }

    private func listen() {
        let chosen = UserDefaults.standard.string(forKey: "language") ?? ""
        guard let recognizer = SFSpeechRecognizer(locale: chosen.isEmpty ? .current : Locale(identifier: chosen))
                ?? SFSpeechRecognizer(), recognizer.isAvailable else {
            problem = "Voice typing isn't available for this language right now."
            return
        }
        let request = SFSpeechAudioBufferRecognitionRequest()
        request.shouldReportPartialResults = true
        self.request = request
        let session = AVAudioSession.sharedInstance()
        do {
            try session.setCategory(.record, mode: .measurement, options: .duckOthers)
            try session.setActive(true, options: .notifyOthersOnDeactivation)
            let input = engine.inputNode
            input.removeTap(onBus: 0)
            input.installTap(onBus: 0, bufferSize: 1024, format: input.outputFormat(forBus: 0)) { b, _ in request.append(b) }
            engine.prepare()
            try engine.start()
        } catch {
            problem = "The microphone is busy."
            return
        }
        heard = ""
        listening = true
        wait(6)
        task = recognizer.recognitionTask(with: request) { [weak self] result, error in
            DispatchQueue.main.async {
                guard let self, self.listening else { return }
                if let r = result {
                    self.heard = r.bestTranscription.formattedString
                    if r.isFinal { self.finish() } else { self.wait(1.6) }
                } else if error != nil {
                    self.finish()
                }
            }
        }
    }

    private func wait(_ seconds: Double) {
        pause?.invalidate()
        pause = Timer.scheduledTimer(withTimeInterval: seconds, repeats: false) { [weak self] _ in self?.finish() }
    }

    func finish() {
        guard listening else { return }
        listening = false
        pause?.invalidate()
        engine.stop()
        engine.inputNode.removeTap(onBus: 0)
        request?.endAudio()
        task?.cancel()
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        if !heard.isEmpty { done?(heard) }
    }
}
