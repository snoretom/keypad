package com.snoretom.keypad;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.KeyEvent;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 설정 전체 (SharedPreferences 에 JSON 한 덩어리로 저장). */
final class KeyConfig {

    static final int NORMAL = 0; // 누르는 동안만
    static final int TAP = 1;    // 연타 (토글)
    static final int HOLD = 2;   // 고정 (토글)

    static final String[] MODE_NAMES = {"일반 (누르는 동안)", "연타 (토글)", "꾹 누르기 고정 (토글)"};

    static class Btn {
        int code;
        String label;
        int mode;
        int x = -1, y = -1;   // -1 = 아직 위치 안 정함 → 기본 위치
        int size = 64;        // dp
    }

    final List<Btn> buttons = new ArrayList<>();

    boolean dpadOn = true;
    boolean wasd = false;     // false = 방향키, true = WASD
    int dpadX = -1, dpadY = -1;
    int dpadSize = 170;       // dp

    int bubbleX = -1, bubbleY = -1;
    int kbBtnX = -1, kbBtnY = -1;   // 전체 키보드 여는 버튼 위치
    int kbHeight = 240;             // 전체 키보드 높이 (dp)
    int longPressMs = 1200;         // 버튼 길게 눌러 설정 메뉴 열기까지 (ms)
    boolean normalLongPress = true; // 일반 버튼도 길게 누르면 메뉴 (끄면 일반 버튼은 계속 누르고 있어도 메뉴 안 뜸)

    int pressMs = 30;         // 연타: 누르고 있는 시간
    int gapMs = 50;           // 연타: 다음 입력까지 간격
    boolean repeat = true;    // 고정/일반: 키 반복 신호 보내기 (실제 키보드를 꾹 누를 때처럼)
    int repeatMs = 50;

    // ---- 방향 패드 키 ----
    int upKey()    { return wasd ? KeyEvent.KEYCODE_W : KeyEvent.KEYCODE_DPAD_UP; }
    int downKey()  { return wasd ? KeyEvent.KEYCODE_S : KeyEvent.KEYCODE_DPAD_DOWN; }
    int leftKey()  { return wasd ? KeyEvent.KEYCODE_A : KeyEvent.KEYCODE_DPAD_LEFT; }
    int rightKey() { return wasd ? KeyEvent.KEYCODE_D : KeyEvent.KEYCODE_DPAD_RIGHT; }

    // ---- 저장/불러오기 ----

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("keypad", Context.MODE_PRIVATE);
    }

    static KeyConfig load(Context c) {
        KeyConfig k = new KeyConfig();
        try {
            JSONObject o = new JSONObject(prefs(c).getString("config", "{}"));
            JSONArray arr = o.optJSONArray("buttons");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject b = arr.getJSONObject(i);
                    Btn btn = new Btn();
                    btn.code = b.optInt("code", KeyEvent.KEYCODE_SPACE);
                    btn.label = b.optString("label", Keys.name(btn.code));
                    btn.mode = b.optInt("mode", NORMAL);
                    btn.x = b.optInt("x", -1);
                    btn.y = b.optInt("y", -1);
                    btn.size = b.optInt("size", 64);
                    k.buttons.add(btn);
                }
            }
            k.dpadOn = o.optBoolean("dpadOn", true);
            k.wasd = o.optBoolean("wasd", false);
            k.dpadX = o.optInt("dpadX", -1);
            k.dpadY = o.optInt("dpadY", -1);
            k.dpadSize = o.optInt("dpadSize", 170);
            k.bubbleX = o.optInt("bubbleX", -1);
            k.bubbleY = o.optInt("bubbleY", -1);
            k.kbBtnX = o.optInt("kbBtnX", -1);
            k.kbBtnY = o.optInt("kbBtnY", -1);
            k.kbHeight = o.optInt("kbHeight", 240);
            k.longPressMs = Math.max(300, o.optInt("longPressMs", 1200));
            k.normalLongPress = o.optBoolean("normalLongPress", true);
            k.pressMs = Math.max(1, o.optInt("pressMs", 30));
            k.gapMs = Math.max(1, o.optInt("gapMs", 50));
            k.repeat = o.optBoolean("repeat", true);
            k.repeatMs = Math.max(20, o.optInt("repeatMs", 50));
        } catch (Exception ignored) {
        }
        return k;
    }

    void save(Context c) {
        try {
            JSONObject o = new JSONObject();
            JSONArray arr = new JSONArray();
            for (Btn b : buttons) {
                JSONObject j = new JSONObject();
                j.put("code", b.code);
                j.put("label", b.label);
                j.put("mode", b.mode);
                j.put("x", b.x);
                j.put("y", b.y);
                j.put("size", b.size);
                arr.put(j);
            }
            o.put("buttons", arr);
            o.put("dpadOn", dpadOn);
            o.put("wasd", wasd);
            o.put("dpadX", dpadX);
            o.put("dpadY", dpadY);
            o.put("dpadSize", dpadSize);
            o.put("bubbleX", bubbleX);
            o.put("bubbleY", bubbleY);
            o.put("kbBtnX", kbBtnX);
            o.put("kbBtnY", kbBtnY);
            o.put("kbHeight", kbHeight);
            o.put("longPressMs", longPressMs);
            o.put("normalLongPress", normalLongPress);
            o.put("pressMs", pressMs);
            o.put("gapMs", gapMs);
            o.put("repeat", repeat);
            o.put("repeatMs", repeatMs);
            prefs(c).edit().putString("config", o.toString()).apply();
        } catch (Exception ignored) {
        }
    }
}
