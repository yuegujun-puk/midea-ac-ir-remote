package com.family.midea;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 美的空调遥控器 —— 单页面、无广告、不联网、超大按键。
 */
public class MainActivity extends Activity {

    // ---------- 配色 ----------
    private static final int C_BG = 0xFFF3F6FB;
    private static final int C_CARD = 0xFFFFFFFF;
    private static final int C_INK = 0xFF101828;
    private static final int C_INK2 = 0xFF475467;
    private static final int C_MUTED = 0xFF98A2B3;
    private static final int C_PRIMARY = 0xFF0A7CFF;
    private static final int C_LINE = 0xFFE3E9F2;
    private static final int C_SOFT = 0xFFF2F4F7;
    private static final int C_SOFT_BLUE = 0xFFE8F1FF;
    private static final int C_PILL_ON_BG = 0xFFE7F8EE;
    private static final int C_PILL_ON_TX = 0xFF067647;
    private static final int C_PILL_OFF_BG = 0xFFEEF1F5;
    private static final int C_PILL_OFF_TX = 0xFF667085;

    private static final int[] MODE_CODES = {
            MideaProtocol.MODE_COOL, MideaProtocol.MODE_HEAT, MideaProtocol.MODE_DRY,
            MideaProtocol.MODE_FAN, MideaProtocol.MODE_AUTO};
    private static final String[] MODE_LABELS = {"制冷", "制热", "除湿", "送风", "自动"};
    private static final int[] MODE_ICONS = {
            R.drawable.ic_snow, R.drawable.ic_sun, R.drawable.ic_drop,
            R.drawable.ic_wind, R.drawable.ic_auto};

    private static final String[] FAN_LABELS = {"自动风", "低风", "中风", "高风"};

    private static final String[] TIMER_LABELS = {"不设定时", "1 小时后关机", "2 小时后关机", "4 小时后关机", "8 小时后关机"};
    private static final int[] TIMER_HOURS = {0, 1, 2, 4, 8};

    private static final String HELP_TEXT =
            "【第一步：对准空调】\n"
                    + "手机顶部的红外发射头（一个小黑点）对着空调室内机，隔 1～3 米，中间别挡东西，手机壳不要包住顶部。\n\n"
                    + "【第二步：按红色大按钮】\n"
                    + "按下去以后，空调一般 1 秒内会“滴”一声。听到“滴”，就说明成功了。\n\n"
                    + "【调温度 / 换模式】\n"
                    + "空调开机以后才能调：用 － 和 ＋ 调温度；点“制冷 / 制热 / 除湿 / 送风 / 自动”换模式；点“自动风 / 低风 / 中风 / 高风”调风量。\n\n"
                    + "【没有反应怎么办】\n"
                    + "1. 走到离空调 1 米以内，再按一次；多按两三次。\n"
                    + "2. 打开右上角“设置”，把“发射轮数”改成 2 轮或 3 轮，再试。\n"
                    + "3. 检查手机顶部有没有被手机壳挡住。\n"
                    + "4. 用另一台手机的相机（前置摄像头更容易看到）对着本机顶部，按一下电源键：相机里能看到紫白色闪光，说明红外确实在发；看不到就是手机发不出红外。\n"
                    + "5. 在“设置”里把“空调信号格式”分别试一次“只发老款”和“只发新款”。\n"
                    + "6. 如果一打开 App 就提示“没有红外功能”，这台手机不带红外，换一台带红外的手机装这个 App。\n\n"
                    + "【老款空调说明】\n"
                    + "十几年前的老款美的（配 R05D、R51D 这类遥控器）用 0xB2 格式；较新的机型用 0xA1 格式。App 默认两种都发，不用自己选。“睡眠 / 节能 / 定时”是老款空调没有的按键，选了“只发老款”后这三个键会变灰。\n\n"
                    + "【关于这个 App】\n"
                    + "家里人自己做的，没有广告、不收费、不联网（连联网权限都没有申请），也不会收集任何信息。";

    // ---------- 状态 ----------
    private SharedPreferences prefs;
    private IrSender ir;
    private boolean hasIr;
    private boolean power = false;
    private int mode = MideaProtocol.MODE_COOL;
    private int fan = MideaProtocol.FAN_AUTO;
    private int temp = 26;
    private boolean sleep = false;
    private int timerHours = 0;
    private int rounds = 1;
    /** 信号格式：0=自动（老款+新款都发） 1=只发老款（R05D / 0xB2） 2=只发新款（0xA1） */
    private int proto = 0;
    /** 最近一次发出的信号文本（排查用，可能含老款与新款两行） */
    private String lastSent = "";
    private long lastPowerClick = 0;
    private Toast toast;

    // ---------- 视图 ----------
    private TextView pill, timerText, tempText, detailText, powerLabel, banner;
    private LinearLayout tempRow, powerBtn;
    private Chip[] modeChips = new Chip[5];
    private Chip[] fanChips = new Chip[4];
    private Chip swingChip, sleepChip, ecoChip, timerChip;

    static class Chip {
        LinearLayout root;
        ImageView icon;
        TextView label;
    }

    // =====================================================================
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("midea_remote", Context.MODE_PRIVATE);
        load();

        try {
            if (Build.VERSION.SDK_INT >= 23) {
                Window w = getWindow();
                w.setStatusBarColor(C_BG);
                w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
            }
        } catch (Throwable ignored) {
        }

        ir = new IrSender(this);
        hasIr = ir.isAvailable();
        ir.setCallback(new IrSender.Callback() {
            @Override
            public void onResult(boolean ok, String error) {
                if (!ok) {
                    say(error != null && error.equals("no_ir") ? "这台手机没有红外功能，发不出信号" : "发送没成功，请再按一次");
                }
            }
        });

        setContentView(buildUi());
        refreshUi();

        if (!hasIr) {
            banner.setVisibility(View.VISIBLE);
        }
        if (!prefs.getBoolean("intro", false)) {
            prefs.edit().putBoolean("intro", true).apply();
            showIntro();
        }
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    // =====================================================================
    // 界面搭建
    // =====================================================================
    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(C_BG);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(10), dp(18), dp(24));
        scroll.addView(content, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        content.addView(buildTopBar());

        // 没有红外功能时的提示条
        banner = new TextView(this);
        banner.setText("这台手机没有红外发射功能，发不出遥控信号\n点这里看看怎么办");
        banner.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        banner.setTextColor(0xFFB42318);
        banner.setLineSpacing(dp(4), 1f);
        banner.setGravity(Gravity.CENTER_VERTICAL);
        banner.setPadding(dp(16), dp(14), dp(16), dp(14));
        banner.setBackground(rippleRound(0xFFFEF3F2, 16, 0x1AB42318));
        banner.setClickable(true);
        banner.setVisibility(View.GONE);
        banner.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showHelp();
            }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(6);
        content.addView(banner, blp);

        content.addView(buildCard());

        content.addView(buildPower());

        // 模式
        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = dp(14);
        for (int i = 0; i < MODE_CODES.length; i++) {
            final int idx = i;
            Chip c = makeChip(MODE_ICONS[i], MODE_LABELS[i], 82, 26, 15f);
            c.root.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    onMode(MODE_CODES[idx]);
                }
            });
            modeChips[i] = c;
            modeRow.addView(c.root);
        }
        content.addView(modeRow, mlp);

        // 风速
        LinearLayout fanRow = new LinearLayout(this);
        fanRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.topMargin = dp(6);
        for (int i = 0; i < FAN_LABELS.length; i++) {
            final int idx = i;
            Chip c = makeChip(0, FAN_LABELS[i], 54, 0, 16f);
            c.root.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    onFan(idx);
                }
            });
            fanChips[i] = c;
            fanRow.addView(c.root);
        }
        content.addView(fanRow, flp);

        // 附加功能：摆风 / 睡眠 / 节能 / 定时
        LinearLayout actRow = new LinearLayout(this);
        actRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = dp(6);

        swingChip = makeChip(R.drawable.ic_swing, "摆风", 66, 24, 14f);
        swingChip.root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onSwing();
            }
        });
        actRow.addView(swingChip.root);

        sleepChip = makeChip(R.drawable.ic_moon, "睡眠", 66, 24, 14f);
        sleepChip.root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onSleep();
            }
        });
        actRow.addView(sleepChip.root);

        ecoChip = makeChip(R.drawable.ic_bolt, "节能", 66, 24, 14f);
        ecoChip.root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onEco();
            }
        });
        actRow.addView(ecoChip.root);

        timerChip = makeChip(R.drawable.ic_clock, "定时", 66, 24, 14f);
        timerChip.root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showTimerDialog();
            }
        });
        actRow.addView(timerChip.root);
        content.addView(actRow, alp);

        // 弹簧占位：屏幕高时把页脚压到底部，屏幕矮时自动收起
        View gap = new View(this);
        content.addView(gap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // 页脚
        TextView footer = new TextView(this);
        footer.setText("无广告 · 不联网 · 不收费");
        footer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        footer.setTextColor(C_MUTED);
        footer.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ftl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        ftl.topMargin = dp(16);
        content.addView(footer, ftl);

        return scroll;
    }

    private View buildTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setMinimumHeight(dp(52));

        TextView title = new TextView(this);
        title.setText("空调遥控器");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(C_INK);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bar.addView(title, tlp);

        TextView help = new TextView(this);
        help.setText("帮助");
        help.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        help.setTypeface(Typeface.DEFAULT_BOLD);
        help.setTextColor(C_PRIMARY);
        help.setPadding(dp(10), dp(8), dp(10), dp(8));
        help.setBackground(rippleRound(0x00000000, 12, 0x1A0A7CFF));
        help.setClickable(true);
        help.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showHelp();
            }
        });
        bar.addView(help);

        TextView settings = new TextView(this);
        settings.setText("设置");
        settings.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        settings.setTypeface(Typeface.DEFAULT_BOLD);
        settings.setTextColor(C_PRIMARY);
        settings.setPadding(dp(8), dp(8), dp(8), dp(8));
        settings.setBackground(rippleRound(0x00000000, 12, 0x1A0A7CFF));
        settings.setClickable(true);
        settings.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSettings();
            }
        });
        bar.addView(settings);
        return bar;
    }

    private View buildCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(16));
        card.setBackground(roundRect(C_CARD, 26));
        card.setElevation(dp(2));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(8);
        card.setLayoutParams(clp);

        // 第一行：状态标签 + 定时提示
        LinearLayout rowA = new LinearLayout(this);
        rowA.setOrientation(LinearLayout.HORIZONTAL);
        rowA.setGravity(Gravity.CENTER_VERTICAL);

        pill = new TextView(this);
        pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        pill.setTypeface(Typeface.DEFAULT_BOLD);
        pill.setPadding(dp(12), dp(6), dp(12), dp(6));
        rowA.addView(pill);

        View spacer = new View(this);
        rowA.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        timerText = new TextView(this);
        timerText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        timerText.setTextColor(C_INK2);
        rowA.addView(timerText);
        card.addView(rowA);

        // 第二行：－ 温度 ＋
        tempRow = new LinearLayout(this);
        tempRow.setOrientation(LinearLayout.HORIZONTAL);
        tempRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams trlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        trlp.topMargin = dp(2);

        FrameLayout minus = makeRoundButton(R.drawable.ic_minus, 72);
        minus.setContentDescription("降低温度");
        minus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onTemp(-1);
            }
        });
        tempRow.addView(minus);

        LinearLayout tempBox = new LinearLayout(this);
        tempBox.setOrientation(LinearLayout.HORIZONTAL);
        tempBox.setGravity(Gravity.CENTER);
        tempRow.addView(tempBox, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        tempText = new TextView(this);
        tempText.setText("26");
        tempText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 76);
        tempText.setTypeface(Typeface.DEFAULT_BOLD);
        tempText.setTextColor(C_INK);
        tempText.setIncludeFontPadding(false);
        tempText.setGravity(Gravity.CENTER);
        tempBox.addView(tempText);

        TextView unitText = new TextView(this);
        unitText.setText("℃");
        unitText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 26);
        unitText.setTypeface(Typeface.DEFAULT_BOLD);
        unitText.setTextColor(C_INK2);
        unitText.setIncludeFontPadding(false);
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        ulp.leftMargin = dp(2);
        ulp.topMargin = dp(18);
        tempBox.addView(unitText, ulp);

        FrameLayout plus = makeRoundButton(R.drawable.ic_plus, 72);
        plus.setContentDescription("升高温度");
        plus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onTemp(1);
            }
        });
        tempRow.addView(plus);

        card.addView(tempRow, trlp);

        // 第三行：模式 · 风速
        detailText = new TextView(this);
        detailText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        detailText.setTextColor(C_INK2);
        detailText.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(2);
        card.addView(detailText, dlp);

        return card;
    }

    private View buildPower() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(12);
        box.setLayoutParams(blp);

        powerBtn = new LinearLayout(this);
        powerBtn.setOrientation(LinearLayout.VERTICAL);
        powerBtn.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFFFF6A58, 0xFFE02E25});
        g.setShape(GradientDrawable.OVAL);
        powerBtn.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), g, null));
        powerBtn.setElevation(dp(8));
        powerBtn.setClickable(true);
        powerBtn.setContentDescription("电源开关");
        powerBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onPower();
            }
        });

        ImageView pi = new ImageView(this);
        pi.setImageResource(R.drawable.ic_power);
        pi.setColorFilter(0xFFFFFFFF);
        powerBtn.addView(pi, new LinearLayout.LayoutParams(dp(54), dp(54)));
        box.addView(powerBtn, new LinearLayout.LayoutParams(dp(116), dp(116)));

        powerLabel = new TextView(this);
        powerLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        powerLabel.setTypeface(Typeface.DEFAULT_BOLD);
        powerLabel.setTextColor(C_INK2);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(8);
        box.addView(powerLabel, plp);

        return box;
    }

    /** 圆形图标按钮（温度 － ＋） */
    private FrameLayout makeRoundButton(int iconRes, int sizeDp) {
        FrameLayout f = new FrameLayout(this);
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(C_SOFT);
        f.setBackground(new RippleDrawable(ColorStateList.valueOf(0x1A0A7CFF), g, null));
        f.setClickable(true);

        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        iv.setColorFilter(C_INK);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(30), dp(30));
        lp.gravity = Gravity.CENTER;
        f.addView(iv, lp);
        return f;
    }

    /** 圆角小块（图标 + 文字） */
    private Chip makeChip(int iconRes, String text, int heightDp, int iconDp, float textSp) {
        Chip c = new Chip();
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(heightDp), 1f);
        lp.leftMargin = dp(3);
        lp.rightMargin = dp(3);
        ll.setLayoutParams(lp);
        ll.setClickable(true);

        if (iconRes != 0) {
            c.icon = new ImageView(this);
            c.icon.setImageResource(iconRes);
            ll.addView(c.icon, new LinearLayout.LayoutParams(dp(iconDp), dp(iconDp)));
        }
        c.label = new TextView(this);
        c.label.setText(text);
        c.label.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp);
        c.label.setTypeface(Typeface.DEFAULT_BOLD);
        c.label.setIncludeFontPadding(false);
        c.label.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        if (iconRes != 0) tlp.topMargin = dp(4);
        ll.addView(c.label, tlp);

        c.root = ll;
        return c;
    }

    // =====================================================================
    // 界面刷新
    // =====================================================================
    private void refreshUi() {
        if (pill != null) {
            if (power) {
                pill.setText("运行中");
                pill.setBackground(roundRect(C_PILL_ON_BG, 20));
                pill.setTextColor(C_PILL_ON_TX);
            } else {
                pill.setText("已关机");
                pill.setBackground(roundRect(C_PILL_OFF_BG, 20));
                pill.setTextColor(C_PILL_OFF_TX);
            }
        }
        if (tempText != null) tempText.setText(String.valueOf(temp));
        if (tempRow != null) tempRow.setAlpha(power ? 1f : 0.32f);
        if (detailText != null) {
            detailText.setText(power
                    ? (MODE_LABELS[modeIndex(mode)] + " · " + FAN_LABELS[fan] + (sleep ? " · 睡眠" : ""))
                    : "已关机");
        }
        if (timerText != null) {
            timerText.setText(timerHours > 0 ? ("定时 " + timerHours + " 小时后关机") : "");
        }
        if (powerLabel != null) powerLabel.setText(power ? "点击关机" : "点击开机");

        for (int i = 0; i < modeChips.length; i++) {
            styleChip(modeChips[i], MODE_CODES[i] == mode ? 1 : 0);
        }
        for (int i = 0; i < fanChips.length; i++) {
            styleChip(fanChips[i], i == fan ? 1 : 0);
        }
        boolean oldOnly = proto == 1;
        styleChip(swingChip, 0);
        styleChip(ecoChip, oldOnly ? 3 : 0);
        styleChip(sleepChip, oldOnly ? 3 : (sleep ? 2 : 0));
        styleChip(timerChip, oldOnly ? 3 : (timerHours > 0 ? 2 : 0));
    }

    /** style: 0=未选中 1=主色选中 2=浅蓝选中 3=不可用 */
    private void styleChip(Chip c, int style) {
        if (c == null) return;
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(18));
        if (style == 1) {
            g.setColor(C_PRIMARY);
        } else if (style == 2) {
            g.setColor(C_SOFT_BLUE);
        } else {
            g.setColor(style == 3 ? 0xFFF8FAFC : C_CARD);
            g.setStroke(dp(1), C_LINE);
        }
        int ripple = style == 1 ? 0x33FFFFFF : 0x1A0A7CFF;
        if (style == 3) ripple = 0x00000000;
        c.root.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple), g, null));
        int fg = style == 1 ? 0xFFFFFFFF
                : (style == 2 ? C_PRIMARY : (style == 3 ? 0xFFB9C2CF : C_INK2));
        if (c.icon != null) c.icon.setColorFilter(fg);
        c.label.setTextColor(fg);
    }

    private Drawable roundRect(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private Drawable rippleRound(int color, int radiusDp, int rippleColor) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), g, null);
    }

    private int modeIndex(int code) {
        for (int i = 0; i < MODE_CODES.length; i++) {
            if (MODE_CODES[i] == code) return i;
        }
        return 0;
    }

    // =====================================================================
    // 按键处理
    // =====================================================================
    private void onPower() {
        long now = System.currentTimeMillis();
        if (now - lastPowerClick < 500) return;
        lastPowerClick = now;
        power = !power;
        refreshUi();
        save();
        sendState(power ? "已发送：开机" : "已发送：关机");
    }

    private void onTemp(int delta) {
        if (!requirePower()) return;
        int t = Math.max(MideaProtocol.MIN_TEMP, Math.min(MideaProtocol.MAX_TEMP, temp + delta));
        if (t == temp) {
            say(delta > 0 ? "已经到最高温度了（30℃）" : "已经到最低温度了（17℃）");
            return;
        }
        temp = t;
        refreshUi();
        save();
        sendState("已发送：" + MODE_LABELS[modeIndex(mode)] + " " + temp + "℃");
    }

    private void onMode(int code) {
        if (!requirePower()) return;
        mode = code;
        refreshUi();
        save();
        sendState("已发送：" + MODE_LABELS[modeIndex(mode)]);
    }

    private void onFan(int f) {
        if (!requirePower()) return;
        fan = f;
        refreshUi();
        save();
        sendState("已发送：风速 " + FAN_LABELS[fan]);
    }

    private void onSleep() {
        if (proto == 1) {
            say("老款空调没有“睡眠”键");
            return;
        }
        if (!requirePower()) return;
        sleep = !sleep;
        refreshUi();
        save();
        int half = timerHours > 0 ? timerHours * 2 : -1;
        String msg = sleep ? "已发送：睡眠 开" : "已发送：睡眠 关";
        if (proto == 0) msg += "（仅新款机型支持）";
        sendNewOnly(MideaProtocol.buildState(power, mode, fan, temp, sleep, half), msg);
    }

    private void onSwing() {
        if (!canSend()) return;
        StringBuilder sb = new StringBuilder();
        if (proto != 2) {
            ir.sendOld(MideaProtocol.B2_SWING, rounds);
            sb.append("老款 B2：").append(MideaProtocol.hex24(MideaProtocol.B2_SWING));
        }
        if (proto != 1) {
            if (sb.length() > 0) sb.append('\n');
            ir.sendNew(MideaProtocol.CMD_SWING_TOGGLE, rounds);
            sb.append("新款 A1：").append(MideaProtocol.hex(MideaProtocol.CMD_SWING_TOGGLE));
        }
        lastSent = sb.toString();
        vibrate();
        say("已发送：摆风");
    }

    private void onEco() {
        if (proto == 1) {
            say("老款空调没有“节能”键");
            return;
        }
        if (!canSend()) return;
        ir.sendNew(MideaProtocol.CMD_ECONO_TOGGLE, rounds);
        lastSent = "新款 A1：" + MideaProtocol.hex(MideaProtocol.CMD_ECONO_TOGGLE);
        vibrate();
        say(proto == 0 ? "已发送：节能（仅新款机型支持）" : "已发送：节能");
    }

    private boolean requirePower() {
        if (!power) {
            say("空调还没开机，请先点红色大按钮开机");
            return false;
        }
        return true;
    }

    private boolean canSend() {
        if (!hasIr) {
            say("这台手机没有红外功能，发不出信号");
            return false;
        }
        return true;
    }

    /** 主状态（开机 / 关机 / 温度 / 模式 / 风速）：按当前信号格式设置发送 */
    private void sendState(String msg) {
        if (!canSend()) return;
        int half = timerHours > 0 ? timerHours * 2 : -1;
        long newCode = MideaProtocol.buildState(power, mode, fan, temp, sleep, half);
        long oldCode = MideaProtocol.buildB2State(power, mode, fan, temp);
        StringBuilder sb = new StringBuilder();
        if (proto != 2) {
            ir.sendOld(oldCode, rounds);
            sb.append("老款 B2：").append(MideaProtocol.hex24(oldCode));
        }
        if (proto != 1) {
            if (sb.length() > 0) sb.append('\n');
            ir.sendNew(newCode, rounds);
            sb.append("新款 A1：").append(MideaProtocol.hex(newCode));
        }
        lastSent = sb.toString();
        vibrate();
        say(msg);
    }

    /** 仅新款机型才有的功能（睡眠 / 节能 / 定时）：只发 0xA1 帧 */
    private void sendNewOnly(long newCode, String msg) {
        if (!canSend()) return;
        ir.sendNew(newCode, rounds);
        lastSent = "新款 A1：" + MideaProtocol.hex(newCode);
        vibrate();
        say(msg);
    }

    private void vibrate() {
        try {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null || !v.hasVibrator()) return;
            if (Build.VERSION.SDK_INT >= 26) {
                v.vibrate(VibrationEffect.createOneShot(25, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                v.vibrate(25);
            }
        } catch (Throwable ignored) {
        }
    }

    private void say(String msg) {
        try {
            if (toast != null) toast.cancel();
            toast = Toast.makeText(this, msg, Toast.LENGTH_SHORT);
            toast.show();
        } catch (Throwable ignored) {
        }
    }

    // =====================================================================
    // 弹窗
    // =====================================================================
    private void showIntro() {
        new AlertDialog.Builder(this)
                .setTitle("第一次用？三步搞定")
                .setMessage("1. 手机顶部（有红外发射头的那一头）对准空调，隔 1～3 米。\n\n"
                        + "2. 按下面红色大按钮开机，听到空调“滴”一声就对了。\n\n"
                        + "3. 开机以后，用 － ＋ 调温度，点“制冷 / 制热”换模式。\n\n"
                        + "这个 App 没有广告，也不联网，放心用。")
                .setPositiveButton("知道了", null)
                .show();
    }

    private void showHelp() {
        new AlertDialog.Builder(this)
                .setTitle("怎么用")
                .setMessage(HELP_TEXT)
                .setPositiveButton("知道了", null)
                .show();
    }

    private void showTimerDialog() {
        if (proto == 1) {
            say("老款空调不支持手机定时");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("定时关机")
                .setSingleChoiceItems(TIMER_LABELS, timerIndex(timerHours), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        dialog.dismiss();
                        timerHours = TIMER_HOURS[which];
                        refreshUi();
                        save();
                        int half = timerHours > 0 ? timerHours * 2 : -1;
                        String msg = timerHours > 0 ? ("已发送：定时 " + timerHours + " 小时后关机") : "已发送：取消定时";
                        if (proto == 0) msg += "（仅新款机型支持）";
                        sendNewOnly(MideaProtocol.buildState(power, mode, fan, temp, sleep, half), msg);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private int timerIndex(int hours) {
        for (int i = 0; i < TIMER_HOURS.length; i++) {
            if (TIMER_HOURS[i] == hours) return i;
        }
        return 0;
    }

    private void showSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), dp(6), dp(24), dp(4));

        // ① 信号格式
        TextView title0 = new TextView(this);
        title0.setText("空调信号格式");
        title0.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title0.setTypeface(Typeface.DEFAULT_BOLD);
        title0.setTextColor(C_INK);
        box.addView(title0);

        TextView hint0 = new TextView(this);
        hint0.setText("默认“自动”，老款、新款两种信号都会发，不用自己挑。老款空调的遥控器型号一般是 R05D、R51D 这类；较新的机型是 R51、RG57 这类。");
        hint0.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hint0.setTextColor(C_INK2);
        hint0.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams h0lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        h0lp.topMargin = dp(4);
        box.addView(hint0, h0lp);

        final RadioGroup prg = new RadioGroup(this);
        String[] plabels = {"自动（老款、新款都发）（推荐）", "只发老款（R05D / 0xB2，老式空调）", "只发新款（A1，较新的空调）"};
        for (int i = 0; i < plabels.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(2000 + i);
            rb.setText(plabels[i]);
            rb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            rb.setTextColor(C_INK);
            rb.setTag(Integer.valueOf(i));
            rb.setPadding(dp(4), dp(9), dp(4), dp(9));
            prg.addView(rb);
        }
        prg.check(2000 + Math.max(0, Math.min(2, proto)));
        LinearLayout.LayoutParams prglp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        prglp.topMargin = dp(4);
        box.addView(prg, prglp);

        // ② 发射轮数
        TextView title = new TextView(this);
        title.setText("每按一次，发射几轮信号？");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(C_INK);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(16);
        box.addView(title, tlp);

        TextView hint = new TextView(this);
        hint.setText("一般 1 轮就够了。如果空调反应时有时无，可以改成 2 轮或 3 轮。");
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        hint.setTextColor(C_INK2);
        hint.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(4);
        box.addView(hint, hlp);

        final RadioGroup rg = new RadioGroup(this);
        String[] labels = {"1 轮（推荐）", "2 轮", "3 轮"};
        for (int i = 0; i < labels.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(1000 + i);
            rb.setText(labels[i]);
            rb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            rb.setTextColor(C_INK);
            rb.setTag(Integer.valueOf(i + 1));
            rb.setPadding(dp(4), dp(9), dp(4), dp(9));
            rg.addView(rb);
        }
        rg.check(1000 + Math.max(0, Math.min(2, rounds - 1)));
        LinearLayout.LayoutParams rglp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        rglp.topMargin = dp(4);
        box.addView(rg, rglp);

        // ③ 诊断信息
        View div = new View(this);
        div.setBackgroundColor(0xFFEAECF0);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        dlp.topMargin = dp(10);
        dlp.bottomMargin = dp(10);
        box.addView(div, dlp);

        TextView diag = new TextView(this);
        diag.setText("本机红外：" + ir.describe() + "\n"
                + "自检：用另一台手机的相机对着本机顶部，按一下电源键，相机里应能看到紫白色闪光。\n"
                + "最近一次发出的信号（排查问题用）：\n"
                + (lastSent.length() == 0 ? "还没有发送过" : lastSent));
        diag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        diag.setTextColor(C_MUTED);
        diag.setTypeface(Typeface.MONOSPACE);
        diag.setTextIsSelectable(true);
        diag.setLineSpacing(dp(3), 1f);
        box.addView(diag);

        ScrollView sv = new ScrollView(this);
        sv.addView(box);

        new AlertDialog.Builder(this)
                .setTitle("设置")
                .setView(sv)
                .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        int pid = prg.getCheckedRadioButtonId();
                        if (pid >= 2000) {
                            View v = prg.findViewById(pid);
                            if (v != null && v.getTag() instanceof Integer) {
                                proto = ((Integer) v.getTag()).intValue();
                            }
                        }
                        int id = rg.getCheckedRadioButtonId();
                        if (id >= 1000) {
                            View v = rg.findViewById(id);
                            if (v != null && v.getTag() instanceof Integer) {
                                rounds = ((Integer) v.getTag()).intValue();
                            }
                        }
                        refreshUi();
                        save();
                        say("已保存：每次发射 " + rounds + " 轮");
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // =====================================================================
    // 记忆上一次的设置
    // =====================================================================
    private void save() {
        prefs.edit()
                .putBoolean("power", power)
                .putInt("mode", mode)
                .putInt("fan", fan)
                .putInt("temp", temp)
                .putBoolean("sleep", sleep)
                .putInt("timer", timerHours)
                .putInt("rounds", rounds)
                .putInt("proto", proto)
                .apply();
    }

    private void load() {
        power = prefs.getBoolean("power", false);
        mode = prefs.getInt("mode", MideaProtocol.MODE_COOL);
        fan = prefs.getInt("fan", MideaProtocol.FAN_AUTO);
        temp = prefs.getInt("temp", 26);
        sleep = prefs.getBoolean("sleep", false);
        timerHours = prefs.getInt("timer", 0);
        rounds = prefs.getInt("rounds", 1);
        proto = prefs.getInt("proto", 0);
        if (proto < 0 || proto > 2) proto = 0;
        if (mode < 0 || mode > 4) mode = MideaProtocol.MODE_COOL;
        if (fan < 0 || fan > 3) fan = MideaProtocol.FAN_AUTO;
        if (temp < MideaProtocol.MIN_TEMP || temp > MideaProtocol.MAX_TEMP) temp = 26;
        if (rounds < 1 || rounds > 3) rounds = 1;
        boolean timerOk = false;
        for (int h : TIMER_HOURS) {
            if (h == timerHours) timerOk = true;
        }
        if (!timerOk) timerHours = 0;
    }
}
