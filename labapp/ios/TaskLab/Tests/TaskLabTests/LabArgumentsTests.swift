import Foundation
import TaskLab
import XCTest

final class LabArgumentsTests: XCTestCase {
    private let valid = [
        "/private/var/containers/SwiftLabHost", "-AppleLanguages", "scenario=swift-task-collection", "role=any",
        "peer=pixel6", "mesh=lab-t139", "profile=post-quantum", "run=t139-1", "duration=300",
    ]

    func testParsesTheLaunchArgumentsLabPyPasses() throws {
        let arguments = try LabArguments.parse(valid + ["bearer=gatt", "meshkey=" + String(repeating: "0f", count: 32)])

        XCTAssertEqual(arguments.run, "t139-1")
        XCTAssertEqual(arguments.peer, "pixel6")
        XCTAssertEqual(arguments.mesh, "lab-t139")
        XCTAssertEqual(arguments.profile, .postQuantum)
        XCTAssertEqual(arguments.duration, 300)
        XCTAssertTrue(arguments.gattOnly)
        XCTAssertEqual(arguments.meshKey, Data(repeating: 0x0F, count: 32))
    }

    func testDefaultsToAnOpenMeshOnAnyBearerForAMinute() throws {
        let arguments = try LabArguments.parse(["scenario=swift-task-collection", "run=r"])

        XCTAssertEqual(arguments.profile, .unsecured)
        XCTAssertEqual(arguments.duration, 60)
        XCTAssertFalse(arguments.gattOnly)
        XCTAssertNil(arguments.meshKey)
    }

    func testRefusesARestrictedRoleTheSwiftApiCantSet() {
        XCTAssertThrowsError(try LabArguments.parse(valid + ["role=central"])) { error in
            XCTAssertEqual(
                (error as? LabArgumentsError)?.message,
                "role must be any: the Swift API can't restrict the link role; restrict the sender's"
            )
        }
    }

    func testRefusesOtherScenariosUnknownKeysAndBadValues() {
        let cases: [([String], String)] = [
            (["scenario=direct-message", "run=r"], "scenario must be swift-task-collection, not direct-message"),
            (["scenario=swift-task-collection", "run=r", "leaves=1"], "unknown argument [leaves]"),
            (["scenario=swift-task-collection", "run=r", "duration=4"], "duration must be seconds in 5...7200"),
            (["scenario=swift-task-collection", "run=r", "profile=fast"],
             "profile must be one of [unsecured, classical, post-quantum], not fast"),
            (["scenario=swift-task-collection", "run=r", "meshkey=00"], "meshkey needs a secured profile"),
            (["scenario=swift-task-collection", "run=r", "profile=classical", "meshkey=00"],
             "meshkey must be 64 lowercase hex digits"),
            (["scenario=swift-task-collection", "run=r", "bearer=coc"], "bearer must be one of [any, gatt], not coc"),
            (["scenario=swift-task-collection"], "run must match [A-Za-z0-9._-]{1,64}"),
        ]
        for (tokens, message) in cases {
            XCTAssertThrowsError(try LabArguments.parse(tokens), "\(tokens)") { error in
                XCTAssertEqual((error as? LabArgumentsError)?.message, message)
            }
        }
    }

    func testFindsTheRunIdEvenWhenOtherArgumentsAreInvalid() {
        XCTAssertEqual(LabArguments.runID(["scenario=nope", "run=t139-2"]), "t139-2")
        XCTAssertNil(LabArguments.runID(["run=has space"]))
    }
}
