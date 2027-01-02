package tr.revanss;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.*;

/**
 * Writes a new unsigned, single APK. Resource bytes and reviewed JSON or Hermes edits are supplied by
 * the caller. ZIP entries, including replaced or discarded ones, are checked
 * against their declared sizes and CRCs before the output file is committed.
 */
final class Repack {
    private static final int M=1048576, MAX=512*M;
    private static final Pattern SIGNATURE=Pattern.compile(
        "(?i)META-INF/(?:MANIFEST\\.MF|[^/]+\\.(?:SF|RSA|DSA|EC)|SIG-[^/]+)|stamp-cert-sha256");
    private final byte[] raw=new byte[65536], plain=new byte[65536];
    private final TreeMap<Integer,Integer> regions=new TreeMap<>();
    private final Set<String> paths=new HashSet<>();
    private long expanded;
    private int position, entries;
    private boolean manifest, table;

    static void write(File input, File output, byte[] resources) throws Exception {
        write(input,output,resources,Collections.emptyMap());
    }

    static void write(File input, File output, byte[] resources, Map<String,List<Unit>> edits) throws Exception {
        Scanner.check();
        check(!input.getCanonicalFile().equals(output.getCanonicalFile()));
        check(resources!=null && resources.length>=12 && resources.length<=32*M);
        ByteBuffer arsc=little(resources);
        check(arsc.getChar(0)==2 && arsc.getChar(2)>=12 && arsc.getInt(4)==resources.length);
        File temp=File.createTempFile("unsigned-", ".tmp", output.getAbsoluteFile().getParentFile());
        try {
            try (RandomAccessFile src=new RandomAccessFile(input,"r");
                 OutputStream dest=new BufferedOutputStream(new FileOutputStream(temp))) {
                new Repack().copy(src,dest,resources,new HashMap<>(edits));
            }
            Scanner.check();
            Files.move(temp.toPath(),output.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally { temp.delete(); }
    }

    private static ByteBuffer little(byte[] data) {
        return ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
    }
    private static void check(boolean ok) throws IOException {
        if (!ok) throw new IOException("APK bütünlük, biçim veya boyut denetimini geçemedi.");
    }
    private static ByteBuffer read(RandomAccessFile f,int offset,int size) throws IOException {
        byte[] bytes=new byte[size];
        f.seek(offset);
        f.readFully(bytes);
        return little(bytes);
    }
    private void copy(RandomAccessFile f,OutputStream out,byte[] resources,Map<String,List<Unit>> edits) throws Exception {
        check(f.length()>=22 && f.length()<=MAX);
        int length=(int)f.length(), size=Math.min(length,65557);
        ByteBuffer tail=read(f,length-size,size);
        int p=size-22;
        while (p>=0 && (tail.getInt(p)!=0x06054b50 || p+22+tail.getChar(p+20)!=size)) p--;
        check(p>=0 && tail.getInt(p+4)==0);
        int n=tail.getChar(p+10), bytes=tail.getInt(p+12), start=tail.getInt(p+16);
        check(n>=2 && n<=40000 && tail.getChar(p+8)==n && bytes>=46*n && bytes<=8*M &&
                start>=0 && (long)start+bytes==length-size+p);
        ByteBuffer dir=read(f,start,bytes);
        // Output central records omit extras and comments, so never exceed the input directory.
        ByteBuffer central=little(new byte[bytes]);
        for(int i=0;i<n;i++) {
            Scanner.check();
            check(dir.remaining()>=46 && dir.getInt()==0x02014b50);
            int base=dir.position()-4;
            int nameSize=dir.getChar(base+28), extra=dir.getChar(base+30), comment=dir.getChar(base+32);
            check(nameSize>0 && nameSize<=2048 && dir.getChar(base+34)==0);
            int next=base+46+nameSize+extra+comment;
            check(next<=dir.limit());
            byte[] name=new byte[nameSize];
            dir.position(base+46);
            dir.get(name);
            String path=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(name)).toString();
            validatePath(path);
            int flags=dir.getChar(base+8), method=dir.getChar(base+10), offset=dir.getInt(base+42);
            int crc=dir.getInt(base+16), packed=dir.getInt(base+20), unpacked=dir.getInt(base+24);
            check((flags&~0x80e)==0 && (method==8 || method==0 && packed==unpacked));
            check(packed>=0 && unpacked>=0 && unpacked<=256*M && unpacked<=1000L*packed
                && (expanded+=unpacked)<=1024L*M);
            check(offset>=0 && offset<=start-30-nameSize);
            ByteBuffer local=read(f,offset,30+nameSize);
            check(local.getInt()==0x04034b50 && local.getChar(6)==flags && local.getChar(8)==method &&
                    local.getChar(26)==nameSize);
            for (int k=0;k<nameSize;k++) check(local.get(30+k)==name[k]);
            if ((flags&8)==0) check(local.getInt(14)==crc && local.getInt(18)==packed && local.getInt(22)==unpacked);
            int data=offset+30+nameSize+local.getChar(28);
            check(data<=start-packed);
            int end=data+packed;
            if ((flags&8)!=0) {
                // Streaming ZIP writers defer CRC and sizes to the data descriptor.
                // Its optional signature must not be mistaken for an actual CRC.
                check(end<=start-12);
                ByteBuffer descriptor=read(f,end,Math.min(start-end,16));
                if (descriptor.getInt(0)==crc && descriptor.getInt(4)==packed &&
                        descriptor.getInt(8)==unpacked) end+=12;
                else {
                    check(descriptor.limit()==16 && descriptor.getInt(0)==0x08074b50 &&
                            descriptor.getInt(4)==crc && descriptor.getInt(8)==packed &&
                            descriptor.getInt(12)==unpacked);
                    end+=16;
                }
            }
            Map.Entry<Integer,Integer> prev=regions.floorEntry(offset);
            Integer after=regions.ceilingKey(offset);
            check((prev==null || prev.getValue()<=offset) && (after==null || after>=end));
            regions.put(offset,end);
            f.seek(data);
            boolean replace=path.equals("resources.arsc"), skip=SIGNATURE.matcher(path).matches();
            boolean binary=path.endsWith(".so"), isManifest=path.equals("AndroidManifest.xml");
            if (isManifest) check(unpacked>0 && unpacked<=2*M);
            if (replace) check(unpacked>=12 && unpacked<=24*M);
            byte[] xml=isManifest ? new byte[unpacked] : null;
            List<Unit> changes=edits.remove(path);
            if(changes!=null) {
                boolean hermes=path.equals("assets/index.android.bundle");
                check(hermes ? unpacked<=32*M : ReactText.accepts(path) && unpacked<=2*M);
                for(Unit u:changes) check(u.approved && u.origin.equals((hermes?"Hermes:":"RN:")+path));
                byte[] original=new byte[unpacked];
                verifyAndCopy(f,null,method,packed,unpacked,crc,false,original);
                byte[] changed=hermes ? Hermes.apply(path,original,changes) : ReactText.apply(path,original,changes);
                check(changed.length<=(hermes?32:2)*M);
                CRC32 sum=new CRC32();
                sum.update(changed);
                header(out,central,name,dir.getInt(base+12),0,(int)sum.getValue(),changed.length,changed.length,4);
                out.write(changed);
                dir.position(next);
                continue;
            }
            if (replace) {
                table=true;
                CRC32 updated=new CRC32();
                for (int j=0;j<resources.length;j+=raw.length) {
                    Scanner.check();
                    updated.update(resources,j,Math.min(raw.length,resources.length-j));
                }
                header(out,central,name,dir.getInt(base+12),0,(int)updated.getValue(),
                    resources.length,resources.length,4);
                out.write(resources);
            } else if (!skip) {
                header(out,central,name,dir.getInt(base+12),binary?0:method,crc,
                        binary?unpacked:packed,unpacked,binary?16384:4);
            }
            verifyAndCopy(f,skip||replace?null:out,method,packed,unpacked,crc,binary,xml);
            if (isManifest) {
                Scanner scanner=new Scanner();
                new AndroidData(xml,scanner).xml(true);
                if (!scanner.split.isEmpty()) throw new IOException("Eksik APK parçaları var. Tüm parçaları içeren arşivi seçin.");
                manifest=scanner.pkg.matches("[a-zA-Z0-9_.]{1,255}");
            }
            dir.position(next);
        }
        check(edits.isEmpty() && !dir.hasRemaining() && manifest && table && position<=MAX-central.position()-22);
        out.write(central.array(),0,central.position());
        out.write(little(new byte[22]).putInt(0x06054b50).putInt(0).putChar((char)entries)
                .putChar((char)entries).putInt(central.position()).putInt(position).putChar((char)0).array());
    }

    private void validatePath(String path) throws IOException {
        String key=path.endsWith("/") ? path.substring(0,path.length()-1) : path;
        check(key.length()<=512 && !key.trim().isEmpty() && paths.add(key) &&
                key.indexOf('\\')<0 && key.indexOf(':')<0);
        for (int i=0;i<key.length();i++) check(!Character.isISOControl(key.charAt(i)));
        for (String part:key.split("/",-1)) check(!part.isEmpty() && !part.equals(".") && !part.equals(".."));
    }

    // Use an Android alignment field only in the local header. Repeating page
    // padding in the central directory would cost up to 16 KiB per library.
    private void header(OutputStream out,ByteBuffer central,byte[] name,int time,int method,
                        int crc,int packed,int unpacked,int alignment) throws IOException {
        int base=position+30+name.length;
        int pad=method==0 ? (-base)&(alignment-1) : 0;
        while (pad!=0 && pad<6) pad+=alignment;
        check((long)base+pad+packed<=MAX);
        ByteBuffer h=little(new byte[30+name.length+pad]);
        h.putInt(0x04034b50).putChar((char)20).putChar((char)0x800).putChar((char)method)
            .putInt(time).putInt(crc).putInt(packed).putInt(unpacked).putChar((char)name.length)
            .putChar((char)pad).put(name);
        if (pad>0) h.putChar((char)0xd935).putChar((char)(pad-4)).putChar((char)alignment);
        out.write(h.array());
        central.putInt(0x02014b50).putChar((char)20).put(h.array(),4,24)
            .putLong(0).putInt(0).putInt(position).put(name);
        entries++;
        position=base+pad+packed;
    }

    private void verifyAndCopy(RandomAccessFile f,OutputStream out,int method,int packed,
                               int size,int expected,boolean store,byte[] xml) throws Exception {
        CRC32 crc=new CRC32();
        Inflater inflater=method==8 ? new Inflater(true) : null;
        int count=0;
        try {
            while (packed>0) {
                Scanner.check();
                int n=Math.min(packed,raw.length);
                f.readFully(raw,0,n);
                packed-=n;
                if (out!=null && !store) out.write(raw,0,n);
                if (inflater!=null) inflater.setInput(raw,0,n);
                do {
                    Scanner.check();
                    int got=inflater==null?n:inflater.inflate(plain);
                    byte[] data=inflater==null?raw:plain;
                    check(count+got<=size);
                    crc.update(data,0,got);
                    if (xml!=null) System.arraycopy(data,0,xml,count,got);
                    if (out!=null && store) out.write(data,0,got);
                    count+=got;
                    if (inflater==null) break;
                    if (inflater.finished()) {
                        check(packed==0 && inflater.getRemaining()==0);
                        break;
                    }
                    check(got>0 || (inflater.needsInput() && packed>0));
                } while (!inflater.needsInput() || packed==0);
            }
            check((inflater==null || inflater.finished()) && count==size && (int)crc.getValue()==expected);
        } finally {
            if (inflater!=null) inflater.end();
        }
    }
}
