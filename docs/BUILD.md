# 构建指南

## 环境要求

- JDK 17+ 与 Android SDK（compileSdk 36）
- Python 3（仅构建工具链时需要）
- 国内网络无需额外配置：仓库已在 `settings.gradle.kts` 内置阿里云 Maven 镜像

## 获取代码

`mini-termux-rootfs.zip`（约 229 MiB）通过 Git LFS 托管，克隆前确保本机已安装 git-lfs：

```bash
git lfs install
git clone https://github.com/daozhang66/FlutterBlutter.git
```

Gradle `preBuild` 会校验该资产存在；若 LFS 下载失败，可用下述脚本自行生成。

## 构建工具链（可选）

`tools/toolchain-lock.json` 锁定 Termux bootstrap 与 50 个原生包及其 SHA-256。生成脚本只在开发电脑上运行，手机端不会执行 `apt` 或 `pip`：

```powershell
python tools\build_toolchain.py `
  --output engine\native\src\main\assets\toolchain\mini-termux-rootfs.zip
```

产物压缩后约 229 MiB，解压后约 733 MiB，包含 Proot、Clang/LLVM、CMake、Ninja、Python、Git、ICU、Capstone、pyelftools 和 requests。

## 构建与测试

```powershell
.\gradlew.bat :engine:api:test :core:model:test :core:files:testDebugUnitTest
.\gradlew.bat :app:assembleDebug
```

APK 输出路径：`app/build/outputs/apk/debug/app-debug.apk`。

## 版本说明

`compileSdk` 为 36，`minSdk` 为 26，`targetSdk` 固定为 28，以保留 Termux 模式执行手机本地生成 ELF 的能力，不适用于 Google Play 发布。

## 已知限制

主机侧单元测试、Kotlin 编译、APK 打包与内容校验可在电脑上完成；Proot、Clang 与动态 ELF 的最终执行必须在 arm64 真机安装 APK 后验证。
