package io.vtm.tile

enum class TerminalInputMode(val storedValue: String, val label: String) {
    DIRECT("direct", "直接触控"), TRACKPAD("trackpad", "触摸板");

    fun toggled() = if (this == DIRECT) TRACKPAD else DIRECT

    companion object {
        fun decode(value: String?) = entries.firstOrNull { it.storedValue == value } ?: DIRECT
    }
}
