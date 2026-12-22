package dev.freedive

// One owner for the floating controls and any work that must stop with them.
internal interface ActiveTask : AutoCloseable {
    // Only an already dispatched launch can outlive the source display geometry.
    val launchStrip: AgentStrip? get() = null
    val interval: VerifiedInterval? get() = null
    val reference: PointedControl? get() = null
    val returnPlace: ReturnPlace? get() = null
    val publicSearch: PublicSearchResult? get() = null
    val answeredAside: Boolean get() = false
    val verifiedArrival: ReturnPlace? get() = null
    val interruptionStatus: ExchangeStatus
    fun uses(session: ModelSession): Boolean
    fun start()
    fun prepareToType()
    fun windowProtected(window: SelectionSource)
    fun checkWindow()
    fun editorStarted()
    fun screenChanged(windowId: Int, window: Boolean, edited: Boolean = false)
}
