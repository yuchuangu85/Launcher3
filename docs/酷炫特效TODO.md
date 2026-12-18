# LauncherMX 酷炫特效 TODO

偏视觉和交互体验的特效功能，按实现成本排序。

按 LauncherMX 约定，新功能放在 `mx/` 下，设置界面用 Compose，上游代码只加钩子。已有的翻页特效体系（`mx/src/com/android/launcher3/mx/effects/`）可以作为特效开关和设置的入口。

## 成本低：仓库里已有基础

- [ ] **天气动效**：桌面或壁纸上实时显示下雨、下雪、起雾，跟随当地天气变化（Pixel 有类似效果）。
  - 基础：`platform_frameworks_libs/frameworks_libs_systemui/weathereffects`，是 AOSP 用 AGSL shader 写的天气效果。
  - 注意：这个模块有自己的 `settings.gradle`，目前不在 Launcher3 构建的子项目中，接入前要先加进构建。AGSL 需要 Android 13 以上。
- [ ] **多感官触感反馈**：翻页、拖拽、图标落位、文件夹开合时给出不同的振动，配合动画节奏。
  - 基础：子项目 `:msdllib`（Multi-Sensory Design Language）。
- [ ] **壁纸景深缩放**：打开应用、进入抽屉、下拉通知时，壁纸同步缩放和模糊。
  - 基础：`quickstep/src/com/android/launcher3/statehandlers/DepthController.java` 已实现一部分，分析见 [DepthController分析报告.md](DepthController分析报告.md)。
- [ ] **毛玻璃**：文件夹、抽屉、长按菜单的背景用实时模糊。
  - 基础：`quickstep/src/com/android/quickstep/views/BlurUtils.kt`、`systemui_shared` 的 `BlurUtils.java`，以及 Android 12 以上的跨窗口模糊。

## 成本中等：需要新写

- [ ] **液态玻璃 / 折射**：文件夹、Dock 背景带折射和高光，是 OriginOS 6、HyperOS 4、MagicOS 11 都在跟进的风格。用 AGSL `RuntimeShader`（Android 13 以上）实现。建议和「大文件夹」一起做。
- [ ] **卸载粒子动画**：删除图标时图标碎成粒子消散（小米、vivo 有类似效果）。
- [ ] **图标弹性让位**：拖动图标经过时，周围图标带弹簧效果让开；松手时图标惯性落位。
- [ ] **图标按压反馈**：按下图标时果冻回弹，或按手指位置 3D 倾斜。
- [ ] **动态图标**：时钟图标已有，扩展到日历日期、天气、电量图标实时变化。
- [ ] **壁纸视差**：陀螺仪驱动壁纸和图标分层偏移，形成立体感。
- [ ] **抽屉字母索引**：侧边字母栏在手指位置附近波浪式放大（类似 iOS 通讯录）。

## 成本高或受限

- [ ] **深度壁纸**：照片主体挡住时钟或小部件（类似 iOS 景深效果）。需要做主体分割，可以用 ML Kit Subject Segmentation。
- [ ] **AI 自然语言搜索**：在抽屉搜索里输入"昨天拍的照片""打车"，直接跳到对应功能。需要设备端模型，可以用 ML Kit GenAI。
- [ ] **AI 自动整理**：自动生成文件夹并起名，按使用习惯重排桌面。
- 灵动岛 / 流体云：属于状态栏和 SystemUI，Launcher 做不了，不列入计划。

## 建议顺序

1. 天气动效或触感反馈：仓库里有现成模块，最容易出效果。
2. 毛玻璃 + 液态玻璃文件夹：和国内版 TODO 里的「大文件夹」一起做，直接提升桌面质感。
3. 图标弹性让位、卸载粒子动画：用户日常操作里最常看到。
4. 其余按需要排期。

相关文档：[国内版TODO.md](国内版TODO.md)

整理于 2026-12-18。
