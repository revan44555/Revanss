package tr.revanss;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;

public class ExportTest {
    static Unit item(String key,String source,String target,String origin) {
        Unit u=new Unit(key,source,origin);
        u.target=target;
        u.approved=true;
        return u;
    }
    static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
    static Map<String,String> read(String xml) throws Exception {
        return Export.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }
    static void reject(String xml) {
        try { read(xml); throw new AssertionError(); }
        catch (Exception expected) {}
    }
    public static void main(String[] args) throws Exception {
        check(Quality.errors(item("k","Hello %1$s %2$d","%2$d %1$s merhaba","res")).isEmpty());
        String[][] bad={{"%s %d","%d %s"},{"Hello %1$s","Merhaba"},{"{name}","{ad}"},
            {"<b>Test</b>","Test"},{"%%","%"},{"$"+"{a}","{a}"},{"a","b\u0002"},{"a","c\udc00"},
            {"test ","deneme"},{"a","Çeviri: b"},{"{0,number}","{0,date}"}};
        for (String[] p : bad) check(!Quality.errors(item("k",p[0],p[1],"res")).isEmpty());
        Scan scan=new Scan();
        String target="Benim & Ayşe'nin \"macerası\" <3 📚\\\nYeni";
        Unit draft=item("draft","Draft","Taslak","res");
        draft.approved=false;
        Collections.addAll(scan.units,item("app_name","Game",target,"res"),draft,
            item("invalid","HP %d","Can","res"),item("hello","Hello","Merhaba","classes.dex"),
            item("bad\"x","Some","Bazı","res"),item("dup","Duplicate","Tekrar","res"),
            item("dup","Duplicate","Kopya","res"),item("at","At","@string/inject","res"));
        ByteArrayOutputStream zip=new ByteArrayOutputStream();
        Export.bundle(scan,zip);
        Map<String,String> entries=new HashMap<>();
        try (ZipInputStream in=new ZipInputStream(new ByteArrayInputStream(zip.toByteArray()))) {
            for (ZipEntry e; (e=in.getNextEntry())!=null;) {
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                byte[] block=new byte[512];
                for (int n; (n=in.read(block))!=-1;) bytes.write(block,0,n);
                entries.put(e.getName(),bytes.toString("UTF-8"));
            }
        }
        check(entries.size()==5);
        String res=entries.get("res/values-tr/revanss.xml");
        check(res.contains("app_name") && res.contains("&amp;") && res.contains("&lt;3") && !res.contains("draft")
            && !res.contains("invalid") && !res.contains("hello") && !res.contains("dup") && !res.contains("bad"));
        if (args.length==1) Files.write(Paths.get(args[0]),res.getBytes(StandardCharsets.UTF_8));
        for (String key : Arrays.asList("translations.xlf","memory.tmx")) {
            Map<String,String> map=read(entries.get(key));
            check(target.equals(map.get("Game")) && "Merhaba".equals(map.get("Hello")) &&
                    !map.containsKey("Draft") && !map.containsKey("Duplicate") && !map.containsKey("HP %d"));
        }
        String x="<xliff version='1.2'><file source-language='en' target-language='tr-TR'><body>"
            +"<trans-unit><source>A</source><target>B</target></trans-unit>"
            +"<trans-unit><source>C</source><target>D<g/></target></trans-unit>"
            +"<trans-unit translate='no'><source>E</source><target>F</target></trans-unit></body></file></xliff>";
        check(read(x).equals(Collections.singletonMap("A","B")));
        check(read(x.replace("tr-TR","fr")).isEmpty());
        reject("<!DOCTYPE xliff [<!ENTITY x SYSTEM 'file:///never'>]>"+x);
        reject("<tmx version='1.4'>");
        reject("<xml/>");
        reject(x.replace("<body>",String.join("",Collections.nCopies(80,"<body>"))));
        System.out.println("ExportTest OK");
    }
}
