package tr.revanss;

import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.zip.*;

public final class SplitTest {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }

    private static void reject(File out,String reason,File... inputs) throws Exception {
        byte[] saved=Files.readAllBytes(out.toPath());
        try {
            SplitMerge.merge(Arrays.asList(inputs),out);
            throw new AssertionError("Accepted "+Arrays.toString(inputs));
        } catch (IOException rejected) {
            if (!rejected.getMessage().contains(reason)) throw rejected;
            check(Arrays.equals(saved,Files.readAllBytes(out.toPath())));
        }
    }

    private static void archive(File dest,List<File> inputs,boolean obb) throws IOException {
        try (ZipOutputStream zip=new ZipOutputStream(new FileOutputStream(dest))) {
            for (File f:inputs) {
                zip.putNextEntry(new ZipEntry("splits/"+f.getName()));
                Files.copy(f.toPath(),zip);
                zip.closeEntry();
            }
            zip.putNextEntry(new ZipEntry(obb?"main.1.obb":"manifest.json"));
            zip.write("{}".getBytes("UTF-8"));
        }
    }

    public static void main(String[] args) throws Exception {
        File dir=new File(args[0]);
        File base=new File(dir,"base.apk"),de=new File(dir,"de.apk"),hdpi=new File(dir,"hdpi.apk"),
                abi=new File(dir,"abi.apk"),out=new File(dir,"merged.apk");
        List<File> set=Arrays.asList(abi,de,hdpi,base);
        SplitMerge.merge(set,out);
        byte[] first=Files.readAllBytes(out.toPath());
        Collections.reverse(set);
        SplitMerge.merge(set,out);
        check(Arrays.equals(first,Files.readAllBytes(out.toPath())));
        File archive=new File(dir,"input.xapk");
        archive(archive,set,false);
        check(SplitMerge.isArchive(archive) && !SplitMerge.isArchive(base));
        SplitMerge.merge(archive,out);
        check(Arrays.equals(first,Files.readAllBytes(out.toPath())));
        archive(archive,set,true);
        try { SplitMerge.merge(archive,out); throw new AssertionError(); }
        catch (IOException ex) { check(ex.getMessage().contains("OBB")); }
        archive(archive,Arrays.asList(base,de),false);
        try { SplitMerge.merge(archive,out); throw new AssertionError(); }
        catch (IOException ex) { check(ex.getMessage().contains("base__abi")); }
        check(Arrays.equals(first,Files.readAllBytes(out.toPath())));
        check(dir.listFiles(f -> f.getName().startsWith("part-")).length==0);
        archive(archive,set,false);
        Scan scan=Scanner.scan(out);
        check(scan.summary.contains("tr.revanss.fixture") && !scan.summary.contains("Bölünmüş"));
        boolean ok=false;
        for(Unit u:scan.units) if(u.key.equals("title") && u.source.equals("Play game")) {
            u.target="Oyuna başla";
            u.approved=ok=true;
        }
        check(ok);
        try(ZipFile file=new ZipFile(out)) {
            check(file.getEntry("lib/x86/libfixture.so")!=null);
            check(file.getEntry("assets/language.txt")!=null);
            check(file.getEntry("res/drawable-hdpi-v4/circle.xml")!=null);
            check(file.getEntry("META-INF/MANIFEST.MF")==null);
        }
        java.security.KeyStore store=java.security.KeyStore.getInstance("PKCS12");
        char[] pass="android".toCharArray();
        try(InputStream in=new FileInputStream("build/debug.jks")) { store.load(in,pass); }
        java.security.KeyStore.PrivateKeyEntry identity=(java.security.KeyStore.PrivateKeyEntry)
            store.getEntry("debug",new java.security.KeyStore.PasswordProtection(pass));
        File cached;
        try (InputStream in=new FileInputStream(archive); LocalFlow source=LocalFlow.prepare(in,dir)) {
            cached=source.file;
            check(source.merged);
            Scan original=source.scan();
            check(original.sha.equals(scan.sha));
            Store.save(dir,Store.copy(original));
            check(Store.load(new File(dir,original.sha+".rvs")).merged);
            check(Scanner.scan(base).incomplete);
            source.build(new File(dir,"merged-signed.apk"),original,identity);
            source.build(new File(dir,"merged-tr.apk"),scan,identity);
        }
        check(!cached.exists());
        File story=new File(dir,"story.apk"),sub=new File(dir,"story.config.tr.apk");
        File standalone=new File(dir,"feature.apk");
        SplitMerge.merge(Arrays.asList(sub,abi,story,base),standalone);
        try(ZipFile z=new ZipFile(standalone)){
            check(z.getEntry("assets/story.txt")!=null && z.getEntry("assets/subtitle.txt")!=null);
        }
        check(!Scanner.scan(standalone).incomplete);
        GameBuild.signMerged(standalone,new File(dir,"feature-signed.apk"),identity);
        SplitMerge.merge(Arrays.asList(new File(dir,"config.es.apk"),abi,base),standalone);
        reject(out,"Eksik üst modül",base,abi,sub);
        reject(out,"Ek DEX",base,abi,new File(dir,"extra.apk"));
        reject(out,"Ana APK eksik",hdpi,de,abi);
        reject(out,"base__abi",base,de,hdpi);
        reject(out,"yineleniyor",base,de,de,abi);
        reject(out,"sertifikaları",base,new File(dir,"other-signer.apk"),abi);
        reject(out,"sürüm kodu",base,new File(dir,"other-version.apk"));
        reject(out,"Paket adı",base,new File(dir,"other-package.apk"));
        reject(out,"Çakışan APK yolu",base,abi,de,new File(dir,"conflict.apk"));
        reject(out,"Ek DEX",base,abi,new File(dir,"code.apk"));
        reject(out,"imzası",base,abi,new File(dir,"raw-de.apk"));
        Thread.currentThread().interrupt();
        try { SplitMerge.merge(set,out); throw new AssertionError(); }
        catch(CancellationException cancelled) { Thread.interrupted(); }
        System.out.println("SplitTest OK");
    }
}
