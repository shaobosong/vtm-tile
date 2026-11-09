#!/usr/bin/env bash
set -euo pipefail
export PATH=/usr/bin:/bin:$PATH
export MSYS2_ARG_CONV_EXCL="-D"
root=$(cd "$(dirname "$0")/../.." && pwd)
ndk=$(cygpath -u "${1:?Pass the resolved NDK path}")
bin="$ndk/toolchains/llvm/prebuilt/windows-x86_64/bin"
test -f "$bin/clang.exe" || { echo "Invalid Android NDK: $ndk" >&2; exit 1; }
export PATH="$bin:$PATH"
# PATH starts with the selected NDK; avoid embedded quotes in CC because
# zlib expands it directly rather than through eval.
export CC="clang.exe --target=aarch64-linux-android28"
export AR=llvm-ar.exe
export RANLIB=llvm-ranlib.exe
build="$root/android/build/ssh"
sources=$(cygpath -u "$2")
prefix=$(cygpath -m "$build/prefix")
mkdir -p "$build/prefix"
cd "$sources/openssl"
if [ ! -f Makefile ]; then perl Configure linux-aarch64 no-shared no-tests no-asm --prefix="$prefix" --libdir=lib; fi
make -j2 build_libs > "$build/openssl-build.log" 2>&1
make install_dev >> "$build/openssl-build.log" 2>&1
cd "$sources/zlib"
if [ ! -f zconf.h ]; then ./configure --static --prefix="$prefix"; fi
# zconf.h ships in the archive; configure unless the archive Makefile was replaced.
if ! grep -q 'aarch64-linux-android28' Makefile; then ./configure --static --prefix="$prefix"; fi
make -j2 > "$build/zlib-build.log" 2>&1
make install >> "$build/zlib-build.log" 2>&1
cd "$sources/openssh"
if [ ! -f configure ]; then
 command -v autoreconf >/dev/null || { echo "Install MSYS2 autoconf and automake" >&2; exit 1; }
 autoreconf
fi
if [ ! -f Makefile ]; then
 ./configure --host=aarch64-linux-android --with-ssl-dir="$prefix" --with-zlib="$prefix" --without-pam --without-kerberos5 --without-libedit --without-ldns --disable-utmp --disable-utmpx --disable-wtmp --disable-wtmpx --disable-lastlog --disable-libutil --disable-strip --without-stackprotect --sysconfdir=/nonexistent --with-default-path=/system/bin --with-cflags="-Dfd_mask=int" --with-ldflags="-Wl,-z,max-page-size=16384" ac_cv_func_endgrent=yes ac_cv_func_readpassphrase=no ac_cv_header_sys_un_h=yes ac_cv_lib_crypt_crypt=no ac_cv_func_bzero=yes ac_cv_member_struct_passwd_pw_gecos=no > "$build/openssh-configure.log" 2>&1
fi
make -j2 ssh > "$build/openssh-build.log" 2>&1
mkdir -p "$root/android/app/src/main/jniLibs/arm64-v8a"
cp ssh "$root/android/app/src/main/jniLibs/arm64-v8a/libssh_exec.so"
"$bin/llvm-strip.exe" "$root/android/app/src/main/jniLibs/arm64-v8a/libssh_exec.so"

licenses="$root/android/app/build/generated/localAssets/licenses"
mkdir -p "$licenses"
cp "$sources/openssh/LICENCE" "$licenses/LICENSE-openssh.txt"
cp "$sources/openssl/LICENSE.txt" "$licenses/LICENSE-openssl.txt"
cp "$sources/zlib/README" "$licenses/LICENSE-zlib.txt"
"$bin/llvm-readelf.exe" -W -l -d "$root/android/app/src/main/jniLibs/arm64-v8a/libssh_exec.so" > "$build/ssh-elf-report.txt"
