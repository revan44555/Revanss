package tr.revanss;

import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.zip.*;

public final class LocalizeTest {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    private static byte[] read(ZipFile z,String path) throws IOException {
        ZipEntry e=z.getEntry(path);
        byte[] bytes=new byte[(int)e.getSize()];
        try (DataInputStream in=new DataInputStream(z.getInputStream(e))) { in.readFully(bytes); }
        return bytes;
    }
    private static void reject(byte[] table,Scan s) throws Exception {
        try { Localize.apply(table,s); throw new AssertionError("unexpected success"); }
        catch (IOException expected) { }
    }

    // Independent check of the dense, unstyled tr entries generated for this fixture.
    private static Set<String> tr(byte[] table) {
        ByteBuffer b=ByteBuffer.wrap(table).order(ByteOrder.LITTLE_ENDIAN);
        AndroidData r=new AndroidData(table,new Scanner());
        AndroidData.Block first=r.new Block(b.getChar(2),table.length);
        AndroidData.Pool pool=r.new Pool(first);
        AndroidData.Block pkg=r.new Block(first.end,table.length);
        Set<String> values=new HashSet<>();
        int found=0;
        for (int p=pkg.content;p<pkg.end;p+=b.getInt(p+4)) {
            if (b.getChar(p)!=513 || b.getChar(p+28)!=0x7274) continue;
            found++;
            int count=b.getInt(p+12),data=p+b.getInt(p+16);
            for (int i=0;i<count;i++) {
                int offset=b.getInt(p+b.getChar(p+2)+4*i);
                if (offset!=-1) values.add(pool.get(b.getInt(data+offset+12)));
            }
        }
        check(found==1);
        return values;
    }
    public static void main(String[] args) throws Exception {
        byte[] original;
        try (ZipFile z=new ZipFile(args[0])) {
            original=read(z,"resources.arsc");
        }
        byte[] untouched=original.clone();
        Scan s=Scanner.scan(new File(args[0]));
        Unit score=null, title=null;
        for (Unit u:s.units) {
            if (u.key.equals("score")) score=u;
            if (u.key.equals("title")) title=u;
        }
        check(score!=null && title!=null);
        Unit dex=new Unit("other","Next turn","classes.dex");
        dex.approved=true;
        dex.target="Sonraki tur";
        s.units.add(dex);
        reject(original,s);
        score.approved=true;
        score.target="Puan";
        reject(original,s);
        score.target="Puan: %1$d";
        Unit stale=new Unit("score","Old score: %1$d","res");
        stale.approved=true;
        stale.target=score.target;
        Scan mismatch=new Scan();
        mismatch.units.add(stale);
        reject(original,mismatch);
        s.units.add(stale);
        reject(original,s);
        s.units.remove(stale);
        reject(Arrays.copyOf(original,original.length-4),s);
        title.target="Deneme 🎯";
        title.approved=true;
        byte[] first=Localize.apply(original,s);
        check(Arrays.equals(original,untouched));
        check(tr(first).equals(new HashSet<>(Arrays.asList(score.target,title.target))));
        title.approved=false;
        score.target="Yeni Puan: %1$d";
        byte[] second=Localize.apply(first,s);
        check(tr(second).equals(new HashSet<>(Arrays.asList(score.target,title.target))));
        try (ZipFile z=new ZipFile(args[0]);
             ZipOutputStream out=new ZipOutputStream(new FileOutputStream(args[1]))) {
            Enumeration<? extends ZipEntry> entries=z.entries();
            while (entries.hasMoreElements()) {
                String name=entries.nextElement().getName();
                out.putNextEntry(new ZipEntry(name));
                out.write("resources.arsc".equals(name)?second:read(z,name));
                out.closeEntry();
            }
        }
        Scan result=Scanner.scan(new File(args[1]));
        check(result.summary.contains("Türkçe kaynaklar"));
        check(result.units.size()==s.units.size()-1);
        for (int i=0;i<result.units.size();i++) {
            check(s.units.get(i).key.equals(result.units.get(i).key));
            check(s.units.get(i).source.equals(result.units.get(i).source));
        }
        System.out.println("LocalizeTest OK");
    }
}
