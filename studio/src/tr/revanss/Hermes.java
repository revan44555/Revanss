package tr.revanss;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.security.MessageDigest;

/** HBC 98 literal reader and relocator. Does not interpret instructions or load JS. */
final class Hermes {
    private static final int M=1024*1024, HEADER=128, FUNCTION=12;
    private static final long MAGIC=0x1f1903c103bc1fc6L;

    private static void check(boolean condition) throws IOException {
        if (!condition) throw new IOException("Hermes 98 dize tablosu bozuk veya sınırı aşıyor.");
    }

    private static int advance(int start,int count,int width,int limit) throws IOException {
        check(count>=0 && (long)count*width<=limit-start);
        return start+count*width;
    }

    static List<Unit> read(String path,byte[] data) throws Exception {
        List<Unit> found=new ArrayList<>();
        String origin="Hermes:"+path;
        visit(path,data,(id,text)->found.add(new Unit("hbc:"+id,text,origin)));
        return found;
    }

    private interface Visitor { void accept(int id,String text) throws IOException; }

    private static void visit(String path,byte[] data,Visitor visitor) throws Exception {
        Scanner.check();
        check(path!=null && data!=null && data.length>=HEADER && data.length<=32*M);
        ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        if (b.getLong(0)!=MAGIC || b.getInt(8)!=98)
            throw new IOException("Yalnızca Hermes bytecode sürüm 98 destekleniyor.");
        check(b.getInt(32)==data.length);
        int functions=b.getInt(40), runs=b.getInt(44), identifiers=b.getInt(48);
        int strings=b.getInt(52), extended=b.getInt(56), bytes=b.getInt(60);
        check(strings>=0 && strings<=250000 && runs<=strings && identifiers<=strings && extended<=strings);
        int kinds=advance(HEADER,functions,FUNCTION,data.length);
        int hashes=advance(kinds,runs,4,data.length);
        int index=advance(hashes,identifiers,4,data.length);
        int overflow=advance(index,strings,4,data.length);
        int storage=advance(overflow,extended,8,data.length);
        advance(storage,bytes,1,data.length);

        // A kind run contains its count in the low 31 bits; the high bit identifies
        // JS property names. Skipping such a run must not renumber later strings.
        int id=0, skipped=0, remaining=8*M;
        for (int r=0;r<runs;r++) {
            int descriptor=b.getInt(kinds+4*r);
            int count=descriptor&Integer.MAX_VALUE;
            check(count>0 && count<=strings-id);
            boolean identifier=descriptor<0;
            if (identifier) skipped+=count;
            for (int j=0;j<count;j++,id++) {
                Scanner.check();
                int packed=b.getInt(index+4*id);
                boolean wide=(packed&1)!=0;
                int offset=(packed>>>1)&0x7fffff;
                int length=packed>>>24;
                if (length==255) {
                    check(offset<extended);
                    int p=overflow+offset*8;
                    offset=b.getInt(p);
                    length=b.getInt(p+4);
                }
                check(offset>=0 && length>=0 && (long)length*(wide?2:1)<=bytes-offset);
                if (identifier) continue;
                check(length<=remaining);
                remaining-=length;
                int start=storage+offset;
                String text;
                if (wide) {
                    // JS can contain individual UTF-16 code units. Avoid replacing them
                    // or stripping a leading BOM from the recorded literal.
                    char[] chars=new char[length];
                    for (int k=0;k<length;k++) {
                        if ((k&16383)==0) Scanner.check();
                        chars[k]=b.getChar(start+2*k);
                    }
                    text=new String(chars);
                } else {
                    for (int k=0;k<length;k++) {
                        if ((k&16383)==0) Scanner.check();
                        check(data[start+k]>=0);
                    }
                    text=new String(data,start,length,StandardCharsets.US_ASCII);
                }
                visitor.accept(id,text);
            }
        }
        check(id==strings && skipped==identifiers);
    }

    private static int aligned(int n) { return (n+3)&~3; }

    private static byte[] digest(byte[] data) throws Exception {
        MessageDigest md=MessageDigest.getInstance("SHA-1");
        md.update(data,0,data.length-20);
        return md.digest();
    }

    private static class Change {
        final String text;
        final boolean wide;
        int offset;
        Change(String original, String translation) throws IOException {
            // Restore the original line separator for scripts normalized by Scanner.
            if (original.indexOf('\u000b')>=0) {
                StringBuilder result=new StringBuilder(translation);
                int pos=0;
                for (int i=0;i<original.length();i++) {
                    char c=original.charAt(i);
                    if (c!='\n' && c!='\u000b') continue;
                    pos=translation.indexOf('\n',pos);
                    check(pos>=0);
                    result.setCharAt(pos++,c);
                }
                check(translation.indexOf('\n',pos)<0);
                translation=result.toString();
            }
            text=translation;
            boolean nonAscii=false;
            for (int i=0;i<text.length();i++) if (text.charAt(i)>127) nonAscii=true;
            wide=nonAscii;
        }
        boolean extended() { return offset>=0x800000 || text.length()>=255; }
    }

    /** Only the debug pointer and function headers contain absolute file offsets.
     * HBC 98 SmallFuncHeader uses either 25 offset bits or a split 24+8 pointer
     * to a 40-byte FunctionHeader. Branches and jump tables stay relative. */
    private static void relocate(ByteBuffer src,ByteBuffer out,int tail,int delta) throws IOException {
        int debug=src.getInt(108),functions=src.getInt(40);
        check(debug>=tail && debug<=src.capacity()-36 && (debug&3)==0);
        check(src.getInt(36)>=0 && src.getInt(36)<functions);
        out.putInt(108,debug+delta);
        int infoStart=debug,codeEnd=tail;
        for (int i=0;i<functions;i++) {
            int p=HEADER+i*FUNCTION;
            int first=src.getInt(p),second=src.getInt(p+4);
            int code=first&0x1ffffff,size=second&0x3fff;
            if ((src.get(p+11)&32)!=0) {
                int info=(first&0xffffff)|(((second>>>14)&255)<<24);
                check(info>=tail && info<=debug-40 && (info&3)==0 && (first&0x1000000)==0);
                infoStart=Math.min(infoStart,info);
                int moved=info+delta;
                out.putInt(p,(first&0xfe000000)|(moved&0xffffff));
                out.putInt(p+4,(second&~(255<<14))|((moved>>>24)<<14));
                code=src.getInt(info);
                size=src.getInt(info+12);
                out.putInt(moved,code+delta);
            } else {
                out.putInt(p,(first&0xfe000000)|(code+delta));
            }
            check(code>=tail && size>=0 && code<=debug-size && code+delta<=0x1ffffff);
            codeEnd=Math.max(codeEnd,code+size);
        }
        check(codeEnd<=infoStart);
    }

    static byte[] apply(String path,byte[] data,List<Unit> approved) throws Exception {
        Scanner.check();
        check(data!=null && data.length>=HEADER+36 && data.length<=32*M);
        check(approved!=null && !approved.isEmpty() && approved.size()<=25000);
        check(Arrays.equals(digest(data),Arrays.copyOfRange(data,data.length-20,data.length)));
        Map<String,Unit> pending=new HashMap<>();
        int chars=0;
        for (Unit u:approved) {
            Scanner.check();
            check(u!=null && u.approved && ("Hermes:"+path).equals(u.origin)
                    && u.key!=null && u.source!=null && Quality.errors(u).isEmpty()
                    && pending.put(u.key,u)==null);
            chars+=u.target.length();
            check(chars<=4*M);
        }
        Map<Integer,Change> changes=new HashMap<>();
        visit(path,data,(id,text)->{
            Unit u=pending.remove("hbc:"+id);
            if (u==null) return;
            check(text.replace('\u000b','\n').equals(u.source));
            changes.put(id,new Change(text,u.target));
        });
        check(pending.isEmpty());

        // Literals can share bytes, even with identifiers. Append targets and
        // rebuild overflow records in ID order without touching original storage.
        ByteBuffer src=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        int index=HEADER+FUNCTION*src.getInt(40)+4*(src.getInt(44)+src.getInt(48));
        int count=src.getInt(52),overflow=index+4*count;
        int storage=overflow+8*src.getInt(56),bytes=src.getInt(60);
        int tail=aligned(storage+bytes),newBytes=bytes,extra=0;
        for (int i=0;i<count;i++) {
            Change c=changes.get(i);
            if (c!=null) {
                if (c.wide && (newBytes&1)!=0) newBytes++;
                c.offset=newBytes;
                newBytes+=c.text.length()*(c.wide?2:1);
                if (c.extended()) extra++;
            } else if ((src.getInt(index+4*i)>>>24)==255) extra++;
        }
        int base=overflow+8*extra,delta=aligned(base+newBytes)-tail;
        check(tail<=data.length-36 && data.length+delta<=32*M);
        byte[] result=new byte[data.length+delta];
        ByteBuffer out=ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN);
        System.arraycopy(data,0,result,0,overflow);
        System.arraycopy(data,storage,result,base,bytes);
        System.arraycopy(data,tail,result,tail+delta,data.length-tail-20);
        out.putInt(32,result.length).putInt(56,extra).putInt(60,newBytes);
        int next=0;
        for (int i=0;i<count;i++) {
            Scanner.check();
            int p=index+i*4,packed=src.getInt(p),offset,length,wide;
            Change c=changes.get(i);
            if (c==null) {
                if ((packed>>>24)!=255) continue;
                int record=overflow+8*((packed>>>1)&0x7fffff);
                offset=src.getInt(record);
                length=src.getInt(record+4);
                wide=packed&1;
            } else {
                offset=c.offset;
                length=c.text.length();
                wide=c.wide?1:0;
                out.position(base+offset);
                for (int j=0;j<length;j++) {
                    if (c.wide) out.putChar(c.text.charAt(j));
                    else out.put((byte)c.text.charAt(j));
                }
                if (!c.extended()) {
                    out.putInt(p,(length<<24)|(offset<<1)|wide);
                    continue;
                }
            }
            out.putInt(overflow+8*next,offset).putInt(overflow+8*next+4,length);
            out.putInt(p,0xff000000|(next++<<1)|wide);
        }
        check(next==extra);
        relocate(src,out,tail,delta);
        System.arraycopy(digest(result),0,result,result.length-20,20);
        visit(path,result,(id,text)->{
            Change change=changes.remove(id);
            if (change!=null) check(text.equals(change.text));
        });
        check(changes.isEmpty());
        return result;
    }
}
