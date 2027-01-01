package tr.revanss;

import java.util.*;
import java.util.regex.*;

/** Checks the literals that will actually be shipped, before XML escaping. */
final class Quality {
    private static final Pattern FORMAT = Pattern.compile(
        "%(\\d+\\$)?[-#+0,(<]*+\\d*+(?:\\.\\d++)?(?:[tT][a-zA-Z]|[bBhHsScCdoxXeEfgGaAn%])");
    private static final Pattern ARG = Pattern.compile(
        "\\$?\\{[\\w.-]++(?:\\s*+,\\s*+[^{}]++)?\\}|\\$?\\{[\\w.-]++\\s*+,\\s*+(?:plural|selectordinal|select)\\s*+,");
    private static final Pattern BRACES = Pattern.compile("[{}]");
    private static final Pattern TAG = Pattern.compile("</?[A-Za-z][^<>]*+>");
    private static final Pattern CODE = Pattern.compile("\\b[A-Za-z]\\w*+\\b");
    private static final Pattern LEAK = Pattern.compile("(?iu)^\\s*(?:çeviri\\s*:|translation\\s*:|here is the translation|<think>|" + "\u0060\u0060\u0060)");
    private static final int MAX = 16384;

    static boolean validXml(String value) {
        for (int i=0; i<value.length();) {
            int c = value.codePointAt(i);
            if ((c<32 && c!=9 && c!=10 && c!=13) || (c>=0xd800 && c<=0xdfff) ||
                    c==0xfffe || c==0xffff) return false;
            i += Character.charCount(c);
        }
        return true;
    }

    private static List<String> tokens(Pattern p, String s) {
        Matcher m = p.matcher(s);
        List<String> result = new ArrayList<>();
        boolean ordered = p == TAG || p == BRACES;
        while (m.find()) {
            if (p == FORMAT && m.group(1) == null) ordered = true;
            if (p != CODE || m.group().contains("_")) result.add(m.group());
        }
        if (!ordered) Collections.sort(result);
        return result;
    }

    private static boolean differs(Pattern p, String a, String b) {
        return !tokens(p,a).equals(tokens(p,b));
    }

    private static String margin(String s, boolean left) {
        int i = left ? 0 : s.length();
        if (left) while (i<s.length() && Character.isWhitespace(s.charAt(i))) i++;
        else while (i>0 && Character.isWhitespace(s.charAt(i-1))) i--;
        return left ? s.substring(0,i) : s.substring(i);
    }

    static List<String> errors(Unit u) {
        String a=u.source, b=u.target;
        if (b==null || b.trim().isEmpty()) return Collections.singletonList("Çeviri boş");
        if (a.length()>MAX || b.length()>MAX) return Collections.singletonList("Metin çok uzun");
        List<String> list = new ArrayList<>();
        if (!validXml(a) || !validXml(b)) list.add("Geçersiz XML karakteri");
        if (differs(FORMAT,a,b) || differs(ARG,a,b) || differs(BRACES,a,b)) list.add("Yer tutucular uyuşmuyor");
        if (differs(TAG,a,b)) list.add("Etiketler veya sıraları değişti");
        if (!margin(a,true).equals(margin(b,true)) || !margin(a,false).equals(margin(b,false)))
            list.add("Başta veya sonda boşluk değişti");
        if (LEAK.matcher(b).find() && !LEAK.matcher(a).find()) list.add("Ek açıklamayı kaldırın");
        return list;
    }

    static List<String> warnings(Unit u) {
        List<String> list = new ArrayList<>();
        String a=u.source, b=u.target;
        if (b==null || b.isEmpty() || b.length()>MAX || a.length()>MAX) return list;
        if (a.equalsIgnoreCase(b)) list.add("Kaynakla aynı");
        if (b.length() > 1.6*a.length()+4) list.add("Ekrana sığmayabilir");
        if (b.length()*4 < a.length()) list.add("Çeviri çok kısa");
        if (differs(CODE,a,b)) list.add("Kod adı değişti");
        if (b.startsWith("\"") && !a.startsWith("\"")) list.add("Tırnak eklendi");
        if (a.contains("{") && a.contains(",")) list.add("İleti biçimini elle denetleyin");
        return list;
    }
}
