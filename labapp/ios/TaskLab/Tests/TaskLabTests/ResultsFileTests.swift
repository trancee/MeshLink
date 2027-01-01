import Foundation
import TaskLab
import XCTest

final class ResultsFileTests: XCTestCase {
    func testWritesOneJsonObjectPerRecordWithTimeAndEventFirst() throws {
        var lines: [String] = []
        let recorder = Recorder(write: { lines.append($0) }, elapsedMilliseconds: { 1_234 })

        recorder.record("received", ["seq": .int(7), "intact": .bool(true), "note": .string("a \"b\"\n"),
                                     "list": .strings(["x"]), "role": .null])

        XCTAssertEqual(
            lines,
            [#"{"t_ms":1234,"event":"received","intact":true,"list":["x"],"note":"a \"b\"\n","role":null,"seq":7}"#]
        )
        let parsed = try JSONSerialization.jsonObject(with: Data(lines[0].utf8)) as? [String: Any]
        XCTAssertEqual(parsed?["note"] as? String, "a \"b\"\n")
    }

    func testTheFirstLineReplacesAnEarlierRunsFileAndLaterLinesAppend() throws {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: folder) }
        let results = folder.appendingPathComponent("results")
        try FileManager.default.createDirectory(at: results, withIntermediateDirectories: true)
        try Data("{\"event\":\"done\"}\n".utf8).write(to: results.appendingPathComponent("r1.jsonl"))

        let write = ResultsFile.writer(folder: results, runID: "r1")
        write("{\"event\":\"start\"}")
        write("{\"event\":\"link\"}")

        let text = try String(contentsOf: results.appendingPathComponent("r1.jsonl"), encoding: .utf8)
        XCTAssertEqual(text, "{\"event\":\"start\"}\n{\"event\":\"link\"}\n")
    }

    func testCreatesTheResultsFolder() throws {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: folder) }

        ResultsFile.writer(folder: folder.appendingPathComponent("results"), runID: "r2")("{}")

        XCTAssertTrue(FileManager.default.fileExists(atPath: folder.appendingPathComponent("results/r2.jsonl").path))
    }
}
