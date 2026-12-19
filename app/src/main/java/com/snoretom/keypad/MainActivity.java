package com.snoretom.keypad;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

/** 설정 화면 (XML 없이 코드로 구성). 바꿀 때마다 저장하고 입력기 오버레이를 다시 그린다. */
public class MainActivity extends Activity {

    private LinearLayout root;
    private TextView overlayStatus, imeStatus, serviceStatus;
    private Button padBtn, editBtn, dpadBtn, wasdBtn, repeatBtn, normalLongBtn;
    private EditText dpadSizeEdit, pressEdit, gapEdit, repeatEdit, longPressEdit, kbHeightEdit;
    private LinearLayout buttonList;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView scroll = new ScrollView(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(40));
        scroll.addView(root);
        setContentView(scroll);

        title("키 오버레이");
        note("게임 위에 띄운 버튼으로 키보드 키를 보냅니다. 게임이 키보드 입력을 지원해야 동작해요.");

        // ---- 1. 준비 ----
        section("1. 처음 한 번 준비");
        overlayStatus = note("");
        button("① 다른 앱 위에 표시 허용", () -> startActivity(new Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))));
        imeStatus = note("");
        button("② 키보드 목록에서 ‘키 오버레이’ 켜기", () ->
                startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        button("③ 지금 키보드를 ‘키 오버레이’로 바꾸기", () -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            imm.showInputMethodPicker();
        });
        serviceStatus = note("");
        note("게임 중 채팅은 ‘가A’ 전체 키보드로 칠 수 있어요(한/영). 이 설정 화면에서 숫자를 입력할 때는 "
                + "③에서 평소 쓰는 키보드로 잠깐 바꿨다가 다시 돌아오면 돼요.");

        // ---- 2. 오버레이 ----
        section("2. 오버레이");
        padBtn = button("", () -> {
            KeyImeService s = KeyImeService.instance;
            if (s == null) { toast("③에서 키보드를 ‘키 오버레이’로 바꿔 주세요"); return; }
            s.setPadShown(!s.isPadShown());
            refresh();
        });
        editBtn = button("", () -> {
            KeyImeService s = KeyImeService.instance;
            if (s == null) { toast("③에서 키보드를 ‘키 오버레이’로 바꿔 주세요"); return; }
            if (!s.isPadShown()) s.setPadShown(true);
            s.setEditMode(!s.isEditMode());
            refresh();
        });
        note("게임 화면의 ⌨ 동그라미: 탭 = 패드 보이기/숨기기 · 길게 = 편집 모드(버튼 끌어서 이동) 켜기/끄기 · 끌기 = ⌨ 이동\n"
                + "‘가A’ 동그라미: 탭 = 전체 키보드 열기/닫기 (F1~F12, 한/영 채팅, 🌐 = 갤럭시 기본 키보드로 전환 · 길게 = 키보드 선택)");
        LinearLayout kbRow = row();
        kbRow.addView(label("전체 키보드 높이"));
        kbHeightEdit = number(0);
        kbRow.addView(kbHeightEdit);
        kbRow.addView(label("dp"));
        Button kbSave = new Button(this);
        kbSave.setText("적용");
        kbSave.setOnClickListener(v -> edit(c -> c.kbHeight = clamp(parse(kbHeightEdit, 240), 140, 500)));
        kbRow.addView(kbSave);
        root.addView(kbRow);

        // ---- 3. 방향 패드 ----
        section("3. 원형 방향 패드");
        dpadBtn = button("", () -> edit(c -> c.dpadOn = !c.dpadOn));
        wasdBtn = button("", () -> edit(c -> c.wasd = !c.wasd));
        LinearLayout sizeRow = row();
        sizeRow.addView(label("크기"));
        dpadSizeEdit = number(0);
        sizeRow.addView(dpadSizeEdit);
        sizeRow.addView(label("dp"));
        Button sizeSave = new Button(this);
        sizeSave.setText("적용");
        sizeSave.setOnClickListener(v -> edit(c -> c.dpadSize = clamp(parse(dpadSizeEdit, 170), 80, 400)));
        sizeRow.addView(sizeSave);
        root.addView(sizeRow);

        // ---- 4. 키 버튼 ----
        section("4. 키 버튼");
        note("일반 = 누르는 동안만 · 연타 = 탭하면 연타 시작, 다시 탭하면 정지 · 꾹 누르기 고정 = 탭하면 손을 떼도 계속 꾹 누른 상태, 다시 탭하면 뗌\n"
                + "색: 회색 일반 · 파랑 연타 · 주황 꾹 누르기 고정 · 초록 테두리 = 켜져 있음");
        note("게임 중에 버튼을 꾹 누르면(아래 시간) 메뉴가 떠서 일반/연타/고정 바꾸기, 위치 옮기기, 삭제를 할 수 있어요.");
        LinearLayout lpRow = row();
        lpRow.addView(label("길게 누르기"));
        longPressEdit = number(0);
        lpRow.addView(longPressEdit);
        lpRow.addView(label("ms"));
        Button lpSave = new Button(this);
        lpSave.setText("적용");
        lpSave.setOnClickListener(v -> edit(c -> c.longPressMs = clamp(parse(longPressEdit, 1200), 300, 5000)));
        lpRow.addView(lpSave);
        root.addView(lpRow);
        normalLongBtn = button("", () -> edit(c -> c.normalLongPress = !c.normalLongPress));
        note("일반 버튼을 게임에서 오래 누르고 있을 일이 많으면 위 옵션을 끄세요. 꺼도 ⌨ 길게(편집 모드)에서 버튼을 탭하면 메뉴가 떠요.");
        buttonList = new LinearLayout(this);
        buttonList.setOrientation(LinearLayout.VERTICAL);
        root.addView(buttonList);
        button("+ 버튼 추가", () -> showButtonDialog(-1));

        // ---- 5. 시간 ----
        section("5. 시간");
        LinearLayout t1 = row();
        t1.addView(label("연타  누름"));
        pressEdit = number(0);
        t1.addView(pressEdit);
        t1.addView(label("ms  간격"));
        gapEdit = number(0);
        t1.addView(gapEdit);
        t1.addView(label("ms"));
        root.addView(t1);
        repeatBtn = button("", () -> edit(c -> c.repeat = !c.repeat));
        LinearLayout t2 = row();
        t2.addView(label("반복 간격"));
        repeatEdit = number(0);
        t2.addView(repeatEdit);
        t2.addView(label("ms"));
        root.addView(t2);
        button("시간 저장", () -> edit(c -> {
            c.pressMs = parse(pressEdit, 30);
            c.gapMs = parse(gapEdit, 50);
            c.repeatMs = Math.max(20, parse(repeatEdit, 50));
        }));
        note("연타가 씹히면 누름을 50~80ms로 늘려 보세요.\n"
                + "반복 신호: 고정·일반·방향 패드로 누르고 있는 키에 ‘꾹 누르는 중’ 신호를 계속 보냄. "
                + "누르고 있어도 한 번만 반응하는 게임이면 켜고, 이상하게 여러 번 눌리면 끄세요.");
    }

    @Override
    protected void onResume() {
        super.onResume();
        KeyImeService s = KeyImeService.instance;
        if (s != null) s.reload();   // 권한을 막 허용했을 수도 있으니 다시 그림
        refresh();
    }

    // =====================================================================

    private interface Edit { void apply(KeyConfig c); }

    /** 최신 설정을 읽어 고치고 저장 → 오버레이 다시 그림 (오버레이에서 옮긴 위치를 덮어쓰지 않게) */
    private void edit(Edit e) {
        KeyConfig c = KeyConfig.load(this);
        e.apply(c);
        c.save(this);
        KeyImeService s = KeyImeService.instance;
        if (s != null) s.reload();
        refresh();
    }

    private void refresh() {
        KeyConfig c = KeyConfig.load(this);
        boolean canDraw = Settings.canDrawOverlays(this);
        overlayStatus.setText(canDraw ? "● 다른 앱 위에 표시: 허용됨" : "● 다른 앱 위에 표시: 허용 안 됨");
        overlayStatus.setTextColor(canDraw ? 0xFF3DD68C : 0xFFEF6B6B);

        boolean enabled = isImeEnabled();
        imeStatus.setText(enabled ? "● 키보드 목록: 켜짐" : "● 키보드 목록: 꺼짐");
        imeStatus.setTextColor(enabled ? 0xFF3DD68C : 0xFFEF6B6B);

        KeyImeService s = KeyImeService.instance;
        serviceStatus.setText(s != null ? "● 현재 키보드: 키 오버레이 (동작 중)" : "● 현재 키보드: 다른 키보드");
        serviceStatus.setTextColor(s != null ? 0xFF3DD68C : 0xFFEF6B6B);

        padBtn.setText(s != null && s.isPadShown() ? "패드 숨기기" : "패드 보이기");
        editBtn.setText(s != null && s.isEditMode() ? "편집 모드 끄기 (위치 저장됨)" : "편집 모드 켜기 (버튼 위치 옮기기)");
        dpadBtn.setText("방향 패드: " + (c.dpadOn ? "켜짐" : "꺼짐"));
        wasdBtn.setText("방향 패드 키: " + (c.wasd ? "W A S D" : "방향키 ↑ ↓ ← →"));
        dpadSizeEdit.setText(String.valueOf(c.dpadSize));
        pressEdit.setText(String.valueOf(c.pressMs));
        gapEdit.setText(String.valueOf(c.gapMs));
        repeatEdit.setText(String.valueOf(c.repeatMs));
        repeatBtn.setText("반복 신호: " + (c.repeat ? "켜짐" : "꺼짐"));
        longPressEdit.setText(String.valueOf(c.longPressMs));
        kbHeightEdit.setText(String.valueOf(c.kbHeight));
        normalLongBtn.setText("일반 버튼도 길게 누르면 메뉴: " + (c.normalLongPress ? "켜짐" : "꺼짐"));
        renderButtons(c);
    }

    /** 키보드 목록에서 켜져 있는지 (Settings.Secure 값은 최신 안드로이드에서 읽기 금지라 공식 API 사용) */
    private boolean isImeEnabled() {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            for (InputMethodInfo info : imm.getEnabledInputMethodList()) {
                if (getPackageName().equals(info.getPackageName())) return true;
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private void renderButtons(KeyConfig c) {
        buttonList.removeAllViews();
        if (c.buttons.isEmpty()) {
            buttonList.addView(label("아직 버튼이 없어요"));
            return;
        }
        for (int i = 0; i < c.buttons.size(); i++) {
            KeyConfig.Btn b = c.buttons.get(i);
            final int idx = i;
            LinearLayout r = row();
            TextView t = new TextView(this);
            t.setText(b.label + "   [" + Keys.name(b.code) + " · " + KeyConfig.MODE_NAMES[b.mode] + "]");
            t.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            r.addView(t);
            Button ed = new Button(this);
            ed.setText("수정");
            ed.setOnClickListener(v -> showButtonDialog(idx));
            r.addView(ed);
            Button del = new Button(this);
            del.setText("삭제");
            del.setTextColor(0xFFEF6B6B);
            del.setOnClickListener(v -> edit(cfg -> { if (idx < cfg.buttons.size()) cfg.buttons.remove(idx); }));
            r.addView(del);
            buttonList.addView(r);
        }
    }

    /** 버튼 추가(-1) / 수정 다이얼로그: 키, 모드, 표시 글자, 크기 */
    private void showButtonDialog(int index) {
        KeyConfig cur = KeyConfig.load(this);
        KeyConfig.Btn src = index >= 0 && index < cur.buttons.size() ? cur.buttons.get(index) : null;

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);

        box.addView(label("키"));
        Spinner keySpin = new Spinner(this);
        String[] names = new String[Keys.ALL.length];
        int sel = 0;
        for (int i = 0; i < Keys.ALL.length; i++) {
            names[i] = Keys.name(Keys.ALL[i]);
            if (src != null && Keys.ALL[i] == src.code) sel = i;
        }
        keySpin.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names));
        keySpin.setSelection(sel);
        box.addView(keySpin);

        box.addView(label("동작"));
        RadioGroup modes = new RadioGroup(this);
        for (int m = 0; m < KeyConfig.MODE_NAMES.length; m++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(100 + m);
            rb.setText(KeyConfig.MODE_NAMES[m]);
            modes.addView(rb);
        }
        modes.check(100 + (src != null ? src.mode : KeyConfig.NORMAL));
        box.addView(modes);

        box.addView(label("버튼에 표시할 글자 (비우면 키 이름)"));
        EditText labelEdit = new EditText(this);
        labelEdit.setSingleLine();
        if (src != null && !src.label.equals(Keys.name(src.code))) labelEdit.setText(src.label);
        box.addView(labelEdit);

        box.addView(label("크기 (dp)"));
        EditText sizeEdit = number(src != null ? src.size : 64);
        box.addView(sizeEdit);

        CheckBox resetPos = new CheckBox(this);
        resetPos.setText("위치 초기화");
        if (src != null) box.addView(resetPos);

        new AlertDialog.Builder(this)
                .setTitle(src == null ? "버튼 추가" : "버튼 수정")
                .setView(box)
                .setPositiveButton("저장", (d, w) -> edit(c -> {
                    KeyConfig.Btn b;
                    if (index >= 0 && index < c.buttons.size()) {
                        b = c.buttons.get(index);
                    } else {
                        b = new KeyConfig.Btn();
                        c.buttons.add(b);
                    }
                    b.code = Keys.ALL[keySpin.getSelectedItemPosition()];
                    b.mode = modes.getCheckedRadioButtonId() - 100;
                    String l = labelEdit.getText().toString().trim();
                    b.label = l.isEmpty() ? Keys.name(b.code) : l;
                    b.size = clamp(parse(sizeEdit, 64), 32, 200);
                    if (resetPos.isChecked()) { b.x = -1; b.y = -1; }
                }))
                .setNegativeButton("취소", null)
                .show();
    }

    // ---- 화면 구성 도우미 ----

    private void title(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(24);
        t.setTypeface(null, Typeface.BOLD);
        root.addView(t);
    }

    private void section(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(17);
        t.setTypeface(null, Typeface.BOLD);
        t.setPadding(0, dp(24), 0, dp(6));
        root.addView(t);
    }

    private TextView note(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(14);
        t.setTextColor(Color.GRAY);
        t.setPadding(0, dp(4), 0, dp(4));
        root.addView(t);
        return t;
    }

    private TextView label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setPadding(dp(4), dp(6), dp(4), 0);
        return t;
    }

    private Button button(String s, Runnable r) {
        Button b = new Button(this);
        b.setText(s);
        b.setOnClickListener(v -> r.run());
        root.addView(b);
        return b;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    private EditText number(int value) {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setText(String.valueOf(value));
        e.setMinWidth(dp(72));
        e.setGravity(Gravity.CENTER);
        return e;
    }

    private static int parse(EditText e, int def) {
        try {
            return Math.max(1, Integer.parseInt(e.getText().toString().trim()));
        } catch (Exception ex) {
            return def;
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
