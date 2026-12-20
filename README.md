# 美的空调遥控器（Android，无广告 / 不联网）

> 喵~ 给长辈做的无广告遥控器。据说每按一次键，都有一声喵顺着红外线飘进空调里，
> 空调听了心情好，制冷都更卖力。（并没有）—— 一只死不承认自己是猫娘的维护者留

```
  ／l、
 （ﾟ､ ｡ ７
 　l  ~ヽ
 　じしf_,)ノ
```

给家里老人用的美的空调红外遥控器。单页面、超大按键、无广告、无弹窗，
**不申请联网权限**，只申请「发射红外（TRANSMIT_IR）」和「震动反馈（VIBRATE）」。

- 包名：`com.family.midea`
- 版本：1.1（versionCode 2）
- minSdk 21（Android 5.0）/ targetSdk 33
- 纯 Android 框架实现，**零第三方依赖**，不需要 AndroidX / Gradle 插件
- 成品 APK 约 130 KB

## 两代协议，一次按键都发（v1.1）

| | 老款 R05D（0xB2） | 新款 0xA1 |
| --- | --- | --- |
| 对应遥控器 | R05D/BG、R51D/C、RN51A/BG-M 等十几年前的老机型 | R51、RG57 等较新机型 |
| 帧结构 | `L [A ~A B ~B C ~C] S L [A ~A B ~B C ~C]`，两帧相同 | 一帧 48 位 + 其按位取反帧，正反成对 |
| 识别 | A = 0xB2 | B5 = 0xA1 |
| 时序 | 引导 4400/4400，位 540+(540/1620)，分隔 540+5220 | 引导 4480/4480，位 560+(560/1680)，帧尾 560+5600 |
| 状态 | 无独立电源位，关机用固定帧 `B2 4D 7B 84 E0 1F` | 有 Power 位，状态帧自带开关 |
| 校验 | 靠每字节后紧跟反码 | B0 = reverse8(−Σ reverse8(B1..B5)) |

- 默认「自动」：每次按键先发 0xB2，再发 0xA1，两套互不干扰（识别码不符，接收端会忽略）。
- 「设置 → 空调信号格式」可锁定只发其中一种。
- 老款没有的按键（睡眠 / 节能 / 定时）在锁定老款时会置灰并提示，不会发无效帧。
- 两版 `release.jks` 相同（证书 SHA-256 `3290bf9c…`），v1.1 可直接覆盖安装 v1.0。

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
  MideaProtocol.java           两套协议：组帧、校验和、波形生成（A1 与 R05D/B2）
  IrSender.java                ConsumerIrManager 封装（后台线程发射 + 本机红外诊断）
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

覆盖：

- **0xA1**：IRremoteESP8266 单元测试里的 21 条已知报文校验和、常用状态整帧比对、
  20,000 组随机状态的校验和与字段还原、波形长度 / 引导码 / 帧尾 / 反码帧 / 多轮间隔。
- **R05D（0xB2）**：关机帧、规格书示例（制冷 25℃ 自动风 `B2 4D BF 40 C0 3F`）、
  与实测抓包一致的制热 22℃ / 抽湿 22℃ / 自动 22℃ / 送风低风帧、17–30℃ 温度码表全覆盖、
  两帧相同、引导码 / 分隔码 / 位序 / 反码字节、单组时长。

## 协议细节

### 1）老款 R05D（0xB2）

一次按键连发两帧相同内容：`L [A ~A B ~B C ~C] S L [A ~A B ~B C ~C]`，38 kHz。

- L 引导码 4400 µs + 4400 µs；S 分隔码 540 µs 高 + 5220 µs 低；位 0 = 540 + 540 µs，位 1 = 540 + 1620 µs
- A = 0xB2（普通指令），`~A`、`B'`、`C'` 为按位取反；MSB 先发
- **B** = 风速[7:5] + `11111`：自动 `101`、低风 `100`、中风 `010`、高风 `001`、固定风 `000`
  （抽湿、自动模式固定用 `000`；制冷、制热、送风按所选风速）
- **C** = 温度[7:4] + 模式[3:2] + `00`
  - 温度码（格雷式）：17→0、18→1、19→3、20→2、21→6、22→7、23→5、24→4、25→C、26→D、27→9、28→8、29→A、30→B；送风固定 `E`
  - 模式：自动 `10`、制冷 `00`、抽湿 `01`、制热 `11`、送风 `01`
- 固定帧：关机 `B2 4D 7B 84 E0 1F`（B=7B、C=E0）；摆风 `B2 4D 6B 94 E0 1F`（B=6B、C=E0）
- 依据：《R05D/BG 遥控器电控功能规格书》、scott-sloan R05D 研究、R51D/C 实测记录、Coolix/0xB2 抓包互相印证

### 2）新款 0xA1

- 引导码 4480/4480，位 560+(560/1680)，帧尾 560/5600；随后发一帧按位取反的反码帧，正反为一“轮”
- `B5`=0xA1；`B4`=Mode[2:0]|Fan[4:3]|Sleep[6]|Power[7]；`B3`=(℃−17)|0x40；
  `B2`=0x01|OffTimer[6:1]|0x80；`B1`=0xFF；`B0`=reverse8(−Σreverse8(B1..B5))
- 模式：制冷 0、除湿 1、自动 2、制热 3、送风 4；风速：自动 0、低 1、中 2、高 3
- 特殊帧：摆风 `0xA201FFFFFF7C`、节能 `0xA202FFFFFF7E`

## 常见改动

- **界面尺寸**：`MainActivity` 中所有尺寸都走 `dp()`，改数字即可整体放大/缩小。
- **温度范围**：`MideaProtocol.MIN_TEMP / MAX_TEMP`（协议本身支持 17–30℃）。
- **默认状态**：`MainActivity.load()` 里的默认值（默认关机 / 制冷 / 26℃ / 自动风 / 信号格式自动）。
- **发射轮数**：默认 1 轮，设置页可改（R05D 的一“轮”= 原装遥控器的一次按键=两帧）。
- **默认信号格式**：`load()` 中 `proto` 的默认值 0=自动、1=只发老款、2=只发新款。

## 已知边界

- 手机必须有红外发射器（`ConsumerIrManager.hasIrEmitter()`）；没有时 App 顶部会显示红色提示条，
  设置页也会显示“本机红外：不可用”。
- 设置页可显示最近一次实际发出的两套报文与载波范围，配合另一台手机的相机（看紫白闪光）
  可区分“没发出去”和“格式不对”。
- R05D 的定时/睡眠/强劲等扩展帧格式（带 D 字节或 0xB7 特殊帧）尚未实现，
  老款机型上这三类按键会置灰。

---

喵。（全文完）
