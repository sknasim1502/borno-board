package com.sknasim.bornoboard;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Switch;
import android.os.Bundle;
import android.provider.Settings;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class SetupActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);

        TextView info = new TextView(this);
        info.setTextSize(18);
        info.setText("Borno Board চালু করুন\n\n১. প্রথম বোতাম চেপে Borno Board অন করুন\n২. দ্বিতীয় বোতাম চেপে Borno Board বেছে নিন\n৩. নিচের বাক্সে লিখে দেখুন");
        box.addView(info);

        Button enable = new Button(this);
        enable.setText("১. কিবোর্ড অন করুন");
        enable.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        box.addView(enable);

        Button choose = new Button(this);
        choose.setText("২. কিবোর্ড বেছে নিন");
        choose.setOnClickListener(v ->
                ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker());
        box.addView(choose);

        EditText test = new EditText(this);
        test.setHint("এখানে লিখুন");
        test.setMinLines(3);
        box.addView(test);

        Button mic = new Button(this);
        mic.setText("৩. মাইক পারমিশন দিন (ভয়েস টাইপিং)");
        mic.setOnClickListener(v -> startActivity(new Intent(this, PermissionActivity.class)));
        box.addView(mic, 3);

        Button update = new Button(this);
        update.setText("অ্যাপ আপডেট করুন");
        update.setOnClickListener(v -> startActivity(new Intent(this, UpdateActivity.class)));
        box.addView(update, 4);

        SharedPreferences prefs = getSharedPreferences("borno", MODE_PRIVATE);
        com.sknasim.bornoboard.Settings now = new com.sknasim.bornoboard.Settings(prefs);
        heading(box, "সেটিংস");
        choice(box, prefs, "রং", "theme", com.sknasim.bornoboard.Settings.THEMES, new int[]{0, 1, 2, 3}, now.theme);
        choice(box, prefs, "কী-এর সাইজ", "height", com.sknasim.bornoboard.Settings.HEIGHT_NAMES,
                com.sknasim.bornoboard.Settings.HEIGHTS, now.keyHeight);
        choice(box, prefs, "ক্লিপবোর্ডে কতক্ষণ থাকবে", "clipHours", com.sknasim.bornoboard.Settings.CLIP_NAMES,
                com.sknasim.bornoboard.Settings.CLIP_HOURS, now.clipHours);
        toggle(box, prefs, "ভাইব্রেশন", "vibrate", now.vibrate);
        toggle(box, prefs, "টাইপিং সাউন্ড", "sound", now.sound);
        toggle(box, prefs, "উপরে সংখ্যার সারি", "numberRow", now.numberRow);

        toggle(box, prefs, "গোল হাতের লেখার ফন্ট", "roundFont", now.roundFont);

        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.addView(box);
        setContentView(scroll);
    }

    private void heading(LinearLayout box, String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(18);
        t.setPadding(0, 32, 0, 8);
        box.addView(t);
    }

    private void choice(LinearLayout box, SharedPreferences prefs, String title, String key,
                        String[] names, int[] values, int current) {
        heading(box, title);
        RadioGroup group = new RadioGroup(this);
        group.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < names.length; i++) {
            RadioButton button = new RadioButton(this);
            button.setId(View.generateViewId());
            button.setText(names[i]);
            int value = values[i];
            group.addView(button);
            if (value == current) group.check(button.getId());
            button.setOnClickListener(v -> prefs.edit().putInt(key, value).apply());
        }
        box.addView(group);
    }

    private void toggle(LinearLayout box, SharedPreferences prefs, String title, String key, boolean current) {
        Switch s = new Switch(this);
        s.setText(title);
        s.setTextSize(17);
        s.setPadding(0, 24, 0, 24);
        s.setChecked(current);
        s.setOnCheckedChangeListener((v, on) -> prefs.edit().putBoolean(key, on).apply());
        box.addView(s);
    }
}
