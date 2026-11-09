# VTM Tile for Termux

完整的原生 `vtm-tile`，包含本地工作区、终端、SFTP 和私钥工具。交付物是 arm64 PIE ELF，直接在标准 Termux 内运行，无需 APK、root、proot 或 glibc。

最低 Android 9（API 28）：完整 SFTP/哈希子进程功能依赖该版本开始提供的 `posix_spawn`。仅支持 arm64；没有采用安卓远程客户端实现。

## 在 Windows 构建

```powershell
git submodule update --init --recursive
./termux/build.ps1
```

通过 `ANDROID_NDK_HOME` 指定 NDK。CMake、Ninja 和 Python 分别读取 `VTM_CMAKE`、`VTM_NINJA`、`VTM_PYTHON`，未设置时从 PATH 查找 `cmake.exe`、`ninja.exe`、`python.exe`；需要 CMake 3.22+、Python 3.12+。当前已验证 NDK r27c（27.2.12479018）。不要求 Unity 或特定安装目录，`-SharedRoot` 已移除。仍可使用 `-Ndk`、`-CMake`、`-Ninja` 指定路径，优先级高于环境变量；`-Jobs` 默认 1。独立构建不要求 JDK、SDK、Gradle 或 MSYS2。APK 完整环境示例见 [Android 构建](../android/README.md#构建)。

使用 Release 配置；主程序默认采用 `-O1 -g0`，可通过 `-Optimization 0/1/2/3/s/z` 调整。其他平台编译选项不变。主程序是大型单编译单元；本机 16 GB 内存且无分页文件时，即使关闭优化也会耗尽提交内存。已单独获准配置初始 16 GB、最大 24 GB 的系统分页文件，构建脚本本身不修改系统分页设置。

Lua 5.4.8 从固定的 submodule 导出，统一准备机制见 [Android 依赖说明](../android/patches/README.md)。Lua、C++ 运行库以及仓库内的 PuTTY/nettle 后端静态链接，Android 系统库仍动态链接。链接采用 16 KB 页对齐。

- `../android/build/third-party/`：按源码和补丁指纹隔离的依赖副本。
- `build/arm64-v8a/`：CMake 缓存、中间文件和未剥离符号的程序。
- `dist/arm64-v8a/`：可分发 ELF、SHA256SUMS、ELF 检查报告、工具版本与许可证。

三个目录均不提交 Git。清理时删除这三个目录即可；共享工具链仅被引用，不属于清理范围。无需 Java、Gradle 或 Android APK 构建。

## 安装与使用

将 `dist/arm64-v8a/vtm-tile` 传到手机。在 Termux 中将它复制到自己的私有目录，例如：

```sh
# 假设已经通过文件传输将程序放到 ~/vtm-tile
chmod +x ~/vtm-tile
~/vtm-tile
```

也可复制到 `$PREFIX/bin/vtm-tile`，之后执行 `vtm-tile`。共享存储（例如 `/sdcard`）不适合作为可执行文件运行目录；下载到共享存储后先复制到 Termux 私有目录。

程序沿用 `$HOME/.config/vtm` 配置及会话目录，系统配置从 `$PREFIX/etc` 读取；保留 Termux 正常设置的 `HOME`、`PREFIX`、`PATH`、`SHELL`、`TMPDIR` 环境变量。不另建一套 Termux 运行数据布局。

## 验证

已完成 NDK r27c / CMake 3.22.1 的 arm64 交叉编译及重复构建验证（第二次 Ninja 显示 `no work to do`）。产物为 AArch64 PIE，解释器 `/system/bin/linker64`，所有 LOAD 段按 16 KB 对齐；动态依赖仅 `libc.so`、`libm.so`、`libdl.so`。构建脚本自动检查这些属性并生成检查报告和 SHA256 摘要。

没有连接 Android 设备，以下运行验收尚未执行：

- 启动工作区、本地 shell、中文输入输出、横竖屏尺寸变化及分屏。
- 断开后重连会话、退出后子进程清理。
- 内置 SFTP、私钥工具和一次实际文件上传/下载。

交叉编译和 ELF 检查不等同于上述设备运行验证。Android 的后台进程限制仍适用。

