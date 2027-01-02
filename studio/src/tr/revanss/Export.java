package tr.revanss;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.*;

final class Export {
    private static final Pattern KEY = Pattern.compile("[a-zA-Z_][a-zA-Z0-9_.]{0,254}");
    private static final String XML = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n";
    private static final String RES = "res/values-tr/revanss.xml";

    static Map<String,String> read(InputStream in) throws Exception {
        return new MemoryReader().parse(in);
    }

    private static String xml(String text) {
        return text.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
                .replace("\"","&quot;").replace("\r","&#13;");
    }

    private static String cell(String text) {
        // Keep spreadsheet readers from interpreting untrusted fields as formulae.
        return "'" + text.replace("\r","\\r").replace("\n","\\n").replace("\t","\\t");
    }

    private static String literal(String s) {
        return "\"" + xml(s.replace("\\","\\\\").replace("\"","\\\"")
                .replace("\n","\\n").replace("\r","\\u000d").replace("\t","\\t")) + "\"";
    }

    private static void start(ZipOutputStream z, String path) throws IOException {
        ZipEntry e = new ZipEntry(path);
        e.setTime(315532800000L);
        z.putNextEntry(e);
    }

    private static void write(ZipOutputStream z, String line) throws IOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
        z.write(line.getBytes(StandardCharsets.UTF_8));
    }

    static void bundle(Scan scan, OutputStream out) throws IOException {
        Set<String> keys = new HashSet<>(), duplicates = new HashSet<>();
        List<Unit> approved = new ArrayList<>(), patch = new ArrayList<>();
        for (Unit u : scan.units) {
            if (u.origin.equals("res") && !keys.add(u.key)) duplicates.add(u.key);
        }
        try (ZipOutputStream z = new ZipOutputStream(new BufferedOutputStream(out))) {
            start(z, "qa.tsv");
            write(z, "Köken\tAnahtar\tDurum\tHatalar\tUyarılar\n");
            for (Unit u : scan.units) {
                List<String> errors = Quality.errors(u);
                String status;
                if (!errors.isEmpty()) status = "Eksik veya hatalı";
                else if (!u.approved) status = "Taslak";
                else {
                    approved.add(u);
                    if (!u.origin.equals("res")) status = u.writable() ? "Yerel APK" : "Elle uygula";
                    else if (!KEY.matcher(u.key).matches()) status = "Kaynak adı geçersiz";
                    else if (duplicates.contains(u.key)) status = "Yinelenen anahtar";
                    else if (u.source.startsWith("@") || u.source.startsWith("?")) status = "Olası başvuru";
                    else {
                        patch.add(u);
                        status = "XML";
                    }
                }
                write(z, cell(u.origin)+"\t"+cell(u.key)+"\t"+status+"\t"+String.join(", ",errors)
                        +"\t"+String.join(", ",Quality.warnings(u))+"\n");
            }
            start(z, "plan.txt");
            write(z, "Revanss • Türkçe yerelleştirme\nAPK SHA-256  "+scan.sha+"\n"
                +"Toplam  "+scan.units.size()+"\nGeçerli ve onaylı  "+approved.size()
                +"\nXML girdisi  "+patch.size()+"\n\n"
                +"1. İzinli kaynak projenizde ayrı bir dal açın. Yukarıdaki özeti APK ile karşılaştırın.\n"
                +"2. qa.tsv içindeki durum ve uyarıları inceleyin. Eksik girdiler için varsayılan dil kalır.\n"
                +"3. "+RES+" içeriğini modülünüzün Türkçe kaynaklarına anahtara göre birleştirin.\n"
                +"   Mevcut anahtarları ikinci kez tanımlamayın. Biçim, stil ve translatable niteliklerini doğrulayın.\n"
                +"4. XML dışındaki onaylı çevirileri translations.xlf üzerinden kaynaklarında uygulayın.\n"
                +"5. Derleme ve cihaz testlerini yapın. Geri almak için bu dalın değişikliklerini geri çevirin.\n"
                +"Bu dosyalar APK'yi değiştirmez. Bellek ve çeviri dosyaları oyun metinlerini içerir.\n");
            start(z, RES);
            write(z, XML+"<resources>\n");
            for (Unit u : patch) {
                write(z,"  <string name=\""+u.key+"\" formatted=\"false\">"+literal(u.target)+"</string>\n");
            }
            write(z,"</resources>\n");
            start(z, "translations.xlf");
            write(z, XML+"<xliff xmlns=\"urn:oasis:names:tc:xliff:document:2.0\" version=\"2.0\""
                    +" srcLang=\""+scan.language+"\" trgLang=\"tr\" xml:space=\"preserve\"><file id=\"f1\">\n");
            int id = 0;
            for (Unit u : approved) {
                String note = u.origin+" • "+u.key;
                write(z,"<unit id=\"u"+(++id)+"\"><notes><note>"+(Quality.validXml(note)?xml(note):"–")
                    +"</note></notes><segment state=\"final\"><source>"+xml(u.source)
                    +"</source><target>"+xml(u.target)+"</target></segment></unit>\n");
            }
            write(z,"</file></xliff>\n");
            start(z,"memory.tmx");
            write(z,XML+"<tmx version=\"1.4\"><header creationtool=\"Revanss\" creationtoolversion=\"2\""
                    +" segtype=\"block\" o-tmf=\"Revanss\" adminlang=\"tr\" srclang=\""+scan.language+"\" datatype=\"plaintext\"/><body>\n");
            for (Unit u : approved) {
                write(z,"<tu><tuv xml:lang=\""+scan.language+"\"><seg>"+xml(u.source)+"</seg></tuv>"
                    +"<tuv xml:lang=\"tr\"><seg>"+xml(u.target)+"</seg></tuv></tu>\n");
            }
            write(z,"</body></tmx>\n");
        }
    }
}
