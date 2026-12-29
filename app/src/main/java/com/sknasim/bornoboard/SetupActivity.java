package com.sknasim.bornoboard;

import android.app.Activity;
import android.content.Intent;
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

        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.addView(box);
        setContentView(scroll);
    }
}
