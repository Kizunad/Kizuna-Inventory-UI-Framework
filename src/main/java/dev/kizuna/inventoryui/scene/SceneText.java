package dev.kizuna.inventoryui.scene;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * 示范里文字的断行。原版断行优先在空格处断：中文里夹着按键名、两边留了空格时，空格后面那一长串汉字整个被
 * 挪到下一行，上一行空出半截。这里汉字之间哪里都能断，字母数字连成的词不拆开，标点不落在行首。
 *
 * <p>量宽度的办法由调用方给，这里不碰字体，所以不进游戏也能测。</p>
 */
public final class SceneText {
    /** 不能排在行首的标点。 */
    private static final String NO_LINE_START = "，。；：、！？）」』”’,.;:!?)";
    /** 不能留在行尾的符号：开括号和开引号，还有把两个键连起来的加号。 */
    private static final String NO_LINE_END = "（「『“‘(+";
    private static final int CJK_PUNCTUATION_FIRST = 0x3000;
    private static final int CJK_PUNCTUATION_LAST = 0x303F;
    private static final int FULLWIDTH_FIRST = 0xFF00;
    private static final int FULLWIDTH_LAST = 0xFFEF;

    private SceneText() {
    }

    /**
     * 把一段话断成若干行，每行不宽过 maxWidth；一个字也不丢，空话得到空表。
     *
     * @param text 一段话；里面的换行符当作必须换行的地方
     * @param maxWidth 一行最宽多少，单位和 width 量出来的相同
     * @param width 量一串字有多宽
     */
    public static List<String> wrap(String text, int maxWidth, ToIntFunction<String> width) {
        List<String> lines = new ArrayList<>();
        for (String paragraph : text.split("\n", -1)) {
            String rest = paragraph.strip();
            // 一句一句往下切：每次切下放得进一行的最长一截，行首行尾的空格不占地方。
            while (!rest.isEmpty()) {
                int end = fit(rest, maxWidth, width);
                lines.add(rest.substring(0, end).stripTrailing());
                rest = rest.substring(end).stripLeading();
            }
        }
        return lines;
    }

    private static int fit(String rest, int maxWidth, ToIntFunction<String> width) {
        // 一个字一个字往后量，记下最后一个能断的地方；量到放不下就退回那里断。
        int lastBreak = 0;
        int end = 0;
        while (end < rest.length()) {
            int next = rest.offsetByCodePoints(end, 1);
            if (width.applyAsInt(rest.substring(0, next).stripTrailing()) > maxWidth) {
                if (lastBreak > 0) {
                    return lastBreak;
                }
                // 一个词比一行还宽，只好拆开；一行连一个字都放不下时也照放一个，免得原地打转。
                return end > 0 ? end : next;
            }
            end = next;
            if (end < rest.length() && breakable(rest.codePointBefore(end), rest.codePointAt(end))) {
                lastBreak = end;
            }
        }
        return rest.length();
    }

    private static boolean breakable(int before, int after) {
        // 标点的规矩先于空格：「词 ，」这种写法也不让逗号落到行首。
        if (NO_LINE_START.indexOf(after) >= 0 || NO_LINE_END.indexOf(before) >= 0) {
            return false;
        }
        if (Character.isWhitespace(before) || Character.isWhitespace(after)) {
            return true;
        }
        return wide(before) || wide(after);
    }

    private static boolean wide(int codePoint) {
        // 汉字和全角标点：它们两边不用空格也能断。
        return Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.HAN
                || (codePoint >= CJK_PUNCTUATION_FIRST && codePoint <= CJK_PUNCTUATION_LAST)
                || (codePoint >= FULLWIDTH_FIRST && codePoint <= FULLWIDTH_LAST);
    }
}
