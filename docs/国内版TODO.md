# LauncherMX 国内版 TODO

参考国内主流厂商桌面（华为、荣耀、小米、vivo、OPPO）整理的待做功能。

LauncherMX 已有：图标大小、文件夹样式、翻页特效、Hotseat 列数跟随桌面列数、抽屉拼音搜索。

按 LauncherMX 约定，新功能放在 `mx/` 下，设置界面用 Compose，上游代码只加钩子。

## 待做功能（按优先级）

- [x] **大文件夹**：文件夹预览里的图标直接可点，点击直接打开应用，点空白处或标题再展开文件夹。用户感知强，可以复用现有文件夹代码。
- [ ] **隐藏应用**：桌面双指张开进入隐藏应用列表，可选加密验证。
- [ ] **小部件叠加**：同一位置放多个小部件，左右或上下滑动切换。
- [ ] **一键整理桌面**：自动对齐、填补空位。
- [x] **抽屉分类**：抽屉按字母或按应用类型分组。
- [ ] **图标直接变卡片**：图标上滑弹出该应用的小部件，或长按拉伸图标变成卡片，不用去小部件列表找。
- [ ] **智能推荐**：按时间和场景推荐应用（负一屏或桌面卡片）。
- [ ] **锁定桌面布局**：防止误拖动、误删除。
- [ ] **自由网格**：大小图标和小部件混排（参考 vivo 华容网格）。
- [ ] **长辈 / 简易模式**：大图标、少页面。
- [ ] **手势**：下滑打开搜索或通知栏，上滑打开抽屉，双指捏合进入编辑模式。

## 几家都有的功能

1. 桌面 / 抽屉两种模式，抽屉支持按字母或分类排列
2. 大文件夹
3. 卡片 / 小部件叠加
4. 图标直接变卡片
5. 智能推荐
6. 隐藏应用 / 应用加密
7. 布局调节：行列数、图标大小、隐藏图标名称、锁定布局
8. 一键整理
9. 主题商店：图标包、壁纸、字体统一更换
10. 长辈 / 简易模式
11. 固定的几种手势选项

## 各家特色功能

| 厂商 / 系统 | 有代表性的桌面功能 |
|---|---|
| 华为 HarmonyOS | 大文件夹（华为最早推出）；服务卡片（图标上滑弹出卡片，可拖到桌面）；卡片叠加；小艺建议；桌面自动对齐整理 |
| 荣耀 MagicOS | 大文件夹、上滑出卡片、卡片叠加；YOYO 建议；任意门（系统层功能，和桌面联动） |
| 小米 HyperOS | 经典桌面 / 抽屉模式切换，抽屉自动分类；双指张开进入隐藏应用；图标大小和样式可调；锁定桌面布局。HyperOS 4 新增：同一区域叠放多种小部件、文件夹大小不再固定 |
| vivo OriginOS | 原子组件（统一风格的小部件）；华容网格（大小图标、组件混排的自由网格）；变形器（同一应用在图标、大图标、组件之间切换）；原子岛 |
| OPPO ColorOS | 大文件夹；图标可直接拉伸成大文件夹或卡片；桌面卡片；流体云（状态栏实时活动，系统层功能） |

## 和 Google Play 第三方启动器的区别

国产桌面重点在**卡片体系、大文件夹、智能推荐**，追求"不打开应用就能用"。第三方启动器重点在**自定义自由度**：手势绑定任意动作、第三方图标包、布局备份。国产桌面很少开放"手势绑定任意动作"，一般只给几个固定选项。

## 说明

整理于 2026-12-18。搜索到的官方和评测页面主要讲动画引擎、AI 和灵动岛类功能，专门讲桌面的内容很少，表中大部分内容来自各家系统前几个大版本。最新版（HyperOS 4、ColorOS 16、OriginOS 6、HarmonyOS 6、MagicOS 10）的具体叫法和入口可能有变化，做竞品对标前需要用真机核对。

参考来源：

- [HyperOS 4 Complete Overhaul (3DMGame)](https://en.3dmgame.com/news/1668)
- [Xiaomi HyperOS (Wikipedia)](https://en.wikipedia.org/wiki/Xiaomi_HyperOS)
- [HyperOS vs MIUI 2026 (MefMobile)](https://mefmobile.org/hyperos-vs-miui-what-changes-for-xiaomi-phone-owners-in-2026/)
- [ColorOS 16 Global Unveiling (OPPO)](https://www.oppo.com/en/newsroom/press/coloros-16-upcoming-global-unveil/)
- [How to Customize ColorOS (Sam Beckman)](https://recorder-chinchilla-3fsf.squarespace.com/article/coloros-launcher-customization-guide)
- [OriginOS 6 (vivo)](https://www.vivo.com/au/originos)
- [All the OriginOS 6 Features (Beebom)](https://gadgets.beebom.com/guides/originos-6-features-list)
- [HarmonyOS 服务卡片开发实践（华为开发者）](https://developer.huawei.com/consumer/cn/blog/topic/03641673708030043)
- [基于ArkTs实现小艺建议（华为开发者）](https://developer.huawei.com/consumer/cn/blog/topic/03208470173063033)
- [堆叠式卡片怎么实现（华为开发者问答）](https://developer.huawei.com/consumer/cn/forum/topic/0204181587979323983)
