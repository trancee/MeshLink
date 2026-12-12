# Test your app without phones

MeshLink ships a fake mesh for your app's own tests. Nodes on it find each other, link and exchange messages without Bluetooth, so a unit test can check what your app sends and how it copes when a peer goes out of reach. This guide sets up two nodes, checks a delivery and tests a lost connection. It assumes you know how to configure and start a node, as in [Get started](../tutorials/get-started.md).

## Add the testing library

In Kotlin, add `meshlink-testing` to your tests. It brings `kotlinx-coroutines-test` with it, which provides `runTest`.

```kotlin
dependencies {
    testImplementation("ch.trancee.meshlink:meshlink-testing:0.1.0")
}
```

In a Kotlin Multiplatform module, put it in `commonTest.dependencies` instead.

Android JVM tests (`test`, or `androidHostTest` in a Kotlin Multiplatform module) run MeshLink's crypto natively. `meshlink-testing` carries that native library for macOS on Apple silicon and for Linux x86_64 only; on another computer the test fails with an `UnsatisfiedLinkError` that names the supported hosts.

In Swift, add the `MeshLinkTesting` library of the `https://github.com/trancee/meshlink-swift` package to your test target. Write the app code you test against the `MeshNode` protocol (`any MeshNode`), not against `MeshLink`, so a test can hand it a fake node.

## Build a mesh

Create the mesh, add one node per phone, and put the nodes in reach of each other. Nodes start out of reach. Collect the receiving node's messages the way your app does: a message counts as `Delivered` only once the app on the receiving node takes it.

<!-- region: meshlink-testing/src/commonTest/kotlin/ch/trancee/meshlink/docs/TestYourAppTest.kt#fake-mesh -->
```kotlin
val mesh = VirtualMesh(this)
val config =
    meshLinkConfig(Preset.OfflineChat, SecurityProfile.Classical) {
        meshId = "Test mesh"
    }.build()
val alice = mesh.node(config)
val bob = mesh.node(config)
val inbox = mutableListOf<ReceivedMessage>()
backgroundScope.launch { bob.messages.collect { inbox += it } }
mesh.connect(alice, bob)
alice.start()
bob.start()
mesh.advance(30.seconds)
```

<!-- region: tools/swiftpm-consumer/Tests/MeshLinkKitConsumerTests/HowToTests.swift#fake-mesh -->
```swift
let mesh = FakeMesh()
let config = try meshLinkConfig(preset: Preset.OfflineChat.shared, securityProfile: SecurityProfileClassical.shared) {
    $0.meshId = "Test mesh"
}.build()
let alice = mesh.node("Alice", config: config)
let bob = mesh.node("Bob", config: config)
mesh.connect(alice, bob)
try await alice.start()
try await bob.start()
```

In Kotlin, `VirtualMesh` takes the `TestScope` of `runTest` and runs real nodes in virtual time: nothing happens until you call `advance`, and 30 seconds is enough to find a neighbor and link. Close every node before the test ends. `connect` takes an optional `rssi`, -60 by default, which sets the peer's proximity.

In Swift, `FakeMesh` is a model of the mesh, not the real nodes. It runs on the main actor, so mark the test class `@MainActor`. Messages move as soon as you send them, and `advance(by:)` only moves the clock that message lifetimes use.

## Check what your app sends

Send from one node and read the message on the other:

<!-- region: meshlink-testing/src/commonTest/kotlin/ch/trancee/meshlink/docs/TestYourAppTest.kt#deliver -->
```kotlin
val bobId =
    alice.peers.value
        .single()
        .nodeId
val result = alice.send(bobId, "Hello".encodeToByteArray())
mesh.advance(30.seconds)
val status = (result as SendResult.Accepted).message.status.value
val text = inbox.single().payload.decodeToString()
```

<!-- region: tools/swiftpm-consumer/Tests/MeshLinkKitConsumerTests/HowToTests.swift#deliver -->
```swift
guard case .accepted(let message) = try alice.send(Data("Hello".utf8), to: bob.id) else {
    throw CancellationError()
}
var inbox = bob.receivedMessages.makeAsyncIterator()
let received = await inbox.next()
let text = String(decoding: received!.payload, as: UTF8.self)
let status = message.status
```

The status is `Delivered` and the text is `Hello`. If the status stays `Sent`, nothing collects the receiving node's messages. In Swift, a `FakeMeshNode` also lists every message that reached it in `arrived`, whether or not the app took it.

To test cancellation while the Swift sender's queue is full, leave the receiver's messages unread and cancel the task calling `awaitSendCapacity()`. The cancelled task throws `CancellationError` without waiting for the receiver; other tasks can still wait for room.

## Test a lost connection

Take the nodes out of reach, send, then bring them back:

<!-- region: meshlink-testing/src/commonTest/kotlin/ch/trancee/meshlink/docs/TestYourAppTest.kt#lost-link -->
```kotlin
mesh.disconnect(alice, bob)
val result = alice.send(bobId, "Are you there?".encodeToByteArray())
mesh.advance(30.seconds)
val status = (result as SendResult.Accepted).message.status
val whileApart = status.value

mesh.connect(alice, bob)
mesh.advance(2.minutes)
val onceTogether = status.value
```

<!-- region: tools/swiftpm-consumer/Tests/MeshLinkKitConsumerTests/HowToTests.swift#lost-link -->
```swift
mesh.disconnect(alice, bob)
guard case .accepted(let message) = try alice.send(Data("Are you there?".utf8), to: bob.id) else {
    throw CancellationError()
}
let whileApart = message.status

mesh.connect(alice, bob)
var inbox = bob.receivedMessages.makeAsyncIterator()
_ = await inbox.next()
let onceTogether = message.status
```

While the nodes are apart, the message is `Held`. Once they are in reach again, it is `Delivered`. If it outlives its lifetime first, it becomes `Expired`; see [Send messages and read receipts](send-messages.md) for every status.

The Kotlin mesh runs the real protocol, so a node in a larger `VirtualMesh` reaches peers through others. The Swift fake lists only neighbors as peers, but delivers to any node it can reach through linked nodes.
