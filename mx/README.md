# MX 独立兼容层

## 维护契约

- `mx/mx.gradle` 集中 standalone runtime Jar 裁剪、打包依赖及 `mx/src` 接线；root `build.gradle` 在 ext helper 和 Android 配置之后显式 apply。所有 launcher flavor 共用，不重复加入源码或替换源码目录。
- 上游类留在原路径。`src/.../SettingsCache.java` 保留缓存、监听、默认值及 System/Global/Secure 分支，仅在读取边界调用 `mx.compat.SettingsReadCompat`；读取抛出 `SecurityException` 时记录警告并返回 false。
- `mx/src/.../FlingOnBackAnimationCallback.java` 是本地替代实现，不是上游整类复制隔离策略。必须同时保留 `sysui_anim_stub` 的源码排除及 runtime Jar 的同名 class 排除。
- `src/.../SecurityFlagsCompat.java` 已是本地兼容边界，本轮保持原状，不增加 facade 或复制实现。

## 清单合并点

保留 `quickstep/AndroidManifest.xml` 中的薄声明补丁：`PACKAGE_USAGE_STATS`、`SettingsActivity`、`OrganizerActivity`、`FolderCreatorActivity`，随 `withquickstep` / `go` 合并；plain flavor 继续使用 `src/withoutquickstep/AndroidManifest.xml`，不扩大权限或组件覆盖范围。

Lawnchair 的 `lawnchair/AndroidManifest.xml` 通过独立 `lawn` flavor source set 与 main、Quickstep 清单合并，不是任意目录自动 overlay。本项目只有一个 launcher flavor 维度，其 source set 已绑定清单。增加 `mx/AndroidManifest.xml` 不能仅用 `main.manifest.srcFile` 替换上游输入；为几条声明引入新模块、flavor 维度或生成合并任务不值得，因此不创建未接线的 MX 清单。

## 默认桌面布局

`mx/res/values/config.xml` 中的 `mx_use_internal_default_workspace` 默认为 `true`：仅首次初始化空桌面数据库时，使用当前网格的 `idp.defaultLayoutId`（例如 5×5 对应 `default_workspace_5x5`），跳过 restrictions、auto-install、partner 外部布局。设为 `false` 可恢复原外部布局优先及失败回退流程。此开关不会清除、重建或更新已有桌面数据库；默认模板中的应用仍须能在设备上解析。

## 升级检查

1. 对比上游 `SettingsCache`，确认除 import 和读取包装外无本地逻辑漂移；不可出现同 FQCN 双份源码。
2. 检查 SystemUI/WMShell 新 Jar 的重复 class、资源符号及 Fling 签名，保留本地替代类对应的排除。静态检查不替代 D8 的 Jar 重复 class 检查。
3. 更新 security flags binary 时，使用既有 `tools/fetch-framework-prebuilts.sh` 获取并校验，同时更新 `mx/android_security_flags.provenance.json`。当前 SHA256 来自本地实物；构建 revision 未知，不能以远端当前 HEAD 冒充产物 revision。
4. 检查各 flavor 合并清单中的 HOME、设置及 Organizer/FolderCreator 入口；不要覆盖上游 main manifest。

## 回归

从仓库任意位置运行 `bash /path/to/Launcher3/mx/check.sh`：仅静态检查 MX 同名源码冲突、SettingsCache 路径、Fling 排除及 security flags SHA256。脚本按 package 与文件名检查 Java/Kotlin 源文件，不解析全部顶层声明，不检查 Jar 内容或完整编译图。

显式运行 `bash /path/to/Launcher3/mx/check.sh --build` 才会调用现有 Gradle wrapper，为三个 flavor 的 debug/release 构建 APK；需要本地 JDK、SDK 和依赖。脚本不安装 APK、不运行 adb、不更改默认桌面、应用数据或权限。

当前构建范围：`withquickstepDebug`、`withoutquickstepDebug` 已通过；Go Debug 在 `packageGoDebugResources` 被基础资源与 `go/quickstep/res` 的重复定义阻塞，该资源源集不属于本轮重构。`--build` 不跳过 Go，因此在此问题解决前仍会报告失败；Release 尚未验证。

可选人工真机回归：在已经安装并由用户自行选为桌面的环境中，检查启动、工作区加载、长按和桌面设置入口；权限不足时相关可选功能应降级。本脚本不驱动或改变设备状态。
