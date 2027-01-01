// swift-tools-version: 6.0
import PackageDescription

// The parts of the Swift lab app (`SwiftLabHost`, ticket 139) that need no radio: launch arguments, the
// numbered lab message, the results file and the pass rules of `swift-task-collection`. It imports no
// MeshLink, so `swift test --package-path labapp/ios/TaskLab` runs its tests on the Mac.
let package = Package(
    name: "TaskLab",
    platforms: [.iOS(.v15), .macOS(.v13)],
    products: [
        .library(name: "TaskLab", targets: ["TaskLab"]),
    ],
    targets: [
        .target(name: "TaskLab"),
        .testTarget(name: "TaskLabTests", dependencies: ["TaskLab"]),
    ]
)
