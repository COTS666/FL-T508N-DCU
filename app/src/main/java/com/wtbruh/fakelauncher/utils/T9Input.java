package com.wtbruh.fakelauncher.utils;

import android.content.Context;
import android.view.KeyEvent;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 功能机 T9 输入引擎（纯本地离线）：
 * 2-9 输入拼音数字码，候选字来自 assets/t9_zh.txt；
 * 0 = 首个候选上屏 / 空格；1 = 标点；* = 切换 拼音/英文/数字/符号；
 * # = 下一个候选；左右键 = 切换候选；上下键 = 拼音候选翻页 / 符号页移动符号；
 * 中键/确定 = 候选或符号上屏；返回 = 删一位数字码。
 * 全程只操作 StringBuilder，不接触 Android 系统输入法。
 * 输入法激活时方向键全部由本引擎消费，不再移动编辑光标或切换字段。
 */
public class T9Input {
    public static final int MODE_PINYIN = 0;
    public static final int MODE_LATIN = 1;
    public static final int MODE_DIGIT = 2;
    public static final int MODE_SYMBOL = 3;

    private static final String[] MODE_NAMES = {"拼音", "英文", "数字", "符号"};
    private static final String[] T9_LETTERS = {
            "", "1", "abc", "def", "ghi", "jkl", "mno", "pqrs", "tuv", "wxyz"
    };
    public static final String[] SYMBOLS = {"，", "。", "？", "！", "、", "：", "；", "（", "）", "“"};
    /** 符号页共 10 格：1-9 为前 9 个常用符号，0 为空格 */
    public static final int SYMBOL_CELL_COUNT = 10;
    public static final int SYMBOL_SPACE_INDEX = 9;

    private static class Entry {
        String pinyin;
        List<String> candidates = Collections.emptyList();
    }

    private static Map<String, Entry> sDict;

    private int mode = MODE_PINYIN;
    private final StringBuilder digits = new StringBuilder();
    private int candIndex = 0;
    private int symIndex = 0;
    private int lastLatinKey = -1;
    private int latinCycle = 0;
    private long lastLatinTime = 0;

    private static synchronized void load(Context context) {
        if (sDict != null) return;
        Map<String, Entry> map = new HashMap<>();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(
                context.getApplicationContext().getAssets().open("t9_zh.txt"), "UTF-8"))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.isEmpty()) continue;
                String[] parts = line.split("\t");
                if (parts.length < 2) continue;
                Entry e = new Entry();
                if (parts.length >= 3) {
                    e.pinyin = parts[1];
                    String[] arr = parts[2].trim().split("\\s+");
                    List<String> list = new ArrayList<>(arr.length);
                    for (String s : arr) {
                        if (!s.isEmpty()) list.add(s);
                    }
                    e.candidates = list;
                } else {
                    e.pinyin = "";
                    String[] arr = parts[1].trim().split("\\s+");
                    List<String> list = new ArrayList<>(arr.length);
                    for (String s : arr) {
                        if (!s.isEmpty()) list.add(s);
                    }
                    e.candidates = list;
                }
                map.put(parts[0], e);
            }
        } catch (Throwable ignored) {
            // 词库读不到时仍可正常用数字/英文/符号模式，不崩溃
        }
        sDict = map;
    }

    private static Entry lookup(Context context, String code) {
        load(context);
        return sDict.get(code);
    }

    public int getMode() {
        return mode;
    }

    public String getModeName() {
        return MODE_NAMES[mode];
    }

    public String getDigits() {
        return digits.toString();
    }

    public int getCandIndex() {
        return candIndex;
    }

    public boolean isComposing() {
        return digits.length() > 0;
    }

    public List<String> candidates(Context context) {
        if (digits.length() == 0) return Collections.emptyList();
        Entry e = lookup(context, digits.toString());
        if (e == null) return Collections.emptyList();
        return e.candidates;
    }

    public String pinyinHint(Context context) {
        if (digits.length() == 0) return "";
        Entry e = lookup(context, digits.toString());
        return e == null || e.pinyin == null ? "" : e.pinyin;
    }

    public void clearComposition() {
        digits.setLength(0);
        candIndex = 0;
    }

    public void resetAll() {
        mode = MODE_PINYIN;
        clearComposition();
        symIndex = 0;
        resetLatin();
    }

    public void resetLatin() {
        lastLatinKey = -1;
        latinCycle = 0;
        lastLatinTime = 0;
    }

    public void cycleMode() {
        mode = (mode + 1) % 4;
        clearComposition();
        symIndex = 0;
        resetLatin();
    }

    public boolean moveCandidate(Context context, int delta) {
        if (digits.length() == 0) return false;
        List<String> list = candidates(context);
        if (list.isEmpty()) return false;
        candIndex = (candIndex + delta + list.size()) % list.size();
        return true;
    }

    /** 符号页当前高亮的键位：0-8 对应 SYMBOLS，9 为空格 */
    public int getSymIndex() {
        return symIndex;
    }

    /** 符号页方向键移动高亮项，支持上下跨行（±5）与左右（±1），循环选择 */
    public boolean moveSymbol(int delta) {
        symIndex = (symIndex + delta + SYMBOL_CELL_COUNT) % SYMBOL_CELL_COUNT;
        return true;
    }

    /** 把符号页当前高亮的符号上屏（第 10 格为空格） */
    public boolean commitSelectedSymbol(StringBuilder text) {
        if (symIndex >= SYMBOL_SPACE_INDEX) {
            text.append(' ');
        } else {
            text.append(SYMBOLS[symIndex]);
        }
        return true;
    }

    public boolean commitSelected(Context context, StringBuilder text) {
        if (digits.length() == 0) return false;
        List<String> list = candidates(context);
        if (!list.isEmpty()) {
            text.append(list.get(candIndex % list.size()));
        }
        clearComposition();
        return true;
    }

    public boolean handleKey(Context context, int keyCode, StringBuilder text) {
        // 数字键 0-9
        if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) {
            int digit = keyCode - KeyEvent.KEYCODE_0;
            if (mode == MODE_PINYIN) {
                if (digit == 0) {
                    if (digits.length() > 0) {
                        commitSelected(context, text);
                    } else {
                        text.append(' ');
                    }
                } else if (digit == 1) {
                    text.append(SYMBOLS[symIndex % SYMBOLS.length]);
                    symIndex++;
                } else {
                    if (digits.length() < 24) digits.append((char) ('0' + digit));
                    candIndex = 0;
                }
            } else if (mode == MODE_LATIN) {
                if (digit == 0) {
                    text.append(' ');
                    resetLatin();
                } else if (digit >= 2) {
                    String letters = T9_LETTERS[digit];
                    long now = System.currentTimeMillis();
                    boolean cycled = false;
                    if (lastLatinKey == digit && now - lastLatinTime < 850 && text.length() > 0) {
                        char last = text.charAt(text.length() - 1);
                        int pos = letters.indexOf(Character.toLowerCase(last));
                        if (pos >= 0) {
                            latinCycle = (pos + 1) % letters.length();
                            text.setCharAt(text.length() - 1, letters.charAt(latinCycle));
                            cycled = true;
                        }
                    }
                    if (!cycled) {
                        latinCycle = 0;
                        text.append(letters.charAt(0));
                    }
                    lastLatinKey = digit;
                    lastLatinTime = now;
                } else {
                    resetLatin();
                }
            } else if (mode == MODE_DIGIT) {
                text.append((char) ('0' + digit));
                resetLatin();
            } else { // SYMBOL
                if (digit == 0) {
                    symIndex = SYMBOL_SPACE_INDEX;
                    text.append(' ');
                } else {
                    symIndex = digit - 1;
                    text.append(SYMBOLS[symIndex]);
                }
                resetLatin();
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_STAR) {
            cycleMode();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_POUND) {
            if (mode == MODE_PINYIN && digits.length() > 0) {
                moveCandidate(context, 1);
            } else {
                text.append('#');
                resetLatin();
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            // 输入法激活时上下键归输入法：拼音候选翻页；符号页上下选符号；其它模式吞掉不移动光标/字段
            if (mode == MODE_SYMBOL) {
                return moveSymbol(keyCode == KeyEvent.KEYCODE_DPAD_DOWN ? 5 : -5);
            }
            if (mode == MODE_PINYIN && digits.length() > 0) {
                return moveCandidate(context, keyCode == KeyEvent.KEYCODE_DPAD_DOWN ? 5 : -5);
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            int delta = keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1;
            if (mode == MODE_SYMBOL) {
                return moveSymbol(delta);
            }
            if (mode == MODE_PINYIN && digits.length() > 0) {
                return moveCandidate(context, delta);
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            if (mode == MODE_SYMBOL) {
                return commitSelectedSymbol(text);
            }
            if (mode == MODE_PINYIN && digits.length() > 0) {
                commitSelected(context, text);
                return true;
            }
            return false;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (digits.length() > 0) {
                digits.deleteCharAt(digits.length() - 1);
                candIndex = 0;
                return true;
            }
            return false;
        }
        return false;
    }

    /** 普通退格删正文时，同时清掉英文多按状态，避免下一键误轮换 */
    public void onTextDeleted() {
        resetLatin();
    }
}