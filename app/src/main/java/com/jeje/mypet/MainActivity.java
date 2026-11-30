package com.jeje.mypet;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {

    public static final String PREFS = "pet";
    private static final int REQ_PICK = 10;

    private SharedPreferences pr;
    private TextView status;
    private ImageView preview;
    private CheckBox facesRightBox;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        pr = getSharedPreferences(PREFS, MODE_PRIVATE);

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }

        int pad = dp(18);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("내 캐릭터를 화면에 풀어놓기");
        title.setTextSize(22);
        title.setTextColor(Color.rgb(60, 40, 50));
        root.addView(title);

        status = new TextView(this);
        status.setTextSize(14);
        status.setPadding(0, dp(6), 0, dp(10));
        root.addView(status);

        root.addView(button("① 다른 앱 위에 표시 권한 허용", v -> openOverlaySettings()));

        root.addView(label("캐릭터 그림"));
        preview = new ImageView(this);
        preview.setBackgroundColor(Color.rgb(245, 240, 242));
        root.addView(preview, new LinearLayout.LayoutParams(dp(120), dp(120)));

        root.addView(button("② 내 캐릭터 이미지 고르기", v -> pickImages()));
        TextView hint = new TextView(this);
        hint.setText("· 배경이 투명한 PNG가 가장 자연스러워요\n· 여러 장을 순서대로 고르면 걷는 애니메이션이 돼요 (걷기1 → 걷기2 …)\n· 한 장만 골라도 통통 튀며 걸어요");
        hint.setTextSize(13);
        root.addView(hint);

        facesRightBox = new CheckBox(this);
        facesRightBox.setText("내 그림은 오른쪽을 보고 있어요");
        facesRightBox.setChecked(pr.getBoolean("facesRight", true));
        facesRightBox.setOnCheckedChangeListener((b, c) -> pr.edit().putBoolean("facesRight", c).apply());
        root.addView(facesRightBox);

        root.addView(button("기본 캐릭터로 되돌리기", v -> {
            pr.edit().putInt("frameCount", 0).apply();
            refresh();
        }));

        root.addView(seek("크기", "size", 50, 300, 110, "dp"));
        root.addView(seek("마리 수", "count", 1, 5, 1, "마리"));
        root.addView(seek("걷는 속도", "speed", 1, 10, 5, ""));

        Button start = button("▶ 화면에 내보내기", v -> startPet());
        start.setTextSize(18);
        root.addView(start);
        root.addView(button("■ 집에 보내기 (끄기)", v -> {
            startService(new Intent(this, PetService.class).setAction(PetService.ACTION_STOP));
            status.postDelayed(this::refresh, 300);
        }));

        TextView how = new TextView(this);
        how.setText("\n놀아주는 법\n· 톡 치면 점프\n· 끌어서 던지면 날아가요\n· 벽을 타고 천장도 걸어 다녀요\n· 알림창의 '집에 보내기'로 끌 수 있어요");
        how.setTextSize(14);
        root.addView(how);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        boolean perm = Settings.canDrawOverlays(this);
        String s = (perm ? "✅ 권한 허용됨" : "⚠️ 먼저 ①번 권한을 허용해 주세요")
                + "   ·   " + (PetService.running ? "🐾 화면에서 노는 중" : "💤 쉬는 중");
        status.setText(s);

        int n = pr.getInt("frameCount", 0);
        Bitmap b = null;
        if (n > 0) b = BitmapFactory.decodeFile(new File(new File(getFilesDir(), "frames"), "f0").getAbsolutePath());
        if (b == null) b = DefaultCharacter.make().get(0);
        preview.setImageBitmap(b);
        facesRightBox.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
    }

    private void openOverlaySettings() {
        Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getPackageName()));
        startActivity(i);
    }

    private void startPet() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "먼저 '다른 앱 위에 표시' 권한을 켜 주세요", Toast.LENGTH_LONG).show();
            openOverlaySettings();
            return;
        }
        startForegroundService(new Intent(this, PetService.class));
        status.postDelayed(this::refresh, 300);
    }

    private void pickImages() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(i, REQ_PICK);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK || resultCode != RESULT_OK || data == null) return;

        List<Uri> uris = new ArrayList<>();
        ClipData clip = data.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) uris.add(clip.getItemAt(i).getUri());
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        if (uris.isEmpty()) return;

        File dir = new File(getFilesDir(), "frames");
        if (!dir.exists()) dir.mkdirs();
        File[] old = dir.listFiles();
        if (old != null) for (File f : old) f.delete();

        int saved = 0;
        for (Uri u : uris) {
            try (InputStream in = getContentResolver().openInputStream(u);
                 OutputStream out = new FileOutputStream(new File(dir, "f" + saved))) {
                if (in == null) continue;
                byte[] buf = new byte[8192];
                int r;
                while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
                saved++;
            } catch (Exception e) {
                // 읽지 못한 그림은 건너뜀
            }
        }
        pr.edit().putInt("frameCount", saved).apply();
        Toast.makeText(this, saved + "장 불러왔어요. '화면에 내보내기'를 누르면 적용돼요", Toast.LENGTH_LONG).show();
        refresh();
    }

    // ───────── UI 도우미 ─────────

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private Button button(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(6);
        b.setLayoutParams(p);
        return b;
    }

    private TextView label(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(16);
        t.setPadding(0, dp(14), 0, dp(4));
        t.setTextColor(Color.rgb(60, 40, 50));
        return t;
    }

    private View seek(String name, String key, int min, int max, int def, String unit) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.START);
        TextView t = label("");
        int cur = pr.getInt(key, def);
        t.setText(name + ": " + cur + unit);
        SeekBar sb = new SeekBar(this);
        sb.setMin(min);
        sb.setMax(max);
        sb.setProgress(cur);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                t.setText(name + ": " + progress + unit);
                pr.edit().putInt(key, progress).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });
        box.addView(t);
        box.addView(sb);
        return box;
    }
}
