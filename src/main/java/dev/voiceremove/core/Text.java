package dev.voiceremove.core;

import java.util.*;

/** Normalisation of spoken/written text (English and Arabic). */
public final class Text {
    private static final Set<String> FILLERS = Set.of(
        "remove", "delete", "destroy", "clear", "erase", "all", "the", "every", "please",
        "احذف", "امسح", "ازل", "ازيل", "شيل", "دمر", "كل", "جميع", "من", "فضلك");

    private Text() {}

    public static String normalize(String s) {
        String t = s.toLowerCase(Locale.ROOT)
            .replaceAll("[\\u064B-\\u065F\\u0670\\u0640]", "")   // diacritics, tatweel
            .replaceAll("[أإآٱ]", "ا").replace('ى', 'ي').replace('ة', 'ه')
            .replaceAll("[_\\-]", " ").replaceAll("['’]", "")
            .replaceAll("[^\\p{L}\\p{N} ]", " ");
        return t.trim().replaceAll("\\s+", " ");
    }

    /** Removes command words ("remove all the ...") and the Arabic article. */
    public static String stripCommand(String normalized) {
        List<String> out = new ArrayList<>();
        for (String w : normalized.split(" ")) {
            if (FILLERS.contains(w)) continue;
            if (w.startsWith("ال") && w.length() > 3) w = w.substring(2);
            out.add(w);
        }
        return String.join(" ", out);
    }

    public static boolean isArabic(String s) {
        return s.codePoints().anyMatch(c -> c >= 0x0600 && c <= 0x06FF);
    }

    /** Consonant skeleton, so that "ايرون بلوك" can be compared with "iron block". */
    public static String skeleton(String s) {
        String t = s;
        if (!isArabic(t)) {
            t = t.replace("tch", "ts").replace("ch", "ts").replace("sh", "s").replace("th", "t")
                 .replace("ph", "f").replace("gh", "").replace("ck", "k").replace("x", "ks")
                 .replaceAll("c(?=[eiy])", "s").replace('c', 'k').replace('q', 'k')
                 .replace('p', 'b').replace('v', 'f').replace('j', 'g')
                 .replaceAll("[aeiouyw]", "");
        } else {
            StringBuilder b = new StringBuilder();
            for (char c : t.toCharArray()) {
                switch (c) {
                    case 'ب', 'پ' -> b.append('b');
                    case 'ت', 'ط', 'ث' -> b.append('t');
                    case 'ج', 'غ', 'گ' -> b.append('g');
                    case 'ح', 'ه' -> b.append('h');
                    case 'خ', 'ك', 'ق' -> b.append('k');
                    case 'د', 'ذ', 'ض' -> b.append('d');
                    case 'ر' -> b.append('r');
                    case 'ز', 'ظ' -> b.append('z');
                    case 'س', 'ش', 'ص' -> b.append('s');
                    case 'ف', 'ڤ' -> b.append('f');
                    case 'ل' -> b.append('l');
                    case 'م' -> b.append('m');
                    case 'ن' -> b.append('n');
                    case ' ' -> b.append(' ');
                    default -> { }
                }
            }
            t = b.toString();
        }
        return t.replaceAll("(.)\\1+", "$1").replaceAll("\\s+", " ").trim();
    }
}
