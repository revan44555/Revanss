package tr.revanss;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.zip.*;

public final class ScannerTest {
    private static File apk;
    private static void check(boolean value) { if(!value) throw new AssertionError(); }
    private static void write(Object... entries) throws IOException {
        try (ZipOutputStream archive=new ZipOutputStream(new FileOutputStream(apk))) {
            archive.putNextEntry(new ZipEntry("AndroidManifest.xml"));
            archive.write("<manifest package='tr.test.game'/>".getBytes(StandardCharsets.UTF_8));
            archive.closeEntry();
            for (int i=0;i<entries.length;i+=2) {
                archive.putNextEntry(new ZipEntry((String)entries[i]));
                Object v=entries[i+1];
                archive.write(v instanceof String ? ((String)v).getBytes(StandardCharsets.UTF_8) : (byte[])v);
                archive.closeEntry();
            }
        }
    }
    private static void reject() throws Exception {
        try { Scanner.scan(apk); throw new AssertionError(); }
        catch (IOException expected) { /* rejected before parsing */ }
    }
    private static byte[] dex() throws IOException {
        ByteArrayOutputStream buf=new ByteArrayOutputStream();
        String s="Choose hero 🚀";
        new DataOutputStream(buf).writeUTF(s);
        byte[] text=buf.toByteArray();
        ByteBuffer d=ByteBuffer.allocate(116+text.length).order(ByteOrder.LITTLE_ENDIAN);
        d.put("dex\n039\0".getBytes(StandardCharsets.US_ASCII));
        d.putInt(32,d.capacity()).putInt(36,112).putInt(40,0x12345678);
        d.putInt(56,1).putInt(60,112).putInt(104,text.length).putInt(108,116);
        d.position(112);
        d.putInt(116).put((byte)s.length()).put(text,2,text.length-2).put((byte)0);
        return d.array();
    }
    private static Unit find(Scan s,String phrase) {
        for (Unit u:s.units) if (u.source.equals(phrase)) return u;
        throw new AssertionError(phrase);
    }
    public static void main(String[] args) throws Exception {
        apk=File.createTempFile("revanss-test",".apk");
        try {
            write("assets/bin/Data/story.json","{\"hero\":\"Save\\u0020game\",\"list\":[\"Start\",\"Options\"]}",
                "assets/text.properties","intro=Find the key\n# comment",
                "assets/info.xml","<!DOCTYPE x><x><string name='xx'>bad xml</string></x>",
                "res/values/strings.xml","<resources><string name='play'>Play game</string>"+
                    "<string name='no' translatable='false'>Hidden message</string></resources>",
                "res/layout/menu.xml","<View title='New game'/>",
                "lib/arm64-v8a/libunity.so","","classes.dex",dex());
            Scan s=Scanner.scan(apk);
            check(s.units.size()==7);
            check(s.summary.contains("Unity") && s.summary.contains("arm64-v8a") && s.summary.contains("Kısmi"));
            check(find(s,"Play game").key.equals("play") && find(s,"Play game").origin.equals("res"));
            check(find(s,"Choose hero 🚀").origin.equals("classes.dex"));
            check(find(s,"Save game").key.contains("hero"));
            check(find(s,"Find the key").origin.startsWith("assets/"));
            check(find(s,"New game").origin.equals("res/layout/menu.xml"));
            byte[] digest=MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(apk.toPath()));
            check(s.sha.equals(String.format("%064x",new java.math.BigInteger(1,digest))));
            Thread.currentThread().interrupt();
            try { Scanner.scan(apk); throw new AssertionError(); }
            catch (CancellationException expected) { Thread.interrupted(); }
            byte[] bad=dex();
            bad[115]=-1;
            write("classes.dex",bad,"resources.arsc",new byte[16],"assets/dialog.txt","Try again");
            Scan partial=Scanner.scan(apk);
            check(partial.units.size()==1 && partial.summary.contains("2 dosya"));
            for (String p:new String[]{"../evil","/absolute","C:/folder","folder\\item","abc//def","a/./b"}) {
                write(p,"test");
                reject();
            }
            write("assets/","", "assets","duplicate");
            reject();
            write("assets/huge.txt",new byte[4000000]);
            reject();
            Files.write(apk.toPath(),new byte[90]);
            reject();
            if (args.length>0) {
                Scan real=Scanner.scan(new File(args[0]));
                check(real.summary.contains("tr.revanss"));
                check(find(real,"Revanss Studio").origin.equals("res"));
                if (args.length>1 && "fixture".equals(args[1])) {
                    check(real.summary.contains("Türkçe kaynaklar") && real.summary.contains("SDK 35"));
                    check(real.units.size()==11);
                    check(find(real,"Rocket 🚀").key.equals("emoji"));
                    check(find(real,"こんにちは").origin.equals("res"));
                    check(find(real,"%1$d points").origin.equals("res"));
                    check(find(real,"Bold headline").origin.equals("resources.arsc"));
                    check(find(real,"Earth").key.endsWith("items:1"));
                    check(find(real,"%d gems").key.endsWith("cost:other"));
                    check(find(real,"Enter name").origin.equals("res/layout/example.xml"));
                }
            }
            System.out.println("ScannerTest OK");
        } finally { Files.deleteIfExists(apk.toPath()); }
    }
}
