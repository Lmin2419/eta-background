package io.github.mangi.etax.smoke;

import android.app.Activity;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Offline fixture. The switch changes only this Activity's local state. */
public final class TasksActivity extends Activity {
    private TextView result;
    private EditText query;
    private LinearLayout lower;
    private boolean picture;
    private boolean enabled;
    private int height;
    private boolean results;
    private int downs, moves, ups, cancels;

    // Only the fixture's list gesture. Observe the stream before ScrollView intercepts it.
    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (results) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: downs++; break;
                case MotionEvent.ACTION_MOVE: moves++; break;
                case MotionEvent.ACTION_UP: ups++; break;
                case MotionEvent.ACTION_CANCEL: cancels++; break;
            }
            android.util.Log.i("EtaSwipeFixture", "task=" + getTaskId() + " down=" + downs
                    + " move=" + moves + " up=" + ups + " cancel=" + cancels);
        }
        return super.dispatchTouchEvent(event);
    }

    private TextView row(String label, int background) {
        TextView v = new TextView(this);
        v.setText(label);
        v.setGravity(Gravity.CENTER);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.max(14, height / 40));
        v.setTextColor(0xffffffff);
        v.setBackgroundColor(background);
        return v;
    }

    private void show(String text, int color) {
        result.setText(text);
        result.setBackgroundColor(color);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        height = getResources().getDisplayMetrics().heightPixels;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xff202020);
        result = row("开始", 0xff973a43);
        result.setContentDescription("操作结果");
        result.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        root.addView(result, new LinearLayout.LayoutParams(-1, 0, 3));
        LinearLayout search = new LinearLayout(this);
        query = new EditText(this);
        query.setTextSize(TypedValue.COMPLEX_UNIT_PX, height / 38);
        query.setSingleLine(true);
        query.setContentDescription("搜索框");
        query.setHint("输入要找的内容");
        query.setBackgroundColor(0xff235e88);
        query.setShowSoftInputOnFocus(false);
        query.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean focused) {
                if (focused && query.length() == 0) show("已聚焦", 0xff1b7184);
            }
        });
        query.addTextChangedListener(new TextWatcher() {
            @Override public void afterTextChanged(Editable text) {
                if ("测试中文".contentEquals(text)) show("已输入", 0xff814587);
                else show("输入不匹配", 0xff751a38);
            }
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
        });
        search.addView(query, new LinearLayout.LayoutParams(0, -1, 2));
        TextView submit = row("搜索", 0xff305e41);
        submit.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if ("测试中文".contentEquals(query.getText())) searchResults();
            }
        });
        search.addView(submit, new LinearLayout.LayoutParams(0, -1, 1));
        root.addView(search, new LinearLayout.LayoutParams(-1, 0, 1));
        lower = new LinearLayout(this);
        lower.setOrientation(LinearLayout.VERTICAL);
        root.addView(lower, new LinearLayout.LayoutParams(-1, 0, 4));
        // Step 2 must actually transfer focus.
        root.setFocusableInTouchMode(true);
        root.requestFocus();
        setContentView(root);
    }

    private void searchResults() {
        results = true;
        show("搜索结果", 0xff564eac);
        lower.removeAllViews();
        int viewport = lower.getHeight();
        ScrollView scroll = new ScrollView(this);
        scroll.setContentDescription("选项列表");
        LinearLayout items = new LinearLayout(this);
        items.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < 5; ++i) {
            items.addView(row("选项 " + i, 0xff293442), -1, viewport / 4);
        }
        TextView target = row("阅读设置", 0xffae5a21);
        target.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openSettings(); }
        });
        items.addView(target, -1, viewport / 4);
        scroll.addView(items, new ScrollView.LayoutParams(-1, -2));
        lower.addView(scroll, -1, -1);
    }

    private void openSettings() {
        show("设置页", 0xffa8366b);
        lower.removeAllViews();
        TextView toggle = row("护眼模式", 0xff285f79);
        toggle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                enabled = !enabled;
                if (enabled) show("已开启", 0xff467a21);
                else show("已关闭", 0xff785a87);
            }
        });
        lower.addView(toggle, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView open = row("查看图片", 0xff742864);
        open.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                picture = true;
                show("图片", 0xff3c826b);
            }
        });
        lower.addView(open, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    @Override public void onBackPressed() {
        if (picture) {
            picture = false;
            show("已返回", 0xff3b416e);
        } else super.onBackPressed();
    }
}
