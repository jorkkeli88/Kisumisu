package fi.liekki;

import android.app.Notification;
import android.app.Service;
import android.content.Intent;
import android.os.IBinder;
import android.os.PowerManager;

import java.util.Random;

public class FlameService extends Service {
    public static volatile boolean running = false;
    public static volatile String status = "";
    // Säädettävissä lennossa
    public static volatile float speed = 1f;
    public static volatile int minBright = 25;
    public static volatile int maxBright = 100;

    private Thread thread;
    private PowerManager.WakeLock wakeLock;

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || "stop".equals(intent.getAction())) {
            stopFlame();
            stopSelf();
            return START_NOT_STICKY;
        }
        final String ip = intent.getStringExtra("ip");
        final String id = intent.getStringExtra("id");
        final String key = intent.getStringExtra("key");
        stopFlame();

        Notification n = new Notification.Builder(this)
                .setContentTitle("Liekki palaa")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .build();
        startForeground(1, n);

        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "liekki:flame");
        wakeLock.acquire();

        running = true;
        thread = new Thread(new Runnable() {
            @Override
            public void run() {
                loop(ip, id, key);
            }
        });
        thread.start();
        return START_NOT_STICKY;
    }

    private void loop(String ip, String id, String key) {
        Random rnd = new Random();
        TuyaBulb bulb = null;
        float bright = 0.6f;
        float hue = 18f;
        try {
            while (running) {
                try {
                    if (bulb == null) {
                        status = "Yhdistetään...";
                        bulb = new TuyaBulb(ip, id, key);
                        bulb.connect();
                        status = "Liekki palaa";
                    }
                    float lo = Math.max(0.01f, minBright / 100f);
                    float hi = Math.max(lo, maxBright / 100f);
                    bright += (rnd.nextFloat() - 0.5f) * 0.7f;
                    if (rnd.nextFloat() < 0.08f) {
                        bright = hi;
                    }
                    bright = Math.min(hi, Math.max(lo, bright));
                    hue = Math.min(32f, Math.max(6f, hue + (rnd.nextFloat() - 0.5f) * 12f));
                    float h = hue + (bright - lo) / Math.max(hi - lo, 0.01f) * 6f;
                    bulb.setHsv(h, 1f, bright);
                    long sleep = (long) (Math.max(0.15f, 0.2f / Math.max(speed, 0.1f))
                            * (0.6f + rnd.nextFloat() * 0.9f) * 1000);
                    Thread.sleep(sleep);
                } catch (InterruptedException e) {
                    break;
                } catch (Exception e) {
                    status = "Virhe: " + e.getMessage();
                    if (bulb != null) {
                        bulb.close();
                        bulb = null;
                    }
                    try {
                        Thread.sleep(2000);
                    } catch (InterruptedException ie) {
                        break;
                    }
                }
            }
            if (bulb != null) {
                try {
                    bulb.setWhite();
                } catch (Exception ignored) { }
            }
        } finally {
            if (bulb != null) {
                bulb.close();
            }
        }
    }

    private void stopFlame() {
        running = false;
        if (thread != null) {
            thread.interrupt();
            try {
                thread.join(3000);
            } catch (InterruptedException ignored) { }
            thread = null;
        }
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
        status = "";
    }

    @Override
    public void onDestroy() {
        stopFlame();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
