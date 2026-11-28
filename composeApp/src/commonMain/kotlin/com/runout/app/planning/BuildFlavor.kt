package com.runout.app.planning

/** True in debug builds; always false in release builds so diagnostic timing logs stay silent. */
internal expect fun isDebugBuild(): Boolean
