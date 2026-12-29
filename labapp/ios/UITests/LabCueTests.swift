import XCTest

/// Performs one `lab.py` cue on the iPhone, so a scenario that needs Bluetooth off or the app in the background
/// runs without a person at the phone. `lab.py` picks the method with `-only-testing`. Bluetooth goes off
/// through Settings, not Control Center: the Control Center button only disconnects accessories and leaves
/// the radio on for apps. Every step and the switch value it saw are logged.
final class LabCueTests: XCTestCase {
    private let settings = XCUIApplication(bundleIdentifier: "com.apple.Preferences")

    func testBluetoothOff() throws {
        try setBluetooth(on: false)
    }

    func testBluetoothOn() throws {
        try setBluetooth(on: true)
    }

    func testBackground() throws {
        XCUIDevice.shared.press(.home)
        log("pressed home")
    }

    func testForeground() throws {
        foregroundLabApp()
    }

    private func setBluetooth(on: Bool) throws {
        settings.terminate()
        settings.activate()
        XCTAssertTrue(settings.wait(for: .runningForeground, timeout: 20), "Settings not in foreground")
        let row = settings.cells.staticTexts["Bluetooth"].firstMatch
        XCTAssertTrue(row.waitForExistence(timeout: 10), "no Bluetooth row in Settings")
        row.tap()
        let toggle = settings.switches.matching(identifier: "Bluetooth").firstMatch
        XCTAssertTrue(toggle.waitForExistence(timeout: 10), "no Bluetooth switch")
        let wanted = on ? "1" : "0"
        log("bluetooth switch before=\(toggle.value ?? "nil") wanted=\(wanted)")
        if toggle.value as? String != wanted {
            toggle.switches.firstMatch.exists ? toggle.switches.firstMatch.tap() : toggle.tap()
        }
        let deadline = Date().addingTimeInterval(10)
        while toggle.value as? String != wanted, Date() < deadline {
            Thread.sleep(forTimeInterval: 0.2)
        }
        log("bluetooth switch after=\(toggle.value ?? "nil")")
        XCTAssertEqual(toggle.value as? String, wanted, "Bluetooth switch did not change")
        foregroundLabApp()
    }

    /// The lab app's bundle identifier is the runner's without the UI-test suffix.
    private func foregroundLabApp() {
        let runner = Bundle.main.bundleIdentifier ?? ""
        let target = runner.replacingOccurrences(of: ".grant.xctrunner", with: "")
        let app = XCUIApplication(bundleIdentifier: target)
        app.activate()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 20), "app \(target) not in foreground")
        log("activated \(target)")
    }

    private func log(_ message: String) {
        NSLog("LAB-CUE %@", message)
        print("LAB-CUE \(message)")
    }
}
