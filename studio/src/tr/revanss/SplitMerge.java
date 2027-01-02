package tr.revanss;

import com.android.apksig.ApkVerifier;
import com.reandroid.arsc.chunk.*;
import com.reandroid.arsc.chunk.xml.*;
import com.reandroid.arsc.model.ResourceEntry;
import com.reandroid.arsc.value.Entry;

import java.io.*;
import java.nio.file.*;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.regex.Pattern;
import java.util.zip.*;

/** Merge a signed base and its compatible feature and configuration APKs. */
final class SplitMerge {
    private static final int M=1048576;
    private static final String MANIFEST="AndroidManifest.xml", TABLE="resources.arsc";
    private static final Pattern SIGNATURE=Pattern.compile(
        "(?i)META-INF/(?:MANIFEST\\.MF|[^/]+\\.(?:SF|RSA|DSA|EC)|SIG-[^/]+)|stamp-cert-sha256");
    private final Map<String,File> parts=new TreeMap<>();
    private final Set<String> required=new TreeSet<>(), supplied=new TreeSet<>();
    private final Set<File> codeModules=new HashSet<>();
    private final Map<File,Map<String,String>> dexPaths=new HashMap<>();
    private final Set<String> features=new HashSet<>(), parents=new TreeSet<>();
    private final Set<String> files=new HashSet<>();
    private Set<X509Certificate> signers;
    private int count,tableBytes;
    private long expanded,version;
    private String packageName;
    private AndroidManifestBlock base;
    private TableBlock table;
    private final Map<Integer,String> ids=new HashMap<>();
    private final Set<String> values=new HashSet<>();
    private final byte[] buffer=new byte[65536];

    // A document URI may not carry an extension. Never unpack the assets of
    // an ordinary APK as an outer archive, even if it embeds another APK.
    static boolean isArchive(File input) throws IOException {
        Scanner.preflight(input);
        try (ZipFile zip=new ZipFile(input)) {
            if (zip.getEntry(MANIFEST)!=null) return false;
            Enumeration<? extends ZipEntry> it=zip.entries();
            while (it.hasMoreElements()) {
                Scanner.check();
                if (it.nextElement().getName().toLowerCase(Locale.ROOT).endsWith(".apk")) return true;
            }
            return false;
        }
    }

    static void merge(File archive, File output) throws Exception {
        File dest=output.getCanonicalFile();
        require(!archive.getCanonicalFile().equals(dest),"Ayrı bir çıktı seçin.");
        Scanner.preflight(archive);
        List<File> inputs=new ArrayList<>();
        Set<String> names=new HashSet<>();
        long total=0;
        SplitMerge reader=new SplitMerge();
        try {
            try (ZipFile zip=new ZipFile(archive)) {
                require(zip.getEntry(MANIFEST)==null,"Bir APK arşivi seçin.");
                Enumeration<? extends ZipEntry> it=zip.entries();
                while (it.hasMoreElements()) {
                    Scanner.check();
                    ZipEntry e=it.nextElement();
                    if (e.isDirectory()) continue;
                    String name=e.getName().toLowerCase(Locale.ROOT);
                    require(!name.endsWith(".obb"),"Harici OBB verileri tek APK'ye eklenemiyor.");
                    if (!name.endsWith(".apk")) continue;
                    require(inputs.size()<32 && e.getSize()>0 && e.getSize()<=512L*M &&
                            (total+=e.getSize())<=512L*M,"En fazla 32 parça ve toplam 512 MiB destekleniyor.");
                    require(names.add(name),"APK yolu yineleniyor.");
                    // Use only OS-generated paths, never paths from the archive.
                    File tmp=File.createTempFile("part-", ".apk", dest.getParentFile());
                    inputs.add(tmp);
                    try (OutputStream out=new BufferedOutputStream(new FileOutputStream(tmp))) {
                        reader.copy(zip,e,out);
                    }
                }
            }
            merge(inputs,dest);
        } finally {
            for (File tmp:inputs) tmp.delete();
        }
    }

    static void merge(List<File> inputs, File output) throws Exception {
        require(inputs!=null && inputs.size()>=2 && inputs.size()<=32,
            "Bir ana APK ile yapılandırma APK'larını seçin (2–32 dosya).");
        SplitMerge merger=new SplitMerge();
        Set<File> unique=new HashSet<>();
        long total=0;
        File dest=output.getCanonicalFile();
        try {
            for (File file:inputs) {
                Scanner.check();
                File f=file.getCanonicalFile();
                require(f.isFile() && !f.equals(dest) && unique.add(f), "Girdi veya çıktı dosyası yineleniyor.");
                require((total+=f.length())<=512L*M,"APK kümesi 512 MiB sınırını aşıyor.");
                merger.inspect(f);
            }
            require(merger.base!=null,"Ana APK eksik.");
            merger.parents.removeAll(merger.features);
            if(!merger.parents.isEmpty())throw new IOException("Eksik üst modül: "+merger.parents.iterator().next());
            if(!merger.codeModules.isEmpty())merger.planDex();
            merger.required.removeAll(merger.supplied);
            require(merger.required.isEmpty(),"Zorunlu parçalar eksik: "+merger.required);
            File tmp=File.createTempFile("merge-", ".apk",dest.getParentFile());
            try {
                merger.write(tmp);
                Scanner.check();
                require(tmp.length()<=512L*M,"Birleşik APK 512 MiB sınırını aşıyor.");
                Files.move(tmp.toPath(),dest.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            } finally { tmp.delete(); }
        } catch (CancellationException e) { throw e; }
        catch (RuntimeException e) { throw new IOException("Parçalı APK verileri okunamadı.",e); }
    }

    private static void require(boolean ok,String message) throws IOException {
        if (!ok) throw new IOException(message);
    }

    private void inspect(File f) throws Exception {
        // The scanner bounds the central directory before allocating ZipFile,
        // rejects unsafe names, duplicates and extreme compression ratios.
        Scanner.scan(f);
        ApkVerifier.Result r=new ApkVerifier.Builder(f).setMinCheckedPlatformVersion(26).build().verify();
        require(r.isVerified() && r.isVerifiedUsingV2Scheme() && !r.getSignerCertificates().isEmpty(),
            "APK imzası geçersiz veya v2 imzası yok.");
        Set<X509Certificate> certs=new HashSet<>(r.getSignerCertificates());
        if (signers==null) signers=certs;
        require(signers.equals(certs),"Parçaların imzalayan sertifikaları farklı.");
        try (ZipFile z=new ZipFile(f)) {
            AndroidManifestBlock m=AndroidManifestBlock.load(new ByteArrayInputStream(read(z,MANIFEST,2*M)));
            ResXmlElement root=m.getManifestElement(), app=m.getApplicationElement();
            require(root!=null && app!=null && root.getElementsCount("application")==1 &&
                root.getElementsCount("uses-split")==0, "Modül bağımlılığı veya eksik bildirim: "+m.getSplit());
            require(m.getVersionCode()!=null && m.getPackageName()!=null,"Paket adı veya sürüm kodu eksik.");
            ResXmlAttribute major=root.searchAttributeByName("versionCodeMajor");
            long v=((major==null?0L:major.getData())<<32)|(m.getVersionCode()&0xffffffffL);
            if (packageName==null) { packageName=m.getPackageName(); version=v; }
            require(packageName.equals(m.getPackageName()) && version==v,"Paket adı veya sürüm kodu farklı.");
            String split=m.getSplit();
            if (split==null) split="";
            require(parts.put(split,f)==null,"Ana APK veya parça adı yineleniyor.");
            boolean feature=truth(root,"isFeatureSplit");
            String parent=attr(root,"configForSplit");
            if(parent.equals("base"))parent="";
            if(split.isEmpty()){
                require(!feature && parent.isEmpty(),"Ana APK modül olarak işaretlenmiş.");
            } else if(feature){
                require(parent.isEmpty() && split.matches("[a-zA-Z0-9_.-]{1,120}") && !split.equals("base"),
                        "Geçersiz özellik modülü: "+split);
                features.add(split);
            } else if(!parent.isEmpty()){
                require(parent.matches("[a-zA-Z0-9_.-]{1,120}"),"Geçersiz üst modül: "+split);
                parents.add(parent);
            }
            for (ResXmlElement e:Arrays.asList(root,app)) {
                collect(required,attr(e,"requiredSplitTypes"));
                collect(supplied,attr(e,"splitTypes"));
            }
            if (split.isEmpty()) {
                base=m;
                require(z.getEntry(TABLE)!=null,"Ana kaynak tablosu eksik.");
            } else {
                String suffix=!parent.isEmpty() && split.startsWith(parent+".") ? split.substring(parent.length()+1):split;
                require(feature || suffix.matches("config\\.[a-zA-Z0-9_.-]{1,240}"),"Yapılandırma dışı modül: "+split);
                require(!app.hasAttribute("name") && !app.hasAttribute("appComponentFactory") &&
                        !app.hasAttribute("classLoader"),"Özel uygulama sınıfı: "+split);
                if(truth(app,"hasCode") || (feature && !app.hasAttribute("hasCode") && z.getEntry("classes.dex")!=null)){
                    require(feature,"Yapılandırma parçasında kod: "+split);
                    codeModules.add(f);
                }
                Iterator<ResXmlElement> declarations=app.getElements();
                while(declarations.hasNext()){
                    ResXmlElement node=declarations.next();
                    String key=attr(node,"name");
                    require("meta-data".equals(node.getName()) && !node.hasElement() &&
                        (key.startsWith("com.android.vending.") || key.startsWith("com.android.stamp.")),
                        "Desteklenmeyen bildirim: "+split+" / "+node.getName());
                }
                Iterator<ResXmlElement> children=root.getElements();
                while (children.hasNext()) {
                    String tag=children.next().getName();
                    require(tag.equals("application") || tag.equals("uses-sdk"),"Ek bildirim: "+split+" / "+tag);
                }
            }
            boolean content=false;
            Enumeration<? extends ZipEntry> entries=z.entries();
            while (entries.hasMoreElements()) {
                Scanner.check();
                ZipEntry e=entries.nextElement();
                String path=e.getName();
                require(++count<=40000 && (expanded+=e.getSize())<=1024L*M,"Parça açılım sınırı aşıldı.");
                if (e.isDirectory() || path.equals(MANIFEST) || SIGNATURE.matcher(path).matches()) continue;
                if (path.equals(TABLE)) {
                    require((tableBytes+=e.getSize())<=24*M,"Kaynak tabloları 24 MiB sınırını aşıyor.");
                } else {
                    if(split.isEmpty() && path.matches("classes[0-9]*[.]dex"))require(dexName(path),"Geçersiz DEX sırası.");
                    if(!split.isEmpty() && path.toLowerCase(Locale.ROOT).endsWith(".dex")){
                        require(codeModules.contains(f) && dexName(path),"Ek DEX içeren modül: "+split);
                        content=true;
                        continue;
                    }
                    require(files.add(path),"Çakışan APK yolu: "+path);
                }
                if (!path.startsWith("META-INF/")) content=true;
            }
            require(content || feature,"Boş bileşen: "+split);
        }
    }

    private static boolean truth(ResXmlElement e,String key) {
        ResXmlAttribute a=e.searchAttributeByName(key);
        return a!=null && a.getData()!=0;
    }
    private static String attr(ResXmlElement e,String key) {
        ResXmlAttribute a=e.searchAttributeByName(key);
        return a==null?"":Objects.toString(a.getValueAsString(),"");
    }
    private static void collect(Set<String> target,String types) {
        for (String t:types.split(",")) if (!t.trim().isEmpty()) target.add(t.trim());
    }

    private byte[] manifest() throws IOException {
        for (ResXmlElement e:Arrays.asList(base.getManifestElement(),base.getApplicationElement())) {
            for (String key:new String[]{"split","splitTypes","requiredSplitTypes","isolatedSplits",
                    "isFeatureSplit","isSplitRequired","configForSplit"})
                e.removeAttributeIf(a -> key.equals(a.getName()));
        }
        base.getApplicationElement().removeElementsIf(child -> {
            if (!"meta-data".equals(child.getName())) return false;
            String name=attr(child,"name");
            return name.equals("com.android.vending.splits") || name.equals("com.android.vending.splits.required")
                || name.equals("com.android.vending.derived.apk.id") || name.equals("com.android.stamp.type")
                || name.equals("com.android.stamp.source");
        });
        base.refresh();
        byte[] xml=base.getBytes();
        Scanner check=new Scanner();
        new AndroidData(xml,check).xml(true);
        require(check.split.isEmpty() && packageName.equals(check.pkg),"Ana bildirim birleştirilemedi.");
        return xml;
    }

    private void resources(ZipFile z) throws Exception {
        if (z.getEntry(TABLE)==null) return;
        byte[] bytes=read(z,TABLE,24*M);
        TableBlock next=TableBlock.load(new ByteArrayInputStream(bytes));
        if (next.size()==0 && table!=null) return;
        require(next.size()==1 && next.get(0).getName().equals(packageName)
                && (table==null || next.get(0).getId()==table.get(0).getId()),"Uyumsuz kaynak paketi.");
        Iterator<ResourceEntry> resources=next.getResources();
        while(resources.hasNext()) {
            Scanner.check();
            ResourceEntry r=resources.next();
            Iterator<Entry> it=r.iterator(true);
            if (!it.hasNext()) continue;
            String name=r.getType()+"/"+r.getName();
            int id=r.getResourceId();
            String previous=ids.put(id,name);
            require(previous==null || previous.equals(name),"Kaynak kimliği çakışıyor: "+name);
            while(it.hasNext()) {
                Entry e=it.next();
                require(values.size()<200000 && values.add(id+":"+e.getResConfig().getQualifiers()),
                    "Kaynak yapılandırması çakışıyor veya çok büyük: "+name);
            }
        }
        if (table==null) table=next;
        else table.merge(next);
    }

    private static boolean dexName(String path) {
        return path.matches("classes(?:[2-9]|[1-9][0-9]{1,2})?\\.dex");
    }

    // Preserve the base class path. Append declared code-only modules in stable
    // order, without modifying instructions or executing any input code.
    private void planDex() throws Exception {
        require(!truth(base.getManifestElement(),"isolatedSplits"),"Yalıtılmış modül sınıfları birleştirilemez.");
        ResXmlElement app=base.getApplicationElement();
        require(!app.hasAttribute("hasCode") || truth(app,"hasCode"),"Ana uygulamada kod desteği kapalı.");
        Set<String> classes=new HashSet<>();
        int next=1;
        for(Map.Entry<String,File> part:parts.entrySet()){
            File file=part.getValue();
            boolean main=part.getKey().isEmpty();
            if(!main && !codeModules.contains(file))continue;
            try(ZipFile z=new ZipFile(file)){
                int count=0;
                for(Enumeration<? extends ZipEntry> it=z.entries();it.hasMoreElements();){
                    String name=it.nextElement().getName();
                    if(dexName(name))count++;
                }
                require(count>0 && next+count<=101,"DEX sayısı uygun değil: "+part.getKey());
                Map<String,String> mapping=new HashMap<>();
                for(int i=1;i<=count;i++,next++){
                    String src=i==1?"classes.dex":"classes"+i+".dex";
                    require(z.getEntry(src)!=null,"Eksik DEX: "+part.getKey()+" / "+src);
                    checkClasses(read(z,src,32*M),classes);
                    if(!main)mapping.put(src,"classes"+next+".dex");
                }
                if(!main)dexPaths.put(file,mapping);
            }
        }
    }

    private static void checkClasses(byte[] bytes,Set<String> seen)throws IOException{
        java.nio.ByteBuffer b=java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        require(bytes.length>=112 && b.getInt(0)==0x0a786564 && b.getInt(32)==bytes.length &&
            b.getInt(36)==112 && b.getInt(40)==0x12345678,"Geçersiz DEX başlığı.");
        java.util.zip.Adler32 crc=new java.util.zip.Adler32();
        crc.update(bytes,12,bytes.length-12);
        require((int)crc.getValue()==b.getInt(8),"DEX sağlaması hatalı.");
        int strings=b.getInt(56),sp=b.getInt(60),types=b.getInt(64),tp=b.getInt(68);
        int count=b.getInt(96),cp=b.getInt(100);
        require(strings>=0 && sp>=0 && sp+4L*strings<=bytes.length && types>=0 && tp>=0 &&
            tp+4L*types<=bytes.length && count>=0 && cp>=0 && cp+32L*count<=bytes.length &&
            count<=200000-seen.size(),"Geçersiz DEX tablosu.");
        for(int i=0;i<count;i++){
            Scanner.check();
            int type=b.getInt(cp+32*i);
            require(type>=0 && type<types,"DEX sınıf dizini hatalı.");
            int str=b.getInt(tp+4*type);
            require(str>=0 && str<strings,"DEX metin dizini hatalı.");
            int pos=b.getInt(sp+4*str);
            require(pos>=0 && pos<bytes.length-5,"DEX metin konumu hatalı.");
            for(int n=0;n<5 && bytes[pos++]<0;n++)require(n<4,"DEX uzunluğu hatalı.");
            int end=pos;
            while(end<bytes.length && bytes[end]!=0 && end-pos<=2048)end++;
            require(end<bytes.length && bytes[end]==0 && end-pos>=3 && bytes[pos]=='L' &&
                bytes[end-1]==';',"Geçersiz DEX sınıf adı.");
            require(seen.add(new String(bytes,pos,end-pos,java.nio.charset.StandardCharsets.ISO_8859_1)),
                "Modüllerde yinelenen DEX sınıfı.");
        }
    }

    private void write(File output) throws Exception {
        try (ZipOutputStream out=new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(output)))) {
            put(out,MANIFEST,manifest());
            for (File f:parts.values()) {
                Scanner.check();
                try (ZipFile z=new ZipFile(f)) {
                    resources(z);
                    Enumeration<? extends ZipEntry> entries=z.entries();
                    while(entries.hasMoreElements()) {
                        Scanner.check();
                        ZipEntry e=entries.nextElement();
                        String name=e.getName();
                        if (e.isDirectory() || name.equals(TABLE) || name.equals(MANIFEST)
                                || SIGNATURE.matcher(name).matches()) continue;
                        if(dexPaths.containsKey(f))name=dexPaths.get(f).getOrDefault(name,name);
                        begin(out,name,e.getMethod(),e.getSize(),e.getCrc());
                        copy(z,e,out);
                        out.closeEntry();
                    }
                }
            }
            table.refresh();
            byte[] bytes=table.getBytes();
            require(bytes.length<=24*M,"Birleşik kaynak tablosu çok büyük.");
            put(out,TABLE,bytes);
        }
    }

    private static void begin(ZipOutputStream out,String path,int method,long size,long crc) throws IOException {
        ZipEntry e=new ZipEntry(path);
        // A local DOS timestamp, independent of input order, signing date and timezone.
        e.setTime(new GregorianCalendar(2000,0,2,0,0,0).getTimeInMillis());
        e.setMethod(method);
        if (method==ZipEntry.STORED) {
            e.setSize(size);
            e.setCompressedSize(size);
            e.setCrc(crc);
        }
        out.putNextEntry(e);
    }
    private static void put(ZipOutputStream out,String path,byte[] bytes) throws IOException {
        CRC32 crc=new CRC32();
        crc.update(bytes);
        begin(out,path,ZipEntry.STORED,bytes.length,crc.getValue());
        out.write(bytes);
        out.closeEntry();
    }
    private byte[] read(ZipFile z,String path,int max) throws IOException {
        ZipEntry e=z.getEntry(path);
        require(e!=null && e.getSize()>0 && e.getSize()<=max,"Geçersiz veri: "+path);
        ByteArrayOutputStream out=new ByteArrayOutputStream((int)e.getSize());
        copy(z,e,out);
        return out.toByteArray();
    }
    private void copy(ZipFile z,ZipEntry e,OutputStream out) throws IOException {
        CRC32 crc=new CRC32();
        long total=0;
        try(InputStream in=z.getInputStream(e)) {
            for(int n;(n=in.read(buffer))!=-1;) {
                Scanner.check();
                require((total+=n)<=e.getSize(),"Parça boyutu geçersiz.");
                crc.update(buffer,0,n);
                out.write(buffer,0,n);
            }
        }
        require(total==e.getSize() && crc.getValue()==e.getCrc(),"Parça bütünlük hatası.");
    }
}
