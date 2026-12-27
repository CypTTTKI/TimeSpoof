package com.custom.timespoof12h;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.Calendar;
import java.util.Locale;

import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

public class MainActivity extends Activity {

    private static final String DEFAULT_TARGET_PKG = "com.sharedreach.realpicture";

    private SharedPreferences prefs;
    private TextView statusText;
    private Switch enableSwitch;
    private Switch toastSwitch;
    private Switch blockNetSwitch;
    private EditText pkgInput;
    private Button dateBtn;

    private int selectedYear;
    private int selectedMonth;
    private int selectedDay;
    private boolean updatingSwitch = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Calendar today = Calendar.getInstance();
        selectedYear = today.get(Calendar.YEAR);
        selectedMonth = today.get(Calendar.MONTH);
        selectedDay = today.get(Calendar.DAY_OF_MONTH);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 48, 48, 48);

        statusText = new TextView(this);
        statusText.setTextSize(15f);
        statusText.setText("Connecting to LSPosed service...\n(Enable TimeSpoof 12H in LSPosed Manager if this stays stuck)");
        layout.addView(statusText);

        enableSwitch = new Switch(this);
        enableSwitch.setText("Enable Time Spoof");
        enableSwitch.setPadding(0, 24, 0, 24);
        layout.addView(enableSwitch);

        toastSwitch = new Switch(this);
        toastSwitch.setText("Show Debug Toast on App Launch");
        toastSwitch.setChecked(true);
        toastSwitch.setPadding(0, 0, 0, 24);
        layout.addView(toastSwitch);

        blockNetSwitch = new Switch(this);
        blockNetSwitch.setText("Block Target App Internet (Root)");
        blockNetSwitch.setPadding(0, 0, 0, 24);
        layout.addView(blockNetSwitch);

        dateBtn = new Button(this);
        updateDateButton();
        dateBtn.setOnClickListener(v -> {
            new DatePickerDialog(this, (view, year, month, dayOfMonth) -> {
                selectedYear = year;
                selectedMonth = month;
                selectedDay = dayOfMonth;
                updateDateButton();
            }, selectedYear, selectedMonth, selectedDay).show();
        });
        layout.addView(dateBtn);

        TimePicker timePicker = new TimePicker(this);
        timePicker.setIs24HourView(false);
        layout.addView(timePicker);

        pkgInput = new EditText(this);
        pkgInput.setHint("Target package name");
        pkgInput.setText(DEFAULT_TARGET_PKG);
        pkgInput.setSingleLine(true);
        layout.addView(pkgInput);

        Button saveBtn = new Button(this);
        saveBtn.setText("Save & Apply Date/Time");
        layout.addView(saveBtn);

        Button forceStopBtn = new Button(this);
        forceStopBtn.setText("Force Stop Target App (Root)");
        layout.addView(forceStopBtn);

        Button resetBtn = new Button(this);
        resetBtn.setText("Reset to Real Time");
        layout.addView(resetBtn);

        XposedServiceHelper.registerListener(new XposedServiceHelper.OnServiceListener() {
            @Override
            public void onServiceBind(XposedService service) {
                prefs = service.getRemotePreferences("prefs");
                runOnUiThread(() -> {
                    enableSwitch.setChecked(prefs.getBoolean("enabled", false));
                    toastSwitch.setChecked(prefs.getBoolean("debug_toast", true));
                    updatingSwitch = true;
                    blockNetSwitch.setChecked(prefs.getBoolean("block_net", false));
                    updatingSwitch = false;
                    String savedPkg = prefs.getString("target_pkg", DEFAULT_TARGET_PKG);
                    pkgInput.setText(savedPkg.isEmpty() ? DEFAULT_TARGET_PKG : savedPkg);
                    updateStatus();
                });
            }

            @Override
            public void onServiceDied(XposedService service) {
                prefs = null;
                runOnUiThread(() -> statusText.setText("LSPosed service disconnected."));
            }
        });

        blockNetSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (updatingSwitch) return;
            String pkg = pkgInput.getText().toString().trim();
            if (pkg.isEmpty()) pkg = DEFAULT_TARGET_PKG;
            if (!pkg.matches("[a-zA-Z0-9._]+")) {
                Toast.makeText(this, "Enter a valid package name first.", Toast.LENGTH_SHORT).show();
                updatingSwitch = true;
                blockNetSwitch.setChecked(!isChecked);
                updatingSwitch = false;
                return;
            }

            final String targetPkg = pkg;
            new Thread(() -> {
                int uid = -1;
                try {
                    ApplicationInfo ai = getPackageManager().getApplicationInfo(targetPkg, 0);
                    uid = ai.uid;
                } catch (Exception ignored) {
                }

                String uidLookup = (uid > 0)
                        ? "UID=" + uid
                        : "UID=$(pm list packages -U " + targetPkg + " | grep -E \"^package:" + targetPkg + " \" | sed 's/.*uid://')";

                String cmd;
                if (isChecked) {
                    cmd = uidLookup + " && [ -n \"$UID\" ] && "
                            + "(iptables -w -C OUTPUT -m owner --uid-owner $UID -j REJECT 2>/dev/null || iptables -w -I OUTPUT -m owner --uid-owner $UID -j REJECT) && "
                            + "(ip6tables -w -C OUTPUT -m owner --uid-owner $UID -j REJECT 2>/dev/null || ip6tables -w -I OUTPUT -m owner --uid-owner $UID -j REJECT || true)";
                } else {
                    cmd = uidLookup + " && [ -n \"$UID\" ] && "
                            + "while iptables -w -D OUTPUT -m owner --uid-owner $UID -j REJECT 2>/dev/null; do :; done; "
                            + "while ip6tables -w -D OUTPUT -m owner --uid-owner $UID -j REJECT 2>/dev/null; do :; done; true";
                }

                try {
                    ProcessBuilder pb = new ProcessBuilder("su", "-c", cmd);
                    pb.redirectErrorStream(true);
                    Process p = pb.start();
                    StringBuilder out = new StringBuilder();
                    try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                        String line;
                        while ((line = br.readLine()) != null) {
                            if (out.length() > 0) out.append(" ");
                            out.append(line);
                        }
                    }
                    int code = p.waitFor();
                    final String errMsg = out.toString().trim();
                    runOnUiThread(() -> {
                        if (code == 0) {
                            if (prefs != null) {
                                prefs.edit().putBoolean("block_net", isChecked).apply();
                            }
                            Toast.makeText(
                                    this,
                                    isChecked ? "Internet BLOCKED for " + targetPkg : "Internet RESTORED for " + targetPkg,
                                    Toast.LENGTH_SHORT
                            ).show();
                        } else {
                            updatingSwitch = true;
                            blockNetSwitch.setChecked(!isChecked);
                            updatingSwitch = false;
                            String detail = errMsg.isEmpty() ? "exit " + code : errMsg;
                            Toast.makeText(this, "Firewall error: " + detail, Toast.LENGTH_LONG).show();
                        }
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        updatingSwitch = true;
                        blockNetSwitch.setChecked(!isChecked);
                        updatingSwitch = false;
                        Toast.makeText(this, "Root error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    });
                }
            }).start();
        });

        saveBtn.setOnClickListener(v -> {
            if (prefs == null) {
                Toast.makeText(this, "LSPosed service not connected yet.", Toast.LENGTH_SHORT).show();
                return;
            }
            long now = System.currentTimeMillis();
            Calendar target = Calendar.getInstance();
            target.set(selectedYear, selectedMonth, selectedDay, timePicker.getHour(), timePicker.getMinute(), 0);
            target.set(Calendar.MILLISECOND, 0);

            long offsetMs = target.getTimeInMillis() - now;
            String pkg = pkgInput.getText().toString().trim();
            if (pkg.isEmpty()) pkg = DEFAULT_TARGET_PKG;

            prefs.edit()
                    .putBoolean("enabled", enableSwitch.isChecked())
                    .putBoolean("debug_toast", toastSwitch.isChecked())
                    .putLong("offset_ms", offsetMs)
                    .putString("target_pkg", pkg)
                    .apply();

            updateStatus();
            Toast.makeText(this, "Saved. Tap Force Stop to apply.", Toast.LENGTH_SHORT).show();
        });

        forceStopBtn.setOnClickListener(v -> {
            String pkg = pkgInput.getText().toString().trim();
            if (pkg.isEmpty()) pkg = DEFAULT_TARGET_PKG;
            if (!pkg.matches("[a-zA-Z0-9._]+")) {
                Toast.makeText(this, "Enter a valid package name first.", Toast.LENGTH_SHORT).show();
                return;
            }
            if (prefs != null) {
                prefs.edit().putString("target_pkg", pkg).apply();
            }

            final String targetPkg = pkg;
            new Thread(() -> {
                try {
                    Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", "am force-stop " + targetPkg});
                    int code = p.waitFor();
                    runOnUiThread(() -> Toast.makeText(
                            this,
                            code == 0 ? "Force-stopped " + targetPkg : "Failed (grant root access first)",
                            Toast.LENGTH_SHORT
                    ).show());
                } catch (Exception e) {
                    runOnUiThread(() -> Toast.makeText(this, "Root error: " + e.getMessage(), Toast.LENGTH_SHORT).show());
                }
            }).start();
        });

        resetBtn.setOnClickListener(v -> {
            if (prefs == null) return;
            Calendar now = Calendar.getInstance();
            selectedYear = now.get(Calendar.YEAR);
            selectedMonth = now.get(Calendar.MONTH);
            selectedDay = now.get(Calendar.DAY_OF_MONTH);
            updateDateButton();

            enableSwitch.setChecked(false);
            prefs.edit()
                    .putBoolean("enabled", false)
                    .putLong("offset_ms", 0L)
                    .apply();

            updateStatus();
            Toast.makeText(this, "Reset to real time.", Toast.LENGTH_SHORT).show();
        });

        ScrollView scroll = new ScrollView(this);
        scroll.addView(layout);
        setContentView(scroll);
    }

    private void updateDateButton() {
        String dateStr = String.format(Locale.US, "%04d-%02d-%02d", selectedYear, selectedMonth + 1, selectedDay);
        dateBtn.setText("Date: " + dateStr + " (Tap to change)");
    }

    private void updateStatus() {
        if (prefs == null) return;
        boolean enabled = prefs.getBoolean("enabled", false);
        long offsetMin = prefs.getLong("offset_ms", 0L) / 60000L;
        statusText.setText("Status: " + (enabled ? "ACTIVE (" + offsetMin + " min offset)" : "DISABLED"));
    }
}
