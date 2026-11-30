package com.jeje.mypet;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.List;

/** 이미지를 고르지 않았을 때 쓰는 기본 캐릭터(분홍 말랑이). 오른쪽을 보고 있음. 걷기 2프레임. */
public final class DefaultCharacter {

    private DefaultCharacter() {}

    public static List<Bitmap> make() {
        List<Bitmap> list = new ArrayList<>();
        list.add(draw(0));
        list.add(draw(1));
        return list;
    }

    private static Bitmap draw(int frame) {
        int size = 256;
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        // 발
        p.setColor(0xFFE88AA3);
        if (frame == 0) {
            c.drawOval(new RectF(70, 222, 120, 254), p);
            c.drawOval(new RectF(140, 222, 190, 254), p);
        } else {
            c.drawOval(new RectF(88, 218, 138, 250), p);
            c.drawOval(new RectF(124, 224, 174, 256), p);
        }

        // 몸통
        float bob = frame == 0 ? 0 : -4;
        p.setColor(0xFFFFB5C8);
        c.drawOval(new RectF(36, 64 + bob, 220, 236 + bob), p);

        // 귀
        c.drawOval(new RectF(62, 46 + bob, 104, 104 + bob), p);
        c.drawOval(new RectF(150, 46 + bob, 192, 104 + bob), p);

        // 외곽선
        Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(6);
        stroke.setColor(0xFFD9798F);
        c.drawOval(new RectF(36, 64 + bob, 220, 236 + bob), stroke);

        // 눈 (오른쪽을 보도록 오른쪽으로 치우침)
        p.setColor(0xFF2E2E2E);
        c.drawCircle(130, 140 + bob, 12, p);
        c.drawCircle(180, 140 + bob, 12, p);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(134, 135 + bob, 4, p);
        c.drawCircle(184, 135 + bob, 4, p);

        // 볼
        p.setColor(0xFFFF8FA8);
        c.drawOval(new RectF(104, 160 + bob, 128, 176 + bob), p);
        c.drawOval(new RectF(186, 160 + bob, 210, 176 + bob), p);

        // 입
        Paint mouth = new Paint(Paint.ANTI_ALIAS_FLAG);
        mouth.setStyle(Paint.Style.STROKE);
        mouth.setStrokeWidth(5);
        mouth.setStrokeCap(Paint.Cap.ROUND);
        mouth.setColor(0xFF2E2E2E);
        c.drawArc(new RectF(144, 150 + bob, 168, 172 + bob), 20, 140, false, mouth);

        return b;
    }
}
