import Foundation

/** A value of a results record. */
public enum RecordValue: Equatable, Sendable {
    case int(Int)
    case bool(Bool)
    case string(String)
    case strings([String])
    case null

    var json: String {
        switch self {
        case .int(let value): return String(value)
        case .bool(let value): return value ? "true" : "false"
        case .string(let value): return Self.quote(value)
        case .strings(let values): return "[" + values.map(Self.quote).joined(separator: ",") + "]"
        case .null: return "null"
        }
    }

    static func quote(_ text: String) -> String {
        var quoted = "\""
        for scalar in text.unicodeScalars {
            switch scalar {
            case "\"": quoted += "\\\""
            case "\\": quoted += "\\\\"
            case "\n": quoted += "\\n"
            case "\r": quoted += "\\r"
            case "\t": quoted += "\\t"
            case _ where scalar.value < 0x20: quoted += String(format: "\\u%04x", scalar.value)
            default: quoted.unicodeScalars.append(scalar)
            }
        }
        return quoted + "\""
    }
}

/**
 * Writes one JSON object per `record` call through `write`, in the Kotlin lab app's shape: `t_ms`, the
 * milliseconds since the run started, then `event`, then the fields sorted by name.
 */
public final class Recorder: @unchecked Sendable {
    private let write: (String) -> Void
    private let elapsedMilliseconds: () -> Int
    private let lock = NSLock()

    public init(write: @escaping (String) -> Void, elapsedMilliseconds: @escaping () -> Int) {
        self.write = write
        self.elapsedMilliseconds = elapsedMilliseconds
    }

    public func record(_ event: String, _ fields: [String: RecordValue] = [:]) {
        lock.lock()
        defer { lock.unlock() }
        let all = [("t_ms", RecordValue.int(elapsedMilliseconds())), ("event", .string(event))]
            + fields.sorted { $0.key < $1.key }.map { ($0.key, $0.value) }
        write("{" + all.map { RecordValue.quote($0.0) + ":" + $0.1.json }.joined(separator: ",") + "}")
    }
}

/** The results file `lab.py` copies from the app's `Documents/results`. */
public enum ResultsFile {
    /**
     * Writes the lines of run `runID` to `<runID>.jsonl` in `folder`. The first line replaces the file an
     * earlier run with the same id left, so the host never reads that run's `done` record as this one's.
     */
    public static func writer(folder: URL, runID: String) -> (String) -> Void {
        let file = folder.appendingPathComponent("\(runID).jsonl")
        var handle: FileHandle?
        return { line in
            let bytes = Data((line + "\n").utf8)
            if let handle {
                handle.write(bytes)
                return
            }
            try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
            try? bytes.write(to: file, options: .atomic)
            handle = try? FileHandle(forWritingTo: file)
            _ = try? handle?.seekToEnd()
        }
    }
}
