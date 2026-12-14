# CardPick v2.5.4

面向 Sony α7C 等微单摄影师的极简原生 Android 读卡选片与 SD 卡管理工具（Kotlin + Jetpack Compose + Material 3）。支持手机通过 USB 读卡器高速选片、无损导入、`AspectCrop` 裁切图无缝预览与星标评分，并内置 **Sony α7C 开源插件工具箱与一键安全在线更新**。

> **开源协议与非商业声明**：本项目遵循 [`LICENSE`](LICENSE)（PolyForm Noncommercial License 1.0.0），严格用于个人摄影与非商业交流。插件联动模块对接并致谢开源项目 [waisiwei17/sony-a7c-open-plugin](https://github.com/waisiwei17/sony-a7c-open-plugin)（PolyForm Noncommercial License 1.0.0），详见 [`NOTICE`](NOTICE)。本仓库不内置或二次打包任何预编译 `.mod` 或机身引导载荷。

## 核心功能

### 1. Sony α7C 插件工具箱（v2.5.4 全面加固）
- **安全可信的一键在线更新**：
  - `SHA256SUMS.txt` 校验清单**优先直连 GitHub 官方源**；若官方超时回退第三方镜像，UI 明确标出风险来源并需用户确认后才继续。
  - 直接拉取并校验 `*-sd-boot.zip`，解压时严格仅提取 `*/sd_card_files/mods/*.mod` 与 `*/MANIFEST.sha256`（绝不触碰 `payloads/`、`vendor_usb/` 等无关目录），并内置国内加速节点与自定义镜像前缀支持。
- **纯 SHA-256 本地版本检测、自动备份与一键回滚**：
  - 保持 SD 卡纯净（不写入隐藏标记文件），通过逐文件 SHA-256 比对精准识别「已是最新」（禁用更新按钮）或列出待更新模块，兼容电脑脚本刷入的卡。
  - 更新前在手机私有目录自动原子备份当前 `mods/`，支持一键回滚；更新时自动比对并提示可按需清理的多余旧 `.mod`（单独标注可选 `SoftSkinMenu.mod` 防误删）。
- **相机固件级安全护栏**：
  - 完整校验 **SMOD v1/v2 68 字节文件头 + FNV-1a 32-bit**、`SD:/mods/` 硬上限（`<= 16` 个、`<= 600 KiB`）、`ZVC/*.bin`（`ZVLOOK01` + `64 B..512 KiB`）与 `SOUNDS/*.bin`（32 字节帧整数倍 + `<= 29,440 B`）。
  - 对核心模块 `MenuTouchFull.mod` / `LookPicker.mod` 实施删除硬拦截；删除或启用「柔肤菜单模块（实验）」(`SoftSkinMenu.mod`) 提供明确操作警告；写入 / 更新 / 删除 / 回滚后统一提醒拔电池冷启动生效。
- **手机端素材库与在线滤镜包通道**：
  - 内置手机本地素材库管理（默认 `Documents/CardPick/{ZVC,SOUNDS}`，支持 SAF 目录绑定与系统多选 `OpenMultipleDocuments`），支持多选单次写卡批量导入。
  - 「滤镜包」页签支持在线滤镜包列表，自动发现上游随包内置扩展滤镜及后续 `a7c-zvc-pack-*.zip` 独立在线滤镜包，支持安装 / 替换 / 卸载。

### 2. USB 读卡器高速选片与 `AspectCrop` 裁切图联动
- **USB 原生直驱引擎**：支持通过 OTG 读卡器高速读取 SD 卡照片（兼容 exFAT / FAT32），彻底绕过系统挂载不稳定问题。
- **`AspectCrop` 无损裁切图预览与联动**：自动识别 `SD:/CROP/` 机内无损裁切图并与 `DCIM/` 原图按文件名关联——网格卡片展示 `CROP` 徽章，全屏预览一键切换 **`原图 / 裁切`** 并支持随切随导（`_CROP.JPG`）、网格批量双份导入及联动删除。
- **专业选片辅助**：Sony MakerNote 对焦点叠加与 EXIF/直方图面板、双图分屏同步缩放对比、连拍智能折叠与本地 MediaPipe 人像质量评估、XMP 星标评分与无损导入。

## 安全设计与代码审计指引

涉及网络请求与 SD 卡文件写入的核心代码均集中在以下文件，便于逐行审计：

| 模块 | 文件路径 | 安全机制说明 |
| :--- | :--- | :--- |
| 在线更新器 | `app/src/main/java/com/cardpick/app/data/A7cPluginUpdater.kt` | `SHA256SUMS.txt` 优先直连 GitHub 官方源；严格校验 SHA-256；纯内存解包拦截 Zip-Slip，仅提取 `sd_card_files/mods/*.mod` / `sd_card_files/ZVC/*.bin` 与 `a7c-zvc-pack-*.zip`；无任何统计或遥测 SDK |
| SD 卡插件仓库 | `app/src/main/java/com/cardpick/app/data/A7cPluginRepository.kt` | 仅读写 SD 卡根目录插件路径（`/mods/`、`/ZVC/`、`/SOUNDS/`、`/CROP/`、`A7C_OFF`）；强制 SMOD/ZVC/SOUNDS 内容与 `16 个 / 600 KiB` 硬上限校验；核心模块删除硬拦截；原子 Safe Write Handoff 写后长度与 SAF 后缀复核 |
| 备份与素材库 | `app/src/main/java/com/cardpick/app/data/A7cModsBackupStore.kt`<br>`app/src/main/java/com/cardpick/app/data/A7cAssetLibraryStore.kt` | 手机私有目录原子备份与一键回滚，不污染 SD 卡；手机端 `Documents/CardPick/{ZVC,SOUNDS}` 与 SAF 素材库扫描及格式预检 |
| 插件箱界面 | `app/src/main/java/com/cardpick/app/ui/PluginToolboxScreen.kt` | 镜像信任确认、已是最新禁更新、多余旧模块汇总清理、柔肤警告与冷启动提示 |
| 单元测试 | `app/src/test/java/com/cardpick/app/data/A7cPluginUpdaterTest.kt` 等 | 涵盖 SMOD v1/v2 FNV-1a、硬上限拦截、镜像优先策略、`sd-boot.zip` 严格解包、ZVC 在线通道、备份恢复与裁切图关联等全量 JVM 单元测试 |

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
