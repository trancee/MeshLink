package ch.trancee.meshlink.internal

/**
 * How long a central waits for a connection attempt before it gives up (ADR 0009 decision 4).
 * Android's stack ends an attempt it cannot complete with status 147 after about 30 s, but a vendor
 * stack can drop one without any callback, and CoreBluetooth never ends one by itself.
 */
internal const val CONNECT_TIMEOUT_MILLIS: Long = 30_000
