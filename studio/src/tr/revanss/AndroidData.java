package tr.revanss;

import java.nio.*;
import java.nio.charset.StandardCharsets;

/** Little-endian Android chunks. Offsets are relative to their enclosing chunk. */
final class AndroidData {
    private final ByteBuffer b;
    private final Scanner out;


    AndroidData(byte[] data, Scanner s) {
        b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        out=s;
    }
    private static void valid(boolean ok) {
        if (!ok) throw new IllegalArgumentException("Bozuk Android verisi");
    }
    private void step() {
        Scanner.check();
        valid(--out.binarySteps>=0);
    }
    private int octet(int p) { return b.get(p)&255; }
    private int word(int p) { return b.getChar(p); }
    private int number(int p) {
        int n=b.getInt(p);
        valid(n>=0);
        return n;
    }

    final class Block {
        final int start, content, end, type;
        Block(int p,int limit) {
            step();
            valid(p>=0 && p<=limit-8);
            start=p;
            type=word(p);
            int header=word(p+2), length=number(p+4);
            valid(header>=8 && header<=length && length<=limit-p);
            content=p+header;
            end=p+length;
        }
        Block at(int field) {
            int offset=number(start+field);
            valid(offset>=content-start && offset<end-start);
            return new Block(start+offset,end);
        }
    }

    final class Pool {
        final int count, index, data, limit, styles;
        final boolean utf8;
        Pool(Block c) {
            valid(c.type==1 && c.content>=c.start+28);
            index=c.content;
            count=number(c.start+8);
            styles=number(c.start+12);
            utf8=(number(c.start+16)&256)!=0;
            int styleOffset=number(c.start+24);
            limit=styleOffset==0?c.end:c.start+styleOffset;
            data=c.start+number(c.start+20);
            valid(index+4L*(count+(long)styles)<=data && data<=limit && limit<=c.end && styles<=count);
        }
        boolean styled(int i) {
            return i<styles && b.getInt(index+4*(count+i))!=-1;
        }
        String get(int i) { return get(i,8192); }
        String get(int i,int maxBytes) {
            valid(i>=0 && i<count);
            int p=data+number(index+4*i);
            valid(p>=data && p<limit);
            int length;
            if (utf8) {
                p+=octet(p)<128?1:2;
                length=octet(p++);
                if (length>=128) length=((length&127)<<8)|octet(p++);
                valid(length<limit-p && octet(p+length)==0);
            } else {
                int units=word(p);
                p+=2;
                if (units>=32768) {
                    units=((units&32767)<<16)|word(p);
                    p+=2;
                }
                valid(units*2L<=limit-p-2);
                length=units*2;
                valid(word(p+length)==0);
            }
            valid((out.binaryChars-=length)>=0);
            if (length>maxBytes) return "";
            String decoded=new String(b.array(),p,length,utf8?StandardCharsets.UTF_8:StandardCharsets.UTF_16LE);
            // aapt2 sometimes writes supplementary characters as two modified UTF-8 surrogates.
            if (!utf8 || decoded.indexOf('\ufffd')<0) return decoded;
            byte[] encoded=new byte[length+2];
            encoded[0]=(byte)(length>>>8);
            encoded[1]=(byte)length;
            System.arraycopy(b.array(),p,encoded,2,length);
            try {
                return new java.io.DataInputStream(new java.io.ByteArrayInputStream(encoded)).readUTF();
            } catch (java.io.IOException malformed) { return ""; }
        }
    }

    void resources() {
        Block table=new Block(0,b.limit());
        valid(table.type==2 && table.content>=12);
        Pool strings=null;
        for (int i=table.content;i<table.end;) {
            Block c=new Block(i,table.end);
            i=c.end;
            if (c.type==1) strings=new Pool(c);
            if (c.type!=512) continue;
            valid(strings!=null && c.content>=c.start+284);
            Pool types=new Pool(c.at(268)), names=new Pool(c.at(276));
            for (int j=c.content;j<c.end;) {
                Block t=new Block(j,c.end);
                j=t.end;
                if (t.type!=513) continue;
                valid(t.content>=t.start+32);
                String kind=types.get(octet(t.start+8)-1);
                if (!kind.equals("string") && !kind.equals("plurals") && !kind.equals("array")) continue;
                int config=number(t.start+20);
                valid(config>=12 && config<=t.content-t.start-20);
                if (octet(t.start+28)=='t' && octet(t.start+29)=='r') out.turkish++;
                boolean defaults=true;
                for (int k=t.start+24;k<t.start+20+config;k++) if (octet(k)!=0) defaults=false;
                if (!defaults) continue;
                int count=number(t.start+12), entries=t.start+number(t.start+16);
                int flags=octet(t.start+9), width=(flags&2)==0?4:2;
                valid((flags&3)!=3 && t.content+(long)count*width<=entries && entries<=t.end);
                for (int k=0;k<count;k++) {
                    step();
                    int pos=t.content+k*width;
                    int rel=(flags&1)!=0?word(pos+2)*4:width==2?
                        (word(pos)==65535?-1:word(pos)*4):b.getInt(pos);
                    if (rel==-1) continue;
                    valid(rel>=0 && rel<=t.end-entries-8);
                    int p=entries+rel, f=octet(p+2);
                    boolean compact=(f&8)!=0;
                    String key=names.get(compact?word(p):number(p+4));
                    if ((f&1)!=0) {
                        valid(word(p)>=16 && word(p)<=t.end-p);
                        int n=number(p+12), items=p+word(p);
                        valid(n*12L<=t.end-items);
                        for (int m=0;m<n;m++) {
                            step();
                            int item=items+12*m;
                            if (octet(item+7)==3) out.add(kind+":"+key+":"+mapKey(kind,b.getInt(item)),
                                strings.get(number(item+8)),false);
                        }
                        continue;
                    }
                    int v=compact?p:p+word(p);
                    valid(v<=t.end-8 && (compact || v>=p+8));
                    if (octet(v+3)!=3) { out.omitted++; continue; }
                    int id=number(v+4);
                    String value=strings.get(id);
                    boolean plain=!strings.styled(id) && kind.equals("string");
                    out.add(key,value,plain);
                }
            }
        }
    }

    private static String mapKey(String kind,int id) {
        if (kind.equals("array") && id>=0x01000001 && id<0x01010000) return Integer.toString(id-0x01000001);
        if (kind.equals("plurals") && id>=0x01000004 && id<=0x01000009)
            return new String[]{"other","zero","one","two","few","many"}[id-0x01000004];
        return Integer.toHexString(id);
    }

    void xml(boolean manifest) {
        Block root=new Block(0,b.limit());
        valid(root.type==3);
        Pool pool=null;
        for (int i=root.content;i<root.end;) {
            Block node=new Block(i,root.end);
            i=node.end;
            if (node.type==1) pool=new Pool(node);
            if (node.type!=258) continue;
            int p=node.content;
            valid(pool!=null && p<=i-20);
            String tag=pool.get(number(p+4));
            if (manifest && "uses-split".equals(tag)) out.split="uses-split";
            int first=p+word(p+8), width=word(p+10), count=word(p+12);
            valid(first>=p+20 && width>=20 && first+(long)width*count<=i);
            for (int j=0;j<count;j++) {
                step();
                int a=first+j*width;
                String name=pool.get(number(a+4));
                int type=octet(a+15), data=b.getInt(a+16);
                String value=type==3?pool.get(data):Integer.toString(data);
                if (manifest) {
                    if ("isSplitRequired".equals(name) && (type==3 ? "true".equalsIgnoreCase(value) || "1".equals(value) : data!=0))
                        out.split="isSplitRequired";
                    if ("requiredSplitTypes".equals(name) && !value.trim().isEmpty()) out.split="requiredSplitTypes";
                    if ("manifest".equals(tag) && "split".equals(name) && !value.isEmpty())
                        out.split=value.length()>255?"split":value;
                    if (value.length()>255) continue;
                    if ("manifest".equals(tag)) {
                        if ("package".equals(name)) out.pkg=value;
                        if ("versionName".equals(name)) out.version=value;
                    }
                    if ("uses-sdk".equals(tag) && "targetSdkVersion".equals(name)) out.sdk=value;
                } else if (type==3 && name.matches("text|hint|title|summary|contentDescription"))
                    out.add(name+"@"+a,value,false);
            }
        }
    }

    void dex() {
        String magic=new String(b.array(),0,8,StandardCharsets.US_ASCII);
        valid(magic.matches("dex\\n0(35|37|38|39|40)\\x00") && number(32)==b.limit() &&
            number(36)==112 && number(40)==0x12345678);
        int count=number(56), ids=number(60), data=number(108);
        valid(data>=112 && data%4==0 && number(104)==b.limit()-data);
        if (count==0) return;
        valid(ids>=112 && ids%4==0 && ids+4L*count<=data);
        for (int i=0;i<count;i++) {
            step();
            int p=number(ids+4*i);
            valid(p>=data);
            int n=0, shift=0, c;
            do {
                c=octet(p++);
                valid(shift<28 || shift==28 && c<=7);
                n|=(c&127)<<shift;
                shift+=7;
            } while (c>=128);
            if (n<2 || n>2048) continue;
            valid((out.binaryChars-=n)>=0);
            char[] chars=new char[n];
            for (int j=0;j<n;j++) {
                c=octet(p++);
                valid(c>0 && c<240);
                if (c>=224) {
                    c=((c&15)<<12)|(tail(p++)<<6)|tail(p++);
                    valid(c>=2048);
                } else if (c>=128) {
                    valid(c>=192);
                    c=((c&31)<<6)|tail(p++);
                    valid(c==0 || c>=128);
                }
                chars[j]=(char)c;
            }
            valid(octet(p)==0);
            out.add("dex:"+i,new String(chars),false);
        }
    }

    private int tail(int p) {
        int c=octet(p);
        valid((c&192)==128);
        return c&63;
    }
}
