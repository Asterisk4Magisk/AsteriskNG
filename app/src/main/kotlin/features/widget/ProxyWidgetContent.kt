// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package features.widget

internal enum class ProxyWidgetBackground {
    On,
    Off,
    Error,
    Processing,
}

internal enum class ProxyWidgetLabel {
    Connecting,
    Disconnecting,
    Error,
    Node,
    NoServer,
}

internal enum class ProxyWidgetDescription {
    Connecting,
    Disconnecting,
    Error,
    RunningWithNode,
    Running,
    Stopped,
    Unknown,
}

/**
 * The widget's visible state, independent of Android views and resources.
 *
 * Busy (connecting/disconnecting) always wins over a stale error or a running snapshot: while the
 * toggle is in flight the widget must show the progress state, not momentarily fall back to the
 * previous state.
 */
internal data class ProxyWidgetContent(
    val background: ProxyWidgetBackground,
    val label: ProxyWidgetLabel,
    val description: ProxyWidgetDescription,
    val showProgress: Boolean,
    val showErrorBadge: Boolean,
)

internal fun proxyWidgetContent(
    running: Boolean?,
    nodeName: String?,
    hasError: Boolean,
    processing: ProxyWidgetProcessing?,
): ProxyWidgetContent {
    val background = when {
        processing != null -> ProxyWidgetBackground.Processing
        hasError -> ProxyWidgetBackground.Error
        running == true -> ProxyWidgetBackground.On
        else -> ProxyWidgetBackground.Off
    }
    val label = when {
        processing == ProxyWidgetProcessing.Connecting -> ProxyWidgetLabel.Connecting
        processing == ProxyWidgetProcessing.Disconnecting -> ProxyWidgetLabel.Disconnecting
        hasError -> ProxyWidgetLabel.Error
        nodeName != null -> ProxyWidgetLabel.Node
        else -> ProxyWidgetLabel.NoServer
    }
    val description = when {
        processing == ProxyWidgetProcessing.Connecting -> ProxyWidgetDescription.Connecting
        processing == ProxyWidgetProcessing.Disconnecting -> ProxyWidgetDescription.Disconnecting
        hasError -> ProxyWidgetDescription.Error
        running == true && nodeName != null -> ProxyWidgetDescription.RunningWithNode
        running == true -> ProxyWidgetDescription.Running
        running == false -> ProxyWidgetDescription.Stopped
        else -> ProxyWidgetDescription.Unknown
    }
    return ProxyWidgetContent(
        background = background,
        label = label,
        description = description,
        showProgress = processing != null,
        showErrorBadge = hasError && processing == null,
    )
}
