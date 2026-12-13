# 导片（CardPick）v2.5.1

面向 Sony α7C 等微单摄影师的极简原生 Android 导片与 SD 卡管理工具（Kotlin + Jetpack Compose + Material 3）。支持手机通过 USB 读卡器高速选片、无损导入与星标评分，并内置 **Sony α7C 开源插件工具箱与一键在线更新**。

> **非商业声明与致谢**：本项目严格用于个人摄影与非商业交流。插件联动模块对接并致谢开源项目 [waisiwei17/sony-a7c-open-plugin](https://github.com/waisiwei17/sony-a7c-open-plugin)（PolyForm Noncommercial License 1.0.0）。本仓库不内置或二次打包任何预编译 `.mod` 或机身引导载荷。

## 核心功能

### 1. Sony α7C 插件工具箱（v2.5.0 / v2.5.1）
- **一键在线更新 `.mod` 插件**：自动检查 `waisiwei17/sony-a7c-open-plugin` 的 `releases.atom` 与 `SHA256SUMS.txt`，内置国内加速镜像（`ghfast.top`、`gh-proxy.org`、`hk.gh-proxy.org`，可在设置中自定义）并支持自动回退官方 `github.com`。
- **SD 卡插件与目录管理**：支持 `A7C_OFF` 临时禁用开关、一键初始化 `CROP/` / `SOUNDS/` / `ZVC/` 目录、`.mod` 列表查看与本地导入/删除。
- **滤镜与快门音管理**：支持 `ZVC/`（含 `ZVLOOK01` 文件头校验标识）与 `SOUNDS/` `.bin` 音效文件管理。

### 2. USB 读卡器高速导片与选片
- **USB 原生直驱引擎**：支持通过 OTG 读卡器高速读取 SD 卡 `DCIM/` 照片（兼容 exFAT）。
- **专业选片辅助**：对焦点叠加与 EXIF 信息面板、双图分屏同步缩放对比、连拍智能折叠与本地 MediaPipe 人像质量评估、XMP 星标评分与无损导入。

## 安全设计与代码审计指引

涉及网络请求与 SD 卡文件写入的核心代码均集中在以下文件，便于逐行审计：

| 模块 | 文件路径 | 安全机制说明 |
| :--- | :--- | :--- |
| 在线更新器 | `app/src/main/java/com/cardpick/app/data/A7cPluginUpdater.kt` | 仅请求上游 `releases.atom`、`SHA256SUMS.txt` 与对应 Release zip；强制校验 SHA-256；纯内存解压并拦截 Zip-Slip 路径穿越；无任何第三方统计或遥测 SDK |
| SD 卡插件仓库 | `app/src/main/java/com/cardpick/app/data/A7cPluginRepository.kt` | 仅读写 SD 卡根目录插件相关路径（`/mods/`、`/ZVC/`、`/SOUNDS/`、`/CROP/`、`A7C_OFF`）；批量写入采用原子 Safe Write Handoff 策略，绝不触碰固件分区或改动 `DCIM/` 原图 |
| 插件箱界面 | `app/src/main/java/com/cardpick/app/ui/PluginToolboxScreen.kt` | 所有破坏性或写入操作均有明确状态反馈与用户触发 |
| 单元测试 | `app/src/test/java/com/cardpick/app/data/A7cPluginUpdaterTest.kt` 等 | 涵盖更新解析、SHA-256 校验、Zip-Slip 防护、SD 卡仓库与 USB 协议等 66 项单元测试 |

## 本地构建与测试

```bash
# 运行全部单元测试
./gradlew testDebugUnitTest

# 构建 Debug APK
./gradlew assembleDebug
```

如需构建自签名 Release APK，在项目根目录新建 `keystore.properties`（已被 `.gitignore` 忽略，切勿提交到仓库）：

```properties
storeFile=/path/to/your-release.jks
storePassword=your_store_password
keyAlias=your_alias
keyPassword=your_key_password
```

然后执行 `./gradlew assembleRelease`。
