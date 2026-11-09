# Android SSH client build

Pinned OpenSSH 10.6p2, OpenSSL 3.5.6 and zlib 1.3.1 are exported from submodules by `../prepare-deps.py`. See [dependency maintenance](../patches/README.md). Only the SSH client is delivered.

Windows builds resolve NDK from `ANDROID_NDK_HOME`, Python from `VTM_PYTHON` or PATH, and MSYS2 Bash from `VTM_BASH` or PATH. Configure MSYS2 with make/perl and the standard shell utilities (cygpath, sed, awk, grep). Git Bash and WSL are not substitutes. No fixed installation directory is assumed. Run `./android/ssh/build.ps1`, or the normal APK entrypoint. The Bash helper receives the resolved NDK and prepared source paths directly. Output and logs are in `android/build/ssh/`.

Before configuring native sources, `toolchain.json` records the NDK path/revision and build script hash. An unrecorded legacy cache or changed identity is rejected with the exact prepared-source and output directories to move aside. No automatic cleanup is performed. After moving aside both directories, rerun preparation/build to obtain fresh sources. Keep existing logs if diagnosing a failure.

The client is installed as `libssh_exec.so`. VTM maps only the `ssh` executable name to the absolute APK-installed path supplied by the application. Explicit `-F /dev/null`, `UserKnownHostsFile`, `GlobalKnownHostsFile` and `-i` paths avoid system-account and Termux directories. The app retains normal host-key checking and stores imported private keys in its own files directory with mode 0600.

Device execution, password and passphrase interaction, host-key prompts, remote DirectVT frames and disconnect cleanup require Android device validation. Build success is not evidence of device validation.

Unknown-host confirmation in the Android app uses a native Android dialog. The
HOST_NEW branch in sshconnect.c sends the actual handshake host, port, key type
and SHA256 fingerprint over a per-connection abstract Unix socket. Fields are
UTF-8 with a four-byte big-endian length (1–4096 bytes); the first field is a
random connection token. The reply is one byte: 1 accepts, 0 rejects. The app
also checks the peer UID. Only OpenSSH writes known_hosts after acceptance;
changed keys still fail through its original strict-checking path.

The bridge is enabled only on Android with VTM_HOSTKEY_SOCKET/VTM_HOSTKEY_TOKEN
in the child environment. If either variable is present, bridge errors fail
closed. When both are absent, the original terminal prompt remains.
Passwords and private-key passphrases still use the terminal. No remote changes
or new network listener are needed. Pending confirmation belongs to the service,
survives Activity recreation, and is rejected when the connection is closed.

Android compatibility patches are applied in order to build copies by `../prepare-deps.py`: preserve Bionic sentinel attributes, erase memory through a volatile memset pointer, and disable unavailable resolver-state SSHFP lookup. DNS-based host trust is not used; normal hostname resolution remains available and host keys require known_hosts verification.
