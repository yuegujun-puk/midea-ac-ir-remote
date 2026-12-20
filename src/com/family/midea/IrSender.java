package com.family.midea;

import android.content.Context;
import android.hardware.ConsumerIrManager;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 负责把指令变成 38kHz 红外波形发射出去（后台线程，避免卡界面） */
public class IrSender {

    public interface Callback {
        void onResult(boolean ok, String error);
    }

    private final ConsumerIrManager cim;
    private final boolean available;
    private final ExecutorService exec = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Callback callback;

    public IrSender(Context ctx) {
        ConsumerIrManager c = null;
        boolean ok = false;
        try {
            Object svc = ctx.getApplicationContext().getSystemService(Context.CONSUMER_IR_SERVICE);
            if (svc instanceof ConsumerIrManager) {
                c = (ConsumerIrManager) svc;
                ok = c.hasIrEmitter();
            }
        } catch (Throwable ignored) {
            ok = false;
        }
        this.cim = c;
        this.available = ok;
    }

    public boolean isAvailable() {
        return available && cim != null;
    }

    public void setCallback(Callback cb) {
        this.callback = cb;
    }

    /** 发射“新款”美的 48 位指令（0xA1 帧，正码 + 反码） */
    public void sendNew(long state48, int rounds) {
        submit(MideaProtocol.buildPattern(state48, rounds));
    }

    /** 发射“老款”美的 R05D 指令（0xB2 帧，一次连发两帧相同内容） */
    public void sendOld(long payload24, int pairs) {
        submit(MideaProtocol.buildB2Pattern(payload24, pairs));
    }

    /** 通用入口：发射任意波形数组 */
    public void submit(final int[] pattern) {
        if (!isAvailable()) {
            if (callback != null) callback.onResult(false, "no_ir");
            return;
        }
        exec.execute(new Runnable() {
            @Override
            public void run() {
                String error = null;
                try {
                    cim.transmit(MideaProtocol.CARRIER_HZ, pattern);
                } catch (Throwable t) {
                    error = String.valueOf(t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage());
                }
                final boolean ok = error == null;
                final String err = error;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (callback != null) callback.onResult(ok, err);
                    }
                });
            }
        });
    }

    /** 诊断文本：本机红外发射器是否可用、支持哪些载波频率 */
    public String describe() {
        if (!isAvailable()) return "不可用（这台手机没有红外发射器）";
        StringBuilder sb = new StringBuilder("可用");
        try {
            ConsumerIrManager.CarrierFrequencyRange[] ranges = cim.getCarrierFrequencies();
            if (ranges != null && ranges.length > 0) {
                sb.append("，支持载波 ");
                for (int i = 0; i < ranges.length; i++) {
                    if (i > 0) sb.append("、");
                    sb.append(ranges[i].getMinFrequency() / 1000).append("–")
                            .append(ranges[i].getMaxFrequency() / 1000).append("kHz");
                }
            }
        } catch (Throwable ignored) {
        }
        return sb.toString();
    }
}
