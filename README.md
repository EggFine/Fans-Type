# Fan's Type

Android 中文输入法。目前能做的：全拼输入、整句转换、候选栏和全部候选面板、中英文切换、长按出符号、模糊音、单手模式、数字键盘，按住空格滑动可移动光标；选过的词会排到前面，长按候选词可以忘掉。

GitHub 仓库名不能带撇号，所以仓库叫 `Fans-Type`；应用显示名是 Fan's Type，包名是 `com.eggfine.fanstype`。

## 技术选型

| 部分 | 选择 | 原因 |
|---|---|---|
| 系统接入 | Kotlin + `InputMethodService` | 系统规定的输入法入口 |
| 键盘界面 | 一个自绘的 `View` | 多指快打由一处统一判断，启动时不用加载界面框架 |
| 拼音引擎 | librime（C++，经 JNI 接入） | 成熟，BSD 许可，别的平台以后也能用 |
| 词库 | 雾凇拼音 rime-ice | 词库质量好、持续维护；GPL-3.0，所以整个应用也是 GPL-3.0 |
| 设置页 | 原生 Kotlin，和键盘同一个 APK | 不为几个页面带上 Flutter 运行时 |
| 最低系统 | Android 11（API 30） | 一套窗口边距接口，不写旧版分支 |

备选方案、许可证和风险见 [docs/tech-choices.md](docs/tech-choices.md)。

两条原则：应用不申请联网权限；密码框里的输入不经过引擎，应用要求不学习的输入框（如浏览器无痕模式）不记词。

## 目录

```
app/      应用：输入法服务、键盘、设置页
  ime/       FansTypeService 接系统，InputController 连接引擎和输入框（不含 Android 代码，可单测），
             Field 按输入框类型决定用哪种键盘、回车写什么，CursorSlide 滑动空格时移动光标
  keyboard/  KeyboardLayout 排布、长按符号和触点判断，KeyboardView 绘制和触摸，
             CandidateBar 候选栏，CandidatePanel 全部候选，ForgetBar 询问是否忘掉选过的词，InputView 把它们拼在一起并处理单手模式，
             KeyAccessibility 让读屏软件认得每个键，Feedback 震动和声音
  settings/  启用引导和各项开关，Preferences 保存选择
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
3. **日常可用**（当前）：展开全部候选、模糊音、长按出符号、按键震动和声音、横屏、单手模式、TalkBack 读键。功能都已写好，还没有在真机上测；读屏只核对过按键信息，没有用 TalkBack 实际打过字。
   手感：按下的键放大显示，按住空格滑动移动光标，回车键写明搜索、发送等作用，数字框用大数字键盘，英文句首自动大写，双击 Shift 锁定大写。
4. **以后再定**：九宫格、双拼、皮肤、剪贴板、语音、词库同步。

## 许可证

[GPL-3.0](LICENSE)。应用内置的雾凇拼音词库是 GPL-3.0，librime 等组件各自的许可证随应用附带，可在设置页的「开源许可」里查看。把安装包发给别人时，要同时提供对应版本的源码。
