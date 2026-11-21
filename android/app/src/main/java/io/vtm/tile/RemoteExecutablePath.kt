package io.vtm.tile

/** Classifies remote paths without using the Android device's filesystem rules. */
internal object RemoteExecutablePath {
    enum class Kind { DEFAULT, POSIX, WINDOWS }
    private val drive=Regex("^[A-Za-z]:[\\\\/]")
    private fun windowsCharacters(value:String)=value.none{it.isISOControl() || it in "<>:\"|?*"}
    fun kind(value:String):Kind? {
        if(value.any{it=='\u0000' || it=='\r' || it=='\n'})return null
        if(value.isBlank())return Kind.DEFAULT
        if(value.startsWith("/"))return Kind.POSIX
        if(drive.containsMatchIn(value)) {
            return Kind.WINDOWS.takeIf{value.length>3 && value.last() !in "\\/" && windowsCharacters(value.substring(3))}
        }
        if(value.startsWith("\\\\")) {
            val parts=value.substring(2).replace('\\','/').split('/')
            return Kind.WINDOWS.takeIf{
                parts.size>=3 && parts[0] !in listOf("",".","..") && parts[1].isNotEmpty() &&
                    parts.last().isNotEmpty() && windowsCharacters(value.substring(2))
            }
        }
        return null
    }
}
