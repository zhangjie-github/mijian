# 密鉴 · Mijian

密鉴是一款开源的 **Android + Windows 跨端密码管理器**，使用 Kotlin 与 Jetpack Compose / Compose Desktop 开发，兼容 KeePass 的 KDBX 3 / KDBX 4 数据库格式。两端共享纯 Kotlin/JVM 的 KDBX 编解码、加密、业务会话与 WebDAV 同步核心，支持本地数据库、WebDAV 冲突保护同步、TOTP 验证码、分组管理、系统自动填充与指纹解锁。

- 包名：`com.mijian.keepass`
- 版本：1.0.0
- 支持平台：Android 8.0（API 26）及以上 / Windows 10・11 x64
- 开源协议：GPL-3.0
- 仓库地址：https://gitee.com/zhangjie_mayun/mijian

## 功能特性

### 数据库与安全（双端共享核心）

- 支持 KeePass KDBX 3.1 / 4.0 / 4.1 数据库，兼容 AES-CBC、Twofish、ChaCha20 与 AES-KDF / Argon2d / Argon2id
- 支持主密码、密钥文件、主密码 + 密钥文件解锁
- Android 单密码库流：全应用有且仅有一个密码库，首次打开需导入本地 `.kdbx` / 从 WebDAV 导入 / 新建密码库后方可使用；已设置后启动直达主密码解锁页，启用指纹解锁时自动弹出指纹扫描
- 原子写入与自动备份：保存时先写同目录 `.tmp`、`fsync`、保留 `.bak` 再原子替换；写盘失败自动恢复备份并回滚内存状态
- 会话并发与代次保护：`Mutex` 串行化解锁/修改/保存/锁定，防止锁定后的旧任务覆写文件
- 敏感凭据最小暴露：密码与受保护自定义字段不常驻列表快照，按需读取并清零 `CharArray`；剪贴板复制后 30 秒比对自动清除
- 锁屏策略：Android 进程级后台立即锁定（`ProcessLifecycleOwner`），Windows 空闲 5 分钟自动锁定并返回该库解锁页
- 本机安全存储：Android 使用 Android Keystore + BiometricPrompt 保护指纹与 WebDAV 凭据；Windows 使用 DPAPI（`CryptProtectData`）加密保存 WebDAV 密码
- Android 配置 `allowBackup=false`，不集成统计或广告 SDK

### 条目与分组管理（Android & Windows）

- 浏览、搜索（标题 / 账号 / 网址 / 备注 / 标签 / 非受保护自定义字段）、按分组筛选
- 条目排序：支持中文拼音 + 英文 A→Z / Z→A / 最近修改 / 最近创建排序
- 新建、编辑、删除条目，支持跨分组移动
- 分组管理：支持新建分组（含子分组）、重命名分组与删除分组（带条目数二次确认）
- 自定义字段：支持字段名、值、保护开关的新增、修改、删除、按需显隐与复制；自动保护并保留 OTP、`KP2A_*` 与附件不丢失
- TOTP 一次性验证码：双端详情页实时展示倒计时、验证码与一键复制
- 内置可配置密码生成器：支持长度（8～64）、字符集开关、排除易混淆字符与实时熵值/强度评估
- 图标支持：Android 支持 69 个 KeePass 标准图标选择与自定义图标渲染；Windows 桌面端支持标准图标语义映射与数据库内嵌自定义图标渲染

### WebDAV 同步与冲突保护

- 支持 WebDAV 目录浏览（`PROPFIND`）、文件信息查询（`HEAD`）、下载（`GET`）与条件上传（`PUT` + `If-Match`）
- 冲突检测与防覆盖：基于 `ETag` / `Last-Modified` / 本地 SHA-256 基线检测双端并发修改或 HTTP `412` 竞态；发生冲突时不覆盖任意一方，自动保存云端冲突副本（`.conflict-<时间>.kdbx`）并由用户显式选择「覆盖云端」或「使用云端」
- Windows 桌面端从 WebDAV 打开后，编辑/分组变更自动触发冲突受保护的回传同步，并支持随时手动触发双向智能同步
- Android 支持按数据库单独保存 WebDAV 配置，支持智能同步、上传、下载与测试连接

### Android 系统自动填充

- 实现 `AutofillService`，按应用包名、网址及非受保护自定义字段匹配账号
- 支持指纹认证解锁后直接选择账号填充登录表单

## 界面截图

| 密码库 | 选择图标 | WebDAV 浏览 |
|:---:|:---:|:---:|
| <img src="screenshots/64_compact_list.png" width="240" /> | <img src="screenshots/68_icon_picker.png" width="240" /> | <img src="screenshots/22_webdav_listing.png" width="240" /> |

| 指纹解锁 | 自动填充 | 自定义字段 |
|:---:|:---:|:---:|
| <img src="screenshots/46_unlock_biometric.png" width="240" /> | <img src="screenshots/13_autofill_filled.png" width="240" /> | <img src="screenshots/88_detail_fields.png" width="240" /> |

## 技术栈

| 类别 | 技术 |
| --- | --- |
| 语言与 UI | Kotlin 2.2.21、Jetpack Compose（BOM 2025.06.01）、Compose Multiplatform 1.9.3（Desktop）、Material 3 |
| 构建 | AGP 8.13.1、Gradle 8.14.5、`gradle/libs.versions.toml`、JDK 17 |
| 加密与数据库核心 | `:crypto-api`（SPI）+ `:crypto-bc`（Bouncy Castle 1.84 / JCA）+ `:database-core`（去 Android 化的 KeePassDX KDBX 编解码器） |
| 网络 | OkHttp 4.12 + KXml2（WebDAV `PROPFIND` / `HEAD` / `GET` / 条件 `PUT`） |
| 平台安全 | Android Keystore / BiometricPrompt；Windows DPAPI（JNA 5.14） |
| 最低版本 | Android minSdk 26 / targetSdk 36；Windows 10/11 x64 |

## 项目结构

```text
.
├── crypto-api/                  # 纯 JVM 加密抽象与 SPI 注册（零外部依赖）
├── crypto-bc/                   # Bouncy Castle + JCA 加密实现（ServiceLoader 自动发现）
├── database-core/               # 纯 JVM KDBX 3.1/4.0/4.1 编解码器（无 android.* 依赖）
├── core/                        # 跨端共享业务层：会话/用例、原子写、排序搜索、密码生成、WebDAV 冲突同步
├── vault-kdbx/                  # 平台无关 KdbxVaultEngine（桥接 :core 与 :database-core）
├── platform-android/            # Android 平台适配：SAF 导入、Keystore、指纹、剪贴板、共享会话门面
├── platform-desktop/            # 桌面平台适配：路径、文件对话框、DPAPI 加密、剪贴板、同步基线存储
├── app/                         # Android 应用层：Compose UI、ID 路由 ViewModel、AutofillService
├── desktop-app/                 # Windows 桌面端：Compose Desktop 三栏界面与 MSI 打包配置
├── fixtures/                    # KDBX 3.1/4.0 多算法兼容性测试库
├── scripts/package-windows.sh   # Windows MSI 打包脚本
├── docs/                        # 多端架构演进与设计文档
├── gradle/libs.versions.toml    # 统一版本目录
├── database/ & crypto/          # 历史 KeePassDX Android/JNI 模块（已退出生产依赖，仅作参考）
├── crypto-spike/                # P0 阶段独立 JVM KDBX 解码器（供测试交叉验证）
└── LICENSE                      # GPL-3.0
```

## 构建与运行

### 环境要求

- JDK 17（运行桌面端可使用 JDK 17/21）
- 构建 Android 需 Android SDK 36
- 首次构建需联网下载 Gradle 与依赖

### 运行全量单元测试

```bash
# Windows
gradlew.bat :crypto-bc:test :database-core:test :core:test :vault-kdbx:test :platform-desktop:test

# macOS / Linux
./gradlew :crypto-bc:test :database-core:test :core:test :vault-kdbx:test :platform-desktop:test
```

### 构建 Android Debug APK

```bash
gradlew.bat :app:assembleDebug
```

产物位置：`app/build/outputs/apk/debug/app-debug.apk`（当前未配置 Release 签名，发布前请自行添加签名配置）。

### 运行与打包 Windows 桌面端

```bash
# 直接运行桌面端（可选传参打开指定 .kdbx）
gradlew.bat :desktop-app:run
gradlew.bat :desktop-app:run --args="D:\path\to\vault.kdbx"

# 生成桌面应用镜像与 Windows MSI 安装包
gradlew.bat :desktop-app:createDistributable -x downloadWix
bash scripts/package-windows.sh
```

详细打包环境说明见 [docs/multiplatform-migration-plan.md](docs/multiplatform-migration-plan.md)。

## 安全说明

- KDBX 文件仅保留在用户本地或应用私有目录，不会主动上传第三方服务器；云同步仅在用户显式配置 WebDAV 后发生。
- Android 指纹解锁凭据使用要求强生物认证的 Android Keystore AES-GCM 密钥加密；WebDAV 密码使用 Keystore（Android）或 DPAPI（Windows）加密保存。
- 主密码与派生密钥仅保存在内存会话中，锁定后释放并清零缓冲。
- 为兼容内网自建 WebDAV，Android 允许 HTTP 明文连接（`usesCleartextTraffic=true`）；公网环境建议使用 HTTPS。

## 已知限制

- 仅支持 KDBX 3 / KDBX 4，不支持旧版 KDB。
- 表单暂不支持新建/编辑附件与 TOTP 种子，以及上传替换自定义图标；已有附件、TOTP 与自定义图标在编辑保存后会完整保留。
- 桌面端暂不支持 Windows Hello 快速解锁与浏览器扩展自动填充。
- 同一时间只保持一个数据库处于解锁状态。
- 暂未配置正式的 Android Release Keystore 签名与 Windows Authenticode 代码签名。

## 致谢与许可

本项目的 KDBX 解析与加密能力基于 [KeePassDX](https://github.com/Kunzisoft/KeePassDX) 衍生改造，遵循 GPL-3.0 协议。同时使用了 Bouncy Castle、OkHttp、KXml2、JNA、AndroidX、Jetpack Compose 与 Compose Multiplatform 等开源项目。

本项目以 GPL-3.0 发布，完整协议见 [LICENSE](LICENSE)。本项目与 KeePass、KeePassDX 官方无隶属关系。
