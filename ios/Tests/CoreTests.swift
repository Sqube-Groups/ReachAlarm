import XCTest
@testable import ReachAlarm

final class CoreTests: XCTestCase {
    private let lat = 12.9763, lng = 77.5929, deg = 111195.0

    // MARK: Voice: the same sentences as the Android app

    func testSharedVoiceCases() throws {
        struct File: Decodable { let now: String; let cases: [Case] }
        struct Case: Decodable {
            let say: String, kind: String
            let place: String?, text: String?, minutes: Int?, metres: Int?, date: String?, time: String?
        }
        let url = try XCTUnwrap(Bundle(for: CoreTests.self).url(forResource: "voice-cases", withExtension: "json"))
        let file = try JSONDecoder().decode(File.self, from: Data(contentsOf: url))
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd'T'HH:mm"
        let now = try XCTUnwrap(f.date(from: file.now))
        for c in file.cases {
            let v = Voice.parse(c.say, now: now)
            XCTAssertEqual("\(v.kind) | \(v.place) | \(v.text) | \(v.minutes) | \(v.metres) | \(v.date ?? "") | \(v.time ?? "")",
                           "\(c.kind) | \(c.place ?? "") | \(c.text ?? "") | \(c.minutes ?? 0) | \(c.metres ?? 0) | \(c.date ?? "") | \(c.time ?? "")",
                           c.say)
        }
    }

    // MARK: Journeys

    /// Drives until it rings; returns how, and the minutes that were really left.
    private func drive(_ e: Eta, _ metres: Double, _ speed: (Double, Double) -> Double) -> (Eta.Ring, Double) {
        var left = metres, t = 0.0
        var r = SystemRandomNumberGenerator()
        func noise() -> Double { Double.random(in: -8...8, using: &r) / deg }
        while t < 40_000 && left > -5000 {
            left -= speed(t, left)
            t += 1
            guard Int(t) % 5 == 0 else { continue }
            let ring = e.update(t: t, lat: lat + left / deg + noise(), lng: lng + noise(), accuracy: 10)
            if ring == .no { continue }
            var l = left, s = 0.0
            while l > 0 && s < 40_000 { s += 1; l -= speed(t + s, l) }
            return (ring, s / 60)
        }
        return (.no, 0)
    }

    private func byTime(_ minutes: Double) -> Eta {
        let e = Eta(lat: lat, lng: lng, leadSeconds: minutes * 60, leadMetres: 0)
        e.setRoad(fromLat: lat + 0.5, fromLng: lng, metres: 0.5 * deg)
        return e
    }

    func testBusWithStops() {
        let (r, m) = drive(byTime(10), 25_000) { t, _ in t.truncatingRemainder(dividingBy: 120) < 90 ? 9 : 0 }
        XCTAssertEqual(r, .time)
        XCTAssertTrue((9...14).contains(m), "\(m) min before")
    }

    func testTrainThatStandsForTenMinutes() {
        let (r, m) = drive(byTime(15), 90_000) { t, _ in t > 1500 && t < 2100 ? 0 : 28 }
        XCTAssertEqual(r, .time)
        XCTAssertTrue((14...18).contains(m), "\(m) min before")
    }

    func testTrainRunsStraighterThanTheRoad() {
        let e = Eta(lat: lat, lng: lng, leadSeconds: 600, leadMetres: 0)
        e.setRoad(fromLat: lat + 0.5, fromLng: lng, metres: 0.9 * deg)
        let (r, m) = drive(e, 60_000) { _, _ in 22 }
        XCTAssertEqual(r, .time)
        XCTAssertTrue((9...11).contains(m), "\(m) min before")
    }

    func testByDistance() {
        XCTAssertEqual(drive(Eta(lat: lat, lng: lng, leadSeconds: 0, leadMetres: 2000), 30_000) { _, _ in 20 }.0, .distance)
    }

    func testStandingStillNeverRings() { XCTAssertEqual(drive(byTime(10), 5000) { _, _ in 0 }.0, .no) }

    func testPlaceEdgeDoesNotFlicker() {
        XCTAssertEqual(PlaceRule.inside(metres: 150, radius: 200, accuracy: 10, was: false), true)
        XCTAssertEqual(PlaceRule.inside(metres: 215, radius: 200, accuracy: 10, was: true), true)
        XCTAssertEqual(PlaceRule.inside(metres: 215, radius: 200, accuracy: 10, was: false), false)
        XCTAssertEqual(PlaceRule.inside(metres: 260, radius: 200, accuracy: 10, was: true), false)
        XCTAssertNil(PlaceRule.inside(metres: 150, radius: 200, accuracy: 1500, was: false))
    }

    // MARK: Time zones and storage

    func testTimeIsReadOnTheClockAtThePlace() throws {
        var a = Alarm()
        a.kind = .time
        a.zone = "Asia/Dubai"
        a.date = "2027-03-01"
        a.time = "18:00"
        let parts = Calendar(identifier: .gregorian).dateComponents(in: TimeZone(identifier: "Asia/Kolkata")!, from: try XCTUnwrap(a.from))
        XCTAssertEqual([parts.hour, parts.minute], [19, 30])
        XCTAssertFalse(a.isOver)
        a.date = "2024-03-01"
        XCTAssertTrue(a.isOver)
    }

    func testAlarmsSurviveARestart() throws {
        let box = try XCTUnwrap(UserDefaults(suiteName: "test"))
        box.removePersistentDomain(forName: "test")
        var a = Alarm()
        a.text = "Buy flowers"
        Store(box).put(a)
        XCTAssertEqual(Store(box).alarms, [a])
    }

    func testEveryBundledSoundExists() {
        for s in Sounds.bundled { XCTAssertNotNil(Sounds.url(s), s) }
    }
}
