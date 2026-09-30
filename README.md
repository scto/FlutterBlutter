# Blutter for Android

在 Android 手机上本地分析 Flutter APK。App 会识别目标 Dart 版本，优先使用已内置或已缓存的 blutter 引擎；缺少引擎时使用 APK 内置的 Mini Termux、Clang 和构建工具自动下载源码、编译、缓存并继续分析。

## 当前能力

- arm64-v8a，Android 8.0 及以上。
- 自定义 APK 文件选择器和已安装应用搜索。
- 检测 Dart 版本、snapshot hash 与 compressed-pointers。
- 内置 Dart 3.12.1 引擎。
- 缺失版本自动构建，兼容版本组缓存并复用。
- 前台服务、WakeLock、实时日志、取消、中断后重试。
- 任务输入和检测结果落盘，不依赖 Activity 内存状态。
- 输出 `asm/`、`objs.txt`、`pp.txt`、Frida 脚本和结果 ZIP。

这是侧载版本。`compileSdk` 为 36，`minSdk` 为 26，`targetSdk` 固定为 28，以保留 Termux 模式执行手机本地生成 ELF 的能力，不适用于 Google Play 发布。

## 工具链

`tools/toolchain-lock.json` 锁定 Termux bootstrap、50 个原生包及 SHA-256。生成器只在开发电脑下载依赖，手机端不会运行 `apt` 或 `pip`：

```powershell
python tools\build_toolchain.py `
  --output engine\native\src\main\assets\toolchain\mini-termux-rootfs.zip
```

生成的 rootfs 压缩后约 229 MiB，解压后约 733 MiB，包含 Proot、Clang/LLVM、CMake、Ninja、Python、Git、ICU、Capstone、pyelftools 和 requests。Gradle `preBuild` 会校验该资产存在。

## 构建与测试

```powershell
.\gradlew.bat :engine:api:test :core:model:test :core:files:testDebugUnitTest
.\gradlew.bat :app:assembleDebug
```

APK 输出：`app/build/outputs/apk/debug/app-debug.apk`。

## 运行流程

1. 选择 APK 或已安装应用。
2. App 提取 Flutter/Dart 元数据。
3. `EngineManager` 查找精确版本或上游兼容版本组。
4. 缺失时解压 Mini Termux，更新 `dedshit/blutter-termux`，下载对应 Dart SDK 源码并编译。
5. 编译出的引擎和元数据原子写入应用缓存。
6. 引擎在 Proot 环境中分析 APK，结果打包为 ZIP。

首次构建要求至少 3 GiB 可用空间。后续相同兼容版本直接使用缓存。

## 验证边界

当前开发电脑没有连接 ADB 设备。主机单元测试、Kotlin 编译、APK 打包和 APK 内容校验可在本机完成；Proot、Clang 和动态 ELF 的最终执行必须在 arm64 真机安装 APK 后验证。
