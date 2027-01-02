package tr.revanss;

import java.io.*;
import java.security.KeyStore;
import java.util.function.Function;

/** Private cache copy. Keep at most the current input while Studio is open. */
final class LocalFlow implements Closeable {
    final File file;
    final boolean merged;
    private LocalFlow(File file, boolean merged) { this.file=file; this.merged=merged; }
    public void close() { file.delete(); }

    static LocalFlow prepare(InputStream input, File dir) throws Exception {
        File raw=File.createTempFile("scan",".apk",dir), output=null;
        try {
            try(OutputStream out=new FileOutputStream(raw)){GameBuild.copy(input,out);}
            if(!SplitMerge.isArchive(raw)) {
                LocalFlow source=new LocalFlow(raw,false);
                raw=null;
                return source;
            }
            output=File.createTempFile("scan",".apk",dir);
            SplitMerge.merge(raw,output);
            LocalFlow source=new LocalFlow(output,true);
            output=null;
            return source;
        } finally {
            if(raw!=null)raw.delete();
            if(output!=null)output.delete();
        }
    }

    Scan scan() throws Exception {
        Scan s=Scanner.scan(file);
        s.merged=merged;
        if(merged)s.summary+="\nYapılandırma APK’ları birleştirildi.";
        return s;
    }

    void build(File output, Scan s, KeyStore.PrivateKeyEntry key) throws Exception {
        for(Unit u:s.units) if(u.approved && u.writable()) {
            GameBuild.build(file,output,s,key);
            return;
        }
        if(!merged || !Scanner.scan(file).sha.equals(s.sha))
            throw new IOException("Projenin tüm parçalarını içeren arşivi seçin.");
        GameBuild.signMerged(file,output,key);
    }

    static int fill(Scan scan, Function<Unit,String> lookup) {
        int budget=4000000, count=0;
        for(Unit u:scan.units)budget-=u.target.length();
        for(Unit u:scan.units) {
            Scanner.check();
            if(u.approved || !u.target.isEmpty())continue;
            String t=lookup.apply(u);
            if(t==null || t.isEmpty() || t.length()>16384 || t.length()>budget)continue;
            u.target=t;
            budget-=t.length();
            count++;
        }
        return count;
    }

    static int approveClean(Scan scan) {
        int count=0;
        for(Unit u:scan.units) {
            Scanner.check();
            if(!u.writable() || u.approved || u.target.isEmpty())continue;
            if(u.origin.startsWith("Hermes:") && (!u.source.contains(" ") ||
                u.source.matches("(?s).*[/:_=<>@].*")))continue;
            if(Quality.errors(u).isEmpty() && Quality.warnings(u).isEmpty()) {
                u.approved=true;
                count++;
            }
        }
        return count;
    }
}
