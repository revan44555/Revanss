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
    private static final Pattern NUMBER = Pattern.compile("[0-9]++");
    private static final Pattern REPEAT = Pattern.compile("(?iu)\\b([\\p{L}]{3,}+)\\b(?:\\s+\\1\\b){2}");
    private static final Pattern INFORMAL = Pattern.compile("(?iu)\\b(sen|seni|sana|senin|sende|senden)\\b");
    private static final Pattern FORMAL = Pattern.compile("(?iu)\\b(siz|sizi|size|sizin|sizde|sizden)\\b");
    private static final Pattern ENGLISH = Pattern.compile("(?i)\\b(the|you|your|they|that|this|with|from|have|were|would|could|should)\\b");
    private static final Pattern COMPOUND = Pattern.compile("(?i)\\b[a-z]{2,}+-[a-z]{4,}+\\b");
    private static final Pattern NAME_AT_END = Pattern.compile("(?:, +|\\b(?:my|your|our|his|her|their) [a-z]++ +|\\b(?:decided|thanks|sorry|okay|listen|wait|right|help|again|please|now|sir|here|there|you) +)([A-Z][a-z]{2,}+)[.!?](?:\\s|$)");
    // Bare domains can be playable clues. Exclude trailing sentence punctuation.
    private static final Pattern DOMAIN = Pattern.compile(
        "(?i)(?<![a-z0-9.-])(?:[a-z0-9][a-z0-9-]*+\\.){1,12}(?:com|net|org|io|co|app|dev|edu|gov|info|me|tr|uk|xyz|game)(?![a-z0-9-])");
    private static final Pattern OTHER_SCRIPT = Pattern.compile("[\u0400-\u04ff\u0600-\u06ff\u4e00-\u9fff]");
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
        if (differs(DOMAIN,a,b)) list.add("Alan adı değişti");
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
        if (OTHER_SCRIPT.matcher(b).find() && !OTHER_SCRIPT.matcher(a).find())
            list.add("Çeviride beklenmeyen alfabe");
        if (a.equalsIgnoreCase(b)) list.add("Kaynakla aynı");
        if (b.length() > 1.6*a.length()+4) list.add("Ekrana sığmayabilir");
        if (b.length()*4 < a.length()) list.add("Çeviri çok kısa");
        if (differs(NUMBER,a,b)) list.add("Sayıları kontrol edin");
        if (a.indexOf('?')>=0 && b.indexOf('?')<0) list.add("Soru işareti eksik");
        if (a.chars().filter(c->c=='\n').count()!=b.chars().filter(c->c=='\n').count())
            list.add("Satır sayısı değişti");
        if (REPEAT.matcher(b).find() && !REPEAT.matcher(a).find()) list.add("Sözcük tekrarı");
        if (INFORMAL.matcher(b).find() && FORMAL.matcher(b).find()) list.add("Sen ve siz aynı metinde");
        if (!a.equalsIgnoreCase(b) && ENGLISH.matcher(a).find() && ENGLISH.matcher(b).find())
            list.add("İngilizce sözcük kalmış olabilir");
        Matcher compound=COMPOUND.matcher(a);
        while(compound.find()) if(b.contains(compound.group())) {
            list.add("Tireli sözcük çevrilmemiş olabilir");
            break;
        }
        Matcher name=NAME_AT_END.matcher(a);
        while(name.find()) {
            String n=name.group(1);
            if(b.contains(n+"'a ") || b.contains(n+"’a ") || b.contains(n+"'e ") || b.contains(n+"’e ")) {
                list.add("Hitap edilen kişi ile yönelme ekini kontrol edin");
                break;
            }
        }
        if (differs(CODE,a,b)) list.add("Kod adı değişti");
        if (b.startsWith("\"") && !a.startsWith("\"")) list.add("Tırnak eklendi");
        if (a.contains("{") && a.contains(",")) list.add("İleti biçimini elle denetleyin");
        return list;
    }
}
