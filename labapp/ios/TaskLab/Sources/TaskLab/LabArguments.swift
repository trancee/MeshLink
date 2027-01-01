import Foundation

/** A lab profile name (ADR 0007 decision 5), as the Kotlin lab app's `LabProfile` spells it. */
public enum LabProfile: String, CaseIterable, Sendable {
    case unsecured
    case classical
    case postQuantum = "post-quantum"
}

/** A launch argument is missing, unknown or invalid. */
public struct LabArgumentsError: Error, Equatable {
    public let message: String
}

/**
 * The launch arguments of one `swift-task-collection` run on the receiver, parsed from the `key=value`
 * tokens `lab.py` passes. The keys and limits match the Kotlin lab app's `LabArgs`.
 */
public struct LabArguments: Equatable, Sendable {
    public static let scenario = "swift-task-collection"

    public let run: String
    /** The lab alias of the other phone; recorded, never resolved. */
    public let peer: String
    public let mesh: String
    public let profile: LabProfile
    /** The 32-byte key of a gated mesh, or `nil` for an open mesh. */
    public let meshKey: Data?
    /** Whether the node stays on GATT: `bearer=gatt` turns the L2CAP CoC upgrade off. */
    public let gattOnly: Bool
    /** Seconds the run lasts. */
    public let duration: Int

    private static let keys: Set<String> = [
        "scenario", "role", "peer", "mesh", "profile", "meshkey", "run", "duration", "bearer",
    ]
    private static let bearers = ["any", "gatt"]
    private static let durations = 5...7_200
    private static let meshKeyHexDigits = 64
    private static let hexDigits = Set("0123456789abcdef")
    private static let runPattern = "[A-Za-z0-9._-]{1,64}"

    /**
     * Parses `tokens`; tokens without `=` or starting with `-` (the executable, platform flags) are
     * ignored.
     */
    public static func parse(_ tokens: [String]) throws -> LabArguments {
        let values = pairs(tokens)
        let unknown = Set(values.keys).subtracting(keys)
        try argument(unknown.isEmpty, "unknown argument [\(unknown.sorted().joined(separator: ", "))]")
        guard let run = runID(tokens) else { throw LabArgumentsError(message: "run must match \(runPattern)") }
        let scenario = values["scenario"] ?? "nil"
        try argument(scenario == Self.scenario, "scenario must be \(Self.scenario), not \(scenario)")
        try argument(
            (values["role"] ?? "any") == "any",
            "role must be any: the Swift API can't restrict the link role; restrict the sender's"
        )
        let profileName = values["profile"] ?? LabProfile.unsecured.rawValue
        guard let profile = LabProfile(rawValue: profileName) else {
            let names = LabProfile.allCases.map(\.rawValue).joined(separator: ", ")
            throw LabArgumentsError(message: "profile must be one of [\(names)], not \(profileName)")
        }
        let meshKey = try values["meshkey"].map { hex in
            try argument(profile != .unsecured, "meshkey needs a secured profile")
            try argument(
                hex.count == meshKeyHexDigits && hex.allSatisfy(hexDigits.contains),
                "meshkey must be \(meshKeyHexDigits) lowercase hex digits"
            )
            return Data(stride(from: 0, to: hex.count, by: 2).map { offset in
                let start = hex.index(hex.startIndex, offsetBy: offset)
                return UInt8(hex[start..<hex.index(start, offsetBy: 2)], radix: 16)!
            })
        }
        let bearer = values["bearer"] ?? "any"
        try argument(
            bearers.contains(bearer),
            "bearer must be one of [\(bearers.joined(separator: ", "))], not \(bearer)"
        )
        let duration = Int(values["duration"] ?? "60")
        try argument(
            duration.map(durations.contains) == true,
            "duration must be seconds in \(durations.lowerBound)...\(durations.upperBound)"
        )
        return LabArguments(
            run: run,
            peer: values["peer"] ?? "unknown",
            mesh: values["mesh"] ?? "meshlink-lab",
            profile: profile,
            meshKey: meshKey,
            gattOnly: bearer == "gatt",
            duration: duration!
        )
    }

    /** The valid `run` argument of `tokens`, or `nil`: where a run that fails to parse records why. */
    public static func runID(_ tokens: [String]) -> String? {
        guard let run = pairs(tokens)["run"] else { return nil }
        return run.range(of: "^\(runPattern)$", options: .regularExpression) == nil ? nil : run
    }

    private static func pairs(_ tokens: [String]) -> [String: String] {
        var values: [String: String] = [:]
        for token in tokens where token.contains("=") && !token.hasPrefix("-") {
            let parts = token.split(separator: "=", maxSplits: 1, omittingEmptySubsequences: false)
            values[String(parts[0])] = String(parts[1])
        }
        return values
    }

    private static func argument(_ valid: Bool, _ message: @autoclosure () -> String) throws {
        if !valid { throw LabArgumentsError(message: message()) }
    }
}
