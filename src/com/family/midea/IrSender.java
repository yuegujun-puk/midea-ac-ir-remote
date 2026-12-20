package com.family.midea;

import android.content.Context;
import android.hardware.ConsumerIrManager;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 负责把 48 位指令变成 38kHz 红外波形发射出去（后台线程，避免卡界面） */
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

    public void send(final long state, final int rounds) {
        if (!isAvailable()) {
            if (callback != null) callback.onResult(false, "no_ir");
            return;
        }
        exec.execute(new Runnable() {
            @Override
            public void run() {
                String error = null;
                try {
                    int[] pattern = MideaProtocol.buildPattern(state, rounds);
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
}
