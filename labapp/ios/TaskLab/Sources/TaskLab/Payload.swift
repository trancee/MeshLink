import CryptoKit
import Foundation

/**
 * Reads the lab message the Kotlin sender writes (`Payload.numbered` in labapp/shared): the line
 * `seq=<sequence>`, filler, then the SHA-256 of everything before it.
 */
public enum Payload {
    private static let digestBytes = 32
    private static let headerBytes = 16
    private static let sequencePrefix = "seq="

    /** The sequence number of a numbered message, or `nil` if `payload` isn't one. */
    public static func sequence(_ payload: Data) -> Int? {
        let prefix = String(decoding: payload.prefix(headerBytes), as: UTF8.self)
        guard prefix.hasPrefix(sequencePrefix), let end = prefix.firstIndex(of: "\n") else { return nil }
        return Int(prefix[prefix.index(prefix.startIndex, offsetBy: sequencePrefix.count)..<end])
    }

    /** Whether the digest at the end of `payload` matches the bytes before it. */
    public static func intact(_ payload: Data) -> Bool {
        guard payload.count >= digestBytes else { return false }
        let body = payload.prefix(payload.count - digestBytes)
        return Data(SHA256.hash(data: body)) == payload.suffix(digestBytes)
    }
}
