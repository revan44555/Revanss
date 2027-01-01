package tr.revanss;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.*;
import org.xml.sax.helpers.DefaultHandler;

/** Reads one plain-text source/target pair per segment. Never infer approval. */
final class MemoryReader extends DefaultHandler {
    private static final int LIMIT = 16 * 1024 * 1024;
    private final String expected;
    MemoryReader() { this("und"); }
    MemoryReader(String language) { expected=language; }
    private boolean compatible(String tag) {
        if(tag==null || "und".equals(expected) || "*all*".equals(tag)) return true;
        String lang=Locale.forLanguageTag(tag.replace('_','-')).getLanguage();
        return lang.isEmpty() || lang.equals(expected);
    }
    private final Map<String,String> result = new LinkedHashMap<>();
    private final Set<String> conflicts = new HashSet<>();
    private final Deque<String> stack = new ArrayDeque<>();
    private String ns, pair, lang, source, target, tmxSource, field;
    private StringBuilder text;
    private int count, skip, pairLevel, textLevel;
    private boolean invalid;

    // Guard decoded characters before the parser sees them, including tokens split
    // across buffers. Some Android parsers cannot set disallow-doctype-decl.
    private static final class Guard extends Reader {
        final Reader utf8;
        String tail="";
        int count;
        Guard(InputStream in) {
            utf8=new InputStreamReader(in, StandardCharsets.UTF_8.newDecoder());
        }
        @Override public int read(char[] b,int off,int len) throws IOException {
            if (len==0) return 0;
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            int n=utf8.read(b, off, Math.min(len,8192));
            if (n<=0) return n;
            if (count==0 && b[off]=='\ufeff') {
                if (n==1) {
                    count++;
                    return read(b,off,len);
                }
                System.arraycopy(b,off+1,b,off,--n);
            }
            count+=n;
            if (count>LIMIT) throw new IOException("XML boyut sınırını aşıyor");
            String chunk=tail+new String(b,off,n);
            if (chunk.contains("<!DOCTYPE") || chunk.contains("<!ENTITY") || chunk.contains("\0"))
                throw new IOException("DTD veya geçersiz kodlama");
            tail=chunk.substring(Math.max(0,chunk.length()-8));
            return n;
        }
        @Override public void close() {} // InputStream belongs to the document picker.
    }

    Map<String,String> parse(InputStream in) throws Exception {
        SAXParserFactory f = SAXParserFactory.newInstance();
        f.setNamespaceAware(true);
        f.newSAXParser().parse(new InputSource(new Guard(in)), this);
        return result;
    }

    @Override public InputSource resolveEntity(String publicId,String systemId) throws SAXException {
        throw new SAXException("Harici başvuru yasak");
    }

    private static boolean turkish(String lang) {
        return lang!=null && Locale.forLanguageTag(lang.replace('_','-')).getLanguage().equals("tr");
    }

    private void root(String uri,String name,Attributes a) throws SAXException {
        ns=uri;
        if(!compatible(a.getValue("srcLang"))) throw new SAXException("Kaynak dili projeyle uyuşmuyor");
        String v=a.getValue("version");
        if (name.equals("tmx") && uri.isEmpty() && ("1.4".equals(v)||"1.4b".equals(v))) pair="tu";
        else if (name.equals("xliff") && "1.2".equals(v) &&
                (uri.isEmpty() || uri.equals("urn:oasis:names:tc:xliff:document:1.2"))) pair="trans-unit";
        else if (name.equals("xliff") && ("2.0".equals(v)||"2.1".equals(v))
                && uri.equals("urn:oasis:names:tc:xliff:document:2.0")
                && turkish(a.getValue("trgLang")) && !turkish(a.getValue("srcLang"))) pair="segment";
        else throw new SAXException("Türkçe hedefli XLIFF veya TMX bekleniyor");
    }

    @Override public void startElement(String uri,String name,String q,Attributes a) throws SAXException {
        String parent=stack.peek();
        stack.push(name);
        int depth=stack.size();
        if (depth>64 || ++count>300000 || a.getLength()>128) throw new SAXException("XML çok karmaşık");
        if (depth==1) { root(uri,name,a); return; }
        if (skip!=0) return;
        if (text!=null) { invalid=true; return; }
        if (!uri.equals(ns) || "no".equals(a.getValue("translate")) ||
            (pair.equals("trans-unit") && name.equals("file") &&
                (!compatible(a.getValue("source-language")) || !turkish(a.getValue("target-language")) || turkish(a.getValue("source-language"))))) {
            skip=depth;
            return;
        }
        if (pair.equals("tu") && name.equals("header")) tmxSource=a.getValue("srclang");
        if (name.equals(pair)) {
            if (pairLevel!=0) throw new SAXException("İç içe çeviri");
            pairLevel=depth;
            source=target=null;
            invalid=false;
        } else if (pairLevel!=0) {
            if (pair.equals("tu")) {
                if (name.equals("tuv") && parent.equals("tu")) {
                    lang=a.getValue("http://www.w3.org/XML/1998/namespace","lang");
                    if (lang==null) lang=a.getValue("lang");
                }
                if (!name.equals("seg") || !parent.equals("tuv") || depth!=pairLevel+2 || lang==null) return;
                if (turkish(lang)) field="target";
                else if (compatible(lang) && (tmxSource==null || tmxSource.equals("*all*") || tmxSource.equalsIgnoreCase(lang))) field="source";
                else return;
            } else {
                if (depth!=pairLevel+1 || !(name.equals("source") || name.equals("target"))) return;
                field=name;
            }
            textLevel=depth;
            text=new StringBuilder();
        }
    }

    @Override public void characters(char[] c,int start,int length) throws SAXException {
        if (text==null) return;
        if (length+text.length()>16384) throw new SAXException("Çeviri satırı çok uzun");
        text.append(c,start,length);
    }

    @Override public void endElement(String uri,String name,String q) {
        int depth=stack.size();
        stack.pop();
        if (skip!=0) {
            if (skip==depth) skip=0;
            return;
        }
        if (text!=null && textLevel==depth) {
            if (field.equals("source")) {
                if (source!=null) invalid=true;
                source=text.toString();
            } else {
                if (target!=null) invalid=true;
                target=text.toString();
            }
            text=null;
        }
        if (pairLevel==depth) {
            pairLevel=0;
            if (invalid || source==null || source.trim().isEmpty() || target==null || target.trim().isEmpty()
                    || conflicts.contains(source)) return;
            if(result.size()+conflicts.size()>=25000) throw new IllegalArgumentException("En fazla 25.000 çeviri aktarılabilir.");
            String previous=result.put(source,target);
            if (previous!=null && !previous.equals(target)) {
                result.remove(source);
                conflicts.add(source);
            }
        }
    }
}
