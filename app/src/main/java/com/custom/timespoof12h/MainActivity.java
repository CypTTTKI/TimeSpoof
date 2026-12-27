package com.custom.timespoof12h;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;

import java.util.Calendar;

public class MainActivity extends Activity {

    private SharedPreferences prefs;

    @SuppressWarnings("deprecation")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 48, 48, 48);

        TextView statusText = new TextView(this);
        statusText.setTextSize(15f);
        layout.addView(statusText);

        try {
            prefs = getSharedPreferences("prefs", Context.MODE_WORLD_READABLE);
        } catch (SecurityException e) {
            statusText.setText("Module not active in LSPosed yet.\n\n1. Open LSPosed Manager\n2. Enable TimeSpoof 12H and select target app\n3. Reopen this app");
            setContentView(layout);
            return;
        }

        Switch enableSwitch = new Switch(this);
        enableSwitch.setText("Enable Time Spoof");
        enableSwitch.setChecked(prefs.getBoolean("enabled", false));
        enableSwitch.setPadding(0, 24, 0, 24);
        layout.addView(enableSwitch);

        Switch toastSwitch = new Switch(this);
        toastSwitch.setText("Show Debug Toast on App Launch");
        toastSwitch.setChecked(prefs.getBoolean("debug_toast", true));
        toastSwitch.setPadding(0, 0, 0, 24);
        layout.addView(toastSwitch);

        TimePicker timePicker = new TimePicker(this);
        timePicker.setIs24HourView(false);
        layout.addView(timePicker);

        Button saveBtn = new Button(this);
        saveBtn.setText("Save & Apply Time");
        layout.addView(saveBtn);

        Button resetBtn = new Button(this);
        resetBtn.setText("Reset to Real Time");
        layout.addView(resetBtn);

        updateStatus(statusText);

        saveBtn.setOnClickListener(v -> {
            long now = System.currentTimeMillis();
            Calendar target = Calendar.getInstance();
            target.setTimeInMillis(now);
            target.set(Calendar.HOUR_OF_DAY, timePicker.getHour());
            target.set(Calendar.MINUTE, timePicker.getMinute());
            target.set(Calendar.SECOND, 0);
            target.set(Calendar.MILLISECOND, 0);

            long offsetMs = target.getTimeInMillis() - now;

            prefs.edit()
                    .putBoolean("enabled", enableSwitch.isChecked())
                    .putBoolean("debug_toast", toastSwitch.isChecked())
                    .putLong("offset_ms", offsetMs)
                    .apply();

            updateStatus(statusText);
            Toast.makeText(this, "Saved. Force-stop target app to apply.", Toast.LENGTH_SHORT).show();
        });

        resetBtn.setOnClickListener(v -> {
            enableSwitch.setChecked(false);
            prefs.edit()
                    .putBoolean("enabled", false)
                    .putLong("offset_ms", 0L)
                    .apply();

            updateStatus(statusText);
            Toast.makeText(this, "Reset to real time.", Toast.LENGTH_SHORT).show();
        });

        ScrollView scroll = new ScrollView(this);
        scroll.addView(layout);
        setContentView(scroll);
    }

    private void updateStatus(TextView tv) {
        boolean enabled = prefs.getBoolean("enabled", false);
        long offsetMin = prefs.getLong("offset_ms", 0L) / 60000L;
        tv.setText("Status: " + (enabled ? "ACTIVE (" + offsetMin + " min offset)" : "DISABLED"));
    }
}
