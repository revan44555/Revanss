package tr.revanss;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.*;
import org.xml.sax.helpers.DefaultHandler;

/** Asset discovery is read-only. JSON labels use source offsets to disambiguate repeated keys. */
final class TextFiles extends DefaultHandler {
    private final Scanner out;
    private int depth, serial;
    private String key;
    private boolean nested, resource;
    private StringBuilder value;
    private TextFiles(Scanner scanner) { out=scanner; }

    static void read(byte[] data, Scanner out) throws Exception {
        boolean utf16=data.length>1 && ((data[0]==-2 && data[1]==-1) || (data[0]==-1 && data[1]==-2));
        String text=(utf16?StandardCharsets.UTF_16:StandardCharsets.UTF_8)
            .newDecoder().decode(ByteBuffer.wrap(data)).toString();
        if (text.startsWith("\ufeff")) text=text.substring(1);
        String file=out.path.toLowerCase(Locale.ROOT);
        if (file.endsWith(".xml")) {
            if (text.toUpperCase(Locale.ROOT).contains("<!DOCTYPE") || text.indexOf(0)>=0)
                throw new IOException("XML belge türü engellendi.");
            SAXParserFactory factory=SAXParserFactory.newInstance();
            factory.setValidating(false);
            factory.newSAXParser().parse(new InputSource(new StringReader(text)),new TextFiles(out));
        } else if (file.endsWith(".json") || file.endsWith(".arb")) {
            json(text,out);
        } else {
            BufferedReader r=new BufferedReader(new StringReader(text));
            String line;
            for (int i=1;(line=r.readLine())!=null;i++) {
                Scanner.check();
                line=line.trim();
                if (line.startsWith("#") || line.startsWith(";") || line.isEmpty()) continue;
                int cut=line.indexOf('=');
                String key=cut>0 && cut<80 ? line.substring(0,cut).trim() : "line";
                out.add(key+"@"+i,line.substring(cut+1).trim(),false);
            }
        }
    }

    // Tokenize only JSON string literals. No object graph, recursion or script interpretation.
    private static void json(String s, Scanner out) throws IOException {
        String field="";
        for (int i=0;i<s.length();i++) {
            if (s.charAt(i)!='"') continue;
            Scanner.check();
            int pos=i;
            StringBuilder token=new StringBuilder();
            while (++i<s.length() && s.charAt(i)!='"') {
                char c=s.charAt(i);
                if (c=='\\') {
                    c=s.charAt(++i);
                    if (c=='u') {
                        c=(char)Integer.parseInt(s.substring(i+1,i+5),16);
                        i+=4;
                    } else {
                        int index="bfnrt".indexOf(c);
                        if (index>=0) c="\b\f\n\r\t".charAt(index);
                        else if ("\\/\"".indexOf(c)<0) throw new IOException();
                    }
                }
                if (token.length()<2049) token.append(c);
            }
            if (i>=s.length()) throw new IOException();
            int j=i+1;
            while (j<s.length() && Character.isWhitespace(s.charAt(j))) j++;
            if (j<s.length() && s.charAt(j)==':') {
                field=token.length()<80 && token.toString().matches("[a-zA-Z0-9_.-]+")?token.toString():"";
            } else {
                out.add(field+"@"+pos,token.toString(),false);
                field="";
            }
        }
    }

    @Override public InputSource resolveEntity(String id,String system) throws SAXException {
        throw new SAXException("XML dış varlığı engellendi.");
    }

    @Override public void startElement(String uri,String local,String name,Attributes a) throws SAXException {
        Scanner.check();
        if (++depth>64 || a.getLength()>128 || ++serial>50000) throw new SAXException();
        if (depth==1 && out.path.equals("AndroidManifest.xml")) {
            if (!"manifest".equals(name)) throw new SAXException();
            out.pkg=attr(a,"package");
            out.version=attr(a,"android:versionName");
            out.split=attr(a,"split");
        }
        if (out.path.equals("AndroidManifest.xml")) {
            String required=attr(a,"android:isSplitRequired");
            if ("uses-split".equals(name) || "true".equalsIgnoreCase(required) || "1".equals(required)
                    || !attr(a,"android:requiredSplitTypes").isEmpty()) out.split="ek paket gerekli";
            return;
        }
        if (depth==1 && out.path.startsWith("res/values/") && !name.equals("resources")) throw new SAXException();
        if (value!=null) { nested=true; return; }
        if (name.equals("string") && !"false".equalsIgnoreCase(a.getValue("translatable"))) {
            key=attr(a,"name");
            resource=depth==2 && out.path.startsWith("res/values/");
            nested=false;
            value=new StringBuilder();
        }
        for (int i=0;i<a.getLength();i++) {
            String field=a.getQName(i);
            if (field.matches("(android:)?(text|hint|title|summary|contentDescription)"))
                out.add(field+"@"+serial,a.getValue(i),false);
        }
    }

    private static String attr(Attributes a,String key) {
        String s=a.getValue(key);
        return s!=null && s.length()<256?s:"";
    }

    @Override public void characters(char[] ch,int start,int n) {
        if (value!=null && value.length()<2049) value.append(ch,start,n);
    }

    @Override public void endElement(String uri,String local,String name) {
        if (name.equals("string") && value!=null) {
            out.add(resource && !nested?key:key+"@"+serial,value.toString(),resource && !nested);
            value=null;
        }
        depth--;
    }
}
