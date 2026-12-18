# MX 独立兼容层

## 维护契约

- `mx/mx.gradle` 集中 standalone runtime Jar 裁剪、打包依赖及 `mx/src` 接线；root `build.gradle` 在 ext helper 和 Android 配置之后显式 apply。所有 launcher flavor 共用，不重复加入源码或替换源码目录。
- 上游类留在原路径。`src/.../SettingsCache.java` 保留缓存、监听、默认值及 System/Global/Secure 分支，仅在读取边界调用 `mx.compat.SettingsReadCompat`；读取抛出 `SecurityException` 时记录警告并返回 false。
- `mx/src/.../FlingOnBackAnimationCallback.java` 是本地替代实现，不是上游整类复制隔离策略。必须同时保留 `sysui_anim_stub` 的源码排除及 runtime Jar 的同名 class 排除。
- `src/.../SecurityFlagsCompat.java` 已是本地兼容边界，本轮保持原状，不增加 facade 或复制实现。

## 清单合并点

QPR2 的公共声明来自 `AndroidManifest-common.xml`，Quickstep 与 Go 分别使用 `AndroidManifest.xml` 和 `go/AndroidManifest.xml` 注册 HOME。Gradle 额外合并 `quickstep/AndroidManifest.xml` 中的使用情况访问和小组件选择器主题声明。Plain 使用 `src/withoutquickstep/AndroidManifest.xml` 去除 Quickstep 服务与组件，并使用独立的空概览、空推荐行布局。

## 默认桌面布局

`mx/res/values/config.xml` 中的 `mx_use_internal_default_workspace` 默认为 `true`：仅首次初始化空桌面数据库时，使用当前网格的 `idp.defaultLayoutId`（例如 5×5 对应 `default_workspace_5x5`），跳过 restrictions、auto-install、partner 外部布局。设为 `false` 可恢复原外部布局优先及失败回退流程。此开关不会清除、重建或更新已有桌面数据库；默认模板中的应用仍须能在设备上解析。

## 设置页与桌面网格

- `mx/src/.../mx/settings/` 是 Compose 设置页 `MxSettingsActivity`，替代上游 `SettingsActivity` 作为 `APPLICATION_PREFERENCES` 入口。`mx/AndroidManifest.xml` 作为 debug/release build-type 清单（在 `mx/mx.gradle` 中接线）移除旧 Activity 的 intent-filter，不修改上游清单。带 `EXTRA_FRAGMENT_ARGS` 或未知 root key 的请求转发给旧 Activity。
- 行列设置支持手机和平板（不含固定横屏配置），范围 3–7 列、3–8 行。同一设备横竖屏共用网格。手机保留 `mx_grid_size` 和 `launcher_mx_<列>_by_<行>.db`；平板使用 `mx_tablet_grid_size` 和 `launcher_mx_tablet_<列>_by_<行>.db`。偏好值为“列,行”，空值恢复预定义网格。
- 自定义网格的底栏槽位数跟随桌面列数，预览也同步显示。缩减槽位时，越界项目移到桌面；中间保留的底栏槽位不变。缩小平板网格前，在模型线程检查当前项目跨度；放不下时不保存新设置。
- `InvariantDeviceProfile` 在 partner 覆盖之后调用 `applyOverride`，并监听两个网格偏好；`ModelDbController` 复用网格迁移。平板自定义网格只允许同类设备间迁移。不改变数据库名的旧网格升级会原地迁移底栏溢出项目，保留项目 ID 和文件夹子项关系。

## 图标形状

桌面设置中的“图标形状”提供跟随系统、圆形、方形、四边形饼干、七边形饼干和拱形。选项复用 `ShapesProvider`，写入已有 `ThemeManager.PREF_ICON_SHAPE`（`icon_shape_model`）；系统默认使用空字符串，未知或已移除的键回退到系统。形状变化沿用 ThemeManager / ModelInitializer 的蒙版更新、图标内容刷新和桌面重绑流程，不修改桌面布局或主题配色。

“圆角程度”滑块在方形和圆形之间连续预览，只在松手时写入偏好。两端使用原预设键，中间值按百分比保存为 `mx_roundness:<1–99>`，与其他形状共用同一偏好和刷新链路。

完整图标位图在桌面、文件夹及应用抽屉使用所选形状；不支持完整蒙版的旧式或归档图标保留原兼容逻辑。文件夹底板继续使用上游的 `folderRadiusRatio`，不强制套用饼干或拱形外轮廓。

不新增测试依赖，运行独立 JVM 目录与偏好回退检查：

```sh
java -classpath gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :checkMxIconShapes
```

该任务编译 Quickstep Debug Kotlin 并链接真实资源 ID，不安装 APK。它验证形状目录、键往返、中间蒙版边界及默认回退，不替代设备上的视觉、即时刷新和持久化验证。

## 图标大小

桌面设置中的“图标大小”按预定义网格图标尺寸的百分比缩放（70%–130%，步长 5%），写入 `mx_icon_size`，松手时保存。只缩放图标，不缩放标签文字。

- `InvariantDeviceProfile` 读取并监听 `mx_icon_size`，变更后重建设备配置。`MxIconSize.bitmapSize` 只有两档位图分辨率：不大于 100% 时保留原分辨率，大于 100% 时固定按 130% 生成，避免放大模糊。位图尺寸变化会清空图标缓存并重新加载整个桌面（回到桌面时会闪一下），因此只有跨过 100% 时才会触发。
- `DeviceProfileBuilder` 用 `MxIconSize.scale` 缩放桌面 cell spec（底栏和文件夹沿用桌面图标尺寸）。应用抽屉 cell spec 基于未缩放的桌面 spec 计算后再缩放一次，避免跟随桌面时被缩放两次。
- 上游的 cell 适配逻辑（`getIconSmallerThan`、`resizeToFitCellHeight`）仍然生效，网格放不下时图标会自动缩小，所以较大的百分比受网格限制。

## 升级检查

1. 对比上游 `SettingsCache`，确认除 import 和读取包装外无本地逻辑漂移；不可出现同 FQCN 双份源码。
2. 检查 SystemUI/WMShell 新 Jar 的重复 class、资源符号及 Fling 签名，保留本地替代类对应的排除。静态检查不替代 D8 的 Jar 重复 class 检查。
3. 更新 security flags binary 时，使用既有 `tools/fetch-framework-prebuilts.sh` 获取并校验，同时更新 `mx/android_security_flags.provenance.json`。当前 SHA256 来自本地实物；构建 revision 未知，不能以远端当前 HEAD 冒充产物 revision。
4. 检查各 flavor 合并清单中的 HOME、设置及 Organizer/FolderCreator 入口；不要覆盖上游 main manifest。

## 回归

从仓库任意位置运行 `bash /path/to/Launcher3/mx/check.sh`：仅静态检查 MX 同名源码冲突、SettingsCache 路径、Fling 排除及 security flags SHA256。脚本按 package 与文件名检查 Java/Kotlin 源文件，不解析全部顶层声明，不检查 Jar 内容或完整编译图。

显式运行 `bash /path/to/Launcher3/mx/check.sh --build` 才会调用现有 Gradle wrapper，为三个 flavor 的 debug/release 构建 APK；需要本地 JDK、SDK 和依赖。脚本不安装 APK、不运行 adb、不更改默认桌面、应用数据或权限。

构建需要 JDK 21、Android SDK 37、Build Tools 37.0.0 和 Git LFS 实际文件。单独构建三个 Debug APK：

```sh
java -classpath gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain \
  :assembleWithquickstepDebug :assembleWithoutquickstepDebug :assembleGoDebug
```

输出在 `build/outputs/apk/`。三个 Debug 变体均在 API 37.2 模拟器上通过 HOME 冷启动、打开应用抽屉、点击时钟和返回桌面。它们共享 `com.android.launcher3` 包名，不能并排安装。普通 APK 验证不覆盖需要平台授权的 Recents 和 Taskbar。

可选人工真机回归：在已经安装并由用户自行选为桌面的环境中，检查启动、工作区加载、长按和桌面设置入口；权限不足时相关可选功能应降级。本脚本不驱动或改变设备状态。
