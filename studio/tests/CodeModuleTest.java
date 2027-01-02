package tr.revanss;

import java.io.*;
import java.security.KeyStore;
import java.util.Arrays;

public final class CodeModuleTest {
    public static void main(String[] args)throws Exception{
        File dir=new File(args[0]),base=new File("build/game.apk");
        File out=new File(dir,"out.apk");
        try{
            SplitMerge.merge(Arrays.asList(base,new File(dir,"duplicate.apk")),out);
            throw new AssertionError("Duplicate class accepted");
        }catch(IOException expected){
            if(!expected.getMessage().contains("yinelenen DEX"))throw expected;
        }
        SplitMerge.merge(Arrays.asList(new File(dir,"story.apk"),base),out);
        Scan scan=Scanner.scan(out);
        assert !scan.incomplete;
        KeyStore store=KeyStore.getInstance("PKCS12");
        char[] pass="android".toCharArray();
        try(InputStream in=new FileInputStream("build/debug.jks")){store.load(in,pass);}
        KeyStore.PrivateKeyEntry key=(KeyStore.PrivateKeyEntry)
            store.getEntry("debug",new KeyStore.PasswordProtection(pass));
        GameBuild.signMerged(out,new File(dir,"merged.apk"),key);
    }
}
