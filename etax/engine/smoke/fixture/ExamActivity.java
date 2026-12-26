package io.github.mangi.etax.smoke;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Local screen fixture for the first five groups from OfflineExam39Test. No data providers. */
public final class ExamActivity extends Activity {
    private final String[][] rows = {
        {"路径样例", "样例桥", "十分钟", "样例公园", "二十分钟", "样例书屋", "三十分钟", "样例车站", "四十分钟"},
        {"合成歌单", "音符一", "两段", "音符二", "三段", "音符三", "四段", "音符四", "五段"},
        {"离线笔记", "样例甲", "黄纸", "样例乙", "绿纸", "样例丙", "蓝纸", "样例丁", "白纸"},
        {"合成日程", "阅读", "九时", "绘图", "十时", "散步", "十一时", "休息", "十二时"},
        {"离线文件", "文档一", "1 KB", "文档二", "2 KB", "文档三", "3 KB", "文档四", "4 KB"}
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        menu();
    }

    private TextView line(LinearLayout page, String label, View.OnClickListener action) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setGravity(Gravity.CENTER);
        view.setTextSize(20);
        view.setTextColor(0xffffffff);
        view.setBackgroundColor(action == null ? 0xff295969 : 0xff354153);
        if (action != null) view.setOnClickListener(action);
        page.addView(view, new LinearLayout.LayoutParams(-1, 0, 1));
        return view;
    }

    private LinearLayout page() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        setContentView(page);
        return page;
    }

    private void menu() {
        LinearLayout page = page();
        line(page, "离线练习", null);
        for (final String[] row : rows) {
            line(page, row[0], new View.OnClickListener() {
                @Override public void onClick(View v) { section(row); }
            });
        }
    }

    private void section(final String[] row) {
        LinearLayout page = page();
        final TextView answer = line(page, row[0], null);
        answer.setContentDescription("当前内容");
        for (int i = 1; i < row.length; i += 2) {
            final int key = i;
            line(page, row[i], new View.OnClickListener() {
                @Override public void onClick(View v) { answer.setText(row[key] + " · " + row[key + 1]); }
            });
        }
        line(page, "回到列表", new View.OnClickListener() {
            @Override public void onClick(View v) { menu(); }
        });
    }
}
