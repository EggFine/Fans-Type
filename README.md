# Fan's Type

Android 中文输入法。目前是项目骨架：键盘可以启用并输入英文字母、数字和符号，**还不能输入中文**，拼音是下一步。

GitHub 仓库名不能带撇号，所以仓库叫 `Fans-Type`；应用显示名是 Fan's Type，包名是 `com.eggfine.fanstype`。

## 技术选型

| 部分 | 选择 | 原因 |
|---|---|---|
| 系统接入 | Kotlin + `InputMethodService` | 系统规定的输入法入口 |
| 键盘界面 | 一个自绘的 `View` | 多指快打由一处统一判断，启动时不用加载界面框架 |
| 拼音引擎 | librime（C++，经 JNI 接入） | 成熟，BSD 许可，别的平台以后也能用 |
| 设置页 | 原生 Kotlin，和键盘同一个 APK | 不为几个页面带上 Flutter 运行时 |
| 最低系统 | Android 11（API 30） | 一套窗口边距接口，不写旧版分支 |

备选方案、许可证和风险见 [docs/tech-choices.md](docs/tech-choices.md)。

两条原则：应用不申请联网权限；密码框里的输入不经过引擎，也就不会被记进词库。

## 目录

```
app/      应用：输入法服务、键盘、设置页
  ime/       FansTypeService 接系统，InputController 连接引擎和输入框（不含 Android 代码，可单测）
  keyboard/  KeyboardLayout 排布和触点判断，KeyboardView 绘制和触摸
  settings/  启用引导页
engine/   输入引擎接口；librime 和 JNI 以后放在这里
tools/    smoke-test.sh：在设备上真实点按键盘并核对结果
```

## 构建

需要 JDK 21 和 Android SDK 37.2。

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
tools/smoke-test.sh app/build/outputs/apk/debug/app-debug.apk smoke-test   # 需要已连接的设备或模拟器
```

## 路线

1. **骨架**（当前）：能启用、能打字，CI 自动编译并在模拟器里试打。
2. **拼音最小可用版**：接入 librime 和一份词库，加候选栏、中英文切换。完成标准：在模拟器和真机上输入 `nihao` 能选出「你好」，重启后记得选过的词。
3. **日常可用**：整句输入、中文标点、长按出符号、按键音和震动设置、横屏和单手布局、TalkBack 读键。
4. **以后再定**：九宫格、双拼、皮肤、剪贴板、语音、词库同步。
