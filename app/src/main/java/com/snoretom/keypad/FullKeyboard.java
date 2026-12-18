package com.snoretom.keypad;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * 게임 위에 띄우는 전체 키보드 (F1~F12, 숫자, 영문/한글, 방향키).
 *  - 영문·기능키: 키 이벤트로 보냄 (누르는 동안 down, 떼면 up → 꾹 누르기도 가능)
 *  - 한글: 두벌식 조합 후 글자로 보냄 (채팅용)
 *  - 🌐: 탭 = 이전 키보드(삼성 키보드 등)로 전환, 길게 = 키보드 선택 창
 */
class FullKeyboard {

    /** 서비스가 제공하는 기능 */
    interface Host {
        void sendKey(int code, int action, int meta, long downTime);
        void commitText(String text);
        void setComposing(String text);
        void finishComposing();
        void closeKeyboard();
        void switchToOtherKeyboard();
        void showKeyboardPicker();
        int dp(int v);
    }

    private static final int T_KEY = 0;     // 일반 키 (문자/기호/기능)
    private static final int T_SHIFT = 1;
    private static final int T_HANENG = 2;
    private static final int T_CTRL = 3;
    private static final int T_ALT = 4;
    private static final int T_CLOSE = 5;
    private static final int T_GLOBE = 6;

    private static final int C_KEY = 0xE6383A40;
    private static final int C_FUNC = 0xE62A2C31;
    private static final int C_ON = 0xE62F5FB8;

    private static class K {
        final String label, shiftLabel;
        final int code, type;
        final float weight;
        final char letter; // 영문자 키면 'a'~'z', 아니면 0
        TextView view;
        long downTime;

        K(String label, String shiftLabel, int code, int type, float weight, char letter) {
            this.label = label;
            this.shiftLabel = shiftLabel;
            this.code = code;
            this.type = type;
            this.weight = weight;
            this.letter = letter;
        }
    }

    private final Host host;
    private final Context ctx;
    private final LinearLayout root;
    private final List<K> keys = new ArrayList<>();
    private final HangulComposer hangul = new HangulComposer();

    private boolean korean;
    private boolean shift, ctrl, alt;   // 한 번 누르면 다음 키 하나에만 적용

    FullKeyboard(Context ctx, Host host) {
        this.ctx = ctx;
        this.host = host;
        root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(host.dp(3), host.dp(3), host.dp(3), host.dp(3));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xEE16171A);
        bg.setCornerRadius(host.dp(10));
        root.setBackground(bg);
        build();
        refreshLabels();
    }

    View view() {
        return root;
    }

    /** 키보드를 닫을 때: 조합 중인 글자 확정 + 눌린 키 떼기 */
    void onClose() {
        if (!hangul.isEmpty()) {
            host.finishComposing();
            hangul.reset();
        }
        for (K k : keys) {
            if (k.downTime != 0) {
                host.sendKey(k.code, KeyEvent.ACTION_UP, 0, k.downTime);
                k.downTime = 0;
            }
        }
    }

    // =====================================================================

    private void build() {
        row(fk("Esc", KeyEvent.KEYCODE_ESCAPE), fk("F1", KeyEvent.KEYCODE_F1), fk("F2", KeyEvent.KEYCODE_F2),
                fk("F3", KeyEvent.KEYCODE_F3), fk("F4", KeyEvent.KEYCODE_F4), fk("F5", KeyEvent.KEYCODE_F5),
                fk("F6", KeyEvent.KEYCODE_F6), fk("F7", KeyEvent.KEYCODE_F7), fk("F8", KeyEvent.KEYCODE_F8),
                fk("F9", KeyEvent.KEYCODE_F9), fk("F10", KeyEvent.KEYCODE_F10), fk("F11", KeyEvent.KEYCODE_F11),
                fk("F12", KeyEvent.KEYCODE_F12), special("✕", T_CLOSE, 1.2f));

        row(sym("`", "~", KeyEvent.KEYCODE_GRAVE), sym("1", "!", KeyEvent.KEYCODE_1), sym("2", "@", KeyEvent.KEYCODE_2),
                sym("3", "#", KeyEvent.KEYCODE_3), sym("4", "$", KeyEvent.KEYCODE_4), sym("5", "%", KeyEvent.KEYCODE_5),
                sym("6", "^", KeyEvent.KEYCODE_6), sym("7", "&", KeyEvent.KEYCODE_7), sym("8", "*", KeyEvent.KEYCODE_8),
                sym("9", "(", KeyEvent.KEYCODE_9), sym("0", ")", KeyEvent.KEYCODE_0), sym("-", "_", KeyEvent.KEYCODE_MINUS),
                sym("=", "+", KeyEvent.KEYCODE_EQUALS), wide("⌫", KeyEvent.KEYCODE_DEL, 1.6f));

        row(wide("Tab", KeyEvent.KEYCODE_TAB, 1.4f), letters("qwertyuiop"),
                sym("[", "{", KeyEvent.KEYCODE_LEFT_BRACKET), sym("]", "}", KeyEvent.KEYCODE_RIGHT_BRACKET),
                sym("\\", "|", KeyEvent.KEYCODE_BACKSLASH));

        row(special("한/영", T_HANENG, 1.7f), letters("asdfghjkl"),
                sym(";", ":", KeyEvent.KEYCODE_SEMICOLON), sym("'", "\"", KeyEvent.KEYCODE_APOSTROPHE),
                wide("Enter", KeyEvent.KEYCODE_ENTER, 1.8f));

        row(special("Shift", T_SHIFT, 2.1f), letters("zxcvbnm"),
                sym(",", "<", KeyEvent.KEYCODE_COMMA), sym(".", ">", KeyEvent.KEYCODE_PERIOD),
                sym("/", "?", KeyEvent.KEYCODE_SLASH), wide("↑", KeyEvent.KEYCODE_DPAD_UP, 1.2f));

        row(special("🌐", T_GLOBE, 1.2f), special("Ctrl", T_CTRL, 1.2f), special("Alt", T_ALT, 1.2f),
                wide("Space", KeyEvent.KEYCODE_SPACE, 5.5f), wide("←", KeyEvent.KEYCODE_DPAD_LEFT, 1.2f),
                wide("↓", KeyEvent.KEYCODE_DPAD_DOWN, 1.2f), wide("→", KeyEvent.KEYCODE_DPAD_RIGHT, 1.2f));
    }

    private K fk(String label, int code) { return new K(label, label, code, T_KEY, 1f, (char) 0); }
    private K wide(String label, int code, float w) { return new K(label, label, code, T_KEY, w, (char) 0); }
    private K sym(String l, String s, int code) { return new K(l, s, code, T_KEY, 1f, (char) 0); }
    private K special(String label, int type, float w) { return new K(label, label, 0, type, w, (char) 0); }

    private K[] letters(String s) {
        K[] out = new K[s.length()];
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            out[i] = new K(String.valueOf(c), String.valueOf(Character.toUpperCase(c)),
                    KeyEvent.KEYCODE_A + (c - 'a'), T_KEY, 1f, c);
        }
        return out;
    }

    private void row(Object... items) {
        LinearLayout r = new LinearLayout(ctx);
        r.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        root.addView(r, rp);
        for (Object o : items) {
            if (o instanceof K[]) {
                for (K k : (K[]) o) addKey(r, k);
            } else {
                addKey(r, (K) o);
            }
        }
    }

    private void addKey(LinearLayout r, K k) {
        TextView t = new TextView(ctx);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(13);
        t.setSingleLine();
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, k.weight);
        int m = host.dp(2);
        p.setMargins(m, m, m, m);
        r.addView(t, p);
        k.view = t;
        keys.add(k);
        t.setOnTouchListener((v, e) -> onTouch(k, e));
    }

    private void refreshLabels() {
        for (K k : keys) {
            String text;
            if (k.letter != 0 && korean) {
                text = String.valueOf(HangulComposer.jamoFor(k.letter, shift));
            } else if (k.type == T_HANENG) {
                text = korean ? "한" : "영";
            } else {
                text = shift ? k.shiftLabel : k.label;
            }
            k.view.setText(text);
            boolean on = (k.type == T_SHIFT && shift) || (k.type == T_CTRL && ctrl) || (k.type == T_ALT && alt)
                    || (k.type == T_HANENG && korean) || k.downTime != 0;
            boolean func = k.type != T_KEY || (k.letter == 0 && k.label.length() > 1);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(host.dp(6));
            bg.setColor(on ? C_ON : func ? C_FUNC : C_KEY);
            k.view.setBackground(bg);
        }
    }

    // =====================================================================

    private long globeDown;

    private boolean onTouch(K k, MotionEvent e) {
        int a = e.getActionMasked();
        boolean down = a == MotionEvent.ACTION_DOWN;
        boolean up = a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL;
        if (!down && !up) return true;

        switch (k.type) {
            case T_SHIFT:
                if (down) { shift = !shift; refreshLabels(); }
                return true;
            case T_CTRL:
                if (down) { ctrl = !ctrl; refreshLabels(); }
                return true;
            case T_ALT:
                if (down) { alt = !alt; refreshLabels(); }
                return true;
            case T_HANENG:
                if (down) {
                    finishHangul();
                    korean = !korean;
                    refreshLabels();
                }
                return true;
            case T_CLOSE:
                if (up && a == MotionEvent.ACTION_UP) host.closeKeyboard();
                return true;
            case T_GLOBE:
                if (down) globeDown = SystemClock.uptimeMillis();
                else if (a == MotionEvent.ACTION_UP) {
                    if (SystemClock.uptimeMillis() - globeDown > 600) host.showKeyboardPicker();
                    else host.switchToOtherKeyboard();
                }
                return true;
        }

        // ---- 한글 모드의 글자 키: 조합 ----
        if (k.letter != 0 && korean && !ctrl && !alt) {
            if (down) {
                HangulComposer.Result r = hangul.input(HangulComposer.jamoFor(k.letter, shift));
                if (!r.commit.isEmpty()) host.commitText(r.commit);
                host.setComposing(r.composing);
                if (shift) { shift = false; refreshLabels(); }
            }
            return true;
        }

        // ---- 백스페이스: 조합 중이면 조합부터 지움 ----
        if (k.code == KeyEvent.KEYCODE_DEL && !hangul.isEmpty()) {
            if (down) {
                HangulComposer.Result r = hangul.backspace();
                if (r != null) {
                    host.setComposing(r.composing);
                    if (r.composing.isEmpty()) { host.finishComposing(); hangul.reset(); }
                }
            }
            return true;
        }

        // ---- 그 외: 키 이벤트 (누르는 동안 down) ----
        if (down) {
            finishHangul();
            k.downTime = SystemClock.uptimeMillis();
            host.sendKey(k.code, KeyEvent.ACTION_DOWN, meta(), k.downTime);
            refreshLabels();
        } else if (k.downTime != 0) {
            host.sendKey(k.code, KeyEvent.ACTION_UP, meta(), k.downTime);
            k.downTime = 0;
            // 한 번용 Shift/Ctrl/Alt 해제
            shift = false;
            ctrl = false;
            alt = false;
            refreshLabels();
        }
        return true;
    }

    private int meta() {
        int m = 0;
        if (shift) m |= KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON;
        if (ctrl) m |= KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON;
        if (alt) m |= KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON;
        return m;
    }

    private void finishHangul() {
        if (!hangul.isEmpty()) {
            host.finishComposing();
            hangul.reset();
        }
    }
}
