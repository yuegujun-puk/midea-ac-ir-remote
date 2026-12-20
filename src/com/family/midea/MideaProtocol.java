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
        StringBuilder sb = new StringBuilder();
        for (int shift = 40; shift >= 0; shift -= 8) {
            if (sb.length() > 0) sb.append(' ');
            int b = (int) ((state >> shift) & 0xFF);
            if (b < 0x10) sb.append('0');
            sb.append(Integer.toHexString(b).toUpperCase());
        }
        return sb.toString();
    }
}
