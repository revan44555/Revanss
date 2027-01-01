package tr.revanss;

import tr.revanss.AndroidData.Block;
import tr.revanss.AndroidData.Pool;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Adds a generic Turkish configuration to a single-package resource table.
 * Only append to the global pool: every pre-existing string ID, span and
 * reference remains valid. Existing configurations other than tr are untouched.
 */
final class Localize {
    private static final int M = 1024*1024, TYPE = 0x201, SPEC = 0x202;
    private static final int CONFIG_LOCALE = 4, NO_ENTRY = -1;
    private final AndroidData reader;
    private final byte[] src;
    private final ByteBuffer input;
    private Block root, pkg, global, spec, defaults, tr;
    private Pool values, names;
    private int slots, id;
    private final Map<Integer,Integer> changes = new LinkedHashMap<>();
    private final Map<String,Integer> additions = new LinkedHashMap<>();

    static byte[] apply(byte[] arsc, Scan s) throws Exception {
        check(arsc!=null && arsc.length<=24*M,"Kaynak tablosu boyutu desteklenmiyor.");
        try {
            Localize loc=new Localize(arsc);
            loc.select(s);
            byte[] result=loc.write();
            new Localize(result).verify(loc);
            return result;
        } catch (IndexOutOfBoundsException | IllegalArgumentException | BufferOverflowException ex) {
            throw new IOException("Bozuk veya desteklenmeyen Android kaynak tablosu.",ex);
        }
    }

    private static void check(boolean ok, String reason) throws IOException {
        if (!ok) throw new IOException(reason);
    }
    private static void valid(boolean ok) throws IOException {
        check(ok,"Kaynak tablosu güvenle güncellenemedi.");
    }
    private int u8(int p) { return src[p]&255; }
    private int u16(int p) { return input.getChar(p); }
    private int i32(int p) { return input.getInt(p); }

    private Localize(byte[] arsc) throws IOException {
        src=arsc;
        input=ByteBuffer.wrap(src).order(ByteOrder.LITTLE_ENDIAN);
        reader=new AndroidData(src,new Scanner());
        root=reader.new Block(0,src.length);
        valid(root.type==2 && root.content>=12 && root.end==src.length);
        check(i32(8)==1,"Yalnız tek paketli APK destekleniyor.");
        for (int p=root.content;p<root.end;) {
            Block child=reader.new Block(p,root.end);
            if (child.type==1) { valid(global==null); global=child; }
            if (child.type==512) { valid(pkg==null); pkg=child; }
            p=child.end;
        }
        valid(global!=null && pkg!=null && global.end<=pkg.start && pkg.content-pkg.start>=284);
        values=reader.new Pool(global);
        Block typePool=pkg.at(268), namePool=pkg.at(276);
        Pool kinds=reader.new Pool(typePool);
        names=reader.new Pool(namePool);
        valid(kinds.count<=255);
        for (int k=0;k<kinds.count;k++) {
            if ("string".equals(kinds.get(k))) { valid(id==0); id=k+1; }
        }
        check(id!=0,"APK içinde Android metin kaynağı yok.");
        for (int p=pkg.content;p<pkg.end;) {
            Block chunk=reader.new Block(p,pkg.end);
            if (chunk.type==SPEC || chunk.type==TYPE) {
                valid(chunk.content>=p+16);
                if (u8(p+8)==id) {
                    if (chunk.type==SPEC) {
                        valid(spec==null);
                        spec=chunk;
                        slots=i32(p+12);
                        valid(slots>0 && slots<=65536 && chunk.end-chunk.content>=4*slots);
                    } else {
                        valid(spec!=null && chunk.content>=p+32);
                        int size=i32(p+20);
                        valid(size>=12 && size<=chunk.content-p-20);
                        boolean generic=true;
                        for (int j=p+24;j<p+20+size;j++)
                            if (j!=p+28 && j!=p+29 && u8(j)!=0) generic=false;
                        if (generic && u16(p+28)==0) { valid(defaults==null); defaults=chunk; }
                        if (generic && u8(p+28)=='t' && u8(p+29)=='r') { valid(tr==null); tr=chunk; }
                    }
                }
            }
            p=chunk.end;
        }
        check(defaults!=null,"Varsayılan Android metinleri bulunamadı.");
        int first=Math.min(defaults.start,tr==null?defaults.start:tr.start);
        valid(typePool.end<=first && namePool.end<=first && spec.end<=first);
    }

    private int entries(Block type) throws IOException {
        int offset=i32(type.start+16);
        valid(offset>=type.content-type.start && offset<=type.end-type.start && offset%4==0);
        return type.start+offset;
    }

    /** Convert sparse, 16-bit and ordinary indexes into resource-ID order. */
    private int[] offsets(Block type) throws IOException {
        int[] result=new int[slots];
        Arrays.fill(result,NO_ENTRY);
        if (type==null) return result;
        int flags=u8(type.start+9), n=i32(type.start+12), start=entries(type);
        valid(flags<=2 && n>=0 && n<=slots && (flags==2?2:4)*n<=start-type.content);
        for (int i=0;i<n;i++) {
            int p=type.content+4*i;
            int slot=i;
            int rel;
            if (flags==1) {
                slot=u16(p);
                rel=4*u16(p+2);
            } else if (flags==2) {
                int off=u16(type.content+2*i);
                rel=off==65535?NO_ENTRY:off*4;
            } else rel=i32(p);
            if (rel==NO_ENTRY) continue;
            valid(slot<slots && result[slot]==NO_ENTRY && rel>=0 && rel%4==0 && rel<=type.end-start-8);
            result[slot]=rel;
        }
        return result;
    }

    private void select(Scan s) throws IOException {
        Map<String,Unit> approved=new HashMap<>();
        int chars=0;
        for (Unit unit:s.units) {
            if (!unit.approved || !"res".equals(unit.origin)) continue;
            check(Quality.errors(unit).isEmpty(),"Onaylı metnin doğrulaması başarısız: "+unit.key);
            check(approved.put(unit.key,unit)==null,"Yinelenen kaynak: "+unit.key);
            chars+=unit.target.length();
            check(chars<=1000000 && approved.size()<=5000,"Çeviri boyutu sınırı aşıldı.");
        }
        check(!approved.isEmpty(),"En az bir Android metnini (res) onaylayın.");
        int[] source=offsets(defaults);
        int data=entries(defaults);
        Set<String> matched=new HashSet<>();
        for (int i=0;i<slots;i++) {
            Scanner.check();
            if (source[i]==NO_ENTRY) continue;
            int p=data+source[i], flags=u8(p+2);
            boolean compact=(flags&8)!=0;
            int key=compact?u16(p):i32(p+4);
            String name=names.get(key);
            Unit unit=approved.get(name);
            if (unit==null) continue;
            check(matched.add(name),"Birden çok kimliğe ait kaynak: "+name);
            int v=compact?p:p+u16(p);
            valid((flags&1)==0 && v<=defaults.end-8 && (compact || v>=p+8) && u8(v+3)==3);
            int value=i32(v+4);
            check(unit.source.equals(values.get(value)) && !values.styled(value),"Kaynak değişmiş: "+name);
            if (!additions.containsKey(unit.target)) additions.put(unit.target,values.count+additions.size());
            changes.put(i,key);
            targets.put(i,additions.get(unit.target));
        }
        check(changes.size()==approved.size(),"Onaylanan metinler bu APK ile eşleşmiyor.");
    }

    private final Map<Integer,Integer> targets = new HashMap<>();

    /** Reopen emitted chunks and confirm both original and translated entries before signing. */
    private void verify(Localize original) throws IOException {
        valid(tr!=null && slots==original.slots && id==original.id);
        int[] index=offsets(tr);
        int data=entries(tr);
        int old=original.defaults.start;
        valid(defaults.end-defaults.start==original.defaults.end-old);
        for (int i=defaults.start;i<defaults.end;i++) valid(src[i]==original.src[old++]);
        for (Map.Entry<Integer,Integer> change:original.changes.entrySet()) {
            Scanner.check();
            int slot=change.getKey();
            valid(index[slot]!=NO_ENTRY);
            int pos=data+index[slot];
            valid(pos<=tr.end-16 && i32(pos+4)==change.getValue() && i32(pos+12)==original.targets.get(slot));
            valid((i32(spec.content+4*slot)&CONFIG_LOCALE)!=0);
        }
        for (Map.Entry<String,Integer> added:original.additions.entrySet()) {
            valid(added.getKey().equals(values.get(added.getValue(),32768)));
        }
    }

    private static void length8(ByteArrayOutputStream out,int n) throws IOException {
        check(n<32768,"Türkçe metin Android dize sınırını aşıyor.");
        if (n>=128) out.write(128|(n>>8));
        out.write(n);
    }
    private static void encode(ByteArrayOutputStream out,String text,boolean utf8) throws IOException {
        if (utf8) {
            // aapt2's modified UTF-8 represents a supplementary character with two surrogate triples.
            ByteArrayOutputStream encoded=new ByteArrayOutputStream();
            new DataOutputStream(encoded).writeUTF(text);
            byte[] bytes=encoded.toByteArray();
            length8(out,text.length());
            length8(out,bytes.length-2);
            out.write(bytes,2,bytes.length-2);
            out.write(0);
        } else {
            out.write(text.length());
            out.write(text.length()>>8);
            out.write(text.getBytes(StandardCharsets.UTF_16LE));
            out.write(0);
            out.write(0);
        }
    }

    private byte[] write() throws IOException {
        ByteArrayOutputStream text=new ByteArrayOutputStream();
        int[] offsets=new int[additions.size()];
        int n=0;
        for (String target:additions.keySet()) {
            offsets[n++]=values.limit-values.data+text.size();
            encode(text,target,values.utf8);
        }
        while (text.size()%4!=0) text.write(0);
        int poolGrowth=4*n+text.size();
        int replace=tr==null?defaults.end:tr.start;
        int resume=tr==null?replace:tr.end;
        int[] index=offsets(tr);
        int keep=tr==null?0:tr.end-entries(tr);
        int header=defaults.content-defaults.start;
        int newLength=header+4*slots+keep+changes.size()*16;
        int packageGrowth=newLength-(resume-replace);
        int size=src.length+poolGrowth+packageGrowth;
        check(size<=24*M,"Türkçe kaynak tablosu 24 MiB sınırını aşıyor.");
        ByteBuffer out=ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
        // Preserve the style index and span data on either side of string data.
        int afterIndex=values.index+values.count*4;
        out.put(src,0,afterIndex);
        for (int offset:offsets) out.putInt(offset);
        out.put(src,afterIndex,values.limit-afterIndex);
        out.put(text.toByteArray());
        out.put(src,values.limit,replace-values.limit);
        out.putInt(root.start+4,size);
        out.putInt(global.start+4,global.end-global.start+poolGrowth);
        out.putInt(global.start+8,values.count+n);
        out.putInt(global.start+16,i32(global.start+16)&~1); // no longer sorted
        out.putInt(global.start+20,i32(global.start+20)+n*4);
        if (i32(global.start+24)!=0) out.putInt(global.start+24,i32(global.start+24)+poolGrowth);
        out.putInt(pkg.start+poolGrowth+4,pkg.end-pkg.start+packageGrowth);
        if (tr==null && u16(spec.start+10)>0) {
            valid(u16(spec.start+10)<65535);
            out.putShort(spec.start+poolGrowth+10,(short)(u16(spec.start+10)+1));
        }
        int base=out.position();
        out.put(src,defaults.start,header);
        out.putInt(base+4,newLength);
        out.put(base+9,(byte)0);
        out.putInt(base+12,slots);
        out.putInt(base+16,header+slots*4);
        out.put(base+28,(byte)'t');
        out.put(base+29,(byte)'r');
        int table=out.position();
        for (int v:index) out.putInt(v);
        int data=out.position();
        if (keep!=0) out.put(src,entries(tr),keep);
        for (Map.Entry<Integer,Integer> entry:changes.entrySet()) {
            int i=entry.getKey(), config=spec.content+4*i;
            out.putInt(config+poolGrowth,i32(config)|CONFIG_LOCALE);
            out.putInt(table+4*i,out.position()-data);
            out.putInt(8).putInt(entry.getValue()); // ResTable_entry, no flags
            out.putInt(0x03000008).putInt(targets.get(i)); // Res_value, TYPE_STRING
        }
        out.put(src,resume,src.length-resume);
        valid(!out.hasRemaining());
        return out.array();
    }
}
