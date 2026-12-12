package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DiagnosticEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/** Reports the platform's background, Doze and suspension events while this radio session runs. */
internal fun CoroutineScope.watchLifecycle(
    port: PlatformPort,
    hub: DiagnosticsHub,
) {
    launch {
        onRise(port.background) { hub.report(DiagnosticEvent.BackgroundDiscoveryDegraded()) }
        onRise(port.doze) { hub.report(DiagnosticEvent.DozeActive()) }
        port.suspensions.collect { hub.report(DiagnosticEvent.AppSuspendedByOs(it)) }
    }
}

private fun CoroutineScope.onRise(
    flag: Flow<Boolean>,
    report: () -> Unit,
) = launch { flag.distinctUntilChanged().filter { it }.collect { report() } }
