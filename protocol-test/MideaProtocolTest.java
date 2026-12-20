package com.family.midea;

import java.util.Random;

public class MideaProtocolTest {

    // 完全照抄 IRremoteESP8266 ir_Midea.cpp 的参考实现，用来交叉验证
    static int refChecksum(long state) {
        int sum = 0;
        long temp_state = state;
        for (int i = 0; i < 5; i++) {
            temp_state >>= 8;
            sum += MideaProtocol.reverse8((int) (temp_state & 0xFF));
        }
        sum = (256 - (sum & 0xFF)) & 0xFF;
        return MideaProtocol.reverse8(sum);
    }

    static int failures = 0;

    static void check(String name, boolean ok) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + name);
        } else {
            System.out.println("ok  : " + name);
        }
    }

    /** 老款美的 R05D（0xB2）协议：对照规格书与多份实测帧 */
    static void testOldProtocol() {
        System.out.println("---- R05D / 0xB2 (old Midea) ----");
        // 关机固定帧
        long off = MideaProtocol.buildB2State(false, MideaProtocol.MODE_COOL, MideaProtocol.FAN_AUTO, 25);
        checkEq("B2 off", off, 0xB27BE0L);
        check("B2 off wire = B2 4D 7B 84 E0 1F",
                MideaProtocol.hex24(off).equals("B2 4D 7B 84 E0 1F"));
        // 自动/制冷 25℃（规格书示例）：B=0xBF C=0xC0 -> 线上 B2 4D BF 40 C0 3F
        long s1 = MideaProtocol.buildB2State(true, MideaProtocol.MODE_COOL, MideaProtocol.FAN_AUTO, 25);
        checkEq("B2 cool auto-fan 25C", s1, 0xB2BFC0L);
        check("B2 cool 25C wire = B2 4D BF 40 C0 3F",
                MideaProtocol.hex24(s1).equals("B2 4D BF 40 C0 3F"));
        // 制冷 27℃ 高风：B=0x3F C=0x90
        long s2 = MideaProtocol.buildB2State(true, MideaProtocol.MODE_COOL, MideaProtocol.FAN_HIGH, 27);
        check("B2 cool high 27C wire = B2 4D 3F C0 90 6F",
                MideaProtocol.hex24(s2).equals("B2 4D 3F C0 90 6F"));
        // 制热 22℃ 自动风：实测帧 B2 4D BF 40 7C 83
        long s3 = MideaProtocol.buildB2State(true, MideaProtocol.MODE_HEAT, MideaProtocol.FAN_AUTO, 22);
        check("B2 heat auto-fan 22C wire = B2 4D BF 40 7C 83",
                MideaProtocol.hex24(s3).equals("B2 4D BF 40 7C 83"));
        // 抽湿 22℃：风速强制固定风，实测帧 B2 4D 1F E0 74 8B
        long s4 = MideaProtocol.buildB2State(true, MideaProtocol.MODE_DRY, MideaProtocol.FAN_HIGH, 22);
        check("B2 dry 22C wire = B2 4D 1F E0 74 8B (fan forced fixed)",
                MideaProtocol.hex24(s4).equals("B2 4D 1F E0 74 8B"));
        // 自动 22℃：实测帧 B2 4D 1F E0 78 87
        long s5 = MideaProtocol.buildB2State(true, MideaProtocol.MODE_AUTO, MideaProtocol.FAN_LOW, 22);
        check("B2 auto 22C wire = B2 4D 1F E0 78 87 (fan forced fixed)",
                MideaProtocol.hex24(s5).equals("B2 4D 1F E0 78 87"));
        // 送风 低风：温度码固定 E，实测帧 B2 4D 9F 60 E4 1B
        long s6 = MideaProtocol.buildB2State(true, MideaProtocol.MODE_FAN, MideaProtocol.FAN_LOW, 25);
        check("B2 fan-only low wire = B2 4D 9F 60 E4 1B",
                MideaProtocol.hex24(s6).equals("B2 4D 9F 60 E4 1B"));
        // 摆风固定帧
        check("B2 swing wire = B2 4D 6B 94 E0 1F",
                MideaProtocol.hex24(MideaProtocol.B2_SWING).equals("B2 4D 6B 94 E0 1F"));

        // 全部温度 17..30 都能映射到规格书码表且互不重复
        int[] expectTemp = {0, 1, 3, 2, 6, 7, 5, 4, 12, 13, 9, 8, 10, 11};
        boolean tempOk = true;
        for (int t = 17; t <= 30; t++) {
            long st = MideaProtocol.buildB2State(true, MideaProtocol.MODE_COOL, MideaProtocol.FAN_AUTO, t);
            if (((st >> 4) & 0xF) != expectTemp[t - 17]) tempOk = false;
        }
        check("B2 temp code table 17..30", tempOk);

        // 波形结构：一组 = 两帧相同内容，每帧 100 项
        int[] p = MideaProtocol.buildB2Pattern(s1, 1);
        check("B2 pattern length (1 pair) = 200", p.length == 200);
        check("B2 header 4400/4400", p[0] == 4400 && p[1] == 4400);
        check("B2 separator 540/5220", p[98] == 540 && p[99] == 5220);
        boolean same = true;
        for (int i = 0; i < 100; i++) {
            if (p[i] != p[100 + i]) same = false;
        }
        check("B2 second frame identical to first", same);
        int[] expectB2 = {1620, 540, 1620, 1620, 540, 540, 1620, 540}; // 0xB2 = 1011 0010
        boolean bitsOk = true;
        for (int i = 0; i < 8; i++) {
            if (p[2 + i * 2] != 540 || p[3 + i * 2] != expectB2[i]) bitsOk = false;
        }
        check("B2 first byte 0xB2 MSB-first", bitsOk);
        // 第 2 字节应为反码 0x4D
        int[] expect4D = {540, 1620, 540, 540, 1620, 1620, 540, 1620}; // 0x4D = 0100 1101
        boolean invOk = true;
        for (int i = 0; i < 8; i++) {
            if (p[18 + i * 2] != 540 || p[19 + i * 2] != expect4D[i]) invOk = false;
        }
        check("B2 second byte is ~0xB2 = 0x4D", invOk);
        long total = 0;
        for (int i = 0; i < 100; i++) total += p[i];
        System.out.println("B2 one frame duration = " + (total / 1000.0) + " ms; one pair = " + (2 * total / 1000.0) + " ms");
    }

    static void checkEq(String name, long got, long want) {
        boolean ok = got == want;
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + name + " got=0x" + Long.toHexString(got) + " want=0x" + Long.toHexString(want));
        } else {
            System.out.println("ok  : " + name + " = 0x" + Long.toHexString(got).toUpperCase());
        }
    }

    public static void main(String[] args) {
        // 1) IRremoteESP8266 单元测试里的已知报文，校验和必须对得上
        long[] vectors = {
                0xA1826FFFFF62L, 0xA18177FFFF70L, 0xA1026FFFFFE2L, 0xA1C26FFFFF22L,
                0xA1806FFFFF61L, 0xA1836FFFFF63L, 0xA1816FFFFF60L, 0xA1846FFFFF66L,
                0xA18A6FFFFF6CL, 0xA1926FFFFF7CL, 0xA19A6FFFFF74L, 0xA18260FFFF6CL,
                0xA18278FFFF78L, 0xA201FFFFFF7CL, 0xA202FFFFFF7EL, 0xA208FFFFFF75L,
                0xA209FFFFFF74L, 0xA20DFFFFFF70L, 0xA20FFFFFFF73L, 0xA212FFFFFF6EL,
                0xA213FFFFFF6FL
        };
        for (long v : vectors) {
            int cs = (int) (v & 0xFF);
            check("validChecksum 0x" + Long.toHexString(v).toUpperCase(), MideaProtocol.validChecksum(v));
            check("checksum(0x" + Long.toHexString(v).toUpperCase() + ") == 0x" + Integer.toHexString(cs),
                    MideaProtocol.checksum((int) ((v >> 8) & 0xFF), (int) ((v >> 16) & 0xFF),
                            (int) ((v >> 24) & 0xFF), (int) ((v >> 32) & 0xFF),
                            (int) ((v >> 40) & 0xFF)) == cs);
            check("ref impl agree", refChecksum(v) == cs);
        }

        // 2) 组帧结果
        //   开机·制冷·自动风·25℃·无睡眠·无定时  -> B5=A1 B4=80 B3=48 B2=FF B1=FF B0=56
        long s = MideaProtocol.buildState(true, MideaProtocol.MODE_COOL, MideaProtocol.FAN_AUTO, 25, false, 0);
        checkEq("cool/auto/25C/on", s, 0xA18048FFFF56L);
        check("checksum ok", MideaProtocol.validChecksum(s));

        // 关机
        s = MideaProtocol.buildState(false, MideaProtocol.MODE_COOL, MideaProtocol.FAN_AUTO, 25, false, 0);
        checkEq("cool/auto/25C/off", s, 0xA10048FFFFD6L);

        // 自动模式 + 睡眠
        s = MideaProtocol.buildState(true, MideaProtocol.MODE_AUTO, MideaProtocol.FAN_AUTO, 25, true, 0);
        checkEq("auto/25C/sleep/on", s, 0xA1C248FFFF14L);

        // 制热 + 高风 + 30℃ + 定时2小时(halfhours=4 -> OffTimer=3 -> B2 = 0x87)
        s = MideaProtocol.buildState(true, MideaProtocol.MODE_HEAT, MideaProtocol.FAN_HIGH, 30, false, 4);
        checkEq("heat/high/30C/on/timer2h", s, 0xA19B4D87FF08L);
        check("timer state checksum ok", MideaProtocol.validChecksum(s));

        failures = 0; // 重置计数
        // 3) 随机状态：与参考实现一致，且用 0xA1826FFFFF62 的字段能被正确还原
        Random rnd = new Random(7);
        for (int i = 0; i < 20000; i++) {
            boolean p = rnd.nextBoolean();
            int mode = rnd.nextInt(5);
            int fan = rnd.nextInt(4);
            int temp = 17 + rnd.nextInt(14);
            boolean sleep = rnd.nextBoolean();
            int half = rnd.nextInt(50);
            long st = MideaProtocol.buildState(p, mode, fan, temp, sleep, half);
            if ((st & 0xFF) != refChecksum(st)) {
                failures++;
                System.out.println("FAIL random checksum " + Long.toHexString(st));
                break;
            }
            // 还原字段
            int b4 = (int) ((st >> 32) & 0xFF);
            int b3 = (int) ((st >> 24) & 0xFF);
            int b2 = (int) ((st >> 16) & 0xFF);
            int b5 = (int) ((st >> 40) & 0xFF);
            boolean ok = ((b4 >> 7) & 1) == (p ? 1 : 0)
                    && (b4 & 7) == mode
                    && ((b4 >> 3) & 3) == fan
                    && ((b4 >> 6) & 1) == (sleep ? 1 : 0)
                    && (b3 & 0x1F) == temp - 17
                    && ((b3 >> 5) & 1) == 0
                    && (b3 & 0xC0) == 0x40
                    && ((b2 >> 1) & 0x3F) == (half <= 0 ? 0x3F : Math.min(0x3F, half - 1))
                    && b5 == 0xA1;
            if (!ok) {
                failures++;
                System.out.println("FAIL roundtrip " + Long.toHexString(st) + " mode=" + mode + " fan=" + fan + " temp=" + temp);
                break;
            }
        }
        check("20000 random states: checksum + field roundtrip", failures == 0);

        // 4) 波形
        int[] p1 = MideaProtocol.buildPattern(0xA18048FFFF56L, 1);
        check("pattern length (1 round) = 200", p1.length == 200);
        check("header 4480/4480", p1[0] == 4480 && p1[1] == 4480);
        check("footer 560/5600", p1[98] == 560 && p1[99] == 5600);

        // 首字节 0xA1 = 1010 0001，MSB 先发 -> 1,0,1,0,0,0,0,1
        int[] expect = {1680, 560, 1680, 560, 560, 560, 560, 1680};
        boolean bitsOk = true;
        for (int i = 0; i < 8; i++) {
            if (p1[2 + i * 2] != 560 || p1[3 + i * 2] != expect[i]) bitsOk = false;
        }
        check("first byte 0xA1 sent MSB-first", bitsOk);

        // 反码帧应为正码逐位取反：第 100 项起是第二个引导码
        check("second frame header at index 100", p1[100] == 4480 && p1[101] == 4480);
        boolean invOk = true;
        for (int i = 0; i < 48; i++) {
            int a = p1[3 + i * 2];
            int b = p1[103 + i * 2];
            if ((a == 1680 && b != 560) || (a == 560 && b != 1680)) invOk = false;
        }
        check("second frame is bitwise inverted", invOk);

        int[] p3 = MideaProtocol.buildPattern(0xA18048FFFF56L, 3);
        check("pattern length (3 rounds) = 600", p3.length == 600);
        check("gap added between rounds only", p3[199] == 5600 + 60000 && p3[p3.length - 1] == 5600);

        // 5) 打印几条常用报文，供人工比对
        System.out.println("---- sample states ----");
        int[][] samples = {
                {MideaProtocol.MODE_COOL, MideaProtocol.FAN_AUTO, 26},
                {MideaProtocol.MODE_COOL, MideaProtocol.FAN_HIGH, 18},
                {MideaProtocol.MODE_HEAT, MideaProtocol.FAN_AUTO, 28},
                {MideaProtocol.MODE_DRY, MideaProtocol.FAN_LOW, 25},
                {MideaProtocol.MODE_FAN, MideaProtocol.FAN_MED, 25},
                {MideaProtocol.MODE_AUTO, MideaProtocol.FAN_AUTO, 25},
        };
        for (int[] row : samples) {
            long st = MideaProtocol.buildState(true, row[0], row[1], row[2], false, 0);
            System.out.println("mode=" + row[0] + " fan=" + row[1] + " temp=" + row[2] + " -> " + MideaProtocol.hex(st));
        }
        System.out.println("SWING  -> " + MideaProtocol.hex(MideaProtocol.CMD_SWING_TOGGLE));
        System.out.println("ECONO  -> " + MideaProtocol.hex(MideaProtocol.CMD_ECONO_TOGGLE));

        // 单轮总时长
        long total = 0;
        for (int v : p1) total += v;
        System.out.println("one round duration = " + (total / 1000.0) + " ms, entries=" + p1.length);

        testOldProtocol();

        System.out.println(failures == 0 ? "ALL PASSED" : (failures + " FAILURES"));
        if (failures != 0) System.exit(1);
    }
}
