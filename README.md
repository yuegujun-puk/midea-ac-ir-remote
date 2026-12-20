# 美的空调遥控器（Android，无广告 / 不联网）

给家里老人用的美的空调红外遥控器。单页面、超大按键、无广告、无弹窗，
**不申请联网权限**，只申请「发射红外（TRANSMIT_IR）」和「震动反馈（VIBRATE）」。

- 包名：`com.family.midea`
- 版本：1.0（versionCode 1）
- minSdk 21（Android 5.0）/ targetSdk 33
- 纯 Android 框架实现，**零第三方依赖**，不需要 AndroidX / Gradle 插件
- 成品 APK 约 130 KB

## 目录结构

```
AndroidManifest.xml            清单：两个权限、可选红外特性、单 Activity
build.sh                       无 Gradle 构建脚本（aapt2 → javac → d8 → zipalign → apksigner）
res/
  drawable/ic_*.xml            自绘矢量图标（电源、加减、雪花、太阳、水滴、风、A、摆风、月牙、闪电、时钟）
  drawable/ic_launcher_foreground.xml   自适应图标前景
  mipmap-*/ic_launcher*.png    旧版桌面图标（48~192px）
  mipmap-anydpi-v26/           自适应图标
  values/                      颜色、主题、应用名「空调遥控器」
src/com/family/midea/
  MideaProtocol.java           美的 48 位红外协议：组帧、校验和、波形生成
  IrSender.java                ConsumerIrManager 封装（后台线程发射）
  MainActivity.java            全部界面与交互（程序化布局，无 XML 布局文件）
protocol-test/MideaProtocolTest.java   协议自测（纯 Java，可在电脑上直接跑）
```

## 构建

需要 JDK 8+ 与 Android SDK（`build-tools;34.0.0`、`platforms;android-33`）。

```bash
# 方式一：已有 SDK，用环境变量指定
ANDROID_SDK=/path/to/android-sdk ./build.sh

# 方式二：把 SDK 放到 ./sdk（含 build-tools/34.0.0 与 platforms/android-33）
./build.sh

# 可选：指定输出路径
./build.sh /path/to/美的空调遥控器.apk
```

首次运行会在脚本目录生成 `release.jks` 并用于签名（v1 + v2 + v3）。给自家用足够了；
要上应用商店请换成自己的密钥并妥善保管。

> 注意：换目录/删掉 `release.jks` 后重新编译会生成新密钥，新 APK 无法直接覆盖安装旧版本，
> 需要先卸载旧版再装。要给家里人反复升级，请保留同一个 `release.jks`。

## 协议自测

```bash
javac -encoding UTF-8 -d /tmp/tc src/com/family/midea/MideaProtocol.java protocol-test/MideaProtocolTest.java
java -cp /tmp/tc com.family.midea.MideaProtocolTest
```

覆盖：IRremoteESP8266 单元测试中的 21 条已知报文校验和、常用状态的整帧比对、
20,000 组随机状态的校验和与字段还原、波形长度/引导码/帧尾/反码帧/多轮间隔。

## 协议要点（美的空调 48 位，指令帧 0xA1）

| 项目 | 值 |
| --- | --- |
| 载波 | 38 kHz |
| 引导码 | mark 4480 µs + space 4480 µs |
| 数据 | 48 位，按字节 MSB 先发；每位 = mark 560 µs + (1 → space 1680 µs，0 → space 560 µs) |
| 帧尾 | mark 560 µs + space 5600 µs |
| 成对发送 | 正码帧后再发一遍按位取反的反码帧，构成一「轮」 |
| 重复 | 默认 1 轮（与原装遥控器一致）；设置里可改 2～3 轮，轮间额外间隔 60 ms |

字节（高 → 低，B5 先发）：

```
B5: 0xA1  = Type 0b001(指令) + Header 0b10100
B4: Mode[2:0] | Fan[4:3] | 未用[5] | Sleep[6] | Power[7]
B3: (温度℃ - 17)[4:0] | 0x40（摄氏标志位 0 + 与出厂帧一致的保留位 1）
B2: 0x01 | OffTimer[6:1]（半小时数 - 1，0x3F = 不定时）| 0x80
B1: 0xFF  （SensorTemp = 0x7F 不用 + disableSensor = 1）
B0: 校验和 = reverse8( -Σ reverse8(B1..B5) )   // 逐字节位反转求和取负后再位反转
```

模式：制冷 0、除湿 1、自动 2、制热 3、送风 4；风速：自动 0、低 1、中 2、高 3。

整条固定报文的“切换型”功能：

- 摆风：`0xA201FFFFFF7C`
- 节能：`0xA202FFFFFF7E`

核对来源：IRremoteESP8266 `ir_Midea.cpp/.h` 与 ESPHome `midea_ir` / `midea_protocol`，
两套独立实现的时序、位序、校验和与本项目逐项一致；默认状态 `0xA1826FFFFF62`
及 `0xA18048FFFF56`（制冷/自动风/25℃/开机）等报文可相互印证。

## 常见改动

- **界面尺寸**：`MainActivity` 中所有尺寸都走 `dp()`，改数字即可整体放大/缩小。
- **温度范围**：`MideaProtocol.MIN_TEMP / MAX_TEMP`（协议本身支持 17–30℃）。
- **默认状态**：`MainActivity.load()` 里的默认值（默认关机 / 制冷 / 26℃ / 自动风）。
- **发射轮数**：默认 1 轮，设置页可改；也可改 `MainActivity.load()` 的默认值。
- **增加新按键**：多数美的功能是整条固定报文，在 `MideaProtocol` 里加常量，
  再照 `onSwing()` 的写法接一个 Chip 即可。

## 已知边界

- 手机必须有红外发射器（`ConsumerIrManager.hasIrEmitter()`）；没有时 App 顶部会显示红色提示条。
- 适配的是美的 48 位协议（覆盖绝大多数美的及美的系壁挂机、柜机）。
  2010 年前后的极早期机型若使用更早的私有协议，可能不响应；
  可在「设置」里查看最近发出的 48 位码，据此另行适配。
- 界面为程序化布局，未使用 XML；如需改成 ViewBinding / Compose 需自行重构。
