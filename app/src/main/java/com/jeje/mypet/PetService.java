package com.jeje.mypet;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Insets;
import android.graphics.Rect;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** 다른 앱 위에 캐릭터 창을 띄우고 매 프레임 움직이는 서비스 */
public class PetService extends Service {

    public static final String ACTION_STOP = "com.jeje.mypet.STOP";
    private static final String CHANNEL = "pet";
    public static volatile boolean running = false;

    WindowManager wm;
    final List<Bitmap> frames = new ArrayList<>();
    boolean facesRight = true;
    float speedPx;
    float density;

    // 캐릭터가 다닐 수 있는 영역 (상태바·내비게이션바 제외)
    float minX, minY, maxX, maxY;

    private final List<Pet> pets = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long lastTime;

    private final Runnable loop = new Runnable() {
        @Override
        public void run() {
            long now = SystemClock.uptimeMillis();
            float dt = Math.min(0.05f, (now - lastTime) / 1000f);
            lastTime = now;
            updateScreen();
            for (Pet p : pets) p.update(dt);
            handler.postDelayed(this, 16);
        }
    };

    float dp(float v) { return v * density; }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        density = getResources().getDisplayMetrics().density;
        startAsForeground();
        running = true;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!Settings.canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        rebuild();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(loop);
        removePets();
        running = false;
        super.onDestroy();
    }

    private void removePets() {
        for (Pet p : pets) {
            try { wm.removeView(p); } catch (Exception ignored) { }
        }
        pets.clear();
    }

    /** 설정을 읽어서 캐릭터를 새로 만든다 */
    private void rebuild() {
        handler.removeCallbacks(loop);
        removePets();

        SharedPreferences pr = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE);
        int sizeDp = pr.getInt("size", 110);
        int count = pr.getInt("count", 1);
        int speed = pr.getInt("speed", 5);
        int frameCount = pr.getInt("frameCount", 0);
        facesRight = frameCount == 0 || pr.getBoolean("facesRight", true);
        speedPx = dp(25 + speed * 7);

        int sizePx = Math.round(dp(sizeDp));
        loadFrames(frameCount, sizePx);
        updateScreen();

        for (int i = 0; i < count; i++) {
            Pet p = new Pet(this, this, sizePx);
            try {
                wm.addView(p, p.lp);
                pets.add(p);
            } catch (Exception ignored) { }
        }
        lastTime = SystemClock.uptimeMillis();
        handler.post(loop);
    }

    private void loadFrames(int frameCount, int sizePx) {
        for (Bitmap b : frames) b.recycle();
        frames.clear();

        List<Bitmap> raw = new ArrayList<>();
        if (frameCount > 0) {
            File dir = new File(getFilesDir(), "frames");
            for (int i = 0; i < frameCount; i++) {
                Bitmap b = decode(new File(dir, "f" + i).getAbsolutePath());
                if (b != null) raw.add(b);
            }
        }
        if (raw.isEmpty()) {
            raw = DefaultCharacter.make();
            facesRight = true;
        }

        // 창(정사각형) 안에 비율 유지해서 맞추기 — 가로는 여유를 둬서 찌그러져도 안 잘리게
        for (Bitmap b : raw) {
            float scale = Math.min(sizePx * 0.80f / b.getWidth(), sizePx * 0.92f / b.getHeight());
            int w = Math.max(1, Math.round(b.getWidth() * scale));
            int h = Math.max(1, Math.round(b.getHeight() * scale));
            Bitmap sc = Bitmap.createScaledBitmap(b, w, h, true);
            if (sc != b) b.recycle();
            frames.add(sc);
        }
    }

    private static Bitmap decode(String path) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        int sample = 1;
        while (o.outWidth / (sample * 2) >= 600 || o.outHeight / (sample * 2) >= 600) sample *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        return BitmapFactory.decodeFile(path, o2);
    }

    /** 화면 크기와 시스템 바 영역을 매 프레임 확인 (화면 회전 대응) */
    @SuppressWarnings("deprecation")
    private void updateScreen() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowMetrics m = wm.getCurrentWindowMetrics();
            Rect r = m.getBounds();
            Insets in = m.getWindowInsets().getInsetsIgnoringVisibility(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            minX = in.left;
            minY = in.top;
            maxX = r.width() - in.right;
            maxY = r.height() - in.bottom;
        } else {
            DisplayMetrics dm = new DisplayMetrics();
            wm.getDefaultDisplay().getRealMetrics(dm);
            int top = dimen("status_bar_height");
            int bottom = dm.heightPixels > dm.widthPixels ? dimen("navigation_bar_height") : 0;
            minX = 0;
            minY = top;
            maxX = dm.widthPixels;
            maxY = dm.heightPixels - bottom;
        }
    }

    private int dimen(String name) {
        int id = getResources().getIdentifier(name, "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : 0;
    }

    private void startAsForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "화면 친구", NotificationManager.IMPORTANCE_LOW);
        nm.createNotificationChannel(ch);

        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, PetService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_pet)
                .setContentTitle("화면 친구가 놀고 있어요")
                .setContentText("탭: 설정 열기")
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(
                        Icon.createWithResource(this, R.drawable.ic_pet), "집에 보내기", stop).build())
                .build();

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, n);
        }
    }
}
