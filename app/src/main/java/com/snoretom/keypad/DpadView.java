package com.snoretom.keypad;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/**
 * 원형 방향 패드 그림.
 * 터치 처리는 KeyImeService 가 하고, 여기서는 방향 계산과 그리기만 한다.
 */
class DpadView extends View {

    /** 방향 비트 */
    static final int UP = 1, DOWN = 2, LEFT = 4, RIGHT = 8;

    boolean editMode;
    private float knobX = Float.NaN, knobY = Float.NaN;
    private int dir;

    private final Paint base = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arrow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arrowOn = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knob = new Paint(Paint.ANTI_ALIAS_FLAG);

    DpadView(Context c) {
        super(c);
        base.setColor(0x66202226);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(4);
        ring.setColor(0xAAFFFFFF);
        arrow.setColor(0x99FFFFFF);
        arrowOn.setColor(0xFF3DD68C);
        knob.setColor(0xCCFFFFFF);
    }

    /**
     * 터치 위치 → 방향 비트(8방향).
     * 가운데 25% 안쪽은 방향 없음.
     */
    int directionAt(float x, float y) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float dx = x - cx, dy = y - cy;
        float r = Math.min(cx, cy);
        if (Math.hypot(dx, dy) < r * 0.25f) return 0;
        double deg = Math.toDegrees(Math.atan2(-dy, dx)); // 오른쪽 0°, 위 90°
        int sector = (int) Math.round(deg / 45.0);         // -4..4
        switch (sector) {
            case 0: return RIGHT;
            case 1: return UP | RIGHT;
            case 2: return UP;
            case 3: return UP | LEFT;
            case 4: case -4: return LEFT;
            case -3: return DOWN | LEFT;
            case -2: return DOWN;
            case -1: return DOWN | RIGHT;
        }
        return 0;
    }

    void setKnob(float x, float y, int dir) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float r = Math.min(cx, cy) * 0.6f;
        float dx = x - cx, dy = y - cy;
        float d = (float) Math.hypot(dx, dy);
        if (d > r) { dx = dx / d * r; dy = dy / d * r; }
        knobX = cx + dx;
        knobY = cy + dy;
        this.dir = dir;
        invalidate();
    }

    void clearKnob() {
        knobX = knobY = Float.NaN;
        dir = 0;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float r = Math.min(cx, cy) - 4;
        c.drawCircle(cx, cy, r, base);
        ring.setColor(editMode ? 0xFFF5C542 : 0xAAFFFFFF);
        c.drawCircle(cx, cy, r, ring);

        float a = r * 0.18f, off = r * 0.72f;
        drawArrow(c, cx, cy - off, a, 0, (dir & UP) != 0);
        drawArrow(c, cx, cy + off, a, 180, (dir & DOWN) != 0);
        drawArrow(c, cx - off, cy, a, 270, (dir & LEFT) != 0);
        drawArrow(c, cx + off, cy, a, 90, (dir & RIGHT) != 0);

        if (!Float.isNaN(knobX)) c.drawCircle(knobX, knobY, r * 0.28f, knob);
        else c.drawCircle(cx, cy, r * 0.22f, arrow);
    }

    private void drawArrow(Canvas c, float x, float y, float s, float rot, boolean on) {
        Path p = new Path();
        p.moveTo(0, -s);
        p.lineTo(s, s * 0.6f);
        p.lineTo(-s, s * 0.6f);
        p.close();
        c.save();
        c.translate(x, y);
        c.rotate(rot);
        c.drawPath(p, on ? arrowOn : arrow);
        c.restore();
    }
}
