package tr.revanss;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.zip.*;

public final class RepackTest {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    private static byte[] bytes(ZipFile zip,String name) throws IOException {
        try(InputStream stream=zip.getInputStream(zip.getEntry(name))) {
            byte[] data=new byte[(int)zip.getEntry(name).getSize()];
            new DataInputStream(stream).readFully(data);
            check(stream.read()==-1);
            return data;
        }
    }
    private static void put(ZipOutputStream z,String name,byte[] b) throws IOException {
        z.putNextEntry(new ZipEntry(name));
        z.write(b);
        z.closeEntry();
    }
    private static void reject(File src,File dst,byte[] table) throws Exception {
        byte[] before=Files.readAllBytes(dst.toPath());
        try { Repack.write(src,dst,table); throw new AssertionError(); }
        catch (IOException expected) { check(Arrays.equals(before,Files.readAllBytes(dst.toPath()))); }
    }
    public static void main(String[] args) throws Exception {
        File src=new File(args.length==0?"build/revanss.apk":args[0]);
        File output=args.length>1?new File(args[1]):File.createTempFile("repack",".apk");
        File sample=File.createTempFile("repack-input",".apk");
        byte[] manifest, table;
        String lib="lib/arm64-v8a/libtest.so", meta="META-INF/services/service";
        try {
            try (ZipFile z=new ZipFile(src)) {
                manifest=bytes(z,"AndroidManifest.xml");
                table=bytes(z,"resources.arsc");
                Repack.write(src,output,table);
                try (ZipFile result=new ZipFile(output)) {
                    for (Enumeration<? extends ZipEntry> it=z.entries();it.hasMoreElements();) {
                        String name=it.nextElement().getName();
                        if (name.matches("META-INF/[^/]+\\.(RSA|EC|DSA|SF|MF)")) check(result.getEntry(name)==null);
                        else check(Arrays.equals(bytes(result,name),bytes(z,name)));
                    }
                }
            }
            byte[] binary=new byte[240000];
            new Random(10).nextBytes(binary);
            try(ZipOutputStream z=new ZipOutputStream(new FileOutputStream(sample))) {
                put(z,"AndroidManifest.xml",manifest);
                put(z,"resources.arsc",new byte[12]);
                put(z,"META-INF/one.EC",new byte[]{1});
                put(z,"META-INF/two.DSA",new byte[]{1});
                put(z,"stamp-cert-sha256",new byte[]{1});
                put(z,meta,binary);
                put(z,"assets/örnek.txt","Yazı".getBytes(StandardCharsets.UTF_8));
                put(z,lib,binary);
                put(z,"empty/",new byte[0]);
            }
            Repack.write(sample,output,table);
            try(ZipFile z=new ZipFile(output)) {
                check(Arrays.equals(bytes(z,"resources.arsc"),table));
                check(z.getEntry("resources.arsc").getMethod()==0);
                check(Arrays.equals(bytes(z,meta),binary));
                check(z.getEntry(lib).getMethod()==0 && Arrays.equals(bytes(z,lib),binary));
                check(z.getEntry("empty/").isDirectory());
                check(z.size()==6);
            }
            try(RandomAccessFile f=new RandomAccessFile(output,"r")) {
                int n=0;
                while (Integer.reverseBytes(f.readInt())==0x04034b50) {
                    f.skipBytes(14);
                    int size=Integer.reverseBytes(f.readInt());
                    f.skipBytes(4);
                    byte[] name=new byte[Short.reverseBytes(f.readShort())&65535];
                    int extra=Short.reverseBytes(f.readShort())&65535;
                    f.readFully(name);
                    f.skipBytes(extra);
                    String path=new String(name,StandardCharsets.UTF_8);
                    if (path.equals(lib) || path.equals("resources.arsc")) {
                        check(f.getFilePointer()%(path.equals(lib)?16384:4)==0);
                        n++;
                    }
                    f.skipBytes(size);
                }
                check(n==2);
            }
            reject(sample,sample,table);
            byte[] damaged=Files.readAllBytes(sample.toPath());
            for(int i=0;i+46<damaged.length;i++) {
                if(damaged[i]==80 && damaged[i+1]==75 && damaged[i+2]==1 && damaged[i+3]==2) {
                    damaged[i+16]^=1;
                    break;
                }
            }
            Files.write(sample.toPath(),damaged);
            reject(sample,output,table);
            try(ZipOutputStream z=new ZipOutputStream(new FileOutputStream(sample))) {
                put(z,"AndroidManifest.xml",manifest);
                put(z,"resources.arsc",table);
                put(z,"../other",binary);
            }
            reject(sample,output,table);
            Thread.currentThread().interrupt();
            try { Repack.write(src,output,table); throw new AssertionError(); }
            catch (CancellationException expected) { Thread.interrupted(); }
            System.out.println("RepackTest OK");
        } finally {
            Files.deleteIfExists(sample.toPath());
            if(args.length<=1) Files.deleteIfExists(output.toPath());
        }
    }
}
