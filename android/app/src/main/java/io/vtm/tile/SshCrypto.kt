package io.vtm.tile

import com.jcraft.jsch.JSch

/** Use the bundled BC implementations even on Android versions without EdDSA JCE support. */
internal object SshCrypto {
    init {
        JSch.setConfig("ssh-ed25519", "com.jcraft.jsch.bc.SignatureEd25519")
        JSch.setConfig("ssh-ed448", "com.jcraft.jsch.bc.SignatureEd448")
        JSch.setConfig("keypairgen.eddsa", "com.jcraft.jsch.bc.KeyPairGenEdDSA")
        JSch.setConfig("xdh", "com.jcraft.jsch.bc.XDH")
    }
    fun newClient() = JSch()
}
