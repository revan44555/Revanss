package tr.revanss;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.regex.Pattern;

/**
 * Loose React Native dialogue resources only. Pointers use RFC 6901 escaping.
 * Preserve the exact original serialization outside reviewed string tokens,
 * including BOM, trailing commas, duplicate text, whitespace and escape forms.
 */
final class ReactText {
    private static final int MAX_BYTES=2*1024*1024;
    private static final Pattern STORY=Pattern.compile(
        "(?:^|[/_.-])(?:conversations?|dialog(?:ue)?s?|chats?|messages?|choices?|voice[_-]?overs?|e?mails?)(?:$|[/_.0-9-])");
    private static final Pattern MAIL=Pattern.compile("(?:^|[/_.-])e?mails?(?:$|[/_.0-9-])");
    private static final Pattern NUMBER=Pattern.compile("-?(?:0|[1-9][0-9]*+)(?:\\.[0-9]++)?(?:[eE][+-]?[0-9]++)?");
    private static final Pattern CHOICE=Pattern.compile(".*/(?:options|choices|replies)/[0-9]+(?:/label)?");
    private static final Pattern ATTACHMENT=Pattern.compile(".*/attachments/[0-9]+/name");
    private static final Pattern INTERNAL=Pattern.compile(
        "(?:#[\\w.-]+|[a-zA-Z0-9]+(?:[_.:-][a-zA-Z0-9]+)+|\\S+@\\S+|\\S+://\\S+|\\{[^{}]+\\})");
    private static final Set<String> BLOCKED=new HashSet<>(Arrays.asList(
        "action","actions","event","events","next","from","to","id","user","sender","style",
        "metadata","meta","analytics","config","navigation","route","params","screens","links"));

    static boolean accepts(String path) {
        if (path==null || path.length()>512 || !(path.startsWith("res/raw/") ||
                path.startsWith("assets/")) || path.contains("\\") || path.contains(":")) return false;
        for (String s:path.split("/",-1))
            if (s.isEmpty() || s.equals(".") || s.equals("..")) return false;
        String p=path.toLowerCase(Locale.ROOT);
        return p.endsWith(".json") && !p.contains("node_modules") && STORY.matcher(p).find();
    }

    static List<Unit> read(String path,byte[] bytes) throws Exception {
        if (!accepts(path)) return Collections.emptyList();
        ReactText parser=new ReactText(path,bytes,null);
        parser.parse();
        return parser.rows;
    }

    static byte[] apply(String path,byte[] bytes,List<Unit> approved) throws Exception {
        check(accepts(path) && approved!=null && approved.size()<=5000);
        ReactText parser=new ReactText(path,bytes,new StringBuilder());
        for (Unit u:approved) {
            check(u!=null && u.approved && parser.origin.equals(u.origin) && u.source!=null &&
                u.key!=null && Quality.errors(u).isEmpty() && parser.pending.put(u.key,u)==null);
        }
        parser.parse();
        check(parser.pending.isEmpty());
        parser.output.append(parser.json,parser.copied,parser.json.length());
        byte[] result=parser.output.toString().getBytes(StandardCharsets.UTF_8);
        check(result.length<=MAX_BYTES);
        return result;
    }

    private final String origin,json;
    private final boolean mail;
    private final StringBuilder output;
    private final List<Unit> rows=new ArrayList<>();
    private final Map<String,Unit> pending=new HashMap<>();
    private int p,copied,nodes,count,chars;

    private ReactText(String path,byte[] bytes,StringBuilder output) throws IOException {
        check(bytes!=null && bytes.length>0 && bytes.length<=MAX_BYTES);
        origin="RN:"+path;
        mail=MAIL.matcher(path.toLowerCase(Locale.ROOT)).find();
        json=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        this.output=output;
    }
    private static void check(boolean valid) throws IOException {
        if (!valid) throw new IOException("Diyalog JSON yapısı, çeviri veya kaynak eşleşmesi geçersiz.");
    }
    private void parse() throws IOException {
        take('\ufeff');
        spaces();
        check(p<json.length() && (json.charAt(p)=='{' || json.charAt(p)=='['));
        value("","",false,0);
        spaces();
        check(p==json.length());
    }
    private void spaces() {
        while (p<json.length() && " \r\n\t".indexOf(json.charAt(p))>=0) p++;
    }
    private boolean take(char c) {
        if (p==json.length() || json.charAt(p)!=c) return false;
        p++;
        return true;
    }
    private void value(String path,String field,boolean blocked,int depth) throws IOException {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException();
        check(depth<=48 && ++nodes<=100000 && path.length()<=1024);
        spaces();
        check(p<json.length());
        if (take('{')) {
            Set<String> keys=new HashSet<>();
            spaces();
            while (!take('}')) {
                String key=string();
                check(key.length()<=256 && Quality.validXml(key) && keys.add(key));
                spaces();
                check(take(':'));
                String token=key.replace("~","~0").replace("/","~1");
                value(path+"/"+token,key,blocked || BLOCKED.contains(key),depth+1);
                spaces();
                if (take('}')) break;
                check(take(','));
                spaces();
            }
        } else if (take('[')) {
            int index=0;
            spaces();
            while (!take(']')) {
                value(path+"/"+index++,"",blocked,depth+1);
                spaces();
                if (take(']')) break;
                check(take(','));
                spaces();
            }
        } else if (json.charAt(p)=='"') {
            int start=p;
            String text=string();
            if (!blocked && visible(path,field,text)) record(path,text,start);
        } else {
            int start=p;
            while (p<json.length() && " \t\r\n,]}".indexOf(json.charAt(p))<0) p++;
            check(p>start && p-start<=256);
            String literal=json.substring(start,p);
            check(literal.equals("true") || literal.equals("false") || literal.equals("null")
                || NUMBER.matcher(literal).matches());
        }
    }

    private String string() throws IOException {
        check(take('"'));
        StringBuilder out=new StringBuilder();
        while (p<json.length() && out.length()<=65536) {
            char c=json.charAt(p++);
            if (c=='"') return out.toString();
            check(c>=32);
            if (c=='\\') {
                check(p<json.length());
                c=json.charAt(p++);
                if (c=='u') {
                    check(json.length()-p>=4);
                    int code=0;
                    for (int j=0;j<4;j++) {
                        char digit=json.charAt(p++);
                        int n=Character.digit(digit,16);
                        check(digit<128 && n>=0);
                        code=(code<<4)|n;
                    }
                    c=(char)code;
                } else {
                    int i="\"\\/bfnrt".indexOf(c);
                    check(i>=0);
                    c="\"\\/\b\f\n\r\t".charAt(i);
                }
            }
            out.append(c);
        }
        throw new IOException("Eksik veya çok uzun JSON dizgesi.");
    }

    private boolean visible(String path,String field,String text) {
        boolean attachment=path.contains("/attachments/");
        boolean allowed=mail && (attachment ? ATTACHMENT.matcher(path).matches() :
            field.equals("subject") || field.equals("body"));
        if (!allowed && (attachment || !(field.equals("text") || CHOICE.matcher(path).matches()))) return false;
        if (text.length()>16384 || !Quality.validXml(text) || INTERNAL.matcher(text.trim()).matches()) return false;
        for (int i=0;i<text.length();) {
            int cp=text.codePointAt(i);
            if (Character.isLetter(cp)) return true;
            i+=Character.charCount(cp);
        }
        return false;
    }

    private void record(String path,String text,int start) throws IOException {
        check(++count<=5000 && (chars+=text.length())<=1000000);
        if (output==null) { rows.add(new Unit(path,text,origin)); return; }
        Unit u=pending.remove(path);
        if (u==null) return;
        check(u.source.equals(text));
        if (text.equals(u.target)) return;
        output.append(json,copied,start).append('"');
        for (int i=0;i<u.target.length();i++) {
            char c=u.target.charAt(i);
            int esc="\"\\\r\n\t".indexOf(c);
            if (esc>=0) output.append('\\').append("\"\\rnt".charAt(esc));
            else if (c==0x2028 || c==0x2029) output.append(c==0x2028?"\\u2028":"\\u2029");
            else output.append(c);
        }
        output.append('"');
        check(output.length()<=MAX_BYTES);
        copied=p;
    }
}
