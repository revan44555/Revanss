package tr.revanss;

import com.android.apksig.ApkVerifier;
import java.io.*;
import java.nio.file.Files;
import java.security.KeyStore;
import java.util.*;
import java.util.zip.*;

public final class BuildIntegrationTest {
    private static final String PATH="assets/index.android.bundle";

    private static void verify(File apk,KeyStore.PrivateKeyEntry key) throws Exception {
        ApkVerifier.Result result=new ApkVerifier.Builder(apk).setMinCheckedPlatformVersion(26).build().verify();
        if(!result.isVerified() || !result.isVerifiedUsingV2Scheme() || !result.isVerifiedUsingV3Scheme()
            || !result.getSignerCertificates().contains(key.getCertificate()))
            throw new AssertionError("Signature or signer mismatch");
    }

    private static void reject(File apk,File output,Scan scan,KeyStore.PrivateKeyEntry key) throws Exception {
        byte[] before=Files.readAllBytes(output.toPath());
        try {
            GameBuild.build(apk,output,scan,key);
            throw new AssertionError("Invalid build succeeded");
        } catch(IOException expected) {
            if(!Arrays.equals(before,Files.readAllBytes(output.toPath())))
                throw new AssertionError("Previous output changed");
        }
    }

    public static void main(String[] args) throws Exception {
        KeyStore ks=KeyStore.getInstance("PKCS12");
        char[] password="android".toCharArray();
        try(InputStream in=new FileInputStream(args[0])) { ks.load(in,password); }
        KeyStore.PrivateKeyEntry key=(KeyStore.PrivateKeyEntry)ks.getEntry("local",new KeyStore.PasswordProtection(password));
        File input=new File(args[1],"hermes.apk");
        File signed=new File(args[1],"hermes-tr.apk");
        try(ZipFile zip=new ZipFile("build/game.apk");
            ZipOutputStream out=new ZipOutputStream(new FileOutputStream(input))) {
            for(ZipEntry e:Collections.list(zip.entries())) {
                if(e.getName().startsWith("META-INF/"))continue;
                out.putNextEntry(new ZipEntry(e.getName()));
                try(InputStream in=zip.getInputStream(e)) { GameBuild.copy(in,out); }
                out.closeEntry();
            }
            out.putNextEntry(new ZipEntry(PATH));
            out.write(HermesWriteTest.writableFixture());
            out.closeEntry();
        }
        Scan project=Scanner.scan(input);
        GameBuild.signMerged(input,signed,key);
        verify(signed,key);
        try(ZipFile original=new ZipFile(input); ZipFile merged=new ZipFile(signed)) {
            for(ZipEntry entry:Collections.list(original.entries()))
                if(entry.getCrc()!=merged.getEntry(entry.getName()).getCrc())
                    throw new AssertionError("Merge-only build changed "+entry.getName());
        }
        reject(input,signed,project,key);
        Map<String,Unit> rows=new HashMap<>();
        for(Unit u:project.units) if(u.hermes())rows.put(u.key,u);
        Unit first=rows.get("hbc:1"), second=rows.get("hbc:2");
        if(first==null || second==null || !first.writable() || !second.writable())
            throw new AssertionError("Missing dialogue");
        first.approved=true;
        first.target="Aç %1$s";
        reject(input,signed,project,key);
        first.target="Lütfen kapıyı aç.";
        second.target="Onaysız metin.";
        GameTest.translate(project,new FileInputStream("demo/translations.tsv"));
        GameBuild.build(input,signed,project,key);
        verify(signed,key);
        Map<String,String> rebuilt=new HashMap<>();
        for(Unit u:Scanner.scan(signed).units) if(u.hermes())rebuilt.put(u.key,u.source);
        if(!first.target.equals(rebuilt.get(first.key)) || !second.source.equals(rebuilt.get(second.key)))
            throw new AssertionError("Approved dialogue round trip failed");
        if(!Scanner.scan(input).sha.equals(project.sha)) throw new AssertionError("Source changed");
        Unit injected=new Unit("hbc:0","Hidden code",first.origin);
        injected.approved=true;
        injected.target="Gizli kod";
        project.units.add(injected);
        reject(input,signed,project,key);
        System.out.println("BuildIntegrationTest OK");
    }
}
