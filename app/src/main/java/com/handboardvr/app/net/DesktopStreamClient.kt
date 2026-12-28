package com.handboardvr.app.net

/**
 * Modular protocol contract for future wireless PC-to-Phone spatial desktop streaming.
 * Intentionally kept clean and honest until the companion desktop host is released.
 */
interface DesktopStreamClient {
    val isConnected: Boolean
    val statusDescription: String
    fun connect(hostAddress: String, port: Int = 48123)
    fun disconnect()
}

class StubDesktopStreamClient : DesktopStreamClient {
    override val isConnected: Boolean = false
    override val statusDescription: String =
        "Desktop Link (Coming Soon): Companion streaming protocol is reserved for a future release."

    override fun connect(hostAddress: String, port: Int) = Unit
    override fun disconnect() = Unit
}
