<div align="center">

<img src="docs/assets/tb.png" width="120" alt="Blutter for Android"/>

# Blutter for Android

**在 Android 手机上本地分析 Flutter APK —— 无需电脑，无需 Root**

[![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B-3DDC84?logo=android&logoColor=white)]()
[![ABI](https://img.shields.io/badge/ABI-arm64--v8a-2196F3?logo=android&logoColor=white)]()
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.10-7F52FF?logo=kotlin&logoColor=white)]()
[![Dart Engine](https://img.shields.io/badge/Dart%20Engine-3.12.1-0175C2?logo=dart&logoColor=white)]()
[![Release](https://img.shields.io/github/v/release/daozhang66/FlutterBlutter?color=F97316)](https://github.com/daozhang66/FlutterBlutter/releases/latest)
[![Download](https://img.shields.io/badge/Download-APK-3DDC84?logo=android&logoColor=white)](https://github.com/daozhang66/FlutterBlutter/releases/latest)
[![Stars](https://img.shields.io/github/stars/daozhang66/FlutterBlutter?style=social)](https://github.com/daozhang66/FlutterBlutter/stargazers)

</div>

---

## 📖 简介

[Blutter](https://github.com/worawit/blutter) 是知名的 Flutter 逆向分析工具，本项目把它完整搬进了 Android 手机：

选择一个 Flutter 应用，App 会自动识别其 Dart 版本，调用内置引擎完成反编译，导出汇编代码、对象表与 Frida 脚本。若缺少对应版本，则启动内置的 Mini Termux（Proot + Clang）在设备端自动下载源码、编译并缓存引擎——**整个过程都在手机上完成**。

## ✨ 特性

- 📱 **端上闭环**：选 APK → 识别 Dart 版本 → 反编译 → 导出结果，无需电脑
- 🔍 **自动识别**：Dart 版本、snapshot hash、compressed-pointers 一键检测
- ⚙️ **智能引擎管理**：内置 Dart 3.12.1 引擎；缺失版本自动在设备端编译，兼容版本组缓存复用
- 📂 **方便选取**：自定义 APK 文件选择器 + 已安装应用搜索
- 🧵 **稳定后台**：前台服务 + WakeLock + 实时日志，支持取消与中断后重试
- 💾 **状态可恢复**：任务输入与检测结果落盘，不依赖 Activity 内存状态
- 📤 **结果齐全**：`asm/`、`objs.txt`、`pp.txt`、Frida 脚本与打包 ZIP

## 🚀 使用流程

1. 选择 APK 文件或搜索已安装的应用
2. App 提取 Flutter / Dart 元数据
3. 命中内置或缓存引擎直接分析；缺失则自动在设备端编译（首次需 ≥ 3 GiB 可用空间）
4. 在 Proot 环境中完成分析，导出结果 ZIP

## 📲 环境要求

- Android 8.0+ · arm64-v8a
- 侧载安装 APK（targetSdk 固定为 28 以保留 Termux 模式执行能力，不适用于 Google Play 发布）
- 首次构建缺失引擎需至少 3 GiB 可用空间，之后相同兼容版本直接复用缓存

## 🛠️ 从源码构建

```bash
# 1. 克隆（rootfs.zip 走 Git LFS，需先安装 git-lfs）
git clone https://github.com/daozhang66/FlutterBlutter.git

# 2. 单元测试
./gradlew :engine:api:test :core:model:test :core:files:testDebugUnitTest

# 3. 打包 Debug APK
./gradlew :app:assembleDebug
```

APK 输出路径：`app/build/outputs/apk/debug/app-debug.apk`

完整的工具链构建说明（Mini Termux rootfs、50 个锁定包等）见 **[docs/BUILD.md](docs/BUILD.md)**。

## ⚠️ 免责声明

本项目仅供**学习研究与授权安全测试**使用，请勿用于分析你没有合法权益的目标，由此产生的后果由使用者自行承担。

## 🙏 致谢

- [worawit/blutter](https://github.com/worawit/blutter) — Flutter / Dart 逆向分析核心
- [dedshit/blutter-termux](https://github.com/dedshit/blutter-termux) — Termux 环境下的构建思路
- [Termux Packages](https://github.com/termux/termux-packages) — Mini Termux rootfs 基础

---

<div align="center">

如果这个项目对你有帮助，欢迎点一个 ⭐

</div>
