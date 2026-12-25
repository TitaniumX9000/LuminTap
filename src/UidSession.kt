package net.stellafield.lumintap

// Decisions are pure. AccessBackend commits them under its OEM transaction lock.
internal enum class UidSession {
    OFF, MANUAL, TEMPORARY, AUTO_WAKE, PREACTIVATED;

    val automatic get() = this == AUTO_WAKE || this == PREACTIVATED
    fun mayStop(expiring: Boolean) = automatic && (!expiring || this == AUTO_WAKE)

    enum class Change { KEEP, START, PROMOTE, SWITCH, STOP }
    fun plan(requested: Boolean, same: Boolean): Change = when {
        !requested -> if (this == PREACTIVATED) Change.STOP else Change.KEEP
        this == OFF -> Change.START
        !automatic -> Change.KEEP
        !same -> Change.SWITCH
        this == AUTO_WAKE -> Change.PROMOTE
        else -> Change.KEEP
    }

    companion object {
        fun from(active: Boolean, automatic: Boolean, temporary: Boolean, warm: Boolean) = when {
            !active -> OFF
            temporary -> TEMPORARY
            !automatic -> MANUAL
            warm -> PREACTIVATED
            else -> AUTO_WAKE
        }
    }
}
