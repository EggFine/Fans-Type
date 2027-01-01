# Fan's Type

Android 中文输入法。目前能做的：全拼、九键和七种双拼（小鹤、自然码、微软、搜狗、智能 ABC、紫光、拼音加加）输入、整句转换、候选栏和全部候选面板、中英文切换、长按或上滑按键出符号、模糊音、单手模式、数字键盘、表情面板、剪贴板历史、短语缩写（打几个字母就出整句）、联想（上屏后提示接下来的词、日期、算式结果和刚复制的内容，打英文时补全和纠正单词），按住空格滑动可移动光标，从退格键往左滑可清空文字，清空后能恢复；选过的词会排到前面，长按候选词可以忘掉，换手机时可以连同短语导出成文件再合并进来。配色、背景图片、外形、大小、每个按键和候选栏按钮都能自定义，还能导出成文件。

GitHub 仓库名不能带撇号，所以仓库叫 `Fans-Type`；应用显示名是 Fan's Type，包名是 `com.eggfine.fanstype`。

## 技术选型

| 部分 | 选择 | 原因 |
|---|---|---|
| 系统接入 | Kotlin + `InputMethodService` | 系统规定的输入法入口 |
| 键盘界面 | 一个自绘的 `View` | 多指快打由一处统一判断，启动时不用加载界面框架 |
| 拼音引擎 | librime（C++，经 JNI 接入） | 成熟，BSD 许可，别的平台以后也能用 |
| 词库 | 雾凇拼音 rime-ice | 词库质量好、持续维护；GPL-3.0，所以整个应用也是 GPL-3.0 |
| 设置页 | Jetpack Compose 加 miuix 组件库，和键盘同一个 APK | 设置行、滑杆、取色都现成；键盘不用 Compose，弹出速度不受影响 |
| 最低系统 | Android 11（API 30） | 一套窗口边距接口，不写旧版分支 |

备选方案、许可证和风险见 [docs/tech-choices.md](docs/tech-choices.md)。

两条原则：应用不申请联网权限；密码框里的输入不经过引擎，应用要求不学习的输入框（如浏览器无痕模式）不记词。

## 目录

```
app/      应用：输入法服务、键盘、设置页
  ime/       FansTypeService 接系统，InputController 连接引擎和输入框（不含 Android 代码，可单测），
             Field 按输入框类型决定用哪种键盘、回车写什么，CursorSlide 滑动空格时移动光标，Suggestions 算日期和算式，Clearing 清空光标前的文字并记下来以便恢复
  keyboard/  KeyboardLayout 排布、长按符号和触点判断，KeyboardView 绘制和触摸，Swipe 判断上滑和左滑，
             CandidateBar 候选栏，ToolBar 没有候选时的按钮，CandidatePanel 全部候选，EmojiPanel 表情，ClipPanel 复制过的文字，AskBar 询问是否忘掉选过的词、提供恢复清空的文字，InputView 把它们拼在一起并处理单手模式，
             KeyAccessibility 让读屏软件认得每个键，Feedback 震动和声音
  design/    用户自定义的部分：Design 是一份键盘方案，DesignJson 读写它，DesignFiles 管图片和字体，
             Look 按当前屏幕算出颜色和像素
  settings/  应用界面：SettingsActivity 切换页面，HomePage 首页，LookPages 配色、大小、手感，
             KeyPages 按键布局和候选栏按钮，Phrases 短语缩写，Clips 剪贴板历史的规则，Learned 记住的词和短语的导出、导入，Parts 共用控件和键盘预览，Preferences 保存选择
engine/   输入引擎：接口、librime 的 Kotlin 封装
  native/    JNI 桥、输入方案，以及下载并编译 librime 和词库的脚本
tools/    smoke-test.sh：在设备上真实点按键盘并核对结果
```

## 构建

需要 JDK 21 和 Android SDK 37.2。第一次构建前，以及 `engine/native/` 有改动后，要先编译引擎和词库；这一步另需 NDK 29.0.14206865、CMake 3.25 以上、Ninja 和本机的 C++ 编译器：

```bash
engine/native/build.sh   # 结果在 engine/native/out，编完会自动试打一遍
```

之后日常构建只需要：

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
tools/smoke-test.sh app/build/outputs/apk/debug/app-debug.apk smoke-test   # 需要已连接的设备或模拟器
```

## 路线

1. **骨架**（完成）：能启用、能打字，CI 自动编译并在模拟器里试打。
2. **拼音最小可用版**（完成）：librime、雾凇词库、候选栏、中文标点、中英文切换。真机还没有测。
3. **日常可用**（完成）：展开全部候选、模糊音、长按出符号、按键震动和声音、横屏、单手模式、TalkBack 读键。功能都已写好，还没有在真机上测；读屏只核对过按键信息，没有用 TalkBack 实际打过字。
   手感：按下的键放大显示，按住空格滑动移动光标，上滑按键打出角上的符号，从退格键左滑清空文字并可恢复（这两项能在设置里关掉），回车键写明搜索、发送等作用，数字框用大数字键盘，英文句首自动大写，双击 Shift 锁定大写。
4. **键盘 DIY**（当前）：8 套主题，每种颜色可改，背景图片、字体、圆角、间距、高度、字号，字母、九键、符号、数字、电话、日期六页的每个键，候选栏按钮，震动和声音强度，方案可连同图片和字体导入导出。还没有在真机上测。
   双拼：七种方案都用雾凇自带的拼写规则，键面下方标出每个键代表的声母和韵母，和全拼共用学过的词。
   九键：输入框里显示拼音，左列可以点选音节，拼音多时上下滑动；打 2 到 4 个键时也认首字母（wx 出微信）。九键上不出英文单词，打英文要切到英文。
   表情和剪贴板：没有候选词时，候选栏上有这两个按钮，不想要可以移除。表情按 Unicode 18 的分类排列，手机字体里没有的不显示，长按可选肤色。剪贴板历史默认关闭，开启后只存在手机上，最多 30 条，一天后删除，固定的一直保留；应用标为敏感的内容不存，锁屏时不显示。
   联想：接下来的词从雾凇词库里算出来（`engine/native/next_words.sh`），不记录用户打过什么；算式打到等号就给结果，单个数字加等号给中文大写；两分钟内复制的文字可以一键粘贴，不会另外保存。英文单词表来自 Android 自带键盘（Apache-2.0），用 `tools/english-words.py` 生成。可以在设置里关掉。
   换手机：记住的词和短语可以导出成一个 zip 文件，导入时和手机上已有的合并。词的部分是 librime 自己的用户词典快照。
5. **以后再定**：语音、词库同步。

## 许可证

[GPL-3.0](LICENSE)。应用内置的雾凇拼音词库是 GPL-3.0，librime 等组件各自的许可证随应用附带，可在应用的「开源许可」里查看。把安装包发给别人时，要同时提供对应版本的源码。
