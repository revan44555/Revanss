package tr.revanss;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import java.io.*;

public final class Main extends Activity {
    static final int INK=0xff102d32, GREEN=0xff007362, SEA=0xff86f4cf, BG=0xfff4f6f3,
        PALE=0xffdceee7, GRAY=0xff54686b, WHITE=Color.WHITE, AMBER=0xffa34c16;
    static final int APK=1, IMPORT=2, ZIP=3, SOURCE=4, SIGNED=5;
    static final ExecutorService io = Executors.newSingleThreadExecutor();
    final ArrayList<Unit> visible = new ArrayList<>();
    List<Unit> units = new ArrayList<>();
    Scan project;
    Tools tools;
    LinearLayout root, body;
    ListView list;
    File dir;
    int tab, filter;
    String query = "";
    int generation;
    interface Job<T> { T run() throws Exception; }
    interface Done<T> { void accept(T result); }

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        tools = new Tools(this);
        dir = getDir("projects", MODE_PRIVATE);
        File cache=getCacheDir();
        io.execute(()->{
            File[] orphaned=cache.listFiles((folder,name)->name.startsWith("unsigned-") || name.endsWith(".apk")&&(name.startsWith("scan")||name.startsWith("signed-")));
            if(orphaned!=null)for(File f:orphaned) f.delete();
        });
        root = column();
        root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v,i)->{
            v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),
                    i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
            return i.consumeSystemWindowInsets();
        });
        setContentView(root);
        draw();
        String last = getPreferences(0).getString("last", "");
        if (!last.isEmpty()) load(new File(dir,last));
    }
    @Override protected void onDestroy() {
        generation++;
        tools.close();
        super.onDestroy();
    }
    @Override public void onBackPressed() {
        if (tab != 0) go(0);
        else super.onBackPressed();
    }
    void toast(String text) { Toast.makeText(this,text,Toast.LENGTH_LONG).show(); }
    int dp(int x) { return Math.round(x * getResources().getDisplayMetrics().density); }
    LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }
    LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    void pad(View v,int x,int y) { v.setPadding(dp(x),dp(y),dp(x),dp(y)); }
    void round(View v,int color,int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        v.setBackground(d);
    }
    TextView label(String str,int size,int color,boolean bold) {
        TextView v = new TextView(this);
        v.setText(str);
        v.setTextSize(size);
        v.setTextColor(color);
        if (bold) v.setTypeface(Typeface.create("sans-serif-medium",0));
        v.setLineSpacing(dp(2),1);
        return v;
    }
    TextView action(String title,int color,Runnable handler) {
        TextView v = label(title,14,color==GREEN || color==INK ? WHITE : INK,true);
        v.setGravity(Gravity.CENTER);
        round(v,color,14);
        pad(v,8,10);
        v.setMinHeight(dp(48));
        v.setFocusable(true);
        v.setOnClickListener(x->handler.run());
        v.setOnFocusChangeListener((x,b)->x.setAlpha(b?.7f:1));
        return v;
    }
    void flex(LinearLayout l,View v) { l.addView(v,new LinearLayout.LayoutParams(0,-2,1)); }
    void add(LinearLayout l,View v,int gap) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1,-2);
        p.topMargin = dp(gap);
        l.addView(v,p);
    }
    void heading(String title) { add(body,label(title,23,INK,true),12); }
    void link(String name,Runnable r) { add(body,action(name,WHITE,r),8); }
    void go(int n) { tab=n; draw(); }
    void draw() {
        root.removeAllViews();
        list=null;
        LinearLayout header=row();
        header.setBackgroundColor(INK);
        pad(header,16,10);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo);
        header.addView(logo,dp(35),dp(35));
        flex(header,label("  Revanss Studio",19,WHITE,true));
        header.addView(action("Ayarlar",SEA,tools::settings));
        root.addView(header,-1,-2);
        body=column();
        pad(body,16,8);
        if (tab==1) {
            root.addView(body,-1,0);
            ((LinearLayout.LayoutParams)body.getLayoutParams()).weight=1;
            editorList();
        } else {
            ScrollView scroll=new ScrollView(this);
            scroll.addView(body);
            root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
            if(tab==0) home();
            if(tab==2) delivery();
            if(tab==3) library();
        }
        LinearLayout nav=row();
        pad(nav,6,7);
        nav.setBackgroundColor(WHITE);
        String[] tabs={"Proje","Çeviri","Paket","Araçlar"};
        for(int j=0;j<4;j++) {
            int n=j;
            TextView button=action(tabs[n],n==tab?PALE:WHITE,()->{
                if ((n==1||n==2)&&project==null) toast("Önce bir APK seçin.");
                else go(n);
            });
            pad(button,2,6);
            button.setSelected(n==tab);
            flex(nav,button);
        }
        root.addView(nav,-1,-2);
    }
    int approved() {
        int n=0;
        for(Unit u:units) if(u.approved) n++;
        return n;
    }
    void home() {
        LinearLayout card=column();
        round(card,INK,22);
        pad(card,20,20);
        add(body,card,10);
        add(card,label("OYUN YERELLEŞTİRME    /    TR",12,SEA,true),0);
        add(card,label(project==null?"Oyununuzu Türkçeye çevirin":project.name,26,WHITE,true),14);
        if(project==null) {
            add(card,label("APK içindeki metinleri bulun, çevirileri gözden geçirin ve Türkçe kaynak paketini hazırlayın.",16,0xffd9e7e2,false),12);
        } else {
            int n=approved();
            ProgressBar bar = new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
            bar.setMax(Math.max(units.size(),1));
            bar.setProgress(n);
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(SEA));
            add(card,bar,14);
            add(card,label(n+" / "+units.size()+" metin onaylandı",15,WHITE,false),6);
            if (!units.isEmpty()) add(card,action("Çeviriye geç   →",SEA,()->go(1)),18);
            else add(card,label("Desteklenen metin bulunamadı.",15,WHITE,false),12);
        }
        add(project==null?card:body,action(project==null?"APK seç   +":"Başka APK seç",project==null?SEA:PALE,this::choose),14);
        link("Kayıtlı projeler",this::projects);
        if(project!=null) {
            int lang=Math.max(0,Arrays.asList(Language.tags).indexOf(project.language));
            link("Kaynak dil · "+Language.names[lang],()->language(project,false));
            heading("Tarama özeti");
            TextView report=label(project.summary+"\n\nSHA-256\n"+project.sha,14,GRAY,false);
            report.setTextIsSelectable(true);
            add(body,report,10);
            link("Projeyi sil",this::delete);
        } else {
            heading("Nasıl çalışır?");
            String[] steps={"01    APK’yı cihazda inceleyin","02    Metinleri çevirip onaylayın","03    XML, XLIFF ve TMX alın"};
            for(String step:steps) {
                TextView t=label(step,15,INK,true);
                round(t,WHITE,14); pad(t,14,16); add(body,t,8);
            }
            add(body,label("Orijinal APK değişmez. Yapay zekâ kullanımı isteğe bağlıdır.",14,GRAY,false),16);
        }
    }
    void editorList() {
        LinearLayout top=row();
        TextView count=label("",17,INK,true);
        flex(top,count);
        top.addView(action("Toplu öneri",PALE,tools::batch));
        add(body,top,0);
        EditText search=new EditText(this);
        search.setSingleLine();
        search.setHint("Metin, anahtar veya dosya ara");
        search.setText(query);
        search.setTextSize(16);
        add(body,search,6);
        Spinner picker=new Spinner(this);
        String[] names={"Tüm metinler","Çevrilmemiş","Taslaklar","Onaylananlar","Hata veya uyarı","Android kaynakları","React Native JSON","Hermes"};
        picker.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,names));
        picker.setSelection(filter);
        picker.setMinimumHeight(dp(48));
        add(body,picker,0);
        list=new ListView(this);
        list.setDivider(new android.graphics.drawable.ColorDrawable(BG));
        list.setDividerHeight(dp(8));
        body.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        BaseAdapter adapter=new BaseAdapter(){
            public int getCount(){return visible.size();}
            public Unit getItem(int position){return visible.get(position);}
            public long getItemId(int position){return position;}
            public View getView(int position,View recycled,ViewGroup parent){
                Unit u=getItem(position);
                LinearLayout card=column();
                pad(card,14,12); round(card,WHITE,14);
                String status=u.approved?"ONAYLI":u.target.isEmpty()?"BOŞ":"TASLAK";
                TextView key=label(status+"   /   "+u.origin+"   ·   "+u.key,12,u.approved?GREEN:GRAY,true);
                key.setSingleLine(); key.setEllipsize(TextUtils.TruncateAt.END);
                add(card,key,0);
                TextView source=label(u.source,17,INK,true);
                source.setMaxLines(3);
                add(card,source,6);
                if(!u.target.isEmpty()) {
                    TextView target=label(u.target,15,GREEN,false);
                    target.setMaxLines(3); add(card,target,5);
                    String notes=issues(u);
                    if(!notes.isEmpty()) add(card,label(notes,13,AMBER,false),5);
                }
                return card;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p,v,i,id)->edit(visible.get(i)));
        Runnable apply=()->{
            visible.clear();
            String term=query.toLowerCase(Locale.ROOT);
            for(Unit u:units) {
                if(filter==1&&!u.target.isEmpty() || filter==2&&(u.approved||u.target.isEmpty())
                   ||filter==3&&!u.approved || filter==4&&(u.target.isEmpty()||issues(u).isEmpty())
                   ||filter==5&&!u.origin.equals("res")
                   ||filter==6&&!u.origin.startsWith("RN:")
                   ||filter==7&&!u.origin.startsWith("Hermes:")) continue;
                if(term.isEmpty()||(u.key+" "+u.source+" "+u.target+" "+u.origin).toLowerCase(Locale.ROOT).contains(term))
                    visible.add(u);
            }
            count.setText(visible.size()+" metin");
            adapter.notifyDataSetChanged();
        };
        picker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> parent,View view,int i,long id){
                if(filter!=i){filter=i;apply.run();}
            }
            public void onNothingSelected(AdapterView<?> p){}
        });
        search.addTextChangedListener(new TextWatcher(){
            public void onTextChanged(CharSequence t,int start,int before,int n){query=t.toString();apply.run();}
            public void beforeTextChanged(CharSequence t,int a,int b,int c){}
            public void afterTextChanged(Editable t){}
        });
        apply.run();
    }
    String issues(Unit u) {
        List<String> all=new ArrayList<>(Quality.errors(u));
        all.addAll(Quality.warnings(u));
        return String.join(" · ",all);
    }
    void edit(Unit u) {
        LinearLayout panel=column();
        pad(panel,20,14);
        ScrollView scroll=new ScrollView(this);
        scroll.addView(panel);
        add(panel,label(u.origin+"  /  "+u.key,13,GRAY,true),0);
        TextView source=label(u.source,18,INK,true);
        source.setTextIsSelectable(true);
        add(panel,source,12);
        String hint=tools.hint(u);
        if(!hint.isEmpty()) add(panel,label(hint,14,GREEN,false),10);
        EditText text=new EditText(this);
        text.setFilters(new InputFilter[]{new InputFilter.LengthFilter(16384)});
        text.setMinLines(2);
        text.setHint("Türkçe çeviri");
        text.setText(u.target);
        add(panel,text,8);
        TextView notes=label(issues(u),14,AMBER,false);
        add(panel,notes,6);
        AlertDialog d=new AlertDialog.Builder(this).setView(scroll).setNegativeButton("Kapat",null).create();
        add(panel,action("Onayla ve belleğe ekle",GREEN,()->{
            Unit check=new Unit(u.key,u.source,u.origin);
            check.target=text.getText().toString();
            List<String> problems=Quality.errors(check);
            if(!problems.isEmpty()){notes.setText(String.join("\n",problems));return;}
            Runnable save=()->{
                boolean last=!u.approved && u.origin.equals("res");
                for(Unit other:units)if(other!=u&&other.origin.equals("res")&&!other.approved) last=false;
                u.target=check.target; u.approved=true; tools.remember(u); d.dismiss(); refresh();
                if(last)confirmGame();
            };
            if(Quality.warnings(check).isEmpty()) save.run();
            else new AlertDialog.Builder(this).setTitle("Uyarıları gözden geçirin").setMessage(issues(check))
                .setPositiveButton("Onayla",(x,w)->save.run()).setNegativeButton("Düzelt",null).show();
        }),8);
        add(panel,action(u.approved?"Onayı kaldır ve taslak kaydet":"Taslak kaydet",PALE,()->{
            u.target=text.getText().toString(); u.approved=false; d.dismiss(); refresh();
        }),6);
        if(!u.approved) add(panel,action("Çeviri önerisi al",BG,()->{
            u.target=text.getText().toString(); d.dismiss(); refresh(); tools.suggest(u);
        }),6);
        d.show();
    }
    void library() {
        heading("Çeviri araçları");
        link("Terim sözlüğü",tools::glossary);
        link("Çeviri belleği",tools::memory);
        link("Yapay zekâ ayarları",tools::settings);
        if(project!=null) {
            heading("Aktarım");
            add(body,label("TMX veya XLIFF dosyasından kaynak metni birebir eşleşen boş alanlara taslak aktarın.",15,GRAY,false),8);
            link("TMX veya XLIFF seç",()->pick(IMPORT));
        }
        heading("Verileriniz");
        add(body,label("Projeler, sözlük ve bellek bu cihazda tutulur. Projeyi silmek ortak belleği silmez. Tüm kayıtları kaldırmak için Android ayarlarından uygulama verilerini temizleyin.",15,GRAY,false),8);
    }
    void delivery() {
        heading("Türkçe oyun");
        int res=0, missing=0, flagged=0;
        for(Unit u:units) {
            if(u.approved && u.writable()) res++;
            if(u.target.isEmpty()) missing++;
            else if(!issues(u).isEmpty()) flagged++;
        }
        TextView stats=label(approved()+" onaylı metin\n"+res+" onaylı Android veya JSON metni\n"+missing+" çevrilmemiş metin\n"+flagged+" hata veya uyarı içeren çeviri",17,WHITE,true);
        round(stats,INK,18); pad(stats,16,18);
        add(body,stats,16);
        add(body,action("İmzalı APK oluştur",GREEN,this::confirmGame),12);
        add(body,label("Android kaynakları eklenir, onaylı JSON metinleri tüm diller için değiştirilir. Hermes yalnızca dışa aktarılır.",14,GRAY,false),10);
        heading("Çeviri dosyaları");
        add(body,label("ZIP içinde kalite raporu, uygulama planı, TMX ve XLIFF bulunur. Yalnızca uygun ve onaylı Android dizeleri values-tr XML dosyasına girer. Diğer metinleri oyun projesine elle uygulayın.",16,GRAY,false),16);

        add(body,action(approved()==0?"Rapor paketini kaydet":"ZIP paketini kaydet",PALE,()->pick(ZIP)),18);
        if(flagged>0) link("Uyarıları incele",()->{query="";filter=4;go(1);});
    }
    void refresh() {
        if(project==null)return;
        Scan snapshot=Store.copy(project);
        io.execute(()->{
            try { Store.save(dir,snapshot); }
            catch(IOException e) {runOnUiThread(()->error(e));}
        });
        int position=list==null?0:list.getFirstVisiblePosition();
        draw();
        if(list!=null)list.setSelection(Math.min(position,Math.max(visible.size()-1,0)));
    }
    void error(Exception e) {
        if(isFinishing()||isDestroyed())return;
        new AlertDialog.Builder(this).setTitle("İşlem tamamlanamadı")
            .setMessage(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage())
            .setPositiveButton("Tamam",null).show();
    }
    <T> void work(String message,boolean cancel,Job<T> task,Done<T> done) {
        int token=++generation;
        ProgressBar bar=new ProgressBar(this);
        pad(bar,20,20);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(message).setView(bar).setCancelable(false)
            .setNegativeButton(cancel?"İptal":null,null).show();
        Future<?> f=io.submit(()->{
            try {
                T result=task.run();
                runOnUiThread(()->{
                    if(token!=generation||isFinishing())return;
                    dialog.dismiss(); done.accept(result);
                });
            } catch(Exception e) {
                runOnUiThread(()->{
                    if(token!=generation||isFinishing())return;
                    dialog.dismiss(); error(e);
                });
            }
        });
        if(cancel) dialog.getButton(-2).setOnClickListener(v->{generation++; f.cancel(true);dialog.dismiss();});
    }
    void language(Scan s,boolean suggest) {
        int index=suggest?Language.guess(s):Arrays.asList(Language.tags).indexOf(s.language);
        AlertDialog dialog=new AlertDialog.Builder(this)
            .setTitle(suggest?"Kaynak dili doğrulayın":"Kaynak dili seçin")
            .setSingleChoiceItems(Language.names,Math.max(0,index),null)
            .setPositiveButton("Kaydet",(d,w)->{
                s.language=Language.tags[((AlertDialog)d).getListView().getCheckedItemPosition()];
                refresh();
            }).setNegativeButton("Kapat",null).show();
    }
    void open(Scan s) {
        project=s; units=s.units;
        getPreferences(0).edit().putString("last",s.sha+".rvs").apply();
        query=""; filter=0; go(0);
    }
    void load(File file) { work("Proje açılıyor",false,()->Store.load(file),this::open); }
    void projects() {
        work("Projeler okunuyor",false,()->{
            File[] files=dir.listFiles((folder,name)->name.endsWith(".rvs"));
            if(files==null || files.length==0) throw new IOException("Kayıtlı proje yok.");
            Arrays.sort(files,(x,y)->Long.compare(y.lastModified(),x.lastModified()));
            Map<String,File> names=new LinkedHashMap<>();
            for(File file:files) {
                try {
                    Scan s=Store.load(file);
                    names.put(s.name+" · "+s.sha.substring(0,8),file);
                } catch(IOException ignored) { names.put("Okunamadı · "+file.getName(),file); }
            }
            return names;
        },names->{
            String[] titles=names.keySet().toArray(new String[0]);
            new AlertDialog.Builder(this).setTitle("Kayıtlı projeler")
                .setItems(titles,(d,i)->load(names.get(titles[i]))).show();
        });
    }
    void delete() {
        File file=new File(dir,project.sha+".rvs");
        new AlertDialog.Builder(this).setTitle("Proje silinsin mi?")
            .setMessage("Bu projedeki taslak ve onaylar silinir. Ortak çeviri belleği korunur.")
            .setNegativeButton("Vazgeç",null).setPositiveButton("Sil",(d,w)->work("Siliniyor",false,()->{
                if(file.exists()&&!file.delete())throw new IOException("Silinemedi.");
                return true;
            },ok->{
                getPreferences(0).edit().remove("last").apply();
                sources.remove(project.sha); project=null; units=new ArrayList<>(); visible.clear(); go(0);
            })).show();
    }
    void choose() {
        new AlertDialog.Builder(this).setTitle("Kullanım izni")
            .setMessage("Yalnızca size ait veya çeviri izniniz olan bir APK seçin. Geçici APK kopyası tarama sonunda silinir. Bulunan metinler cihazınıza kaydedilir.")
            .setNegativeButton("Vazgeç",null).setPositiveButton("Yetkim var",(d,w)->pick(APK)).show();
    }
    private final Map<String,Uri> sources=new HashMap<>();
    private File built;
    private Uri inputUri;

    void confirmGame() {
        int ready=0,remaining=0;
        for(Unit u:units) if(u.writable()) {
            if(u.approved)ready++; else remaining++;
        }
        if(ready==0){ toast("Önce bir Android veya JSON metnini onaylayın.");return; }
        new AlertDialog.Builder(this).setTitle("İmzalı APK oluştur")
            .setMessage(ready+" Türkçe metin eklenecek. "+remaining+" metin değişmeyecek. Diğer dosyalardaki çeviriler ZIP paketinde kalır.\n\nYalnızca yeniden paketleme izniniz olan oyunlarda kullanın. Bu cihazın yerel anahtarıyla imzalanır. Farklı imzalı mevcut oyunun üzerine kurulamaz. Kayıtlarınızı korumak için ayrı bir test cihazı kullanın.\n\nAndroid dili Türkçe olduğunda uygun kaynaklar gösterilir.")
            .setNegativeButton("Vazgeç",null).setPositiveButton("Oluştur",(d,w)->{
                Uri source=sources.get(project.sha);
                if(source==null) {
                    toast("Bu projeye ait özgün APK’yı yeniden seçin.");
                    pick(SOURCE);
                } else buildGame(source);
            }).show();
    }
    void buildGame(Uri uri) {
        Scan snapshot=Store.copy(project);
        sources.remove(snapshot.sha);
        work("APK hazırlanıyor ve imzalanıyor",true,()->{
            File input=File.createTempFile("scan",".apk",getCacheDir());
            File output=File.createTempFile("signed-",".apk",getCacheDir());
            boolean complete=false;
            try {
                try(InputStream in=getContentResolver().openInputStream(uri); OutputStream out=new FileOutputStream(input)) {
                    GameBuild.copy(in,out);
                }
                GameBuild.build(input,output,snapshot,DeviceKey.get(snapshot.sha));
                Scanner.check();
                complete=true;
                return output;
            } catch(LinkageError e) {
                throw new IOException("Android sürümü imzalama bileşenini desteklemiyor.",e);
            } finally {
                input.delete();
                if(!complete) output.delete();
            }
        },output->{
            built=output;
            inputUri=uri;
            sources.put(snapshot.sha,uri);
            pick(SIGNED);
        });
    }
    void saveGame(Uri dest) {
        File apk=built;
        built=null;
        if(apk==null||!apk.isFile()) {toast("Geçici dosya bulunamadı. APK’yı tekrar oluşturun.");return;}
        if(dest.equals(inputUri)) {apk.delete();toast("Kaynak APK üzerine yazılamaz.");return;}
        work("İmzalı oyun kaydediliyor",false,()->{
            try(InputStream in=new FileInputStream(apk);
                OutputStream out=getContentResolver().openOutputStream(dest,"wt")) {
                GameBuild.copy(in,out);
                return true;
            } finally { apk.delete(); }
        },ok->new AlertDialog.Builder(this).setTitle("Türkçe APK hazır")
            .setMessage("İmza doğrulandı. Kurulum için kaydettiğiniz APK’yı dosya yöneticisinden açın.")
            .setPositiveButton("Tamam",null).show());
    }
    void pick(int kind) {
        Intent i=new Intent(kind==ZIP||kind==SIGNED?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(kind==ZIP?"application/zip":kind==APK||kind==SOURCE||kind==SIGNED?"application/vnd.android.package-archive":"*/*");
        if(kind==ZIP)i.putExtra(Intent.EXTRA_TITLE,"revanss-tr-"+project.sha.substring(0,8)+".zip");
        if(kind==SIGNED)i.putExtra(Intent.EXTRA_TITLE,"Oyun-TR-"+project.sha.substring(0,8)+".apk");
        try { startActivityForResult(i,kind); } catch(ActivityNotFoundException e){error(e);}
    }
    Scan inspect(Uri uri)throws Exception {
        ContentResolver resolver=getContentResolver();
        String name="Oyun.apk";
        try(Cursor c=resolver.query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)) {
            if(c!=null&&c.moveToFirst()&&!c.isNull(0)) name=c.getString(0);
        } catch(RuntimeException ignored){}
        File file=File.createTempFile("scan",".apk",getCacheDir());
        try {
            try(InputStream in=resolver.openInputStream(uri);OutputStream out=new FileOutputStream(file)) {
                if(in==null)throw new IOException("Dosya açılamadı.");
                byte[] data=new byte[65536]; long total=0; int n;
                while((n=in.read(data))!=-1) {
                    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                    total+=n;
                    if(total>536870912L)throw new IOException("APK en fazla 512 MiB olabilir.");
                    out.write(data,0,n);
                }
            }
            Scan s=Scanner.scan(file);
            s.name=name.substring(0,Math.min(name.length(),100));
            File old=new File(dir,s.sha+".rvs");
            if(old.exists()) {
                Scan prior=Store.load(old);
                // Keep old file-indexed keys and drafts intact when upgrading an existing scan.
                Set<List<String>> saved=new HashSet<>();
                for(Unit u:prior.units) saved.add(Arrays.asList(u.origin,u.key,u.source));
                for(Unit u:s.units) {
                    if((u.origin.startsWith("RN:") || u.origin.startsWith("Hermes:"))
                        && saved.add(Arrays.asList(u.origin,u.key,u.source))) prior.units.add(u);
                }
                prior.summary=s.summary;
                return prior;
            }
            return s;
        } finally { file.delete(); }
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK||data==null||data.getData()==null) {
            if(request==SIGNED&&built!=null){built.delete();built=null;}
            return;
        }
        Uri uri=data.getData();
        if(!"content".equals(uri.getScheme())){toast("Dosya sağlayıcısı desteklenmiyor.");return;}
        if(request==SIGNED)saveGame(uri);
        else if(request==APK)work("APK inceleniyor",true,()->inspect(uri),s->{sources.put(s.sha,uri);open(s);refresh();if(s.language.equals("und"))language(s,true);});
        else if(project==null)toast("Projeyi açıp yeniden deneyin.");
        else if(request==SOURCE)buildGame(uri);
        else if(request==IMPORT) work("Çeviriler okunuyor",true,()->{
            try(InputStream in=getContentResolver().openInputStream(uri)){return new MemoryReader(project.language).parse(in);}
        },targets->{
            int count=0, remaining=4000000;
            for(Unit u:units) remaining-=u.target.length();
            for(Unit u:units) if(!u.approved&&u.target.isEmpty()&&targets.containsKey(u.source)) {
                String target=targets.get(u.source);
                if(target.length()>remaining){toast("Aktarım sınırına ulaşıldı.");break;}
                remaining-=target.length();
                u.target=target; count++;
            }
            toast(count+" taslak aktarıldı.");refresh();
        });
        else if(request==ZIP) {
            Scan copy=Store.copy(project);
            work("Paket yazılıyor",false,()->{
                try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")) {
                    if(out==null)throw new IOException("Hedef açılamadı.");
                    Export.bundle(copy,out);
                }
                return true;
            },ok->toast("ZIP kaydedildi."));
        }
    }
}
