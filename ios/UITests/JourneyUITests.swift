import CoreLocation
import XCTest

/// A real journey on a simulated iPhone, around Cubbon Park, Bengaluru.
final class JourneyUITests: XCTestCase {
    private let lat = 12.9763, lng = 77.5929
    private let app = XCUIApplication()
    private let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")

    override func setUp() {
        continueAfterFailure = false
        app.launchArguments = ["-fresh"]
        app.resetAuthorizationStatus(for: .location) // so that iPhone asks in every test
    }

    private func at(_ metresSouth: Double, speed: Double = 0) {
        XCUIDevice.shared.location = XCUILocation(location: CLLocation(
            coordinate: .init(latitude: lat - metresSouth / 111195, longitude: lng), altitude: 900, horizontalAccuracy: 6,
            verticalAccuracy: 6, course: 0, speed: speed, timestamp: Date()))
    }

    private func shot(_ name: String) {
        let folder = URL(fileURLWithPath: "/tmp/reach-shots")
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: folder.appendingPathComponent("\(name).png"))
    }

    /// Answers iPhone's own permission questions. A slow simulator can show them late or miss the first tap.
    @discardableResult
    private func allow(_ labels: [String], wait: Double = 8) -> Bool {
        let end = Date().addingTimeInterval(wait)
        repeat {
            for l in labels {
                let b = springboard.buttons[l]
                guard b.exists else { continue }
                for _ in 0..<4 where b.exists {
                    b.tap()
                    if b.waitForNonExistence(timeout: 4) { return true }
                }
                return !b.exists
            }
            Thread.sleep(forTimeInterval: 0.5)
        } while Date() < end
        return false
    }

    /// Sentences can be typed on the map as well as spoken.
    private func say(_ text: String) {
        if !app.textFields["search"].exists {
            XCTAssertTrue(app.buttons["add"].waitForExistence(timeout: 20), "home is missing")
            app.buttons["add"].tap()
            XCTAssertTrue(app.buttons["new-travel"].waitForExistence(timeout: 10), "choices are missing")
        app.buttons["new-travel"].tap()
        }
        let field = app.textFields["search"]
        XCTAssertTrue(field.waitForExistence(timeout: 10))
        field.tap()
        field.typeText(text + "\n")
    }

    func testTravelAlarmRingsInTheBackground() {
        at(5000)
        app.launch()
        XCTAssertTrue(allow(["Allow While Using App"], wait: 60), "iPhone never asked for the location")
        sleep(2)
        shot("ios-empty")
        app.buttons["add"].tap()
        XCTAssertTrue(app.buttons["new-travel"].waitForExistence(timeout: 10), "choices are missing")
        app.buttons["new-travel"].tap()
        sleep(6)
        shot("ios-travel")
        say("Ring 3 km before Cubbon Park")
        sleep(6)
        shot("ios-voice")
        let start = app.buttons["primary"]
        XCTAssertTrue(start.waitForExistence(timeout: 10))
        start.tap()
        allow(["Allow"])
        XCTAssertTrue(app.staticTexts["left"].waitForExistence(timeout: 10), "journey didn't start")
        let begin = Date()
        func move(until end: Double) {
            while Date().timeIntervalSince(begin) < end {
                at(max(0, 5000 - Date().timeIntervalSince(begin) * 30), speed: 30)
                usleep(900_000)
            }
        }
        move(until: 28)
        shot("ios-journey")
        XCUIDevice.shared.press(.home) // the rest of the way with the app in the background
        move(until: 130)
        app.activate()
        XCTAssertTrue(app.buttons["stop"].waitForExistence(timeout: 10), "it didn't ring")
        shot("ios-ringing")
        app.buttons["stop"].tap()
        XCTAssertTrue(start.waitForExistence(timeout: 10))
    }

    func testReminderFromASentence() {
        at(3000)
        app.launch()
        XCTAssertTrue(allow(["Allow While Using App"], wait: 60), "iPhone never asked for the location")
        sleep(4)
        say("Remind me to buy flowers when I reach Cubbon Park")
        sleep(6)
        shot("ios-reminder-area")
        app.buttons["primary"].tap() // use this place
        let what = app.textFields["what"]
        XCTAssertTrue(what.waitForExistence(timeout: 10))
        XCTAssertEqual(what.value as? String, "Buy flowers")
        shot("ios-reminder")
        app.buttons["save"].tap()
        allow(["Allow"])
        allow(["Change to Always Allow"])
        XCTAssertTrue(app.buttons.containing(NSPredicate(format: "label CONTAINS 'Buy flowers'")).firstMatch.waitForExistence(timeout: 10))
        let begin = Date() // walk in from 3 km away
        while Date().timeIntervalSince(begin) < 90 && !app.buttons["stop"].exists {
            at(max(0, 3000 - Date().timeIntervalSince(begin) * 60), speed: 60)
            usleep(900_000)
        }
        XCTAssertTrue(app.buttons["stop"].exists, "the reminder didn't ring on arrival")
        app.buttons["stop"].tap()
    }

    func testRepeatingRemindersAreAllInTheList() {
        at(3000)
        app.launch()
        XCTAssertTrue(allow(["Allow While Using App"], wait: 60), "iPhone never asked for the location")
        var first = true
        for text in ["Remind me to drink water every day at 8 am", "Remind me to go to the gym every Monday and Friday at 6:30 am",
                     "Remind me to pay rent every month on the 5th at 10 am", "Remind me to call the plumber tomorrow at 11 am"] {
            say(text)
            let save = app.buttons["save"]
            XCTAssertTrue(save.waitForExistence(timeout: 10), text)
            if text.contains("gym") { shot("ios-form") }
            save.tap()
            if first { allow(["Allow"]); first = false }
            XCTAssertTrue(app.buttons["add"].waitForExistence(timeout: 10))
            sleep(1)
        }
        app.buttons["filter-Repeating"].tap()
        XCTAssertTrue(app.staticTexts["Mon, Fri"].waitForExistence(timeout: 5) || app.buttons.containing(NSPredicate(format: "label CONTAINS 'Mon, Fri'")).firstMatch.exists)
        XCTAssertFalse(app.buttons.containing(NSPredicate(format: "label CONTAINS 'Call the plumber'")).firstMatch.exists)
        shot("ios-repeating")
        app.buttons["filter-All"].tap()
        sleep(1)
        shot("ios-home")
    }
}
