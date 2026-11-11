package io.vtm.tile

internal enum class ConnectionPhase { IDLE, RUNNING, FINISHED }

/** Attempt identity prevents late completions from ending a newer connection. */
internal data class ConnectionAttempt(
    val generation:Long=0,
    val profile:LocalProfile?=null,
    val phase:ConnectionPhase=ConnectionPhase.IDLE,
    val reason:String?=null
) {
    fun start(profile:LocalProfile)=ConnectionAttempt(generation+1,profile.copy(environment=profile.environment.toList()),ConnectionPhase.RUNNING)
    fun finish(id:Long,reason:String)=if(id==generation && phase==ConnectionPhase.RUNNING)copy(phase=ConnectionPhase.FINISHED,reason=reason) else this
    fun cancel()=ConnectionAttempt(generation+1)
}

internal enum class ConnectionStage { CONNECTING, HOST_KEY, AUTHENTICATION, OPENING, ACTIVE }
