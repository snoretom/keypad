package com.snoretom.keypad;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputConnection;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 입력기(키보드 앱) 겸 오버레이.
 *
 * 왜 입력기인가?
 *  - 접근성 서비스로 "가짜 터치"를 넣으면 진짜 손가락 터치와 서로 취소된다.
 *  - 입력기는 InputConnection.sendKeyEvent() 로 "키보드 키"를 게임에 직접 보낸다.
 *    터치가 아니므로 손가락으로 화면/조이스틱을 만져도 끊기지 않는다.
 *  - 단, 게임이 키보드 입력을 받아야 동작한다.
 *
 * 화면 구성 (각각 작은 오버레이 창, 포커스를 뺏지 않음)
 *  - 동그란 ⌨ 버튼: 탭 = 패드 보이기/숨기기, 길게 = 편집 모드(위치 이동) 켜기/끄기
 *  - "가A" 버튼: 전체 키보드 (F1~F12, 한/영 채팅, 🌐 기본 키보드로 전환)
 *  - 키 버튼 길게 누르기: 일반/연타/고정 바꾸기, 삭제
 *  - 원형 방향 패드: 8방향 → 방향키 또는 WASD
 *  - 키 버튼들: 일반(누르는 동안) / 연타(토글) / 고정(토글)
 */
public class KeyImeService extends InputMethodService {

    static KeyImeService instance;

    private static final int C_NORMAL = 0xCC2E3035;
    private static final int C_TAP = 0xCC2F5FB8;
    private static final int C_HOLD = 0xCCB8771F;
    private static final int C_ACTIVE_RING = 0xFF3DD68C;
    private static final int C_EDIT_RING = 0xFFF5C542;

    private final Handler h = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private KeyConfig cfg;

    private boolean padShown;
    private boolean editMode;

    // 오버레이
    private TextView bubble;
    private WindowManager.LayoutParams bubbleLp;
    private DpadView dpad;
    private WindowManager.LayoutParams dpadLp;
    private TextView kbBtn;                       // 전체 키보드 열기 버튼 ("가A")
    private WindowManager.LayoutParams kbBtnLp;
    private FullKeyboard fullKb;
    private View fullKbView;
    private View menuView;                        // 버튼 길게 누르면 뜨는 설정 메뉴
    private final List<TextView> btnViews = new ArrayList<>();
    private final List<WindowManager.LayoutParams> btnLps = new ArrayList<>();

    // 키 상태
    private final Map<Integer, Integer> refs = new HashMap<>();       // 눌린 키 → 누르고 있는 주체 수
    private final Map<Integer, Long> downTimes = new HashMap<>();
    private final Map<Integer, Integer> repeatCounts = new HashMap<>();
    private final Set<KeyConfig.Btn> holdOn = new HashSet<>();
    private final Set<KeyConfig.Btn> tapOn = new LinkedHashSet<>();
    private Set<Integer> dpadKeys = new HashSet<>();

    // 연타 루프
    private boolean tapRunning;
    private final List<Integer> tapSent = new ArrayList<>();
    private long tapDownTime;
    private long lastWarn;

    // =====================================================================
    // 입력기 기본
    // =====================================================================

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        cfg = KeyConfig.load(this);
        showBubble();
        h.post(repeatTick);
    }

    @Override
    public void onDestroy() {
        releaseAll();
        removeAllOverlays();
        h.removeCallbacksAndMessages(null);
        instance = null;
        super.onDestroy();
    }

    /** 화면 아래에 키보드 영역을 띄우지 않는다 (오버레이 버튼만 사용) */
    @Override
    public boolean onEvaluateInputViewShown() {
        return false;
    }

    @Override
    public boolean onEvaluateFullscreenMode() {
        return false;
    }

    @Override
    public View onCreateInputView() {
        return new View(this);
    }

    // =====================================================================
    // 설정 화면에서 부르는 API
    // =====================================================================

    /** 설정이 바뀌었을 때: 다 떼고 오버레이를 새로 그림 */
    void reload() {
        releaseAll();
        removeAllOverlays();
        cfg = KeyConfig.load(this);
        showBubble();
        if (padShown) showPad();
    }

    boolean isPadShown() { return padShown; }
    boolean isEditMode() { return editMode; }

    void setPadShown(boolean show) {
        if (show == padShown) return;
        if (show) showPad(); else hidePad();
    }

    void setEditMode(boolean on) {
        closeMenu();
        editMode = on;
        if (on) releaseAll();
        if (dpad != null) { dpad.editMode = on; dpad.invalidate(); }
        refreshButtons();
        refreshBubble();
        toast(on ? "편집 모드: 버튼을 끌어서 옮기세요 (⌨ 길게 = 끝)" : "편집 모드 끝");
    }

    // =====================================================================
    // 오버레이 만들기
    // =====================================================================

    private boolean canDraw() {
        return Settings.canDrawOverlays(this);
    }

    private WindowManager.LayoutParams lp(int w, int hgt, int x, int y) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                w, hgt,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE          // 게임의 입력 포커스를 뺏지 않음
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        p.x = x;
        p.y = y;
        return p;
    }

    private void showBubble() {
        if (!canDraw() || bubble != null) return;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int size = dp(48);
        int x = cfg.bubbleX >= 0 ? cfg.bubbleX : dm.widthPixels - size - dp(16);
        int y = cfg.bubbleY >= 0 ? cfg.bubbleY : dp(80);
        bubble = new TextView(this);
        bubble.setText("⌨");
        bubble.setTextSize(20);
        bubble.setGravity(Gravity.CENTER);
        bubbleLp = lp(size, size, x, y);
        refreshBubble();

        bubble.setOnTouchListener(new DragTouch(bubbleLp, () -> {
            cfg.bubbleX = bubbleLp.x;
            cfg.bubbleY = bubbleLp.y;
            cfg.save(this);
        }) {
            @Override void onTap() { setPadShown(!padShown); refreshBubble(); }
            @Override void onLongPress() { setEditMode(!editMode); }
            @Override boolean canDrag() { return true; }
        });
        wm.addView(bubble, bubbleLp);
        showKbButton();
    }

    /** "가A" 버튼: 탭 = 전체 키보드 열기/닫기, 끌기 = 이동 */
    private void showKbButton() {
        if (!canDraw() || kbBtn != null) return;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int size = dp(48);
        int x = cfg.kbBtnX >= 0 ? cfg.kbBtnX : (cfg.bubbleX >= 0 ? cfg.bubbleX : dm.widthPixels - size - dp(16));
        int y = cfg.kbBtnY >= 0 ? cfg.kbBtnY : (cfg.bubbleY >= 0 ? cfg.bubbleY : dp(80)) + size + dp(10);
        kbBtn = new TextView(this);
        kbBtn.setText("가A");
        kbBtn.setTextSize(14);
        kbBtn.setTextColor(0xFFFFFFFF);
        kbBtn.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0xDD202226);
        bg.setStroke(dp(2), 0xAAFFFFFF);
        kbBtn.setBackground(bg);
        kbBtnLp = lp(size, size, x, y);
        kbBtn.setOnTouchListener(new DragTouch(kbBtnLp, () -> {
            cfg.kbBtnX = kbBtnLp.x;
            cfg.kbBtnY = kbBtnLp.y;
            cfg.save(this);
        }) {
            @Override void onTap() { toggleFullKeyboard(); }
            @Override boolean canDrag() { return true; }
        });
        wm.addView(kbBtn, kbBtnLp);
    }

    private void refreshBubble() {
        if (bubble == null) return;
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(padShown ? 0xDD2F5FB8 : 0xDD202226);
        bg.setStroke(dp(2), editMode ? C_EDIT_RING : 0xAAFFFFFF);
        bubble.setBackground(bg);
        bubble.setTextColor(0xFFFFFFFF);
    }

    private void showPad() {
        if (!canDraw()) {
            toast("‘다른 앱 위에 표시’ 권한이 필요해요");
            return;
        }
        padShown = true;
        DisplayMetrics dm = getResources().getDisplayMetrics();

        // 방향 패드
        if (cfg.dpadOn) {
            int size = dp(cfg.dpadSize);
            int x = cfg.dpadX >= 0 ? cfg.dpadX : dp(24);
            int y = cfg.dpadY >= 0 ? cfg.dpadY : dm.heightPixels - size - dp(32);
            dpad = new DpadView(this);
            dpad.editMode = editMode;
            dpadLp = lp(size, size, x, y);
            dpad.setOnTouchListener(dpadTouch());
            wm.addView(dpad, dpadLp);
        }

        // 키 버튼
        for (int i = 0; i < cfg.buttons.size(); i++) {
            KeyConfig.Btn b = cfg.buttons.get(i);
            int size = dp(b.size);
            int x = b.x >= 0 ? b.x : dm.widthPixels - size - dp(16) - (i / 4) * (size + dp(8));
            int y = b.y >= 0 ? b.y : dm.heightPixels / 2 - dp(40) + (i % 4) * (size + dp(8));
            TextView v = new TextView(this);
            v.setText(b.label);
            v.setTextColor(0xFFFFFFFF);
            v.setTextSize(b.label.length() > 3 ? 12 : 16);
            v.setGravity(Gravity.CENTER);
            WindowManager.LayoutParams p = lp(size, size, x, y);
            v.setOnTouchListener(buttonTouch(b, v, p));
            btnViews.add(v);
            btnLps.add(p);
            wm.addView(v, p);
        }
        refreshButtons();
        refreshBubble();
    }

    private void hidePad() {
        releaseAll();
        padShown = false;
        if (dpad != null) { safeRemove(dpad); dpad = null; }
        for (View v : btnViews) safeRemove(v);
        btnViews.clear();
        btnLps.clear();
        refreshBubble();
    }

    private void removeAllOverlays() {
        boolean wasShown = padShown;
        hidePad();
        padShown = wasShown;
        if (bubble != null) { safeRemove(bubble); bubble = null; }
        if (kbBtn != null) { safeRemove(kbBtn); kbBtn = null; }
        hideFullKeyboard();
        closeMenu();
    }

    private void safeRemove(View v) {
        try { wm.removeView(v); } catch (Exception ignored) {}
    }

    /** 버튼 색: 모드별 바탕 + 켜져 있으면 초록 테두리 / 편집 중이면 노란 테두리 */
    private void refreshButtons() {
        for (int i = 0; i < btnViews.size() && i < cfg.buttons.size(); i++) {
            KeyConfig.Btn b = cfg.buttons.get(i);
            boolean active = holdOn.contains(b) || tapOn.contains(b)
                    || (b.mode == KeyConfig.NORMAL && refs.containsKey(b.code) && btnViews.get(i).isPressed());
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(14));
            bg.setColor(b.mode == KeyConfig.TAP ? C_TAP : b.mode == KeyConfig.HOLD ? C_HOLD : C_NORMAL);
            int ring = editMode ? C_EDIT_RING : active ? C_ACTIVE_RING : 0x66FFFFFF;
            bg.setStroke(dp(active || editMode ? 3 : 1), ring);
            btnViews.get(i).setBackground(bg);
        }
    }

    // =====================================================================
    // 터치 처리
    // =====================================================================

    /**
     * 키 버튼 터치
     *  - 일반: 누르는 동안 키 누름
     *  - 연타/고정: 짧게 탭하면 켜기/끄기 (손을 뗄 때)
     *  - 길게 누르기(설정 시간): 설정 메뉴 (일반/연타/고정/삭제)
     *  - 편집 모드: 끌기 = 이동, 탭 = 설정 메뉴
     */
    private View.OnTouchListener buttonTouch(KeyConfig.Btn b, TextView v, WindowManager.LayoutParams p) {
        return new DragTouch(p, () -> {
            b.x = p.x;
            b.y = p.y;
            cfg.save(this);
        }) {
            private boolean menuOpened;
            private final Runnable longPress = () -> {
                menuOpened = true;
                if (b.mode == KeyConfig.NORMAL && v.isPressed()) {   // 메뉴 열기 전에 키부터 뗌
                    v.setPressed(false);
                    release(b.code);
                }
                showButtonMenu(b, p);
            };

            @Override boolean canDrag() { return editMode; }
            @Override void onTap() { if (editMode) showButtonMenu(b, p); }

            @Override
            boolean onRawTouch(MotionEvent e) {
                if (editMode) return false;   // 편집 중엔 끌기/탭(메뉴)
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) {
                    menuOpened = false;
                    if (b.mode != KeyConfig.NORMAL || cfg.normalLongPress) {
                        h.postDelayed(longPress, cfg.longPressMs);
                    }
                    if (b.mode == KeyConfig.NORMAL) {
                        v.setPressed(true);
                        press(b.code);
                        refreshButtons();
                    }
                } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    h.removeCallbacks(longPress);
                    if (menuOpened) return true;
                    if (b.mode == KeyConfig.NORMAL) {
                        if (v.isPressed()) { v.setPressed(false); release(b.code); refreshButtons(); }
                    } else if (a == MotionEvent.ACTION_UP) {
                        if (b.mode == KeyConfig.TAP) toggleTap(b); else toggleHold(b);
                    }
                }
                return true;
            }
        };
    }

    // =====================================================================
    // 버튼 설정 메뉴 (오버레이 위에서 바로)
    // =====================================================================

    private void showButtonMenu(KeyConfig.Btn b, WindowManager.LayoutParams anchor) {
        closeMenu();
        android.widget.LinearLayout box = new android.widget.LinearLayout(this);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setPadding(dp(6), dp(6), dp(6), dp(6));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF0202226);
        bg.setCornerRadius(dp(12));
        bg.setStroke(dp(1), 0x66FFFFFF);
        box.setBackground(bg);

        TextView title = menuItem("‘" + b.label + "’ 버튼", 0xFF8A8D93, null);
        box.addView(title);
        String[] names = {"일반 (누르는 동안)", "연타 (토글)", "고정 (토글)"};
        int[] colors = {0xFFFFFFFF, 0xFF7FB0FF, 0xFFFFC069};
        for (int m = 0; m < 3; m++) {
            final int mode = m;
            String mark = b.mode == m ? "● " : "○ ";
            box.addView(menuItem(mark + names[m], colors[m], () -> setButtonMode(b, mode)));
        }
        box.addView(menuItem("✎ 편집 모드 (위치 옮기기)", 0xFFF5C542, () -> { closeMenu(); setEditMode(!editMode); }));
        box.addView(menuItem("🗑 이 버튼 삭제", 0xFFEF6B6B, () -> deleteButton(b)));
        box.addView(menuItem("닫기", 0xFF8A8D93, this::closeMenu));

        int w = dp(220);
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int x = Math.max(0, Math.min(anchor.x - w - dp(8), dm.widthPixels - w));
        if (anchor.x - w - dp(8) < 0) x = Math.min(anchor.x + anchor.width + dp(8), dm.widthPixels - w);
        int y = Math.max(dp(8), Math.min(anchor.y, dm.heightPixels - dp(330)));
        WindowManager.LayoutParams mlp = lp(w, WindowManager.LayoutParams.WRAP_CONTENT, x, y);
        menuView = box;
        wm.addView(box, mlp);
    }

    private TextView menuItem(String text, int color, Runnable onClick) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(color);
        t.setTextSize(15);
        t.setPadding(dp(12), dp(10), dp(12), dp(10));
        if (onClick != null) t.setOnClickListener(v -> onClick.run());
        return t;
    }

    private void closeMenu() {
        if (menuView != null) { safeRemove(menuView); menuView = null; }
    }

    private void setButtonMode(KeyConfig.Btn b, int mode) {
        closeMenu();
        // 지금 켜져 있던 상태는 끄고 바꿈
        if (holdOn.remove(b)) release(b.code);
        tapOn.remove(b);
        b.mode = mode;
        cfg.save(this);
        refreshButtons();
        toast("‘" + b.label + "’ → " + KeyConfig.MODE_NAMES[mode]);
    }

    private void deleteButton(KeyConfig.Btn b) {
        closeMenu();
        int i = cfg.buttons.indexOf(b);
        if (i < 0) return;
        if (holdOn.remove(b)) release(b.code);
        tapOn.remove(b);
        cfg.buttons.remove(i);
        safeRemove(btnViews.remove(i));
        btnLps.remove(i);
        cfg.save(this);
        refreshButtons();
        toast("‘" + b.label + "’ 삭제");
    }

    // =====================================================================
    // 전체 키보드
    // =====================================================================

    void toggleFullKeyboard() {
        if (fullKbView != null) hideFullKeyboard(); else showFullKeyboard();
    }

    private void showFullKeyboard() {
        if (!canDraw() || fullKbView != null) return;
        fullKb = new FullKeyboard(this, kbHost);
        fullKbView = fullKb.view();
        WindowManager.LayoutParams klp = lp(WindowManager.LayoutParams.MATCH_PARENT, dp(cfg.kbHeight), 0, 0);
        klp.gravity = Gravity.BOTTOM | Gravity.START;
        klp.alpha = 0.95f;
        wm.addView(fullKbView, klp);
    }

    private void hideFullKeyboard() {
        if (fullKbView == null) return;
        fullKb.onClose();
        safeRemove(fullKbView);
        fullKbView = null;
        fullKb = null;
    }

    private final FullKeyboard.Host kbHost = new FullKeyboard.Host() {
        @Override public void sendKey(int code, int action, int meta, long downTime) {
            sendKeyMeta(code, action, 0, meta, downTime);
        }
        @Override public void commitText(String text) {
            InputConnection ic = getCurrentInputConnection();
            if (ic != null) ic.commitText(text, 1); else warnNoInput();
        }
        @Override public void setComposing(String text) {
            InputConnection ic = getCurrentInputConnection();
            if (ic != null) ic.setComposingText(text, 1); else warnNoInput();
        }
        @Override public void finishComposing() {
            InputConnection ic = getCurrentInputConnection();
            if (ic != null) ic.finishComposingText();
        }
        @Override public void closeKeyboard() { hideFullKeyboard(); }
        @Override public void switchToOtherKeyboard() { switchToOtherIme(); }
        @Override public void showKeyboardPicker() { showImePicker(); }
        @Override public int dp(int v) { return KeyImeService.this.dp(v); }
    };

    /** 🌐: 이전에 쓰던 키보드(삼성 키보드 등)로 전환. 돌아올 땐 키보드 선택 창에서 ‘키 오버레이’ */
    private void switchToOtherIme() {
        hideFullKeyboard();
        boolean ok = false;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            try { ok = switchToPreviousInputMethod(); } catch (Exception ignored) {}
        }
        if (!ok) showImePicker();
        else toast("기본 키보드로 전환 · 돌아오려면 키보드 선택에서 ‘키 오버레이’");
    }

    private void showImePicker() {
        hideFullKeyboard();
        android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showInputMethodPicker();
    }

    private View.OnTouchListener dpadTouch() {
        return new DragTouch(dpadLp, () -> {
            cfg.dpadX = dpadLp.x;
            cfg.dpadY = dpadLp.y;
            cfg.save(this);
        }) {
            @Override boolean canDrag() { return editMode; }

            @Override
            boolean onRawTouch(MotionEvent e) {
                if (editMode) return false;
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                    dpad.clearKnob();
                    setDpadKeys(new HashSet<>());
                } else {
                    int dir = dpad.directionAt(e.getX(), e.getY());
                    dpad.setKnob(e.getX(), e.getY(), dir);
                    Set<Integer> keys = new HashSet<>();
                    if ((dir & DpadView.UP) != 0) keys.add(cfg.upKey());
                    if ((dir & DpadView.DOWN) != 0) keys.add(cfg.downKey());
                    if ((dir & DpadView.LEFT) != 0) keys.add(cfg.leftKey());
                    if ((dir & DpadView.RIGHT) != 0) keys.add(cfg.rightKey());
                    setDpadKeys(keys);
                }
                return true;
            }
        };
    }

    /** 방향이 바뀐 만큼만 키를 누르고/뗌 */
    private void setDpadKeys(Set<Integer> now) {
        for (int k : dpadKeys) if (!now.contains(k)) release(k);
        for (int k : now) if (!dpadKeys.contains(k)) press(k);
        dpadKeys = now;
    }

    /**
     * 공통 터치: 편집 모드에서 끌기, 그 외에는 onRawTouch 로 넘김.
     * 거품(⌨) 버튼은 탭/길게 누르기도 구분.
     */
    private abstract class DragTouch implements View.OnTouchListener {
        private final WindowManager.LayoutParams p;
        private final Runnable onMoved;
        private float rx, ry;
        private int sx, sy;
        private long downAt;
        private boolean dragged;

        DragTouch(WindowManager.LayoutParams p, Runnable onMoved) {
            this.p = p;
            this.onMoved = onMoved;
        }

        abstract boolean canDrag();
        boolean onRawTouch(MotionEvent e) { return false; }
        void onTap() {}
        void onLongPress() {}

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            if (onRawTouch(e)) return true;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    rx = e.getRawX(); ry = e.getRawY();
                    sx = p.x; sy = p.y;
                    downAt = SystemClock.uptimeMillis();
                    dragged = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - rx, dy = e.getRawY() - ry;
                    if (!dragged && Math.hypot(dx, dy) > dp(8)) dragged = true;
                    if (dragged && canDrag()) {
                        p.x = sx + (int) dx;
                        p.y = sy + (int) dy;
                        try { wm.updateViewLayout(v, p); } catch (Exception ignored) {}
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (dragged) {
                        if (canDrag()) onMoved.run();
                    } else if (SystemClock.uptimeMillis() - downAt > 600) {
                        onLongPress();
                    } else {
                        onTap();
                    }
                    return true;
            }
            return true;
        }
    }

    // =====================================================================
    // 키 보내기
    // =====================================================================

    /** 키 누름 (같은 키를 여러 곳에서 눌러도 한 번만 down) */
    private void press(int code) {
        int n = refs.containsKey(code) ? refs.get(code) : 0;
        refs.put(code, n + 1);
        if (n == 0) {
            long now = SystemClock.uptimeMillis();
            downTimes.put(code, now);
            repeatCounts.put(code, 0);
            sendKey(code, KeyEvent.ACTION_DOWN, 0, now);
        }
    }

    /** 키 뗌 (마지막으로 누르고 있던 곳이 뗄 때만 up) */
    private void release(int code) {
        Integer n = refs.get(code);
        if (n == null) return;
        if (n <= 1) {
            refs.remove(code);
            Long dt = downTimes.remove(code);
            repeatCounts.remove(code);
            sendKey(code, KeyEvent.ACTION_UP, 0, dt != null ? dt : SystemClock.uptimeMillis());
        } else {
            refs.put(code, n - 1);
        }
    }

    private void toggleHold(KeyConfig.Btn b) {
        if (holdOn.remove(b)) release(b.code);
        else { holdOn.add(b); press(b.code); }
        refreshButtons();
    }

    private void toggleTap(KeyConfig.Btn b) {
        if (!tapOn.remove(b)) tapOn.add(b);
        if (!tapOn.isEmpty() && !tapRunning) {
            tapRunning = true;
            h.post(tapDown);
        }
        refreshButtons();
    }

    /** 고정/일반으로 눌려 있는 키에 반복 신호(repeat) 보내기 — 실제 키보드를 꾹 누를 때와 같음 */
    private final Runnable repeatTick = new Runnable() {
        @Override
        public void run() {
            if (cfg != null && cfg.repeat) {
                for (int code : new ArrayList<>(refs.keySet())) {
                    int rc = repeatCounts.containsKey(code) ? repeatCounts.get(code) + 1 : 1;
                    repeatCounts.put(code, rc);
                    Long dt = downTimes.get(code);
                    sendKey(code, KeyEvent.ACTION_DOWN, rc, dt != null ? dt : SystemClock.uptimeMillis());
                }
            }
            h.postDelayed(this, cfg != null ? Math.max(20, cfg.repeatMs) : 50);
        }
    };

    /** 연타: 켜진 키들을 동시에 down → pressMs → up → gapMs → 반복 */
    private final Runnable tapDown = new Runnable() {
        @Override
        public void run() {
            if (tapOn.isEmpty()) { tapRunning = false; return; }
            tapDownTime = SystemClock.uptimeMillis();
            tapSent.clear();
            for (KeyConfig.Btn b : tapOn) {
                if (refs.containsKey(b.code) || tapSent.contains(b.code)) continue; // 다른 곳에서 누르고 있으면 건너뜀
                sendKey(b.code, KeyEvent.ACTION_DOWN, 0, tapDownTime);
                tapSent.add(b.code);
            }
            h.postDelayed(tapUp, cfg.pressMs);
        }
    };

    private final Runnable tapUp = new Runnable() {
        @Override
        public void run() {
            for (int code : tapSent) sendKey(code, KeyEvent.ACTION_UP, 0, tapDownTime);
            tapSent.clear();
            h.postDelayed(tapDown, cfg.gapMs);
        }
    };

    /** 전부 떼기 (숨기기, 편집 모드, 설정 변경 시) */
    void releaseAll() {
        h.removeCallbacks(tapDown);
        h.removeCallbacks(tapUp);
        for (int code : tapSent) sendKey(code, KeyEvent.ACTION_UP, 0, tapDownTime);
        tapSent.clear();
        tapOn.clear();
        tapRunning = false;

        for (Map.Entry<Integer, Long> e : new HashMap<>(downTimes).entrySet()) {
            sendKey(e.getKey(), KeyEvent.ACTION_UP, 0, e.getValue());
        }
        refs.clear();
        downTimes.clear();
        repeatCounts.clear();
        holdOn.clear();
        dpadKeys = new HashSet<>();
        if (dpad != null) dpad.clearKnob();
        for (View v : btnViews) v.setPressed(false);
        refreshButtons();
    }

    private void sendKey(int code, int action, int repeat, long downTime) {
        sendKeyMeta(code, action, repeat, 0, downTime);
    }

    private void warnNoInput() {
        long now = SystemClock.uptimeMillis();
        if (now - lastWarn > 3000) {
            lastWarn = now;
            toast("입력 대상이 없어요. 게임 화면(채팅창)을 한 번 터치하거나, 키보드가 ‘키 오버레이’인지 확인하세요");
        }
    }

    private void sendKeyMeta(int code, int action, int repeat, int meta, long downTime) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) {
            warnNoInput();
            return;
        }
        ic.sendKeyEvent(new KeyEvent(downTime, SystemClock.uptimeMillis(), action, code, repeat, meta,
                KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                KeyEvent.FLAG_SOFT_KEYBOARD | KeyEvent.FLAG_KEEP_TOUCH_MODE));
    }

    // =====================================================================

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
