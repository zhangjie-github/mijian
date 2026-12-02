# 密鉴 · Mijian

密鉴是一款开源的 Android 密码管理器，使用 Kotlin 与 Jetpack Compose 开发，兼容 KeePass 的 KDBX 数据库格式。界面参考了主流密码管理器的使用习惯，支持本地数据库、WebDAV 同步、系统自动填充、TOTP 与指纹解锁。

- 包名：`com.mijian.keepass`
- 版本：1.0.0
- 系统要求：Android 8.0（API 26）及以上
- 开源协议：GPL-3.0
- 仓库地址：https://gitee.com/zhangjie_mayun/mijian

## 功能特性

### 数据库与安全

- 支持 KeePass KDBX 3 / KDBX 4 数据库，兼容 Argon2、AES 等加密配置
- 主密码解锁，可选密钥文件（主密码 + 密钥文件）
- 指纹解锁：解锁成功后可为该数据库启用，凭据使用 Android Keystore 加密保存
- 应用进入后台立即锁定，返回时需重新解锁；解锁计算期间切到后台也不会保持解锁状态
- 启动时默认打开最近选择的数据库，可通过返回键回到数据库列表
- 敏感内容复制到剪贴板后 30 秒自动清除
- `allowBackup=false`，不集成统计或广告 SDK

### 条目管理

- 浏览、搜索（标题 / 账号 / 网址 / 备注 / 扩展字段）、按分组筛选
- 条目按标题排序，中文按拼音、英文按字母
- 新建、编辑、删除条目，支持跨分组移动
- 选择 69 个 KeePass 标准图标；数据库中的自定义图标可正确显示
- 自定义字段：支持字段名、值、保护开关，以及新增、修改、删除
- TOTP 验证码展示与复制
- 新建/编辑条目时内置密码生成器，可调整长度与字符集

### WebDAV 同步

- 支持 WebDAV 上传、下载与自动同步模式
- 可测试连接并查看云端文件信息
- 未打开任何数据库时，可直接填写 WebDAV 地址浏览远端目录，选择 `.kdbx` 下载并打开
- 每个数据库单独保存 WebDAV 配置

### 系统自动填充

- 实现 Android AutofillService，按应用包名与网址匹配账号
- 支持指纹认证后再填充
- 可选择账号后直接填写到目标应用的登录表单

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
| 语言与 UI | Kotlin 2.2.21、Jetpack Compose（BOM 2025.06.01）、Material 3 |
| 构建 | AGP 8.13.1、Gradle 8.14.5、JDK 17 |
| 数据库核心 | 复用 KeePassDX 的 `database` 与 `crypto` 模块（KDBX 解析、Argon2、原生加密） |
| 网络 | OkHttp 4.12（WebDAV PROPFIND / GET / PUT / HEAD） |
| 安全 | Android Keystore、BiometricPrompt、Bouncy Castle |
| 最低版本 | minSdk 26，compileSdk / targetSdk 36 |

## 项目结构

```text
.
├── app/                         # 应用层：Compose UI、ViewModel、WebDAV、自动填充
│   └── src/main/java/com/mijian/keepass/
│       ├── data/                # 数据库会话、WebDAV 客户端、加密配置存储
│       ├── autofill/            # AutofillService、解析、匹配与选择界面
│       ├── ui/                  # 页面、组件、主题
│       └── util/                # 指纹、密码生成器、剪贴板
├── database/                    # KeePassDX KDBX 数据库与加密实现（GPL-3.0）
├── crypto/                      # KeePassDX 原生加密库（JNI + CMake）
├── screenshots/                 # 功能截图
├── LICENSE                      # GPL-3.0
└── README.md
```

## 构建

### 环境要求

- JDK 17
- Android SDK 36
- Android NDK `28.2.13676358`
- CMake（构建 `crypto` 模块所需）
- 首次构建需联网下载 Gradle 与依赖

### 编译 Debug APK

```bash
git clone https://gitee.com/zhangjie_mayun/mijian.git
cd mijian

# Windows
gradlew.bat :app:assembleDebug

# macOS / Linux
./gradlew :app:assembleDebug
```

产物位置：

```text
app/build/outputs/apk/debug/app-debug.apk
```

当前工程未配置 Release 签名；如需发布，请自行添加签名配置并构建 `assembleRelease`。

## 使用说明

1. 导入数据库：首页点击「导入 KDBX 文件」，或在「从 WebDAV 打开」中连接远端并选择 `.kdbx`。
2. 解锁：输入主密码，或在设置中启用指纹后直接使用指纹解锁。
3. 新建 / 编辑条目：密码库右上角「+」新建；详情页铅笔按钮编辑。表单左上角图标可打开 69 个标准图标选择器。
4. 分组与搜索：密码库顶部切换分组，搜索框支持标题、账号、网址与备注。
5. WebDAV 同步：在数据库设置中填写服务器地址、远端路径、账号与应用密码，可测试连接、上传或下载。
6. 自动填充：进入「设置 → 自动填充」跳转系统设置，选择「密鉴」作为自动填充服务；在支持自动填充的应用中点击输入框即可看到账号建议。

## 安全说明

- KDBX 文件保存在应用私有目录，应用不会主动上传数据；云同步仅在用户配置 WebDAV 后发生。
- 指纹解锁凭据使用 Android Keystore 的 AES-GCM 密钥加密，密钥要求生物识别认证后才能使用。
- WebDAV 密码通过 `SecurePrefs` 使用 Keystore 加密保存。
- 主密码与派生密钥仅保留在内存会话中，锁定数据库时丢弃会话对象。
- 为兼容自建 WebDAV，应用允许 HTTP 明文连接（`usesCleartextTraffic=true`）；公网环境建议使用 HTTPS。

## 已知限制

- 自定义图标目前仅支持显示，暂不支持在应用内上传或替换；标准图标可修改。
- 新建 / 编辑表单暂不包含 TOTP 与附件编辑；已有条目的 TOTP 可正常展示与复制。
- 标准图标使用与 KeePass 图标语义一致的 Material 图标映射，并非 KeePass 原始位图。
- 仅支持 KDBX 3 / KDBX 4，不支持旧版 KDB。
- 暂未提供分组的新建、重命名与删除。
- 同一时间只保持一个数据库处于解锁状态。

## 致谢与许可

本项目的 KDBX 解析与加密能力基于 [KeePassDX](https://github.com/Kunzisoft/KeePassDX) 的 `database`、`crypto` 模块，遵循 GPL-3.0 协议。同时使用了 Bouncy Castle、OkHttp、AndroidX 与 Jetpack Compose 等开源项目。

本项目以 GPL-3.0 发布，完整协议见 [LICENSE](LICENSE)。本项目与 KeePass、KeePassDX 官方无隶属关系。
