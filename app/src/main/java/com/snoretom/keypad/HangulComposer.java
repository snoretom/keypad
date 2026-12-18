package com.snoretom.keypad;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * 두벌식 한글 조합기.
 * 자모를 하나씩 넣으면 "확정된 글자(commit)"와 "조합 중인 글자(composing)"를 돌려준다.
 *  예) ㅎ → (,ㅎ)  ㅏ → (,하)  ㄴ → (,한)  ㄱ → (,한) 대신 받침 불가 시 (한,ㄱ) …
 */
final class HangulComposer {

    static final String CHO = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ";
    static final String JUNG = "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ";
    static final String JONG = " ㄱㄲㄳㄴㄵㄶㄷㄹㄺㄻㄼㄽㄾㄿㅀㅁㅂㅄㅅㅆㅇㅈㅊㅋㅌㅍㅎ";

    /** 결과: 확정할 글자 + 지금 조합 중인 글자 */
    static final class Result {
        final String commit;
        final String composing;
        Result(String commit, String composing) {
            this.commit = commit;
            this.composing = composing;
        }
    }

    private int cho = -1, jung = -1, jong = 0;
    /** 백스페이스용: 이번 글자를 만드는 동안의 상태 기록 */
    private final Deque<int[]> history = new ArrayDeque<>();

    boolean isEmpty() {
        return cho < 0 && jung < 0;
    }

    void reset() {
        cho = -1;
        jung = -1;
        jong = 0;
        history.clear();
    }

    String current() {
        if (cho >= 0 && jung >= 0) return String.valueOf((char) (0xAC00 + (cho * 21 + jung) * 28 + jong));
        if (cho >= 0) return String.valueOf(CHO.charAt(cho));
        if (jung >= 0) return String.valueOf(JUNG.charAt(jung));
        return "";
    }

    Result input(char jamo) {
        if (CHO.indexOf(jamo) >= 0) return consonant(jamo);
        if (JUNG.indexOf(jamo) >= 0) return vowel(jamo);
        String c = current();
        reset();
        return new Result(c + jamo, "");
    }

    /** 백스페이스: 이번 글자 안에서 한 단계 되돌림. 되돌릴 게 없으면 null */
    Result backspace() {
        if (history.isEmpty()) {
            if (isEmpty()) return null;
            reset();
            return new Result("", "");
        }
        int[] s = history.pop();
        cho = s[0];
        jung = s[1];
        jong = s[2];
        return new Result("", current());
    }

    private void save() {
        history.push(new int[]{cho, jung, jong});
    }

    private Result startNew(int newCho, int newJung) {
        String c = current();
        reset();
        cho = newCho;
        jung = newJung;
        return new Result(c, current());
    }

    private Result consonant(char ch) {
        int ci = CHO.indexOf(ch);
        int ji = JONG.indexOf(ch);
        if (isEmpty()) {
            cho = ci;
            return new Result("", current());
        }
        if (jung < 0 || cho < 0) {            // 자음만 / 모음만 있는 상태 → 새 글자
            return startNew(ci, -1);
        }
        if (jong == 0) {
            if (ji > 0) { save(); jong = ji; return new Result("", current()); }
            return startNew(ci, -1);
        }
        int combined = combineJong(JONG.charAt(jong), ch);
        if (combined > 0) { save(); jong = combined; return new Result("", current()); }
        return startNew(ci, -1);
    }

    private Result vowel(char ch) {
        int vi = JUNG.indexOf(ch);
        if (isEmpty()) {
            jung = vi;
            return new Result("", current());
        }
        if (jung < 0) {                       // 자음만 있음 → 받침 없이 결합
            save();
            jung = vi;
            return new Result("", current());
        }
        if (jong == 0) {
            int cv = combineJung(JUNG.charAt(jung), ch);
            if (cv >= 0) { save(); jung = cv; return new Result("", current()); }
            return startNew(-1, vi);
        }
        // 받침이 있는데 모음이 오면 받침(의 뒷부분)을 다음 글자 초성으로 넘김
        char jc = JONG.charAt(jong);
        String split = splitJong(jc);
        int keepJong;
        char move;
        if (split != null) {
            keepJong = JONG.indexOf(split.charAt(0));
            move = split.charAt(1);
        } else {
            keepJong = 0;
            move = jc;
        }
        jong = keepJong;
        String commit = current();
        reset();
        cho = CHO.indexOf(move);
        jung = vi;
        return new Result(commit, current());
    }

    private static int combineJung(char a, char b) {
        String p = "" + a + b;
        switch (p) {
            case "ㅗㅏ": return JUNG.indexOf('ㅘ');
            case "ㅗㅐ": return JUNG.indexOf('ㅙ');
            case "ㅗㅣ": return JUNG.indexOf('ㅚ');
            case "ㅜㅓ": return JUNG.indexOf('ㅝ');
            case "ㅜㅔ": return JUNG.indexOf('ㅞ');
            case "ㅜㅣ": return JUNG.indexOf('ㅟ');
            case "ㅡㅣ": return JUNG.indexOf('ㅢ');
        }
        return -1;
    }

    private static int combineJong(char a, char b) {
        String p = "" + a + b;
        switch (p) {
            case "ㄱㅅ": return JONG.indexOf('ㄳ');
            case "ㄴㅈ": return JONG.indexOf('ㄵ');
            case "ㄴㅎ": return JONG.indexOf('ㄶ');
            case "ㄹㄱ": return JONG.indexOf('ㄺ');
            case "ㄹㅁ": return JONG.indexOf('ㄻ');
            case "ㄹㅂ": return JONG.indexOf('ㄼ');
            case "ㄹㅅ": return JONG.indexOf('ㄽ');
            case "ㄹㅌ": return JONG.indexOf('ㄾ');
            case "ㄹㅍ": return JONG.indexOf('ㄿ');
            case "ㄹㅎ": return JONG.indexOf('ㅀ');
            case "ㅂㅅ": return JONG.indexOf('ㅄ');
        }
        return -1;
    }

    private static String splitJong(char c) {
        switch (c) {
            case 'ㄳ': return "ㄱㅅ";
            case 'ㄵ': return "ㄴㅈ";
            case 'ㄶ': return "ㄴㅎ";
            case 'ㄺ': return "ㄹㄱ";
            case 'ㄻ': return "ㄹㅁ";
            case 'ㄼ': return "ㄹㅂ";
            case 'ㄽ': return "ㄹㅅ";
            case 'ㄾ': return "ㄹㅌ";
            case 'ㄿ': return "ㄹㅍ";
            case 'ㅀ': return "ㄹㅎ";
            case 'ㅄ': return "ㅂㅅ";
        }
        return null;
    }

    /** QWERTY 글자 → 두벌식 자모 */
    static char jamoFor(char letter, boolean shift) {
        if (shift) {
            switch (letter) {
                case 'q': return 'ㅃ';
                case 'w': return 'ㅉ';
                case 'e': return 'ㄸ';
                case 'r': return 'ㄲ';
                case 't': return 'ㅆ';
                case 'o': return 'ㅒ';
                case 'p': return 'ㅖ';
            }
        }
        String en = "qwertyuiopasdfghjklzxcvbnm";
        String ko = "ㅂㅈㄷㄱㅅㅛㅕㅑㅐㅔㅁㄴㅇㄹㅎㅗㅓㅏㅣㅋㅌㅊㅍㅠㅜㅡ";
        int i = en.indexOf(letter);
        return i >= 0 ? ko.charAt(i) : letter;
    }
}
