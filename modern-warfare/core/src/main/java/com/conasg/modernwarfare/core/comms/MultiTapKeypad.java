package com.conasg.modernwarfare.core.comms;

/**
 * Pure-Java classic multi-tap keypad text composer (like an AN/PRC-152 or Nokia 3310 keypad)
 * for operators who choose to type SMS messages directly on the handheld radio's numeric buttons.
 */
public final class MultiTapKeypad {

    private static final long COMMIT_WINDOW_MS = 950L;
    private static final String[] KEY_CHARS = {
            " 0",     // 0
            ".,?!1",  // 1
            "ABC2",   // 2
            "DEF3",   // 3
            "GHI4",   // 4
            "JKL5",   // 5
            "MNO6",   // 6
            "PQRS7",  // 7
            "TUV8",   // 8
            "WXYZ9"   // 9
    };

    private final int maxLength;
    private final StringBuilder text = new StringBuilder();
    private int lastDigit = -1;
    private int tapIndex;
    private long lastTapMs;
    private boolean uppercase = true;

    public MultiTapKeypad(int maxLength) {
        this.maxLength = Math.max(1, maxLength);
    }

    public String text() {
        return text.toString();
    }

    public boolean uppercase() {
        return uppercase;
    }

    public void toggleCase() {
        commitPending();
        uppercase = !uppercase;
    }

    public void clear() {
        text.setLength(0);
        commitPending();
    }

    public void commitPending() {
        lastDigit = -1;
        tapIndex = 0;
        lastTapMs = 0L;
    }

    /** Direct physical keyboard typing (appends immediately, committing any pending multi-tap). */
    public void typeChar(char ch) {
        commitPending();
        if (ch >= 32 && ch != 127 && text.length() < maxLength) {
            text.append(ch);
        }
    }

    public void backspace() {
        commitPending();
        if (!text.isEmpty()) {
            text.deleteCharAt(text.length() - 1);
        }
    }

    /** Presses numeric keypad button {@code 0..9} with multi-tap character cycling. */
    public void pressDigit(int digit, long nowMs) {
        if (digit < 0 || digit > 9) {
            return;
        }
        String pool = KEY_CHARS[digit];
        if (digit == lastDigit && (nowMs - lastTapMs) <= COMMIT_WINDOW_MS && !text.isEmpty()) {
            tapIndex = (tapIndex + 1) % pool.length();
            char next = applyCase(pool.charAt(tapIndex));
            text.setCharAt(text.length() - 1, next);
            lastTapMs = nowMs;
            return;
        }
        if (text.length() >= maxLength) {
            return;
        }
        lastDigit = digit;
        tapIndex = 0;
        lastTapMs = nowMs;
        text.append(applyCase(pool.charAt(0)));
    }

    public static String legendFor(int digit) {
        return switch (digit) {
            case 1 -> ".,?!";
            case 2 -> "ABC";
            case 3 -> "DEF";
            case 4 -> "GHI";
            case 5 -> "JKL";
            case 6 -> "MNO";
            case 7 -> "PQRS";
            case 8 -> "TUV";
            case 9 -> "WXYZ";
            case 0 -> "SPC";
            default -> "";
        };
    }

    private char applyCase(char ch) {
        return uppercase ? Character.toUpperCase(ch) : Character.toLowerCase(ch);
    }
}
