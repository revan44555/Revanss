package tr.revanss;

import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.*;

/** Single-use reader. No entries are extracted and input code is never loaded. */
final class Scanner {
    private static final int M = 1048576;
    private static final Pattern ASSET = Pattern.compile("(?i).+\\.(json|arb|txt|properties|xml|ini)");
    private static final Pattern DOMAIN = Pattern.compile("[a-z]\\.[a-z]");
    private static final Pattern NAME = Pattern.compile("[a-zA-Z_][a-zA-Z0-9_.]{0,199}");
    private static final Pattern DEX = Pattern.compile("classes(?:[2-9]|[1-9][0-9]+)?\\.dex");
    final Scan result = new Scan();
    private final Set<String> keys = new HashSet<>();
    private final Set<String> engines = new TreeSet<>(), abis = new TreeSet<>();
    int binarySteps=1500000, binaryChars=32000000;
    private int storyRows, storyChars, chars, skipped, dex, assets, fileIndex;
    private long decoded;
    private boolean full;
    String pkg = "", version = "", split = "", sdk = "";
    int turkish, omitted;
    String path;

    static Scan scan(File file) throws Exception {
        Scanner reader = new Scanner();
        reader.inspect(file);
        reader.result.incomplete=!reader.split.isEmpty();
        return reader.result;
    }

    static void check() {
        if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
    }

    private static void require(boolean ok, String reason) throws IOException {
        if (!ok) throw new IOException(reason);
    }

    // Bound central-directory allocation before handing the file to ZipFile.
    static void preflight(File file) throws IOException {
        long n = file.length();
        require(n >= 22 && n <= 512L*M, "APK boyutu geçersiz (en fazla 512 MiB).");
        try (RandomAccessFile input = new RandomAccessFile(file, "r")) {
            byte[] tail = new byte[(int)Math.min(n, 65557)];
            input.seek(n-tail.length);
            input.readFully(tail);
            java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(tail).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            for (int i = tail.length-22; i >= 0; --i) {
                if (b.getInt(i) != 0x06054b50 || i+22+b.getChar(i+20) != tail.length) continue;
                int size = b.getInt(i+12), start = b.getInt(i+16);
                require(b.getInt(i+4)==0 && b.getChar(i+10)<=40000 && size>0 && size<=8*M &&
                    start>=0 && (long)start+size==n-tail.length+i, "ZIP dizini geçersiz veya sınırı aşıyor.");
                return;
            }
            throw new IOException("APK arşivi eksik veya bozuk.");
        }
    }

    private void inspect(File file) throws Exception {
        preflight(file);
        byte[] buffer = new byte[65536];
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (FileInputStream in = new FileInputStream(file)) {
            for (int n; (n=in.read(buffer))>=0;) {
                check();
                digest.update(buffer,0,n);
            }
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) hex.append(String.format(Locale.ROOT,"%02x",b & 255));
        result.sha = hex.toString();
        try (ZipFile zip = new ZipFile(file)) {
            Set<String> names = new HashSet<>();
            List<ZipEntry> selected = new ArrayList<>();
            Enumeration<? extends ZipEntry> entries = zip.entries();
            long expanded = 0;
            while (entries.hasMoreElements()) {
                check();
                ZipEntry entry = entries.nextElement();
                String p = entry.getName();
                String name = entry.isDirectory() ? p.substring(0,p.length()-1) : p;
                require(!name.trim().isEmpty() && name.length()<=512 && name.indexOf('\\')<0 &&
                    name.indexOf(':')<0 && names.size()<40000 && names.add(name), "Yinelenen veya geçersiz APK yolu.");
                for (int j=0;j<name.length();j++) require(!Character.isISOControl(name.charAt(j)), "Geçersiz APK yolu.");
                for (String part : name.split("/", -1))
                    require(!part.isEmpty() && !part.equals(".") && !part.equals(".."), "Güvensiz APK yolu.");
                long size=entry.getSize(), compressed=entry.getCompressedSize();
                require(size>=0 && size<=256L*M && compressed>=0 && compressed<=file.length() &&
                    size<=1000*compressed && (expanded+=size)<=1024L*M, "APK açılım sınırı aşıldı.");
                if (entry.isDirectory()) continue;
                inventory(p);
                if (priority(p)<5) selected.add(entry);
            }
            require(zip.getEntry("AndroidManifest.xml")!=null, "Tek bir APK seçin. AndroidManifest.xml bulunamadı.");
            Collections.sort(selected, new Comparator<ZipEntry>() {
                @Override public int compare(ZipEntry a, ZipEntry b) {
                    return Integer.compare(priority(a.getName()), priority(b.getName()));
                }
            });
            for (ZipEntry e : selected) {
                check();
                path = e.getName();
                int group = priority(path);
                ++fileIndex;
                long size = e.getSize();
                if (full || size > (BUNDLE.equals(path) ? 32*M : path.equals("resources.arsc") || group==4 ? 24*M : 2*M) || decoded+size>96*M || fileIndex>4096) {
                    skipped++;
                    continue;
                }
                decoded += size;
                byte[] data = new byte[(int)size];
                CRC32 crc = new CRC32();
                try (InputStream in = zip.getInputStream(e)) {
                    int off = 0;
                    while (off < data.length) {
                        check();
                        int n = in.read(data,off,Math.min(65536,data.length-off));
                        require(n>0,"Eksik arşiv girdisi.");
                        off+=n;
                    }
                    crc.update(data);
                    require(in.read()==-1 && crc.getValue()==e.getCrc(), "APK bütünlük hatası.");
                }
                int before = result.units.size();
                try {
                    if (path.equals("resources.arsc")) new AndroidData(data,this).resources();
                    else if (BUNDLE.equals(path)) {
                        addStory(Hermes.read(path,data),true);
                        engines.add("Hermes 98");
                    } else if (ReactText.accepts(path)) {
                        List<Unit> rows=ReactText.read(path,data);
                        if(rows.isEmpty()) TextFiles.read(data,this);
                        else addStory(rows,false);
                    } else if (group==4) new AndroidData(data,this).dex();
                    else if (path.endsWith(".xml") && size>=8 && data[0]==3 && data[1]==0)
                        new AndroidData(data,this).xml(group==0);
                    else TextFiles.read(data,this);
                } catch (java.util.concurrent.CancellationException cancelled) {
                    throw cancelled;
                } catch (Exception invalid) {
                    full=false;
                    if (group==0) throw new IOException("Android bildirimi okunamadı.", invalid);
                    while (result.units.size()>before) {
                        Unit u = result.units.remove(result.units.size()-1);
                        chars-=u.source.length();
                        if (!u.origin.equals("res")) keys.remove(u.key);
                    }
                    skipped++;
                }
            }
            require(pkg.matches("[a-zA-Z0-9_.]{1,255}"),"Geçerli bir Android paket adı bulunamadı.");
            result.summary = pkg + (version.isEmpty()?"":" · "+version) + (sdk.isEmpty()?"":" · SDK "+sdk)
                + "\n"+names.size()+" girdi · "+dex+" DEX · "+assets+" varlık"
                + (abis.isEmpty()?"":"\n"+String.join(", ",abis))
                + (engines.isEmpty()?"":"\nMotor izi: "+String.join(", ",engines))
                + (split.isEmpty()?"":"\nBölünmüş paket: "+split)
                + (names.contains("resources.arsc")?"":"\nDerlenmiş kaynak tablosu yok.")
                + (turkish>0?"\nTürkçe kaynaklar zaten var. Birleştirmeyi kontrol edin.":"")
                + (omitted==0?"":"\nÖzel kaynak: "+omitted+" (elle inceleyin)")
                + (skipped==0 && !full?"":"\nKısmi tarama · "+skipped+" dosya atlandı veya okunamadı.");
        }
    }

    private static final String BUNDLE="assets/index.android.bundle";
    private static final Pattern TECH=Pattern.compile(
        "://|www[.]|[\\\\{}<>=]|^[mM] *[-.0-9]|[A-Za-z0-9]{28}|[a-z][A-Z][a-z]+[A-Z]|"+
        "ReactNative|node_modules|Exception:|TypeError|Warning:|undefined|console[.]|"+
        "\\b(function|const|instanceof|NativeModule|ViewManager|ArrayBuffer|localhost)\\b");
    private static final Pattern HANDLE=Pattern.compile("\\b(?:[A-Za-z]+_[0-9][0-9_]*|[A-Z]+(?:_[A-Z]+)+)\\b");
    private static final Pattern SHORT=Pattern.compile(
        "(?i)[A-Za-z]{2,20}[!?.…,]+|Mom|Dad|Back|Enough|How|Okay|Nah|Hello|Wait|Sure|Hey|Fine|Stop|Hi|Thanks|What|Why|"+
        "Who|When|Yes|No|Bye|Please|Hmm|Sorry|Listen|Good|Really|Welcome|Help|Look|Right|"+
        "Nothing|Continue|Goodbye|Cool|Maybe|Alright|Damn|Nice|Wow|Great|Agreed|Absolutely|"+
        "Never|Exactly|Definitely|True|Yup|Yeah|Goodnight|Relax|Perfect|Seriously|Oh|Indeed|"+
        "Ofcourse|Ok|Well|Tomorrow|Today|Yesterday|Later|Tonight|Always|Whatever|Interesting|"+
        "Mad|Afraid|Dead|Alive|Done|Correct|Wrong|Remember|Obviously|Understand|Run|Hide|"+
        "Love|Goodluck|Forget|Promise|OK");
    private static boolean sentence(String text) {
        String s=text.trim();
        if(s.length()<2 || s.length()>12000 || !Quality.validXml(text) || TECH.matcher(s).find()) return false;
        // Keep handles such as player_42 inside narrative text, but skip code constants.
        if(s.contains("_") && !HANDLE.matcher(s).find()) return false;
        if(!s.contains(" ") && !SHORT.matcher(s).matches()) return false;
        int letters=0;
        for(int i=0;i<s.length();i++) if(Character.isLetter(s.charAt(i))) letters++;
        return letters*100>=44*s.length();
    }
    private void addStory(List<Unit> rows,boolean hermes) {
        for(Unit u:rows) {
            check();
            // Some story scripts use vertical tabs for line breaks. XML cannot carry U+000B.
            if(hermes && u.source.indexOf('\u000b')>=0)
                u=new Unit(u.key,u.source.replace('\u000b','\n'),u.origin);
            if(hermes && !sentence(u.source)) continue;
            if(storyRows>=25000 || storyChars+u.source.length()>2000000) { skipped++; break; }
            result.units.add(u);
            storyRows++;
            storyChars+=u.source.length();
        }
    }

    private static int priority(String p) {
        if (p.equals("AndroidManifest.xml")) return 0;
        if (BUNDLE.equals(p)) return 2;
        if (ReactText.accepts(p) || p.equals("resources.arsc") || p.startsWith("res/values/") && p.endsWith(".xml")) return 1;
        if ((p.startsWith("assets/") || p.startsWith("res/raw/")) &&
                ASSET.matcher(p).matches()) return 2;
        if ((p.startsWith("res/layout") || p.startsWith("res/menu")) && p.endsWith(".xml")) return 3;
        return DEX.matcher(p).matches()?4:5;
    }

    private void inventory(String p) {
        if (DEX.matcher(p).matches()) dex++;
        if (p.startsWith("assets/")) assets++;
        if (p.startsWith("lib/") && p.endsWith(".so") && abis.size()<8) abis.add(p.split("/")[1]);
        if (p.endsWith("/libunity.so") || p.endsWith("/libil2cpp.so") || p.startsWith("assets/bin/Data/")) engines.add("Unity");
        if (BUNDLE.equals(p)) engines.add("React Native");
        if (p.endsWith(".rpa") || p.endsWith(".rpyc")) engines.add("Ren’Py");
        if (p.startsWith("assets/flutter_assets/")) engines.add("Flutter");
        if (p.endsWith(".pck") || p.contains("/libgodot")) engines.add("Godot");
        if (p.startsWith("assets/www/js/rpg_")) engines.add("RPG Maker");
        if (p.endsWith(".pak")) engines.add("Unreal?");
    }

    void add(String key, String value, boolean resource) {
        check();
        if (value==null || value.length()>2048 || full) return;
        String s=value.trim();
        if (s.isEmpty() || s.contains("://") || s.startsWith("@") || s.startsWith("www.") || s.contains("\uFFFD")) return;
        int letters=0;
        for (int i=0;i<s.length();) {
            int c=s.codePointAt(i);
            if (Character.isLetter(c)) letters++;
            if (c<32 && c!=9 && c!=10 && c!=13 || c>=0xd800 && c<=0xdfff || c>=65534 && c<=65535) return;
            i+=Character.charCount(c);
        }
        if (letters<2 || letters*3<s.length()) return;
        if (!s.contains(" ") && (s.contains("/") || s.contains("_") || s.contains("@") || DOMAIN.matcher(s).find())) return;
        if (path.endsWith(".dex") && (!s.contains(" ") || !Character.isUpperCase(s.codePointAt(0)) ||
            s.contains("/") || s.contains("=") || s.contains("Exception"))) return;
        if (resource && !NAME.matcher(key).matches()) { omitted++; return; }
        if (!resource) {
            if (key.length()>256) { omitted++; return; }
            key = "file:"+fileIndex+":"+key;
        }
        if (result.units.size()-storyRows>=5000 || chars+value.length()>1000000) { full=true; return; }
        // Keep duplicate resource names so the export gate can reject every conflicting row.
        if (resource || keys.add(key)) {
            result.units.add(new Unit(key,value,resource?"res":path));
            chars+=value.length();
        }
    }
}
