package com.family.midea;

/**
 * 美的（Midea）空调 48 位红外协议。
 *
 * 依据两个互相独立的开源实现交叉核对：
 *   - IRremoteESP8266 / ir_Midea.cpp (MideaAC)
 *   - ESPHome / components/midea_ir (MideaData, MideaProtocol)
 *
 * 帧结构（38kHz 载波）：
 *   引导码    mark 4480us + space 4480us
 *   48 位数据 每字节 MSB 先发；每位 = mark 560us + (bit=1 ? space 1680us : space 560us)
 *   帧尾      mark 560us + space 5600us
 *   随后把整帧 48 位取反（~data）再发一遍，构成一个完整的“一对”指令。
 *
 * 6 个字节（从高到低，B5 先发）：
 *   B5: Type=0b001(指令) + Header=0b10100            -> 0xA1
 *   B4: Mode[2:0] | Fan[4:3] | 未知[5] | Sleep[6] | Power[7]
 *   B3: Temp[4:0] = 温度-17 | 0x40（摄氏/华氏标志位及默认保留位）
 *   B2: 0x01 | OffTimer[6:1]（=半小时数-1，0x3F 表示不定时）| BeepDisable[7]
 *   B1: SensorTemp[6:0]（0x7F 表示不用）| disableSensor[7] -> 不用时即 0xFF
 *   B0: 校验和 = reverse8( -Σ reverse8(Bi) )，i 取 B1..B5
 */
public final class MideaProtocol {

    private MideaProtocol() {
    }

    // 模式编码（与协议一致，注意“自动”是 2）
    public static final int MODE_COOL = 0;
    public static final int MODE_DRY = 1;
    public static final int MODE_AUTO = 2;
    public static final int MODE_HEAT = 3;
    public static final int MODE_FAN = 4;

    // 风速编码
    public static final int FAN_AUTO = 0;
    public static final int FAN_LOW = 1;
    public static final int FAN_MED = 2;
    public static final int FAN_HIGH = 3;

    public static final int MIN_TEMP = 17;
    public static final int MAX_TEMP = 30;

    /** 垂直摆风“切换”指令（整条固定报文，按一次翻转一次状态） */
    public static final long CMD_SWING_TOGGLE = 0xA201FFFFFF7CL;
    /** 节能(ECO)“切换”指令 */
    public static final long CMD_ECONO_TOGGLE = 0xA202FFFFFF7EL;

    // ---- 时序（微秒）----
    public static final int HDR_MARK = 4480;
    public static final int HDR_SPACE = 4480;
    public static final int BIT_MARK = 560;
    public static final int ONE_SPACE = 1680;
    public static final int ZERO_SPACE = 560;
    public static final int FOOTER_MARK = 560;
    public static final int FOOTER_SPACE = 5600;
    /** 多轮补发时，两“对”之间额外增加的间隔 */
    public static final int INTER_PAIR_GAP = 60000;

    public static final int CARRIER_HZ = 38000;

    /**
     * 组出一帧 48 位指令。
     *
     * @param power            true=开机
     * @param mode             MODE_xxx
     * @param fan              FAN_xxx
     * @param tempC            设定温度 17..30（摄氏）
     * @param sleep            睡眠
     * @param offTimerHalfHour 定时关机的小时数×2（如 2 小时 = 4）；<=0 表示不定时
     */
    public static long buildState(boolean power, int mode, int fan, int tempC,
                                  boolean sleep, int offTimerHalfHour) {
        int t = Math.max(MIN_TEMP, Math.min(MAX_TEMP, tempC)) - MIN_TEMP;

        int b5 = 0xA1; // Type=001, Header=10100
        int b4 = (mode & 0x07) | ((fan & 0x03) << 3) | (sleep ? 0x40 : 0) | (power ? 0x80 : 0);
        int b3 = 0x40 | (t & 0x1F); // 摄氏模式；bit6 与出厂默认帧保持一致
        int off;
        if (offTimerHalfHour <= 0) {
            off = 0x3F; // 不定时
        } else {
            off = Math.max(0, Math.min(0x3F, offTimerHalfHour - 1));
        }
        int b2 = 0x01 | ((off & 0x3F) << 1) | 0x80;
        int b1 = 0xFF; // 不启用传感器温度

        int sum = checksum(b1, b2, b3, b4, b5);
        return ((long) b5 << 40) | ((long) b4 << 32) | ((long) b3 << 24)
                | ((long) b2 << 16) | ((long) b1 << 8) | (long) (sum & 0xFF);
    }

    /** 校验和：对 B1..B5 逐字节位反转求和取负，再位反转 */
    public static int checksum(int b1, int b2, int b3, int b4, int b5) {
        int sum = 0;
        sum -= reverse8(b1);
        sum -= reverse8(b2);
        sum -= reverse8(b3);
        sum -= reverse8(b4);
        sum -= reverse8(b5);
        return reverse8(sum & 0xFF);
    }

    public static boolean validChecksum(long state) {
        int b1 = (int) ((state >> 8) & 0xFF);
        int b2 = (int) ((state >> 16) & 0xFF);
        int b3 = (int) ((state >> 24) & 0xFF);
        int b4 = (int) ((state >> 32) & 0xFF);
        int b5 = (int) ((state >> 40) & 0xFF);
        return (int) (state & 0xFF) == checksum(b1, b2, b3, b4, b5);
    }

    public static int reverse8(int v) {
        int r = 0;
        for (int i = 0; i < 8; i++) {
            r = (r << 1) | (v & 1);
            v >>= 1;
        }
        return r & 0xFF;
    }

    /** 单个 48 位帧（100 个元素 = 50 组 mark/space） */
    public static int[] frame(long state, boolean inverted) {
        long mask = 0xFFFFFFFFFFFFL;
        long bits = (inverted ? (~state) : state) & mask;
        int[] out = new int[100];
        out[0] = HDR_MARK;
        out[1] = HDR_SPACE;
        int idx = 2;
        for (int i = 47; i >= 0; i--) {
            out[idx++] = BIT_MARK;
            out[idx++] = ((bits >> i) & 1L) != 0 ? ONE_SPACE : ZERO_SPACE;
        }
        out[idx++] = FOOTER_MARK;
        out[idx] = FOOTER_SPACE;
        return out;
    }

    /**
     * 生成可直接交给 ConsumerIrManager.transmit() 的波形数组。
     * 每一“轮”= 正码帧 + 反码帧（与原装遥控器按下一次完全一致）。
     */
    public static int[] buildPattern(long state, int rounds) {
        if (rounds < 1) rounds = 1;
        if (rounds > 5) rounds = 5;
        int[] fwd = frame(state, false);
        int[] inv = frame(state, true);
        int n = fwd.length;
        int[] out = new int[n * 2 * rounds];
        int pos = 0;
        for (int r = 0; r < rounds; r++) {
            System.arraycopy(fwd, 0, out, pos, n);
            pos += n;
            System.arraycopy(inv, 0, out, pos, n);
            pos += n;
            if (r < rounds - 1) {
                out[pos - 1] += INTER_PAIR_GAP;
            }
        }
        return out;
    }

    /** 调试用：把 48 位码格式化成 "A1 82 48 FF FF 54" */
    public static String hex(long state) {
        return hexBytes(6, state);
    }

    // =====================================================================
    // 老款美的空调：R05D 协议（识别码 0xB2，俗称“B2 协议”，配 R05D / R51D 遥控器）
    //
    // 依据《R05D/BG 遥控器电控功能规格书》与多份实测解码记录：
    //   帧格式（一次按键连发两帧，两帧内容完全相同）：
    //     L  [A ~A B ~B C ~C]  S  L  [A ~A B ~B C ~C]
    //   L 引导码 4400+4400µs；S 分隔码 540µs + 5220µs；位 0 = 540+540µs，位 1 = 540+1620µs
    //   A = 0xB2（普通指令），~A/B' /C' 为各字节按位取反，MSB 先发
    //   B = 风速[7:5] + 11111[4:0]；C = 温度[7:4] + 模式[3:2] + 00
    //   关机是固定帧 B=0x7B C=0xE0；摆风是固定帧 B=0x6B C=0xE0
    //
    // B 字节：风速 自动 101 / 低风 100 / 中风 010 / 高风 001 / 固定风 000
    //        抽湿、自动模式下风速固定为“固定风”000；制冷、制热、送风按所选风速
    // C 字节：温度码为格雷式码表（17→0, 18→1, 19→3, 20→2, 21→6, 22→7, 23→5,
    //        24→4, 25→C, 26→D, 27→9, 28→8, 29→A, 30→B；送风模式固定用 E）
    //        模式：自动 10 / 制冷 00 / 抽湿 01 / 制热 11 / 送风 01
    // =====================================================================

    public static final int B2_HDR_MARK = 4400;
    public static final int B2_HDR_SPACE = 4400;
    public static final int B2_BIT_MARK = 540;
    public static final int B2_ONE_SPACE = 1620;
    public static final int B2_ZERO_SPACE = 540;
    public static final int B2_FOOTER_MARK = 540;
    public static final int B2_FOOTER_SPACE = 5220;
    /** 关机固定帧 B=0x7B C=0xE0 */
    public static final long B2_OFF = 0xB27BE0L;
    /** 摆风固定帧 B=0x6B C=0xE0（每按一次翻转摆风状态） */
    public static final long B2_SWING = 0xB26BE0L;

    /** 17℃..30℃ 的温度码（格雷式） */
    private static final int[] B2_TEMP_CODES = {0, 1, 3, 2, 6, 7, 5, 4, 12, 13, 9, 8, 10, 11};
    /** 风速 -> B7..B5：自动 5、低风 4、中风 2、高风 1 */
    private static final int[] B2_FAN_CODES = {5, 4, 2, 1};

    /**
     * 组出老款 R05D 协议的 24 位有效码（发到线上会展开成 48 位：A ~A B ~B C ~C）。
     * 关机时直接返回固定帧 0xB27BE0。
     */
    public static long buildB2State(boolean power, int mode, int fan, int tempC) {
        if (!power) return B2_OFF;

        int fanCode;
        if (mode == MODE_AUTO || mode == MODE_DRY) {
            fanCode = 0; // 抽湿、自动模式：固定风
        } else {
            fanCode = B2_FAN_CODES[Math.max(0, Math.min(3, fan))];
        }

        int tempCode;
        int modeCode;
        if (mode == MODE_FAN) {
            tempCode = 0xE;
            modeCode = 1; // 送风与抽湿共用 01，用温度码 E 区分
        } else {
            int t = Math.max(MIN_TEMP, Math.min(MAX_TEMP, tempC)) - MIN_TEMP;
            tempCode = B2_TEMP_CODES[t];
            if (mode == MODE_COOL) modeCode = 0;
            else if (mode == MODE_DRY) modeCode = 1;
            else if (mode == MODE_AUTO) modeCode = 2;
            else modeCode = 3; // 制热
        }

        int b = (fanCode << 5) | 0x1F;
        int c = (tempCode << 4) | (modeCode << 2);
        return 0xB20000L | ((long) b << 8) | (long) c;
    }

    /** 把 24 位有效码展开成线上 48 位的 6 个字节：A ~A B ~B C ~C */
    public static int[] b2WireBytes(long payload24) {
        int a = (int) ((payload24 >> 16) & 0xFF);
        int b = (int) ((payload24 >> 8) & 0xFF);
        int c = (int) (payload24 & 0xFF);
        return new int[]{a, (~a) & 0xFF, b, (~b) & 0xFF, c, (~c) & 0xFF};
    }

    /** 老款协议单帧波形：引导码 + 48 位 + 分隔码（100 项） */
    public static int[] b2Frame(long payload24) {
        int[] bytes = b2WireBytes(payload24);
        int[] out = new int[100];
        out[0] = B2_HDR_MARK;
        out[1] = B2_HDR_SPACE;
        int idx = 2;
        for (int bi = 0; bi < 6; bi++) {
            for (int bit = 7; bit >= 0; bit--) {
                out[idx++] = B2_BIT_MARK;
                out[idx++] = ((bytes[bi] >> bit) & 1) != 0 ? B2_ONE_SPACE : B2_ZERO_SPACE;
            }
        }
        out[idx++] = B2_FOOTER_MARK;
        out[idx] = B2_FOOTER_SPACE;
        return out;
    }

    /**
     * 老款协议完整波形：原装遥控器一次按键连发两帧相同内容。
     *
     * @param pairs 连发的“组”数，1 组 = 两帧（与原装遥控器一致）
     */
    public static int[] buildB2Pattern(long payload24, int pairs) {
        if (pairs < 1) pairs = 1;
        if (pairs > 5) pairs = 5;
        int[] f = b2Frame(payload24);
        int n = f.length;
        int[] out = new int[n * 2 * pairs];
        int pos = 0;
        for (int r = 0; r < pairs; r++) {
            System.arraycopy(f, 0, out, pos, n);
            pos += n;
            System.arraycopy(f, 0, out, pos, n);
            pos += n;
            if (r < pairs - 1) {
                out[pos - 1] += 40000;
            }
        }
        return out;
    }

    /** 调试用：把老款 24 位码展开成线上 6 字节文本，如 "B2 4D 7B 84 E0 1F" */
    public static String hex24(long payload24) {
        int[] bytes = b2WireBytes(payload24);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < bytes.length; i++) {
            if (i > 0) sb.append(' ');
            if (bytes[i] < 0x10) sb.append('0');
            sb.append(Integer.toHexString(bytes[i]).toUpperCase());
        }
        return sb.toString();
    }

    private static String hexBytes(int n, long state) {
        StringBuilder sb = new StringBuilder();
        for (int shift = (n - 1) * 8; shift >= 0; shift -= 8) {
            if (sb.length() > 0) sb.append(' ');
            int b = (int) ((state >> shift) & 0xFF);
            if (b < 0x10) sb.append('0');
            sb.append(Integer.toHexString(b).toUpperCase());
        }
        return sb.toString();
    }
}
