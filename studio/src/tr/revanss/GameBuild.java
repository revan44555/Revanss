package tr.revanss;

import com.android.apksig.ApkSigner;
import com.android.apksig.ApkVerifier;
import java.io.*;
import java.nio.file.*;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.zip.*;

final class GameBuild {
    static final int LIMIT=512*1024*1024;
    static void copy(InputStream in,OutputStream out) throws IOException {
        if(in==null||out==null)throw new IOException("Dosya açılamadı.");
        byte[] buffer=new byte[65536];
        long length=0;
        for(int n;(n=in.read(buffer))!=-1;) {
            Scanner.check();
            if((length+=n)>LIMIT)throw new IOException("APK 512 MiB sınırını aşıyor.");
            out.write(buffer,0,n);
        }
    }
    static void build(File input, File result, Scan project, KeyStore.PrivateKeyEntry identity) throws Exception {
        if(input.getCanonicalFile().equals(result.getCanonicalFile()))throw new IOException("Ayrı bir çıktı seçin.");
        Scan source=Scanner.scan(input);
        if(!source.sha.equals(project.sha))throw new IOException("Kaynak APK değişmiş. Projeyi oluşturduğunuz dosyayı seçin.");
        // An imported project must not be able to turn arbitrary code literals into dialogue.
        Map<String,String> dialogue=new HashMap<>();
        for(Unit row:source.units) if(row.hermes()) dialogue.put(row.key,row.source);
        int count=0;
        Map<String,List<Unit>> edits=new HashMap<>();
        for(Unit u:project.units) {
            Scanner.check();
            if(!u.approved||!u.writable())continue;
            if(!Quality.errors(u).isEmpty())throw new IOException("Hatalı çeviri: "+u.key);
            if(u.hermes() && !u.source.equals(dialogue.remove(u.key)))
                throw new IOException("Hermes metni kaynakla eşleşmiyor: "+u.key);
            if(u.hermes() || u.origin.startsWith("RN:"))
                edits.computeIfAbsent(u.origin.substring(u.origin.indexOf(':')+1),k->new ArrayList<>()).add(u);
            else count++;
        }
        if(count==0 && edits.isEmpty())throw new IOException("Önce bir Android, Hermes veya JSON metni onaylayın.");
        packageAndSign(input,result,count==0?null:project,edits,identity);
    }

    // Explicit merge-only path. Ordinary translation builds still require approved rows.
    static void signMerged(File input,File result,KeyStore.PrivateKeyEntry identity) throws Exception {
        if(input.getCanonicalFile().equals(result.getCanonicalFile()))throw new IOException("Ayrı bir çıktı seçin.");
        Scanner.scan(input);
        packageAndSign(input,result,null,Collections.emptyMap(),identity);
    }

    private static void packageAndSign(File input,File result,Scan resources,Map<String,List<Unit>> edits,
                                       KeyStore.PrivateKeyEntry identity) throws Exception {
        File dir=result.getAbsoluteFile().getParentFile();
        File unsigned=File.createTempFile("unsigned-",".apk",dir);
        File signed=null;
        try {
            Repack.write(input,unsigned,localized(input,resources),edits);
            signed=File.createTempFile("signed-",".apk",dir);
            Scanner.check();
            X509Certificate cert=(X509Certificate)identity.getCertificate();
            ApkSigner.SignerConfig signer=new ApkSigner.SignerConfig.Builder("REVANSS",
                identity.getPrivateKey(),Collections.singletonList(cert)).build();
            new ApkSigner.Builder(Collections.singletonList(signer)).setInputApk(unsigned)
                .setOutputApk(signed).setMinSdkVersion(26).setV1SigningEnabled(false)
                .setV2SigningEnabled(true).setV3SigningEnabled(true).setV4SigningEnabled(false)
                .setAlignmentPreserved(true).setLibraryPageAlignmentBytes(16384).build().sign();
            Scanner.check();
            ApkVerifier.Result verified=new ApkVerifier.Builder(signed).setMinCheckedPlatformVersion(26).build().verify();
            if(!verified.isVerified()||!verified.isVerifiedUsingV2Scheme()||!verified.isVerifiedUsingV3Scheme()
                ||!verified.getSignerCertificates().contains(cert))
                throw new IOException("APK imzası doğrulanamadı.");
            if(signed.length()>LIMIT)throw new IOException("Üretilen APK çok büyük.");
            Scanner.check();
            Files.move(signed.toPath(),result.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally {
            if(signed!=null)signed.delete();
            unsigned.delete();
        }
    }
    private static byte[] localized(File input,Scan s) throws Exception {
        try(ZipFile file=new ZipFile(input)){
            ZipEntry entry=file.getEntry("resources.arsc");
            if(entry==null||entry.getSize()<=0||entry.getSize()>24*1024*1024)
                throw new IOException("Uygun Android kaynak tablosu bulunamadı.");
            byte[] table=new byte[(int)entry.getSize()];
            try(DataInputStream in=new DataInputStream(file.getInputStream(entry))){
                in.readFully(table);
                if(in.read()!=-1)throw new IOException("Kaynak boyutu geçersiz.");
            }
            return s==null?table:Localize.apply(table,s);
        }
    }
}
