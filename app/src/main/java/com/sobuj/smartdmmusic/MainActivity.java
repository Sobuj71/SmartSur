package com.sobuj.smartdmmusic;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/** প্রথম সংস্করণ: খালি Music হোম স্ক্রিন। গান খোঁজা ও বাজানো পরের ধাপে যোগ হবে। */
public class MainActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(Color.parseColor("#FAFAFA"));
        root.setPadding(48, 48, 48, 48);

        TextView title = new TextView(this);
        title.setText("SmartDM Music");
        title.setTextSize(26);
        title.setTextColor(Color.parseColor("#1F1B2E"));
        title.setGravity(Gravity.CENTER);

        TextView sub = new TextView(this);
        sub.setText("শীঘ্রই আসছে: গান খোঁজা ও শোনা");
        sub.setTextSize(15);
        sub.setTextColor(Color.parseColor("#6B6480"));
        sub.setGravity(Gravity.CENTER);

        root.addView(title);
        root.addView(sub);
        setContentView(root);
    }
}
