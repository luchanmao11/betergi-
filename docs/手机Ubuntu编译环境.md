# 手机 Ubuntu 编译环境（arm64 / proot）

这台手机上搭好的 Android 编译环境，用来在没有电脑时验证 Kotlin/Java 是否能编过。

## 版本

| 组件 | 版本 / 路径 |
|---|---|
| JDK | OpenJDK 21.0.13 (`/usr/lib/jvm/java-21-openjdk-arm64`) |
| Gradle | 9.2.1 (`/opt/gradle-9.2.1/bin/gradle`，阿里云镜像下载) |
| Android SDK | `/root/android-sdk`（cmdline-tools 19.0） |
| platforms | android-36、android-36.1（手动解压） |
| build-tools | 36.0.0、36.1.0（手动解压） |
| platform-tools | 37.0.3（AGP 自动安装） |
| aapt2 | build-tools 36.1.0 的 x86_64 版，经 qemu 运行：`/root/tools/aapt2` |

## 关键点：aapt2 用 qemu 跑

arm64 上 Google 的 build-tools 只有 x86_64 可执行文件，直接执行会 `Exec format error`。
解决办法：

1. `dpkg --add-architecture amd64` + 安装 `libc6:amd64 libstdc++6:amd64`（qemu 需要的 x86_64 运行库）；
2. `/root/tools/aapt2` 是个包装脚本：
   ```sh
   #!/bin/sh
   exec qemu-x86_64-static -L / /root/android-sdk/build-tools/36.1.0/aapt2 "$@"
   ```
3. 构建时加 `-Pandroid.aapt2FromMavenOverride=/root/tools/aapt2`。

## 一键构建

```bash
/root/build-lite.sh
```

它会：临时去掉 `compileSdk` 的 `minorApiLevel=1`（本机 AGP 自动装 36.1 会目录冲突）→
`gradle :app:assembleDebug -PincludePathing=false` → 还原 build 文件 → 把 APK 拷到
`/sdcard/Download/DSH-Go/bettergi-pocket-lite-debug.apk`。

首次构建约 11 分钟（依赖下载另算），增量构建快很多。

## 限制

- **只能打精简版**：`includePathing=false` 时 `externalNativeBuild/CMake` 不启用。
  完整版需要 NDK 28.2 + CMake，而 NDK 的 linux 宿主工具链只有 x86_64，
  本机 arm64 无法直接编译 `app/src/main/cpp/party_classifier.cpp`。
- 打出来的 APK 是 **debug 签名**，装到手机上要覆盖安装的话需先卸载正式版（会清空数据）。
- 构建产物 45 MB 左右（含 OpenCV、MLKit，不含地图追踪资源与 ncnn）。

## 曾经踩的坑

- `apt install openjdk-21-jdk-headless` 在 proot 里会因 `/usr/share/man/man1` 不存在而 postinst 失败：
  `mkdir -p /usr/share/man/man1` 后 `dpkg --configure -a` 即可。
- dl.google.com 单线程很慢（30–300 KB/s），用 `aria2c -x8` 基本能到 4–10 MB/s；
  sdkmanager 自动安装很慢，可以直接解压官方 zip 到 SDK 目录（zip 校验 sha1 后）。
- AGP 会自动安装 `platforms;android-36.1`，如果目录已存在但不是它写的，会装到 `-2` 后缀目录并失败；
  精简构建用上面的脚本绕开即可。