# 密鉴 Mijian：Windows + Android 多端改造方案

- 文档日期：2026-12-04（最新同步：2026-12-11）
- 当前分支：`master`
- 当前状态：
  - P0：已完成
  - P1：已完成
  - P2：已完成
  - P3：已完成
  - P4：核心收尾已完成（剩余 Windows Hello 可选与 Release/Authenticode 正式签名）
  - P5～P6：按需推进（`:ui-shared` 与正式发布签名）
- 改造原则：不重写 KDBX 编解码器；先共享 Kotlin/JVM 核心，再实现 Windows MVP，最后逐步统一 UI。

---

## 1. 背景与目标

密鉴 Mijian 当前是一个单 Android 应用，使用 Kotlin、Jetpack Compose 和 KeePassDX 衍生的 KDBX 解析模块。现有代码已经具备较完整的密码管理功能，但 `database` 和 `crypto` 模块深度依赖 Android API，无法直接在 Windows JVM 桌面端复用。

本轮改造目标是：

1. 保留 Android 现有能力与用户体验。
2. 新增 Windows 10/11 x64 客户端。
3. 两端共享 KDBX 编解码、加密/KDF、解锁、保存、搜索、WebDAV 等核心逻辑。
4. 保证 KDBX 3.1/4.0/4.1 数据在 Android、Windows、KeePassXC 之间可往返打开。
5. 将平台相关能力隔离到 Android/Desktop 适配层，避免业务层继续耦合 `Context`、`Uri`、Keystore 等 API。

### 1.1 Windows MVP 范围

Windows 第一版至少支持：

- 打开本地 `.kdbx` 文件
- 主密码、密钥文件、密码 + 密钥文件解锁
- 浏览分组、搜索、查看条目详情
- 新建、编辑、删除条目
- 保存回原 KDBX 文件
- 保存前备份、原子写入、失败恢复
- 剪贴板复制及 30 秒清理
- 手动锁定、空闲锁定
- 不依赖 Android SDK、NDK 或 Android `.so`

### 1.2 本期明确不做

- 不支持旧版 KDB
- 不做浏览器扩展
- 不做 Windows 自动填充
- 不做云账号、私有同步服务、实时协作、多用户
- 不在 MVP 做分组新建、重命名、删除
- 不在 MVP 做附件和 TOTP 编辑，但必须保证已有数据往返保存不丢失
- 不做 iOS/macOS
- 不第一轮全量迁入 Compose Multiplatform `commonMain`

---

## 2. 当前进展

### 2.1 P0：已完成

P0 已建立：

- `fixtures/kdbx/`：9 个 GPLv3 测试数据库，覆盖 KDBX 3.1/4.0、AES/Twofish/ChaCha20、AES-KDF/Argon2d/Argon2id、密钥文件、未压缩数据库和 OTP。
- `fixtures/kdbx/manifest.properties`：记录每个 fixture 的版本、算法、密码、密钥文件和预期内容。
- `:crypto-spike`：纯 JVM 加密与 KDBX 编解码 Spike。
- Spike 支持：
  - AES-CBC、AES-KDF
  - Twofish、ChaCha20
  - Argon2d、Argon2id
  - SHA-256、SHA-512、HMAC-SHA256
  - KDBX 3.1/4.0 头解析、块验证、解密和 Spike 级往返保存
- 8 个 Spike 测试全部通过。
- KDBX3 和 KDBX4 往返文件已使用 `pykeepass` 独立验证，可正确读出条目。
- Android Debug 构建回归通过。

### 2.2 P1：已完成

P1 已完成的基础工作：

- 新增 `:crypto-bc`：纯 JVM Bouncy Castle/JCA 加密实现。
- 新增 `:database-core`：从原 `database` 模块复制并剥离 Android API。
- 已确定排除的 Android UI/平台代码：
  - `model/**` 中的 UI 模型，保留必要的 `OtpModel`
  - `database/search/**`
  - `tasks/ActionRunnable.kt`
  - `utils/UriHelper.kt`
  - `utils/ParcelableUtil.kt`
  - `utils/ObjectNameResource.kt`
  - `database/element/SortNodeEnum.kt`
- 已建立 JVM 替代工具：
  - `Log`：JUL 日志
  - `Base64`：`java.util.Base64`
  - `Xml`：KXml2
  - `Color`：纯 Kotlin ARGB
  - `Uri`：`java.net.URI` + 查询参数解析

P1 收尾项（均已完成）：

- 清理剩余 Parcelable 残留：`database-core` 中已无 `Parcelable`、`Parcel` 或 `android.*` 引用。
- 修复 KDBX4 兼容性问题：保持连续加密、HMAC 块对齐 1 MiB、KDBX4 读取忽略可能过时的 Meta `<HeaderHash>`（详见 2.3）。
- 完成 `database-core` 全量编译。
- 增加基于真实 `Database` API 的 fixture 往返测试：9 个 fixture、多块 AES/Twofish/ChaCha20、过时 HeaderHash。
- Android 原 `database` 模块已回移修复，`:app:assembleDebug` 与模拟器端到端保存验证通过。

### 2.3 KDBX4 块格式（P0 结论更正）

P0 曾认为 KDBX4 的块数据是“逐块独立加密”。P1 对照 KeePassXC `Kdbx4Reader/Kdbx4Writer` 源码，并用 pykeepass、kdbxweb 交叉验证后确认该结论有误：

**KDBX4 的 payload 使用一条连续的 cipher 流加密，HmacBlockStream 只负责把密文切块并认证。**

正确格式如下：

- 头部之后依次写入 `SHA-256(header)` 和 `HMAC-SHA256(SHA512(0xFFFFFFFFFFFFFFFF || hmacKey), header)`。
- 明文 payload（inner header + XML）先压缩，再用同一 key/IV 连续加密。
- 连续密文按不超过 1 MiB 切块，每块写成：`HMAC(32) || ciphertextSize(4, LE) || ciphertext`。
- 块 HMAC key = `SHA512(blockIndex(8, LE) || hmacKey)`，HMAC 覆盖 `blockIndex || ciphertextSize || ciphertext`。
- 最后写入一个零长度终止块。

KDBX3 仍是 HashedBlock 后连续加密，不受影响。

**HeaderHash 兼容性**：KDBX4 的权威头部哈希是头部之后紧跟的 32 字节，XML Meta 中的 `<HeaderHash>` 是 KDBX3 遗留字段。部分写入器（如 pykeepass 4.2.0）在 KDBX4 中会保留旧值；KeePass/KeePassXC 对 KDBX4 不校验该字段。原 `database` 读取器会校验它，导致合法数据库被误报“密码或密钥文件不正确”。P1 已改为仅对 KDBX3 校验 Meta `<HeaderHash>`。

P1 实际修复内容：

- 保持 KDBX4 连续加密，未采用逐块独立加密。
- HMAC 块大小从 8 KiB 对齐为标准 1 MiB。
- 修正 `HmacBlockOutputStream.write(Int)` 写入固定 0 的问题。
- KDBX4 读取时忽略可能过时的 Meta `<HeaderHash>`，使用头部后的权威哈希。
- `crypto-spike` 参考实现同步改为连续加密/解密。

验证结果：

- 9 个 P0 fixture 通过真实 `Database` API 完成打开、保存、重新打开。
- AES/Twofish/ChaCha20 各生成 1.5 MB 未压缩多块数据库，完整 payload 往返成功。
- 增加“Meta HeaderHash 过时”回归用例。
- Android App 成功打开 pykeepass 生成的 1.5 MB 附件数据库，修改并保存后，pykeepass 能完整读出标题和 1.5 MB 附件。

### 2.4 P2：已完成

已完成：

- 新增 `:core` Kotlin/JVM 模块，作为后续共享业务层的基础。
- 实现 `AtomicFileWriter`：同目录 `.tmp`、flush/fsync、`.bak` 备份、优先 `ATOMIC_MOVE + REPLACE_EXISTING`，替换失败时恢复备份。
- Android `VaultRepository.save` 已切换到 `AtomicFileWriter`，不再使用手写 `.saving` 临时文件逻辑。
- 新增共享会话层：
  - `VaultRepository` 接口、`VaultState`、`UnlockCredential`、`SaveOptions`、`VaultEngine`、`VaultRepositoryImpl`。
  - `StateFlow` 状态：`Locked / Unlocking / Unlocked / Error`。
  - `Mutex` 串行化解锁、保存与锁定。
  - 每次解锁/锁定递增 generation；保存提交前校验会话代次，旧会话不能覆盖新文件。
  - `UnlockCredential` 在解锁结束后清零密码与密钥文件数据。
- 新增 `:core` 单元测试，覆盖状态迁移、凭据清零、保存选项、锁定后拒绝保存、generation 递增和提交前取消。
- WebDAV 下载替换已改用 `AtomicFileWriter`。
- Android 已接入共享会话层：
  - `MijianApplication` 启动时初始化 `VaultRepository`。
  - `VaultRepository` 成为薄门面，解锁、保存、锁定委托给 `VaultRepositoryImpl`。
  - `AppViewModel` 与自动填充共用同一会话状态。
  - `AppViewModel` 订阅共享 `VaultState`：自动填充等其他入口解锁后主界面自动同步会话，会话被锁定时回到对应数据库的解锁页。
  - 后台锁定改为 `ProcessLifecycleOwner` 进程级观察：应用内 Activity 切换不再误锁共享会话，整个进程进入后台时仍清空界面并由 `MijianApplication` 锁定数据库。
  - 锁定时执行 `Database.clearAndClose` 和 `MasterCredential.clear`。
- 模拟器端到端验证：解锁 1.5 MB Argon2d 数据库、修改并保存（生成 `.bak`）、pykeepass 完整读出修改后的标题和 1.5 MB 附件，锁定后返回首页。
- 新增不可变 UI 模型：`GroupItem`、`EntryItem`、`VaultSnapshot`、`EntryDraft`、`FieldDraft`。
  - `VaultSnapshot` 提供分组子树、分组条目查询，UI 不再依赖平台可变对象。
  - `EntryDraft` 持有可清零的密码缓冲并实现 `AutoCloseable`；`standardIconId == null` 在更新时表示保持原图标，`groupId == null` 在更新时表示不移动分组。
- 条目用例上移到 `:core`：
  - `VaultEngine` 增加 `snapshot / createEntry / updateEntry / deleteEntry`。
  - `VaultRepository` 暴露对应 suspend API，`VaultRepositoryImpl` 在 `Mutex` 内执行“修改内存 → 保存 → 提交/回滚”。
  - 仅当保存成功才 `commit`；失败调用 `rollback` 恢复标题、密码、图标、分组和自定义字段，并在 `finally` 清零 `EntryDraft`。
- Android 接入：
  - `AndroidVaultEngine` 完成平台 `Entry/Group ↔ EntryItem/GroupItem` 映射及增删改实现。
  - `AppViewModel` 的新建、更新、删除全部改走共享用例，移除手写回滚代码。
- `:core` 单元测试扩展到 17 个，新增快照、创建/更新/删除的保存失败回滚、锁定后拒绝访问等覆盖。
- 模拟器端到端验证：更新条目、新建 `CORE-CREATE-TEST`、删除该条目均写回 1.5 MB 测试库；pykeepass 读出条目数 18 → 19 → 18，1.5 MB 附件保持完整，`.bak` 正常生成。
- 模拟器验证状态驱动：解锁测试库后按 Home 再返回，界面回到该库解锁页，确认进程级后台锁定与共享 `VaultState` 同步生效。
- Android 生产依赖从 `:database` 切换到 `:database-core`：
  - `:app` 改为依赖 `:database-core`，11 个 `com.kunzisoft.*` 引用零改动即编译通过；`loadData` / `saveData` / `clearAndClose` 签名完全一致。
  - 移除 `database-core` 中冗余的 `xmlpull:xmlpull:1.1.3.1`：`kxml2:2.3.0` 已内置 `org.xmlpull.v1.*` 四个类，两者同时进入 APK 会触发 `checkDebugDuplicateClasses`。
  - `:crypto`、`:database` 退出 Android 生产依赖链，APK 不再打包 JNI `.so`；加密改由 `:crypto-bc`（Bouncy Castle）承担。
  - 模拟器端到端验证：解锁 `kdbx4-argon2id`（Argon2id + AES）、新建 `RT-SWITCH-TEST`、保存生成 `.bak`，拉回文件用 `crypto-spike` 独立解码确认新条目存在。
  - `:core` 17 项测试、`:database-core` 3 项（覆盖 9 个 fixture）、`:app:assembleDebug` 全部通过。
  - KDBX 缺陷从此只需在 `database-core` 修复一处，不再双向回移。

- P2 收尾完成（2026-12-11）：
  - 抽出 `:crypto-api`（纯 Kotlin/JVM 零外部依赖，`CryptoProvider` + `CryptoRegistry` `ServiceLoader` SPI），`:crypto-bc` 实现 `BouncyCastleCryptoProvider` 并通过 `META-INF/services` 注册；`:database-core` 不再直接编译依赖 `:crypto-bc`。
  - 抽出 `:platform-android`（承载 `DatabaseRecord`、`DatabaseStore`、`SecurePrefs`、`SyncConfigStore`、`BiometricCredentialStore`、`BiometricUnlockHelper`、`ClipboardHelper` 与 `AndroidVaultSession` 门面）。
  - Android 端全部 UI（`VaultScreen`、`EntryDetailScreen`、`EntryForm`、`AddEntryScreen`、`EditEntryScreen`、`EntryIcon`）与 `Autofill`（`AutofillMatcher`、`AutofillDatasetFactory`、`AutofillPickerActivity`、`KeepassAutofillService`）全量迁移到 `:core` 不可变模型（`EntryItem` / `GroupItem` / `VaultSnapshot` / `FieldDraft` / `TotpCode`），`AppViewModel` 路由改为 ID 路由（`entryId` / `groupId`），`:app` 中 `com.kunzisoft.*` 引用归零，同时移除重复的 Android 本地 `PasswordGenerator`，统一复用 `:core`。
  - `:core` 与 `:vault-kdbx` 补齐分组管理用例（`createGroup` / `renameGroup` / `deleteGroup`，含子树索引维护与写盘失败回滚、禁止删除根分组）、中文拼音/多维排序（`EntrySortOrder`）、自定义字段校验（`CustomFieldValidator`）及按需读取 `readExtraFields` / `readTotp`。
  - 引入 `gradle/libs.versions.toml` 统一管理全项目插件与依赖版本。

### 2.5 P3 & P4 核心能力：已完成

已完成：

- 新增 `:vault-kdbx`：平台无关的 `KdbxVaultEngine`，用 `:database-core` + `:crypto-bc` 实现 `VaultEngine` 全部能力（unlock / snapshot / createEntry / updateEntry / deleteEntry / save / lock / readPassword）。
  - `:app` 删除原 `AndroidVaultEngine` 约 270 行映射与变更逻辑，改为复用同一引擎，只保留缓存目录注入。Android 与桌面不会再各写一份 KDBX 适配代码。
- `:core` 的 `VaultEngine` / `VaultRepository` 增加 `readPassword(entryId): CharArray?`：
  - `EntryItem` 故意不含密码，桌面端无法从快照取得密码。新增按需读取接口，调用方负责清零返回的 `CharArray`。
  - 这是写第二个平台实现时才暴露的抽象缺口。
- 新增 `:platform-desktop`：`DesktopPaths`（`%LOCALAPPDATA%\MijianKeepass` 下的缓存与最近文件）、`JFileChooser` 选库。
- 新增 `:desktop-app`：Compose Desktop 最小界面（打开数据库、主密码解锁、分组与条目浏览、详情按需显示密码、锁定），支持命令行传入 `.kdbx` 路径。
- `:vault-kdbx` 增加 4 项集成测试：解锁 fixture、按需读密码、保存回写并可重开、错误密码不改动文件。
- 桌面端支持从 WebDAV 打开：
  - `:core` 抽出平台无关的 `WebDavClient`（`kxml2` 的 `XmlPullParserFactory` 替代 `android.util.Xml`，去掉唯一 Android 依赖），Android 与桌面共用同一份实现。
  - 桌面端可配置服务器地址与账号、浏览远端目录、下载 `.kdbx` 后直接进入解锁。
  - WebDAV 密码暂不落盘（`WebDavSettingsStore` 只保存地址、路径与账号），待 DPAPI 存储落地后再持久化。
- 桌面端支持编辑条目并保存回传：
  - 记录数据库来源（本地 / WebDAV），WebDAV 来源在保存后自动上传，顶部显示同步结果。
  - 详情页新增编辑表单，密码通过 `readPassword` 按需读取后填充。
  - 顺带修复：新建条目此前只调用 `Group.addChildEntry`，没有登记 `entryIndexes`，导致新建后按 id 更新报「条目不存在」。改用 `Database.addEntryTo` / `removeEntryFrom` 同时维护分组树与索引。
  - `EntryDraft.extraFields` 改为可空：`null` 表示部分更新时保留现有自定义字段，空列表才清空。
- 桌面端补齐新建与删除：
  - 工具栏「+ 新建」进入同一张表单，可选目标分组；详情页「删除」带二次确认。
  - 表单由 `EntryFormScreen` 统一承担新建与编辑，编辑时才读取密码。
  - 新增 3 项持久化测试：新建后重开仍在、删除后重开不复活、新建后可立即按 id 更新。
- 桌面端支持复制敏感字段：
  - `:platform-desktop` 新增 `ClipboardService`：复制后 30 秒清除，且仅当剪贴板内容仍是同一值，避免覆盖用户之后复制的其他内容。
  - 详情页的用户名、密码、网址各带复制按钮，密码按需读取后立即清零本地缓冲。
  - 新增 3 项测试：按时清除、保留用户的新内容、空内容不误删。
- 桌面端功能补齐：
  - `:core` 新增 `EntryItem.matches` / `VaultSnapshot.search`：在标题、用户名、网址、备注、标签上做不区分大小写的匹配。桌面端条目栏顶部加搜索框，与分组过滤叠加。
  - `:core` 新增 `PasswordGenerator`：基于 `SecureRandom`，每类启用的字符至少出现一次，支持长度与去除歧义字符。编辑表单密码旁加「生成」。
  - 空闲 5 分钟自动锁定，并回到该库的解锁页（WebDAV 来源不必重新浏览目录）。活动跟踪用非 Compose State 的 `ActivityTracker`，避免鼠标移动触发重组。
  - `:platform-desktop` 新增 `SecretStore`：Windows 上用 DPAPI（JNA `Crypt32Util`）加密 WebDAV 密码后写入 `webdav.properties`；非 Windows 不落盘，界面提示需每次输入。
  - 新增 19 项测试：搜索 5 项、密码生成器 6 项、DPAPI 4 项、配置读写 4 项（含「不得明文保存密码」断言）。
- 桌面端支持密钥文件解锁：
  - 解锁页可选密钥文件，支持「密码 + 密钥文件」与「仅密钥文件」两种凭据；两者都为空时解锁按钮禁用。
  - `:platform-desktop` 新增 `pickKeyFile`，返回 `KeyFileChoice`（自动清零缓冲）。
  - 新增 3 项测试：组合解锁成功、纯密钥文件不足以解开双因子库、错误密钥文件被拒绝。
- 补充字段保留测试（MVP 要求附件/TOTP 编辑不做但保存不能丢）：
  - OTP 字段（`otp`）在编辑保存并重开后值不变。
  - KP2A URL 字段（`KP2A_URL_1`）同样保留。
  - 附件未加测试：`putAttachment` 需要构造 `BinaryData`/`BinaryCache`，成本较高；`applyDraft` 完全不触碰 `binaries`，风险低。

验证结果：

- `:core` 32 项、`:vault-kdbx` 14 项、`:platform-desktop` 11 项、`:database-core` 3 项全部通过；`:app:assembleDebug` 与 `:desktop-app:compileKotlin` 通过。
- 界面按 1Password 风格重做：中性灰底 + 单一蓝色强调、三栏布局、字母方块与字段卡片。
  - 图标全部内联为 `ImageVector`（`MijianIcons`）。曾用 `material-icons-extended`，但它让安装包从 72 MB 涨到 107 MB，只为 9 个图标，内联后回到 72 MB。
- 桌面应用在 Windows 上成功启动并渲染界面。
- 用本地极简 WebDAV 服务（PROPFIND 207 / GET 200）确认协议链路可用。
- 桌面端 GUI 的解锁与 WebDAV 点击交互未做自动化验证：应用窗口被宿主 IDE 遮挡，自动切换焦点会干扰其他应用，故停在渲染与协议层验证。

- 双端功能与同步加固收尾（2026-12-11）：
  - WebDAV 同步加固：`:core` 升级 `WebDavClient` 支持 `ETag`、`downloadWithMetadata` 与 `If-Match` 条件上传（识别 HTTP `412`），新增共享 `WebDavSyncService`（基线比对、并发冲突检测、保留本地与远端数据并生成 `.conflict-<timestamp>.kdbx` 冲突副本、强制上传/下载解决策略）。
  - Android 端接入分组管理弹窗（新建/重命名/删除）与 `WebDavSyncService` 冲突提示/解决入口，`SyncConfigStore` 持久化同步基线。
  - Windows 桌面端补齐分组管理（侧边栏新建/含上级分组、选中分组重命名/删除、嵌套缩进）、条目排序切换（中文拼音 A→Z / Z→A / 最近修改 / 最近创建）、详情页实时 TOTP 倒计时与复制、详情页/表单自定义字段展示与编辑，以及 `:platform-desktop` 的 `WebDavSyncStateStore` 基线持久化与冲突解决操作。
  - 更新 `README.md` 为 Android + Windows 跨端完整文档。

后续规划（P5 / P6 可选）：

- 抽取 `:ui-shared` 共享部分 Compose 组件，补充附件/TOTP 表单编辑与 Windows Hello 快速解锁。
- 配置 Android Release Keystore 签名、Windows Authenticode 代码签名与常规桌面环境 MSI 安装验证。

### 2.6 Windows 打包

产物（都在 `build/` 下，不入库）：

| 产物 | 路径 | 大小 |
|---|---|---|
| 安装包 | `desktop-app/build/dist-msi/MijianKeepass-1.0.0.msi` | 62 MB |
| 便携版 | `desktop-app/build/dist-portable/MijianKeepass-1.0.0-windows-x64.zip` | 70 MB |
| 未压缩镜像 | `desktop-app/build/compose/binaries/main/app/MijianKeepass/` | 137 MB |

便携版解压后直接运行 `MijianKeepass.exe`，已实测能启动（窗口正常、`Responding=True`）。

标准流程 `./gradlew :desktop-app:packageMsi` 在本机跑不通，两个坑：

1. **WiX 下载超时**：`:downloadWix` 从 GitHub 拉 `wix311-binaries.zip`，国内网络不通。
   解决：用代理下载后放到 `D:\dev\repo\gradle\compose-jb\wix311.zip`，
   再执行 `./gradlew :desktop-app:createDistributable -x downloadWix`，
   `:unzipWix` 会解压到 `build/wix311/`。
2. **light.exe 的 ICE 校验失败**：jpackage 调 `light.exe` 时执行 ICE 动作，需要
   Windows Installer 服务，沙箱内返回 `LGHT0216 / 0x643`。解决：对 jpackage 保留的
   `.tmp-jp2/wixobj` 手动执行 `light.exe -sval ...`，跳过 ICE 校验即可生成 MSI。
   `-sval` 只关闭安装包质量检查，不影响安装与运行。

MSI 尚未做真实安装验证（Windows Installer 服务在当前环境不可访问），
建议在普通桌面会话里双击装一次再对外分发。

图标：`desktop-app/icons/app.ico`（6 个尺寸 256/128/64/48/32/16，由 `app-1024.png` 缩放生成），
经 `nativeDistributions.windows.iconFile` 配置。已确认嵌入 `MijianKeepass.exe`
（可执行文件里能找到 6 个 PNG 资源段）。

排错：「Failed to launch JVM」只在两种情况下出现——
1. 单独把 exe 拷走运行，旁边缺 `app/` 或 `runtime/`；
2. 从缺文件的副本运行（例如解压不完整）。

注意 `runtime/bin` 下**没有** `java.exe`，因为 Compose 用 `--strip-native-commands`
让 jlink 省掉 launcher，JVM 由 exe 通过 `bin/server/jvm.dll` 直接加载，这是正常的。

### 2.7 MSI 打包脚本

`./gradlew :desktop-app:packageMsi` 在本机跑不通（见 2.6 的两个坑），改用脚本：

```bash
./gradlew :desktop-app:createDistributable -x downloadWix
bash scripts/package-windows.sh
```

脚本解决的第一个问题是**手工 jpackage 极易漏文件**：

- `--input` 必须指向**整个 app 目录**，不能只放 jar。只放 jar 会漏掉
  `skiko-windows-x64.dll`（约 23 MB）、`icudtl.dat`、`resources/`，
  装出来的程序启动即报 `Failed to launch JVM`。
- 必须显式传 Compose 需要的三个 JVM 参数，否则 Skiko 找不到 native 库：
  `-Dskiko.library.path=$APPDIR`、`-Dcompose.application.resources.dir=$APPDIR/resources`、
  `-Dcompose.application.configure.swing.globals=true`。
- 传 `--win-upgrade-uuid`，与 `build.gradle.kts` 的 `upgradeUuid` 保持一致，
  否则每次打出来的 MSI 无法覆盖升级。

判断 MSI 是否完整：完整包约 **72 MB / 208 个文件**（解压后 142 MB）；
只含 jar 的错误版本只有 62 MB / 205 个文件。

---

## 3. 总体架构

### 3.1 采用 Kotlin/JVM 共享核心

Android 与 Windows 都是 JVM 运行时，当前工程也已统一到 JDK 17。现有数据库核心大量依赖：

- `java.io`
- `java.security`
- `javax.crypto`
- `java.util.UUID`
- Joda-Time
- XmlPull
- Commons IO

这些代码可以放入 Kotlin/JVM 模块，但无法直接放入 KMP `commonMain`。如果现在引入 `commonMain`，还需要额外建设 `expect/actual`、XML、加密、时间、UUID 和 IO 层，收益不足以抵消改造风险。

因此推荐：

```text
Android JVM ─┐
            ├── 共享 Kotlin/JVM core
Windows JVM ─┘
```

未来如果增加 iOS，再评估把模型和 UI 迁入 KMP。

### 3.2 模块依赖图

```text
:app（Android Application）
  ├── :platform-android
  ├── :core
  ├── :database-core
  ├── :crypto-bc
  └── :crypto-android

:desktop-app（Compose Desktop）
  ├── :platform-desktop
  ├── :core
  ├── :database-core
  └── :crypto-bc

:platform-android
  ├── :core
  └── :crypto-android

:platform-desktop
  └── :core

:core
  ├── :database-core
  └── :crypto-api

:database-core
  └── :crypto-api

:crypto-android
  └── :crypto-api

:crypto-bc
  └── :crypto-api
```

> 实际实现补充：新增 `:vault-kdbx` 承载 `VaultEngine` 的 KDBX 实现，`:app`（经 `:platform-android`）与 `:desktop-app`（经 `:platform-desktop`）共同复用；`:crypto-api` 与 `:platform-android` 均已拆出落地。

关键约束：

- `core`、`database-core`、`crypto-api`、`crypto-bc` 不允许出现 `android.*`。
- `desktop-app` 运行时不得加载 `crypto-android`。
- 平台能力通过接口注入，不能把 `Context`、`Application`、`Uri` 传入共享业务层。
- Android 与 Windows 可以独立发版。

---

## 4. 模块职责

| 模块 | 类型 | 主要职责 |
|---|---|---|
| `:crypto-api` | Kotlin/JVM | 加密、KDF、Hash、流加密接口 |
| `:crypto-bc` | Kotlin/JVM | JCA/Bouncy Castle 实现，Windows 和 Android 回退使用 |
| `:crypto-android` | Android Library | 保留现有 JNI/CMake/AES/Argon2 原生实现 |
| `:database-core` | Kotlin/JVM | KDBX 模型、Header、输入输出、附件、图标、OTP |
| `:core` | Kotlin/JVM | 解锁会话、用例、状态管理、导航、WebDAV、同步 |
| `:platform-android` | Android Library | SAF、Keystore、BiometricPrompt、剪贴板、生命周期 |
| `:platform-desktop` | Kotlin/JVM | 文件对话框、NIO 原子写、DPAPI、Windows Hello、剪贴板 |
| `:app` | Android Application | 现有 Compose UI、自动填充、Android 组合根 |
| `:desktop-app` | Compose Desktop | Windows UI、桌面组合根、jpackage 打包 |
| `:ui-shared` | 后续引入 | 主题、表单、条目卡片等跨端 UI 组件 |

---

## 5. crypto 迁移方案

### 5.1 JVM 算法方案

| 算法 | Windows/JVM | Android |
|---|---|---|
| AES-CBC | JCA `AES/CBC/PKCS5Padding` | 原生优先，JCA 回退 |
| AES-KDF | 复用 `transformKeyInJVM` | 原生优先，JVM 回退 |
| Twofish | Bouncy Castle | Bouncy Castle |
| ChaCha20 | 保持当前 BC `Chacha7539` 语义 | 同 JVM |
| Argon2d/id | BC `Argon2BytesGenerator` | 原生优先，BC 回退 |
| Salsa20/ChaCha20 随机流 | 现有 BC lightweight engine | 同 JVM |

### 5.2 注意事项

- Argon2 版本明确支持 `0x10` 和 `0x13`，其他版本 fail closed。
- 当前 memory 参数单位是字节，传给 JNI 前除以 1024；BC 也按 KiB 配置，不能重复转换。
- 本期不承诺 Argon2i。
- 共享库显式使用 BC Provider，不修改全局 Provider 列表。
- 保留 Android 原生库，但 Windows MVP 不移植 JNI。
- 只有基准测试证明 BC Argon2 性能不可接受时，才单独开发 Windows DLL，并做 Authenticode 签名。

---

## 6. database-core 迁移方案

### 6.1 迁移原则

- 保留 `com.kunzisoft.keepass.*` 包名，避免大规模 import 变更。
- 保留 KDBX 3.1/4.0/4.1 codec。
- 从共享模型移除 Parcelable，不改成 `Serializable`。
- Android UI 模型、搜索 UI、任务 Bundle 等不进入共享核心。
- 不静默丢弃未知 KDBX 扩展。

### 6.2 Android API 替换

| 当前依赖 | 共享层替换 |
|---|---|
| `Parcelable` / `Parcel` / `ParcelUuid` | 从共享模型删除 |
| `android.util.Log` | JUL `Logger` |
| `android.util.Base64` | `java.util.Base64` |
| `android.util.Base64InputStream/OutputStream` | Commons IO Base64 Stream |
| `android.util.Xml` | KXml2 `KXmlSerializer` |
| `android.net.Uri` | `java.net.URI` + 查询参数工具 |
| `android.graphics.Color` | 纯 Kotlin ARGB 工具 |
| `android.content.res.Resources` | 移到 Android UI 层或排除 |
| `android.os.Bundle` | 纯数据结果对象 |
| `Intent` / `ContentResolver` / `PackageManager` | 移到 `:platform-android` |

### 6.3 保存版本与未知数据

当前 codec 会根据内容重新计算最低 KDBX 版本。共享层应增加：

```kotlin
data class SaveOptions(
    val preserveVersion: Boolean = true,
    val createBackup: Boolean = true,
    val allowUnsupportedDataLoss: Boolean = false
)
```

默认保留打开时的 3.1/4.0/4.1 版本，不因 Windows 保存而强制升级。

解析到不支持的关键扩展时：

- 标记 `hasUnsupportedData`
- 默认禁止覆盖保存
- 或强制用户确认并备份
- 不得静默丢弃

### 6.4 P1 验收标准

- `database-core` 中 `android.*` import 为 0。
- `database-core` 不依赖 Android SDK/NDK。
- 9 个 P0 fixture 全部能通过真实 `Database` API 打开。
- KDBX3 和 KDBX4 至少各完成一次真实保存并重新打开。
- 保存后的文件可被 `pykeepass` 或 KeePassXC 打开。
- Android 原 `database` 模块与 `:app:assembleDebug` 无回归。

---

## 7. 共享业务 core 设计

当前 `AppViewModel` 同时承担导航、解锁、文件、WebDAV、保存、回滚和平台生命周期，需要拆分。

### 7.1 平台端口

```kotlin
interface VaultRepository {
    suspend fun unlock(ref: DatabaseRef, credential: UnlockCredential): VaultSession
    suspend fun save(session: VaultSession, options: SaveOptions)
    fun lock()
    val state: StateFlow<VaultState>
}

interface DatabaseFileSystem {
    suspend fun import(source: InputStream, displayName: String): DatabaseRef
    fun recent(): List<DatabaseRef>
    fun writeAtomically(target: Path, write: (OutputStream) -> Unit)
    fun cacheDirectory(): File
}

interface SecureStorage {
    suspend fun put(key: String, value: String)
    suspend fun get(key: String): String?
    suspend fun remove(key: String)
}

interface BiometricGateway {
    suspend fun authenticate(reason: String): Boolean
}

interface ClipboardGateway {
    suspend fun copySensitive(text: String, label: String)
}

interface AppLifecycleEvents {
    val events: Flow<LifecycleEvent>
}

interface FilePicker {
    suspend fun pickOpenKdbx(): PickedFile?
    suspend fun pickSaveKdbx(suggestedName: String): PickedFile?
}
```

`UnlockCredential` 应持有 `CharArray` / `ByteArray`，并实现 `AutoCloseable`，失败或锁定时清零。

### 7.2 用例拆分

- `ImportDatabaseUseCase`
- `UnlockVaultUseCase`
- `CreateEntryUseCase`
- `UpdateEntryUseCase`
- `DeleteEntryUseCase`
- `SaveVaultUseCase`
- `SyncVaultUseCase`

### 7.3 状态与并发

- 使用 `StateFlow<AppState>`
- 数据库状态：`Locked / Unlocking / Unlocked / Error`
- UI 只读不可变 `EntryItem`、`GroupItem`
- 所有修改和保存通过 `Mutex` 串行化
- 锁定时取消解锁、保存、同步 Job
- 保存完成前检查 session generation，避免旧任务在锁定后重新写盘

### 7.4 保存与锁定加固

共享层需要实现：

1. 同目录写 `.tmp`
2. flush/fsync
3. 保留 `.bak`
4. 优先 `ATOMIC_MOVE + REPLACE_EXISTING`
5. 不支持原子移动时使用受控替换并明确提示
6. 失败自动恢复备份

锁定时调用：

- `Database.clearAndClose`
- `DatabaseKDBX.clearSensitiveData`
- `MasterCredential.clear`
- 清理 binary cache
- 清空 UI snapshot

---

## 8. Android 平台适配

- 保留 SAF 导入和应用私有工作副本。
- 增加 `CreateDocument` 导出。
- 保留 Keystore、BiometricPrompt、30 秒剪贴板清理。
- 自动填充 Service 和 Picker 从 Android 组合根获取同一个 `VaultRepository`。
- 后台锁定改用 `ProcessLifecycleOwner`，避免内部 Activity 切换导致误锁定。
- 解锁过程中进入后台仍需立即丢弃会话。

---

## 9. Windows 平台适配

### 9.1 文件

- 使用 AWT `FileDialog` 或 `JFileChooser`。
- 直接打开用户选择的 KDBX 路径。
- 最近文件保存在 `%APPDATA%\MijianKeepass\`。
- 缓存放在 `%LOCALAPPDATA%\MijianKeepass\cache`。
- 数据库不得放进安装目录。
- 处理 Unicode、长路径、只读文件、OneDrive/网盘锁文件。

### 9.2 安全存储

- WebDAV 密码使用 DPAPI：`CryptProtectData` / `CryptUnprotectData`。
- 通过 JNA 封装在 `:platform-desktop`。
- 不保存明文密码。
- MVP 不保存主密码。
- Windows Hello 快速解锁放到后续阶段。

### 9.3 剪贴板与锁定

- 使用 AWT `Toolkit` 剪贴板。
- 30 秒后只有当前内容仍相等才清空。
- 支持手动锁定、5 分钟空闲锁定、OS 锁屏/会话切换锁定。
- 最小化锁定作为可选设置。
- 不使用“窗口失焦立即锁定”，避免文件对话框和系统认证误触发。

---

## 10. UI 共享策略

推荐“双 UI 先行，Compose Multiplatform 渐进共享”。

当前 Android UI 深度耦合：

- `BackHandler`
- SAF
- `LocalContext`
- `FragmentActivity`
- Keystore
- `BitmapFactory`

如果第一轮全量迁入 CMP，会同时引入 Activity Result、WindowInsets、生物识别、图标解码和导航库差异。

因此：

1. Windows MVP 使用 Compose Desktop 独立 UI。
2. 两端共享 core、状态模型、用例和设计规范。
3. MVP 后抽取 `:ui-shared`：
   - 主题色、字体、圆角、间距
   - `MijianCard`、按钮、输入框
   - 条目表单
   - 条目列表行
   - 详情页布局
4. 文件选择、生物识别、剪贴板、图标解码通过回调注入。
5. Android Autofill、SAF、Keystore 页面保持原生。

---

## 11. 数据兼容与迁移

### 11.1 KDBX 版本

- KDBX 3.1
- KDBX 4.0
- KDBX 4.1

默认保留原版本，不因跨端保存强制升级。

### 11.2 数据保留要求

| 数据 | 跨端要求 |
|---|---|
| 附件 | 只读展示也要完整往返保存 |
| 自定义图标 | 保留 UUID、Data、Name、LastModificationTime |
| TOTP | 不编辑也不能删除；保存后仍能生成 token |
| 自定义字段 | 保留名称、值、保护标志、顺序 |
| OTP/KP2A 保留字段 | 编辑自定义字段时不得覆盖 |
| 历史记录 | 保存时保留 |
| 回收站/DeletedObject | 保留 |
| AutoType | 保留，即使 Windows 不执行 |
| CustomData | 保留 |
| Tags | 保留，不能降级丢失 |

### 11.3 应用元数据

不自动迁移 Android 私有数据库目录到 Windows。推荐流程：

1. Android 导出 KDBX，或通过 WebDAV 下载。
2. Windows 打开该 KDBX。
3. Windows 保存后，Android 再通过 WebDAV/手动导入打开。
4. 两端只共享 KDBX 文件，不共享 SharedPreferences/DPAPI 数据。

数据库 ID 建议使用稳定 UUID，不要继续把文件名当主键。

---

## 12. 构建、依赖与发布

### 12.1 Gradle

新增：

- `org.jetbrains.kotlin.jvm` 2.2.21
- `org.jetbrains.compose`
- `kotlinx-coroutines-core`
- `kotlinx-coroutines-swing`
- `kotlinx-coroutines-android`
- KXml2/XmlPull
- JUnit 5 / kotlin-test
- Turbine、MockK
- JNA，仅桌面平台模块
- AndroidX `lifecycle-process`

建议引入 `gradle/libs.versions.toml`，统一 Kotlin、Compose、Coroutines、Bouncy Castle、OkHttp 版本。

### 12.2 构建产物

Android：

```text
app/build/outputs/apk/debug/app-debug.apk
app/build/outputs/bundle/release/app-release.aab
```

Windows MVP：

```text
desktop-app/build/compose/binaries/main/
  MijianKeepass/
    MijianKeepass.exe
    runtime/
    lib/
```

正式发布：

- 便携 ZIP
- `jpackage` EXE 或 MSI
- 每用户安装到 `%LOCALAPPDATA%\Programs\MijianKeepass`
- 卸载不删除用户数据库

### 12.3 签名与合规

- Android 配置 release keystore，不提交仓库。
- Windows 对 EXE/MSI/DLL 做 Authenticode 签名。
- 发布 SBOM 和依赖许可证。
- 保留 KeePassDX GPL-3.0 来源说明和对应源码构建脚本。

---

## 13. 测试策略

### 13.1 Crypto 测试

- NIST AES-CBC 向量
- AES-KDF 已知结果
- Twofish CBC 向量
- ChaCha20/ChaCha7539 KDBX 向量
- Argon2 RFC 9106 向量
- Argon2d/id、版本 `0x10` / `0x13`
- 错误内存、并行度、迭代次数
- Android 原生与 BC 实现差分测试

### 13.2 Database 测试

- KDBX 3.1/4.0/4.1
- AES/Twofish/ChaCha20
- AES-KDF/Argon2d/Argon2id
- 仅密码、仅密钥文件、密码 + 密钥文件
- 错误密码
- 截断文件
- Header/HMAC 篡改
- 畸形 XML、XXE
- 重复 UUID
- 超大附件
- 未知 XML 元素
- 中文、emoji、长文本
- 时间戳往返

### 13.3 Core 测试

- 解锁失败不修改文件
- 保存失败回滚
- 锁定清除状态
- 并发保存只允许一个
- 导航按 ID 恢复
- WebDAV 上传下载失败
- 同步冲突副本
- 剪贴板清理竞态

### 13.4 端到端验收

1. Windows 打开 fixture。
2. 新建、编辑、删除条目。
3. 保存。
4. Android 打开 Windows 保存后的文件。
5. KeePassXC 打开并验证。
6. Android 保存后 Windows 再打开。
7. 对比语义 XML，不要求字节完全一致，因为 IV/Seed 会随机变化。

### 13.5 兼容性矩阵

| 维度 | 必测范围 |
|---|---|
| OS | Windows 10 x64、Windows 11 x64 |
| Android | API 26、30、33+；arm64-v8a、x86_64 |
| KDBX | 3.1、4.0、4.1 |
| Cipher | AES、Twofish、ChaCha20 |
| KDF | AES-KDF、Argon2d、Argon2id |
| 凭据 | 密码、密钥文件、密码 + 密钥文件 |
| 文件位置 | NTFS 本地、OneDrive/Dropbox、网络共享、只读目录 |
| WebDAV | Nextcloud、坚果云、群晖 |
| UI | 中文输入法、高 DPI、深色模式、长路径 |
| 安全 | 错误密码、篡改、锁定、进程终止、剪贴板超时 |

---

## 14. 分阶段实施计划

| 阶段 | 主要工作 | 交付物 | 验收标准 |
|---|---|---|---|
| **P0 基线与 Spike** | fixture 库、纯 JVM Crypto Spike、Compose Desktop 版本验证、CI 骨架 | fixture、`:crypto-spike`、架构决策 | 纯 JVM 能解锁并保存 KDBX3/4 样本 |
| **P1 纯 JVM crypto/database** | `:crypto-bc`、`:database-core`、移除 Android import/Parcelable、替换 Base64/XML/Log/Uri/Color、codec 测试 | 无 Android 依赖的数据库核心 | `android.*` 为 0；fixture 矩阵通过；Android 无回归 |
| **P2 共享业务 core** | 抽取 `VaultRepository`、用例、StateFlow、ID 路由、Android 平台适配、原子写入、锁定清理 | `:core`、`:platform-android`、薄 Android ViewModel | Android 功能无回归；保存失败原文件仍可打开 |
| **P3 Windows MVP** | `desktop-app`、文件打开、最近文件、解锁、浏览、搜索、详情、增删改、原子保存、剪贴板、锁定 | Windows 便携包、MVP 测试报告 | Windows 能打开、解锁、编辑、保存同一 KDBX；Android/KeePassXC 能打开结果 |
| **P4 双端能力补齐** | Android 导出、Keystore/Biometric/Autofill 回归、Windows DPAPI、Windows Hello 可选、双端 WebDAV、同步冲突副本 | 双端功能完整版本 | Android/Windows 平台矩阵通过；WebDAV 三套服务通过 |
| **P5 UI 与体验增强** | 抽取 `:ui-shared`、共享主题/表单/条目组件、附件/TOTP 编辑、分组管理、同步体验优化 | CMP 共享 UI 首版 | 双端核心页面使用共享组件，平台能力仍可独立适配 |
| **P6 发布加固** | Android Release 签名、Windows Authenticode、MSI/EXE、GPL 合规、安全审查、性能测试 | 可发布双端安装包 | 签名、卸载、升级、数据库保留、许可证检查通过 |

---

## 15. 风险与回退策略

| 风险 | 影响 | 应对 |
|---|---|---|
| KDBX 保存损坏 | 最高 | 原子写、备份、fixture 矩阵、KeePassXC 验证、失败恢复 `.bak` |
| 加密实现不兼容 | 无法解锁 | 已知向量、原生/BC 差分测试、fail closed |
| BC Argon2 性能不足 | 解锁慢、内存高 | 基准测试；必要时单独开发 Windows DLL |
| Parcelable 移除破坏 Android | 状态恢复异常 | 路由改 ID、进程死亡测试、Android 回归 |
| Windows 路径/杀毒/网盘锁文件 | 保存失败 | 同目录临时文件、重试、明确错误、备份 |
| 未知 KDBX 扩展丢失 | 数据静默丢失 | 标记 unsupported，默认禁止覆盖保存 |
| WebDAV 并发覆盖 | 数据丢失 | 手动模式优先、冲突副本、ETag/If-Match |
| 双端 UI 分叉 | 维护成本 | 共享 core 和设计规范，MVP 后抽 CMP 组件 |
| GPL 合规 | 发布风险 | 保留许可证、来源说明、对应源码和构建脚本 |
| 内存清理不彻底 | 敏感数据残留 | CharArray/ByteArray 清零、锁定清理缓存；明确 JVM/Windows 无法保证物理擦除 |

回退原则：

- 不改变 KDBX 文件格式。
- 不做不可逆元数据迁移。
- Android 保留原生 Provider，可随时回退。
- Windows 与 Android 独立发版。
- 每个阶段保留 tag 和最后已知良好构建。
- 数据库保存前始终保留备份。

---

## 16. 工作量估算

按 2 名熟悉 Kotlin/Compose 的工程师、0.5 名 QA 估算：

| 阶段 | 粗略工作量 |
|---|---:|
| P0 基线/Spike | 4–6 人日 |
| P1 JVM crypto/database | 15–25 人日 |
| P2 core 抽取 | 10–15 人日 |
| P3 Windows MVP | 15–25 人日 |
| P4 平台补齐 | 10–15 人日 |
| P5 UI/体验 | 10–20 人日 |
| P6 发布加固 | 5–10 人日 |

总计约 **70–115 人日**：

- 2 人团队：约 8–12 周
- 1 人团队：约 4–6 个月
- 最大不确定性在 database 去 Android 化、Argon2 性能和 Windows 文件原子写。

---

## 17. 后续可选事项

1. P5：按需抽取 `:ui-shared`（主题、表单组件、条目行），补充附件/TOTP 编辑与 Windows Hello 快速解锁。
2. P6：在普通桌面会话中验证 MSI 安装/升级/卸载；为对外发布配置 Android Release 签名与 Windows Authenticode 签名。
