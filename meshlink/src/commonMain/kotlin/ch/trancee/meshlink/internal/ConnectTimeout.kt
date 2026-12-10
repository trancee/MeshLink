package ch.trancee.meshlink.internal

/**
 * How long a central waits for a connection attempt before it gives up (ADR 0009 decision 4).
 * Android's stack ends an attempt it cannot complete with status 147 after about 30 s, but a vendor
 * stack can drop one without any callback, and CoreBluetooth never ends one by itself.
 */
internal const val CONNECT_TIMEOUT_MILLIS: Long = 30_000

/**
 * How long an Android central's connection attempt may stay pending while it still hears its peer
 * advertising (D-78). A controller that hears the peer this long after the attempt began has stopped
 * initiating: the slowest of 156 connections in ticket 62's traces completed 2.6 s after the request.
 */
internal const val CONNECT_HEARD_GRACE_MILLIS: Long = 5_000
