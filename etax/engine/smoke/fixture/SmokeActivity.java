package io.github.mangi.etax.smoke;

import android.app.Activity;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;

/**
 * 后台虚拟屏 / 跨 display configuration 回归用的极简 fixture。
 * 仅 synthetic UI：上半屏纯色块 + 下半屏一个输入框。
 *
 *   初始            #a04040
 *   点击色块        #408050，输入框获得焦点但不弹软键盘
 *   文本 == etasmoke #4050a0
 *
 * 状态（armed + 文本）在 Activity 重建后保留。
 */
public class SmokeActivity extends Activity {

    private static final String KEY_ARMED = "armed";
    private static final String KEY_TEXT  = "text";

    private static final int COLOR_IDLE  = 0xffa04040; // 初始
    private static final int COLOR_ARMED = 0xff408050; // 已点击
    private static final int COLOR_DONE  = 0xff4050a0; // 文本命中

    private static final String TRIGGER = "etasmoke";

    private View swatch;
    private EditText input;
    private boolean armed;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);

        String restoredText = "";
        if (savedInstanceState != null) {
            armed = savedInstanceState.getBoolean(KEY_ARMED, false);
            restoredText = savedInstanceState.getString(KEY_TEXT, "");
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xff202020);

        // 顶部约一半：色块，点击目标区域
        swatch = new View(this);
        swatch.setClickable(true);
        swatch.setContentDescription("Arm smoke input");
        swatch.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                armed = true;
                input.requestFocus();
                paint();
            }
        });
        root.addView(swatch, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // 底部约一半：输入框
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = dp(24);
        panel.setPadding(pad, pad, pad, pad);

        input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("Enter test text");
        input.setShowSoftInputOnFocus(false); // 聚焦不弹软键盘
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { paint(); }
        });
        panel.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(panel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);

        input.setText(restoredText);
        paint();
    }

    private void paint() {
        int color;
        if (TRIGGER.contentEquals(input.getText())) {
            color = COLOR_DONE;
        } else if (armed) {
            color = COLOR_ARMED;
        } else {
            color = COLOR_IDLE;
        }
        swatch.setBackgroundColor(color);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean(KEY_ARMED, armed);
        out.putString(KEY_TEXT, input.getText().toString());
    }

    private int dp(int value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }
}
