package fi.liekki;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

public class MainActivity extends Activity {
    private final Handler handler = new Handler();
    private EditText ipField, idField, keyField;
    private Button toggle;
    private TextView statusView;
    private SharedPreferences prefs;

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            toggle.setText(FlameService.running ? "Sammuta" : "Sytytä");
            statusView.setText(FlameService.status);
            handler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("liekki", MODE_PRIVATE);
        FlameService.speed = prefs.getFloat("speed", 1f);
        FlameService.minBright = prefs.getInt("min", 25);
        FlameService.maxBright = prefs.getInt("max", 100);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#111111"));
        int pad = dp(20);
        root.setPadding(pad, pad, pad, pad);

        root.addView(text("Liekki", 28, "#ff8c1a"));

        toggle = new Button(this);
        toggle.setTextSize(24);
        toggle.setBackgroundColor(Color.parseColor("#ff6a00"));
        toggle.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(90));
        bp.setMargins(0, dp(12), 0, dp(12));
        root.addView(toggle, bp);
        toggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onToggle();
            }
        });

        statusView = text("", 14, "#aaaaaa");
        statusView.setGravity(Gravity.CENTER);
        root.addView(statusView);

        root.addView(text("Nopeus", 16, "#eeeeee"));
        root.addView(seek(30, (int) (FlameService.speed * 10), 3, new OnValue() {
            @Override
            public void onValue(int p) {
                FlameService.speed = p / 10f;
                prefs.edit().putFloat("speed", FlameService.speed).apply();
            }
        }));
        root.addView(text("Min. kirkkaus", 16, "#eeeeee"));
        root.addView(seek(100, FlameService.minBright, 1, new OnValue() {
            @Override
            public void onValue(int p) {
                FlameService.minBright = p;
                prefs.edit().putInt("min", p).apply();
            }
        }));
        root.addView(text("Max. kirkkaus", 16, "#eeeeee"));
        root.addView(seek(100, FlameService.maxBright, 1, new OnValue() {
            @Override
            public void onValue(int p) {
                FlameService.maxBright = p;
                prefs.edit().putInt("max", p).apply();
            }
        }));

        root.addView(text("Polttimon tiedot", 18, "#ff8c1a"));
        ipField = field("IP-osoite (esim. 192.168.1.50)", "ip");
        idField = field("Device ID", "id");
        keyField = field("Local key (16 merkkiä)", "key");
        root.addView(ipField);
        root.addView(idField);
        root.addView(keyField);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.parseColor("#111111"));
        sv.addView(root);
        setContentView(sv);
    }

    private void onToggle() {
        if (FlameService.running) {
            Intent i = new Intent(this, FlameService.class);
            i.setAction("stop");
            startService(i);
            return;
        }
        String ip = ipField.getText().toString().trim();
        String id = idField.getText().toString().trim();
        String key = keyField.getText().toString().trim();
        if (ip.isEmpty() || id.isEmpty() || key.length() != 16) {
            statusView.setText("Täytä IP, Device ID ja 16 merkin Local key");
            return;
        }
        prefs.edit().putString("ip", ip).putString("id", id).putString("key", key).apply();
        Intent i = new Intent(this, FlameService.class);
        i.putExtra("ip", ip).putExtra("id", id).putExtra("key", key);
        startService(i);
        FlameService.running = true;
    }

    private interface OnValue {
        void onValue(int v);
    }

    private SeekBar seek(int max, int value, final int min, final OnValue cb) {
        SeekBar s = new SeekBar(this);
        s.setMax(max);
        s.setProgress(value);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (fromUser) {
                    cb.onValue(Math.max(min, p));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) { }

            @Override
            public void onStopTrackingTouch(SeekBar sb) { }
        });
        return s;
    }

    private EditText field(String hint, String pref) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(Color.GRAY);
        e.setTextColor(Color.WHITE);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setSingleLine(true);
        e.setText(prefs.getString(pref, ""));
        return e;
    }

    private TextView text(String s, int sp, String color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(Color.parseColor(color));
        t.setPadding(0, dp(12), 0, dp(4));
        return t;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(refresh);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(refresh);
        super.onPause();
    }
}
