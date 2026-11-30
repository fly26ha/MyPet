package com.jeje.mypet;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;

import java.util.Random;

/**
 * 화면 위를 돌아다니는 캐릭터 한 마리.
 * 바닥 걷기 · 쉬기 · 앉기 · 벽 타기 · 천장 걷기 · 떨어지기 · 손가락으로 잡기/던지기 · 탭하면 점프.
 */
@SuppressLint("ViewConstructor")
public class Pet extends View {

    // 붙어 있는 면
    static final int BOTTOM = 0, LEFT = 1, RIGHT = 2, TOP = 3, AIR = 4;
    // 상태
    static final int MOVE = 0, IDLE = 1, SIT = 2, FALL = 3, DRAG = 4;

    private static final Random RND = new Random();

    private final PetService s;
    final WindowManager.LayoutParams lp;
    private final int size;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final RectF dst = new RectF();
    private final float touchSlop;

    private float x, y, vx, vy;
    private int edge = AIR;
    private int state = FALL;
    private int dir = 1;
    private float timer;
    private boolean localRight = true;
    private float t;
    private float squash;
    private int frame;
    private float frameT;

    // 터치
    private float downRawX, downRawY, offX, offY, lastRawX, lastRawY;
    private long lastMoveTime;
    private float throwVx, throwVy;
    private boolean dragging;

    public Pet(Context ctx, PetService service, int sizePx) {
        super(ctx);
        s = service;
        size = sizePx;
        touchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();
        t = RND.nextFloat() * 10f;

        lp = new WindowManager.LayoutParams(
                size, size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }

        // 하늘에서 떨어지며 등장
        float minX = s.minX, maxX = s.maxX - size;
        x = minX + RND.nextFloat() * Math.max(1, maxX - minX);
        y = s.minY;
        vx = (RND.nextFloat() - 0.5f) * s.dp(200);
        vy = 0;
        lp.x = (int) x;
        lp.y = (int) y;
    }

    private float dp(float v) { return s.dp(v); }

    private float rand(float a, float b) { return a + RND.nextFloat() * (b - a); }

    private void setState(int st, float duration) {
        state = st;
        timer = duration;
    }

    // ───────────────────────── 업데이트 ─────────────────────────

    void update(float dt) {
        t += dt;
        if (squash > 0) squash -= dt;

        float minX = s.minX, maxX = s.maxX - size;
        float minY = s.minY, maxY = s.maxY - size;
        float g = dp(1800);

        switch (state) {
            case DRAG:
                break;

            case FALL: {
                vy += g * dt;
                vx *= (1f - 0.4f * dt);
                x += vx * dt;
                y += vy * dt;
                if (Math.abs(vx) > dp(30)) localRight = vx > 0;

                if (x < minX) {
                    x = minX;
                    if (RND.nextFloat() < 0.3f && y < maxY - size) attach(LEFT);
                    else vx = Math.abs(vx) * 0.5f;
                } else if (x > maxX) {
                    x = maxX;
                    if (RND.nextFloat() < 0.3f && y < maxY - size) attach(RIGHT);
                    else vx = -Math.abs(vx) * 0.5f;
                }
                if (state == FALL && y < minY) {
                    y = minY;
                    if (RND.nextFloat() < 0.3f) attach(TOP);
                    else vy = Math.abs(vy) * 0.3f;
                }
                if (state == FALL && y >= maxY) {
                    y = maxY;
                    if (vy > dp(700)) squash = 0.25f;
                    vx = 0;
                    vy = 0;
                    edge = BOTTOM;
                    setState(IDLE, rand(0.6f, 1.6f));
                }
                break;
            }

            case MOVE: {
                float sp = s.speedPx * dt;
                if (edge == LEFT || edge == RIGHT) sp *= 0.7f;
                moveAlongEdge(sp, minX, maxX, minY, maxY);
                break;
            }

            default:
                break;
        }

        if (state != DRAG && state != FALL) {
            timer -= dt;
            if (timer <= 0) decide();
        }

        // 붙어 있는 면에 고정 (화면 회전 대응)
        if (state != DRAG && state != FALL) {
            if (edge == BOTTOM) y = maxY;
            else if (edge == TOP) y = minY;
            else if (edge == LEFT) x = minX;
            else if (edge == RIGHT) x = maxX;

            if (edge == BOTTOM) localRight = dir > 0;
            else if (edge == TOP) localRight = dir < 0;
            else if (edge == LEFT) localRight = dir > 0;
            else if (edge == RIGHT) localRight = dir < 0;
        }
        x = clamp(x, minX, Math.max(minX, maxX));
        y = clamp(y, minY, Math.max(minY, maxY));

        // 걷기 프레임 애니메이션
        int n = s.frames.size();
        if (state == MOVE && n > 1) {
            frameT += dt;
            if (frameT > 0.15f) {
                frameT = 0;
                frame = (frame + 1) % n;
            }
        } else {
            frame = 0;
        }

        int nx = (int) x, ny = (int) y;
        if (nx != lp.x || ny != lp.y) {
            lp.x = nx;
            lp.y = ny;
            try {
                s.wm.updateViewLayout(this, lp);
            } catch (Exception ignored) {
            }
        }
        invalidate();
    }

    private void moveAlongEdge(float d, float minX, float maxX, float minY, float maxY) {
        switch (edge) {
            case BOTTOM:
                x += dir * d;
                if (x <= minX) {
                    x = minX;
                    if (RND.nextFloat() < 0.5f) { edge = LEFT; dir = -1; } else dir = 1;
                } else if (x >= maxX) {
                    x = maxX;
                    if (RND.nextFloat() < 0.5f) { edge = RIGHT; dir = -1; } else dir = -1;
                }
                break;
            case LEFT:
            case RIGHT:
                y += dir * d;
                if (y <= minY) {
                    y = minY;
                    if (RND.nextFloat() < 0.5f) {
                        dir = (edge == LEFT) ? 1 : -1;
                        edge = TOP;
                    } else {
                        dir = 1;
                    }
                } else if (y >= maxY) {
                    y = maxY;
                    dir = (edge == LEFT) ? 1 : -1;
                    edge = BOTTOM;
                }
                break;
            case TOP:
                x += dir * d;
                if (x <= minX) {
                    x = minX;
                    if (RND.nextFloat() < 0.5f) edge = LEFT;
                    dir = 1;
                } else if (x >= maxX) {
                    x = maxX;
                    if (RND.nextFloat() < 0.5f) { edge = RIGHT; dir = 1; } else dir = -1;
                }
                break;
            default:
                break;
        }
    }

    private void decide() {
        float r = RND.nextFloat();
        if (edge == BOTTOM) {
            if (r < 0.45f) {
                dir = RND.nextBoolean() ? 1 : -1;
                setState(MOVE, rand(2f, 6f));
            } else if (r < 0.70f) {
                setState(IDLE, rand(1.5f, 4f));
            } else if (r < 0.85f) {
                setState(SIT, rand(3f, 7f));
            } else if (r < 0.95f) {
                dir = -dir;
                setState(MOVE, rand(2f, 5f));
            } else {
                jump();
            }
        } else {
            if (r < 0.40f) {
                setState(MOVE, rand(1.5f, 4f));
            } else if (r < 0.60f) {
                dir = -dir;
                setState(MOVE, rand(1.5f, 4f));
            } else if (r < 0.82f) {
                setState(IDLE, rand(1f, 3f));
            } else {
                letGo();
            }
        }
    }

    private void attach(int which) {
        edge = which;
        vx = 0;
        vy = 0;
        dir = (which == TOP) ? (RND.nextBoolean() ? 1 : -1) : -1;
        setState(IDLE, rand(0.6f, 1.5f));
    }

    private void letGo() {
        if (edge == LEFT) vx = dp(120);
        else if (edge == RIGHT) vx = -dp(120);
        else vx = 0;
        vy = 0;
        edge = AIR;
        state = FALL;
    }

    private void jump() {
        if (edge == BOTTOM) {
            vy = -dp(650);
            vx = (localRight ? 1 : -1) * dp(90);
            squash = 0.12f;
        } else if (edge == LEFT) {
            vx = dp(260);
            vy = -dp(200);
        } else if (edge == RIGHT) {
            vx = -dp(260);
            vy = -dp(200);
        } else if (edge == TOP) {
            vx = 0;
            vy = 0;
        } else {
            return; // 공중에서는 점프 안 함
        }
        edge = AIR;
        state = FALL;
    }

    private static float clamp(float v, float a, float b) {
        return v < a ? a : (v > b ? b : v);
    }

    // ───────────────────────── 터치 ─────────────────────────

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downRawX = e.getRawX();
                downRawY = e.getRawY();
                offX = downRawX - x;
                offY = downRawY - y;
                lastRawX = downRawX;
                lastRawY = downRawY;
                lastMoveTime = e.getEventTime();
                throwVx = 0;
                throwVy = 0;
                dragging = false;
                return true;

            case MotionEvent.ACTION_MOVE: {
                float rx = e.getRawX(), ry = e.getRawY();
                if (!dragging && Math.hypot(rx - downRawX, ry - downRawY) > touchSlop) {
                    dragging = true;
                    state = DRAG;
                    edge = AIR;
                }
                if (dragging) {
                    long dtm = e.getEventTime() - lastMoveTime;
                    if (dtm > 0) {
                        float ivx = (rx - lastRawX) * 1000f / dtm;
                        float ivy = (ry - lastRawY) * 1000f / dtm;
                        throwVx = throwVx * 0.5f + ivx * 0.5f;
                        throwVy = throwVy * 0.5f + ivy * 0.5f;
                    }
                    lastRawX = rx;
                    lastRawY = ry;
                    lastMoveTime = e.getEventTime();
                    x = rx - offX;
                    y = ry - offY;
                    if (Math.abs(throwVx) > dp(40)) localRight = throwVx > 0;
                }
                return true;
            }

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    float lim = dp(2500);
                    vx = clamp(throwVx, -lim, lim);
                    vy = clamp(throwVy, -lim, lim);
                    edge = AIR;
                    state = FALL;
                } else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                    jump();
                }
                dragging = false;
                return true;

            default:
                return super.onTouchEvent(e);
        }
    }

    // ───────────────────────── 그리기 ─────────────────────────

    @Override
    protected void onDraw(Canvas c) {
        if (s.frames.isEmpty()) return;
        Bitmap b = s.frames.get(Math.min(frame, s.frames.size() - 1));
        float bw = b.getWidth(), bh = b.getHeight();
        float half = size / 2f;

        float rot;
        if (state == DRAG) rot = (float) Math.sin(t * 14) * 18f;
        else if (edge == LEFT) rot = 90f;
        else if (edge == RIGHT) rot = -90f;
        else if (edge == TOP) rot = 180f;
        else rot = 0f;

        float sx = 1f, sy = 1f, lift = 0f;
        if (squash > 0) {
            float k = Math.min(1f, squash / 0.25f);
            sy = 1f - 0.3f * k;
            sx = 1f + 0.22f * k;
        } else if (state == DRAG) {
            sy = 1.06f;
            sx = 0.95f;
        } else if (state == SIT) {
            sy = 0.82f;
            sx = 1.12f;
        } else if (state == MOVE && s.frames.size() == 1) {
            // 한 장짜리 그림은 통통 튀며 걷기
            sy = 1f + 0.05f * (float) Math.sin(t * 14);
            lift = Math.abs((float) Math.sin(t * 7)) * size * 0.05f;
        } else if (state == IDLE) {
            sy = 1f + 0.025f * (float) Math.sin(t * 3);
        }

        boolean mirror = localRight != s.facesRight;

        c.save();
        c.translate(half, half);
        c.rotate(rot);
        c.translate(0, half - lift);
        c.scale(mirror ? -sx : sx, sy);
        dst.set(-bw / 2f, -bh, bw / 2f, 0);
        c.drawBitmap(b, null, dst, paint);
        c.restore();
    }
}
