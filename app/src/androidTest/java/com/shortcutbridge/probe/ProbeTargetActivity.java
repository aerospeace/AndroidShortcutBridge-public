package com.shortcutbridge.probe;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.TextView;

/** Non-exported target: reachable only through the published shortcut. */
public class ProbeTargetActivity extends Activity {
    public static final String TEXT = "PROBE TARGET";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TextView view = new TextView(this);
        view.setText(TEXT + " " + getIntent().getStringExtra("id"));
        view.setGravity(Gravity.CENTER);
        view.setTextSize(24f);
        view.setBackgroundColor(Color.WHITE);
        view.setTextColor(Color.BLACK);
        setContentView(view);
    }
}
