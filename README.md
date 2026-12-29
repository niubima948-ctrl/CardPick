# 导片 (CardPick)

一款面向相机直出玩家的 Android 极速选片、无损导片与 Sony α7C 插件管理工具。

[![Release](https://img.shields.io/github/v/release/niubima948-ctrl/CardPick?label=Release)](https://github.com/niubima948-ctrl/CardPick/releases/latest)
[![Platform](https://img.shields.io/badge/Platform-Android-3DDC84)](https://github.com/niubima948-ctrl/CardPick)
[![Tech](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF)](https://github.com/niubima948-ctrl/CardPick)

---

## 为什么要做「导片」？

这个项目的起点其实很纯粹：

一开始我给自己的 Sony α7C 刷了龙门大佬（[@waisiwei17](https://github.com/waisiwei17/sony-a7c-open-plugin)）的开源插件，用上了各种胶片滤镜之后，很多场景直接 JPG 直出就很好看，终于不用每次出去玩回家都得开电脑导图、做后期再发手机了。

但真正想在外面随时出片时，又卡在了传图这一步：
- 适配初代 α7C 的索尼官方 Imaging Edge Mobile 体验实在难用，连得慢、传得也慢；
- 干脆直接拔卡用读卡器插手机导吧，结果我的小米 15 在系统 OTG 上毛病一堆，经常要么干脆读不出来，要么导出卡住。

于是我就萌生了一个很直接的想法：**能不能自己做一个软件，拍完照直接往相机或读卡器上一插，挑出满意的照片往手机里一导，当场就能发朋友圈和小红书？** 这就是「导片 (CardPick)」最初的雏形。

写着写着，顺手的念头一个接一个冒了出来：
- 后来觉得每次插件更新都得找电脑插卡太麻烦，干脆把**手机端插件管理与一键更新**也做进了 App；
- 没想到做完插件更新功能后，被龙门大佬看到了并主动联系了我。聊着聊着又冒出了新点子——直接在 App 里读取并识别每张照片套用的滤镜，顺便把**多样式质感水印**也一起做了上去，这下直出导出发小红书、朋友圈看着高级多了；
- 再到现在的 `v2.8.1`，又陆续补齐了手机端快门音工坊、应用内检查更新、Material 3 Expressive 固定双主题配色、USB 极简二选一与 `.xmp` 无感直写、16KB 内存页对齐、SD 卡精选复制与安全清理工作区、上游 `v1.2.0` 实验性插件必读说明页与模块管理，以及与 [@waisiwei17](https://github.com/waisiwei17) 共建的 **α7C 单线 USB 联机监看与不拔卡导图（Mode 2）**。

这也是我**第一次真正意义上用 Vibe Coding 的方式，和 Gemini 一起从零磨出来的软件**。它不追求大而全，只希望能把「拍完 → 插卡 → 选片 → 出片」这条链路做到足够顺手。

---

## 核心功能

### 1. OTG 极速直连、高效选片与 SD 卡安全整理
- **极简二选一读写模式**：提供「系统挂载 / USB 直连」纯粹二选一——内置用户态 USB BOT/SCSI 与 FatFs 引擎，绕过部分机型（如小米 15）系统 OTG 挂载不稳定、读不出卡的问题，并针对插卡授权防重复弹窗与主线程零阻塞做了深度优化。
- **清爽导片流**：支持 JPG / RAW 关联筛选、只导 JPG、无损导入系统相册，并保留完整拍摄元数据。
- **SD 卡精选复制与安全清理**：支持将挑出的照片通过系统挂载或 USB 直驱原生流式复制到卡内 `CardPick_Picked` 精选文件夹，并提供带路径隔离与加锁保护拦截的 SD 卡存储概览与安全清理工作区。
- **高效挑图工具**：支持连拍折叠与识别、双图对比（固定图 A 锚点、零黑闪切换）、星级筛选、`.xmp` 评星实时异步直写与全屏手势流畅交互。

### 2. α7C 单线 USB 联机监看与不拔卡导图（实验性 · Mode 2）
- **免拔卡单线闭环**：适配 Sony α7C 一代 FW `2.00` + `NativeT.mod`，一根 USB-C 线在「电脑遥控」模式下同时完成实时监看、遥控拍摄与只读浏览/导出 SD 卡内照片，完全不触碰既有 OTG/FatFs 主链路。
- **M3E 液滴分裂入口与三态横屏暗房**：插上相机后从底部三选一导航胶囊左侧以水滴分裂动效弹出相机快捷气泡，点击后容器形变展开至原地横屏沉浸式暗房（实时监看 / 大图缩放 + 左侧 Live View 小窗 / 三列快速滚动网格），JPG 导出落盘后自动本地解码回填高清预览。

### 3. α7C 滤镜识别与多样式水印导出
- **滤镜自动还原**：直接读取卡内 `SD:/ZVC/LOOK_LOG.TSV`，自动匹配照片对应的滤镜与品牌标识。
- **自定义滤镜包兼容**：支持自定义 `.bin` 滤镜包的品牌英文前缀自动识别与去重（Fujifilm / Ricoh / Kodak / Hasselblad / Sony / Nikon 等），完整兼容 `a7c_extra_11.bin` 槽位映射。
- **中英文滤镜名切换**：内置 1~18 槽水印滤镜支持在英文原名（如 `Classic Chrome`）与中文名（如 `经典正片 CC`）间自由切换，实时预览与最终导出完全一致。
- **多种质感水印样式**：内置白框画廊（固定 1× 构图）、通透环境毛玻璃框/流光框、悬浮与双角样式；升级高清 Nikon 品牌标，统一实时预览与最终导出的柔和投影质感，并对未知品牌与无滤镜场景提供优雅兜底，支持自定义导出分辨率与 EXIF 保留导出。

### 4. Sony α7C 插件工具箱 & 端侧快门音工坊
- **免电脑管理插件**：在手机端直接管理 SD 卡上的滤镜（`ZVC/`）、快门音（`SOUNDS/`）与插件模块（`mods/`），支持在线拉取插件更新（GitHub 官方源优先 + 国内镜像加速 + 校验机制）。
- **端侧快门音转换工坊**：无需电脑、零 FFmpeg 依赖，基于 Android 原生解码器直接读取本地常见音频（WAV / MP3 / M4A / OGG / FLAC 等，10 秒安全截取窗口），支持波形可视化裁切、自动去除片头静音、24 kHz Sony SDS ADPCM 编码打包、**原片段与 `.bin` 真实效果双路试听**，转换后可直接保存到本地素材库或一键写入 SD 卡 `SOUNDS/`。

### 5. 应用内更新与双语体验
- **安全应用内更新**：对接 GitHub Releases，支持官方源优先、国内镜像与 `releases.atom` 双级兜底；下载完成后强制执行 **SHA-256 完整性校验**，校验通过才放行安装，并针对小米澎湃 OS 做了未知来源安装授权引导闭环。
- **M3E 固定双主题与中英双语**：基于 **Material 3 Expressive** 构建，采用「陶瓷冷白 / 标准深炭灰」固定双主题配色体系与语义色规范，支持简体中文与 English 界面无缝切换；移除冗余 MediaPipe 依赖，全面达成 **16KB 内存页对齐**合规瘦身。

---

## 下载与安装

1. 前往本仓库的 [Releases 页面](https://github.com/niubima948-ctrl/CardPick/releases/latest) 下载最新的 `CardPick-v2.8.1.apk`。
2. （可选）下载同页面的 `SHA256SUMS.txt` 或 `.sha256` 文件，核对安装包哈希值以确保文件完整。
3. 在手机上安装 APK；如后续使用应用内更新，在小米澎湃 OS 等系统上按引导为「导片」开启一次「允许安装未知应用」即可。

---

## 从源码构建

项目基于 Kotlin、Jetpack Compose（Material 3 Expressive）与 C/JNI（FatFs）构建，需 **JDK 17** 与 Android SDK / NDK 环境。

```bash
# 运行全部单元测试
./gradlew testDebugUnitTest

# 构建 Debug 安装包
./gradlew assembleDebug
```

如需构建正式签名 Release 包，请在项目根目录提供本地 `keystore.properties`（或配置 `CARDPICK_STORE_FILE`、`CARDPICK_STORE_PASSWORD`、`CARDPICK_KEY_ALIAS`、`CARDPICK_KEY_PASSWORD` 环境变量），然后执行：

```bash
./gradlew assembleRelease
```

---

## 致谢

- 特别感谢龙门大佬（[waisiwei17/sony-a7c-open-plugin](https://github.com/waisiwei17/sony-a7c-open-plugin)）的 Sony α7C 开源插件、滤镜生态与 MIT 协议快门音转换规范，以及在开发过程中的热心交流与建议。
- 感谢 Gemini 在整个 Vibe Coding 过程中的全程陪伴与协助。

## 开源协议

本项目遵循 **PolyForm Noncommercial License 1.0.0** 协议（详见仓库根目录 [`LICENSE`](LICENSE) 与 [`NOTICE`](NOTICE)），仅限非商业用途。
