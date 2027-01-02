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
    static final int INK=0xfff3f7f6, GREEN=0xff65f4c3, SEA=GREEN, BG=Color.BLACK,
        PALE=0xff164536, GRAY=0xffa6b5b3, PANEL=0xff15181c, AMBER=0xffffbc79;
    static final int APK=1, IMPORT=2, ZIP=3, SOURCE=4, SIGNED=5, PARTS=6;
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
            File[] orphaned=cache.listFiles((folder,name)->name.startsWith("part-") || name.startsWith("merge-") || name.startsWith("unsigned-") || name.endsWith(".apk")&&(name.startsWith("scan")||name.startsWith("signed-")));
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
        TextView v = label(title,14,color==GREEN ? BG : INK,true);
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
    void link(String name,Runnable r) { add(body,action(name,PANEL,r),8); }
    void go(int n) { tab=n; draw(); }
    void draw() {
        root.removeAllViews();
        list=null;
        LinearLayout header=row();
        header.setBackgroundColor(BG);
        pad(header,16,10);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo);
        header.addView(logo,dp(35),dp(35));
        flex(header,label("  Revanss Studio",19,INK,true));
        header.addView(action("Ayarlar",PANEL,tools::settings));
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
        nav.setBackgroundColor(PANEL);
        String[] tabs={"Proje","Çeviri","Paket","Araçlar"};
        for(int j=0;j<4;j++) {
            int n=j;
            TextView button=action(tabs[n],n==tab?PALE:PANEL,()->{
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
    void hero(View view) {
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xff17493e,0xff112522,0xff101319});
        d.setCornerRadius(dp(24));d.setStroke(dp(1),0xff296050);
        view.setBackground(d);
    }
    void home() {
        LinearLayout card=column();
        hero(card);
        pad(card,20,20);
        add(body,card,10);
        add(card,label("CİHAZDA DERLEME    /    TÜRKÇE",12,SEA,true),0);
        if(project==null) {
            add(card,label("Oyunu Türkçeleştir",26,INK,true),12);
            add(card,label("Oyunu seçin. Studio, telefondaki APK parçalarını bulup birleştirsin.",16,0xffd9e7e2,false),8);
            add(card,action("Kurulu oyunu seç    →",SEA,this::installed),18);
            add(card,action("Dosyadan aç   ·   APK / XAPK / ZIP",PANEL,this::choose),8);
            link("Kayıtlı projeleri aç",this::projects);
            heading("Otomatik işlemler");
            step("01","Paketi hazırla","Parçaları doğrula, birleştir ve metinleri bul.");
            step("02","Çevirileri denetle","Belleği eşleştir, şüpheli satırları ayır.");
            step("03","APK oluştur","Telefonda paketle, imzala ve imzayı doğrula.");
            add(body,label("Yalnızca izinli oyunları seçin. Kaynak değişmez. Yapay zekâ için ayrıca izin istenir.",14,GRAY,false),16);
            return;
        }
        int ready=0,drafts=0,missing=0;
        for(Unit u:units)if(u.writable()){
            if(u.approved)ready++;else if(u.target.isEmpty())missing++;else drafts++;
        }
        add(card,label(project.name,22,INK,true),12);
        ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        bar.setMax(Math.max(1,ready+drafts+missing));
        bar.setProgress(ready);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(SEA));
        add(card,bar,14);
        add(card,label(ready+" hazır   ·   "+drafts+" taslak   ·   "+missing+" boş",15,INK,false),6);
        if(drafts>0)add(card,action("Taslakları denetle ve onayla",SEA,this::autoApprove),16);
        else if(missing>0)add(card,action("Boş metinleri çevir",SEA,tools::batch),16);
        else if(project.incomplete)add(card,action("Tam arşivi seç",SEA,this::choose),16);
        else if(ready>0||project.merged)add(card,action("APK oluştur   →",SEA,this::confirmGame),16);
        else add(card,label("APK’ya yazılabilir metin bulunamadı.",15,INK,false),12);
        if(project.incomplete)add(body,label("Tek APK oluşturulamadı. Çeviri yapabilirsiniz. Ayrıntılar için işlem günlüğünü açın.",15,AMBER,true),12);
        if(getPreferences(0).contains("installed."+project.sha))
            link("Orijinal APK parçalarını kaydet",()->pick(PARTS));
        if(drafts>0)add(body,label("Toplu onay biçim ve uyarıları denetler. Anlam doğruluğunu ayrıca inceleyin.",14,GRAY,false),8);
        if(drafts>0)link("Taslakları incele",()->{query="";filter=2;go(1);});
        link("Çeviri dosyası yükle   ·   TMX / XLIFF",()->pick(IMPORT));
        if(!project.incomplete&&(ready>0||project.merged)&&(missing+drafts>0))
            add(body,action(ready>0?"Hazır metinlerle APK oluştur":"Tek APK olarak imzala",GREEN,this::confirmGame),8);
        int lang=Math.max(0,Arrays.asList(Language.tags).indexOf(project.language));
        link("Kaynak dil · "+Language.names[lang],()->language(project));
        add(body,action("Kurulu oyunu seç",PALE,this::installed),14);
        link("Dosyadan aç",this::choose);
        link("Kayıtlı projeler",this::projects);
        link("Tarama ayrıntıları",()->new AlertDialog.Builder(this).setTitle(project.name)
            .setMessage(project.summary+"\n\nSHA-256\n"+project.sha).setPositiveButton("Kapat",null).show());
        link("Projeyi sil",this::delete);
    }
    void step(String n,String title,String detail) {
        LinearLayout line=row(), info=column();
        round(line,PANEL,16);pad(line,14,12);
        line.addView(label(n+"    ",17,GREEN,true));
        flex(line,info);
        info.addView(label(title,16,INK,true));
        info.addView(label(detail,14,GRAY,false));
        add(body,line,8);
    }
    void autoApprove() {
        Scan copy=Store.copy(project);
        work("Biçim ve çeviri kontrolü",true,()->LocalFlow.approveClean(copy),count->{
            project.units=units=copy.units;
            tab=2;refresh();
            toast(count+" metin onaylandı. Kalan taslakları elle inceleyin.");
        });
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
                pad(card,14,12); round(card,PANEL,14);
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
                u.target=check.target; u.approved=true; tools.remember(u); d.dismiss(); refresh();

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
    void log(String event){
        SharedPreferences prefs=getPreferences(0);
        String time=new java.text.SimpleDateFormat("dd.MM HH:mm:ss",Locale.ROOT).format(new Date());
        String lines=time+"  "+event.replaceAll("[\\r\\n]"," ")+"\n"+prefs.getString("events","");
        prefs.edit().putString("events",lines.substring(0,Math.min(12000,lines.length()))).apply();
    }
    void logs(){
        String events=getPreferences(0).getString("events","");
        TextView text=label(events.isEmpty()?"Henüz işlem yok.":events,14,INK,false);
        text.setTextIsSelectable(true);pad(text,18,10);
        ScrollView scroll=new ScrollView(this);scroll.addView(text);
        new AlertDialog.Builder(this).setTitle("İşlem günlüğü").setView(scroll)
            .setPositiveButton("Kapat",null)
            .setNegativeButton("Temizle",(dialog,w)->getPreferences(0).edit().remove("events").apply())
            .setNeutralButton("Kopyala",(dialog,w)->getSystemService(android.content.ClipboardManager.class)
                .setPrimaryClip(ClipData.newPlainText("Studio",events))).show();
    }
    void library() {
        link("İşlem günlüğü",this::logs);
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
        heading("Yerel derleme");
        int ready=0, missing=0, drafts=0;
        for(Unit u:units) if(u.writable()) {
            if(u.approved)ready++;else if(u.target.isEmpty())missing++;else drafts++;
        }
        TextView stats=label(ready+" metin APK’ya hazır\n"+drafts+" taslak   ·   "+missing+" çevrilmemiş",17,INK,true);
        hero(stats); pad(stats,16,18);
        add(body,stats,16);
        if(project.incomplete) {
            add(body,label("Paket eksik veya bir modül birleştirilemedi. Ayrıntılar için işlem günlüğüne bakın.",15,AMBER,true),10);
            link("Tam arşivi seç",this::choose);
        } else if(ready>0||project.merged) {
            add(body,action(ready==0?"Tek APK olarak imzala":"İmzalı APK oluştur",GREEN,this::confirmGame),12);
            add(body,label("Android kaynakları Türkçe dilinde görünür. JSON ve Hermes 98 değişiklikleri tüm dillerde geçerlidir.",14,GRAY,false),10);
        }
        if(drafts>0) {
            link("Taslakları incele",()->{query="";filter=2;go(1);});
            link("Sorunsuz taslakları onayla",this::autoApprove);
        }
        if(missing>0)link("Boş metinleri çevir",tools::batch);
        heading("Çeviri dosyaları");
        add(body,label("Kalite raporu, onaylı çeviriler, TMX, XLIFF ve uygun Android kaynaklarını dışa aktarın.",15,GRAY,false),8);
        add(body,action("ZIP paketini kaydet",PALE,()->pick(ZIP)),14);
    }
    void checkpoint() {
        if(project==null)return;
        Scan snapshot=Store.copy(project);
        io.execute(()->{
            try { Store.save(dir,snapshot); }
            catch(IOException e) {runOnUiThread(()->error(e));}
        });
    }
    void refresh() {
        checkpoint();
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
        log(message);
        int token=++generation;
        ProgressBar bar=new ProgressBar(this);
        pad(bar,20,20);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(message).setView(bar).setCancelable(false)
            .setNegativeButton(cancel?"İptal":null,null).show();
        Future<?> f=io.submit(()->{
            try {
                T result=task.run();
                runOnUiThread(()->{
                    if(token!=generation||isFinishing()){
                        if(result instanceof Prepared)((Prepared)result).close();
                        if(result instanceof LocalFlow)((LocalFlow)result).close();
                        return;
                    }
                    dialog.dismiss(); log("Tamamlandı · "+message); done.accept(result);
                });
            } catch(Exception | LinkageError | OutOfMemoryError | StackOverflowError failure) {
                Exception e=failure instanceof Exception?(Exception)failure:
                    new IOException(failure instanceof LinkageError?"Android sürümü uyumsuz.":"Bu paketi işlemek için yeterli bellek yok.",failure);
                runOnUiThread(()->{
                    if(token!=generation||isFinishing())return;
                    dialog.dismiss(); log("Hata · "+message+" · "+e.getClass().getSimpleName()); error(e);
                });
            }
        });
        if(cancel) dialog.getButton(-2).setOnClickListener(v->{log("İptal · "+message);generation++; f.cancel(true);dialog.dismiss();});
    }
    void language(Scan s) {
        int index=Arrays.asList(Language.tags).indexOf(s.language);
        AlertDialog dialog=new AlertDialog.Builder(this)
            .setTitle("Kaynak dili seçin")
            .setSingleChoiceItems(Language.names,Math.max(0,index),null)
            .setPositiveButton("Kaydet",(d,w)->{
                s.language=Language.tags[((AlertDialog)d).getListView().getCheckedItemPosition()];
                refresh();
            }).setNegativeButton("Kapat",null).show();
    }
    void open(Scan s) {
        if(!s.sha.equals(cacheSha))clearSource();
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
                getPreferences(0).edit().remove("last").remove("installed."+project.sha).apply();
                clearSource(); project=null; units=new ArrayList<>(); visible.clear(); go(0);
            })).show();
    }
    void installed(){
        work("Kurulu oyunlar aranıyor",true,()->Installed.list(this),items->{
            if(items.isEmpty()){toast("Başlatılabilir uygulama bulunamadı.");return;}
            LinearLayout panel=column();pad(panel,18,8);
            panel.addView(label("Oyunlar önce gösterilir. Yalnızca izinli olduğunuz uygulamaları seçin.",14,GRAY,false));
            EditText search=new EditText(this);
            search.setHint("Oyun veya paket adı ara");search.setSingleLine();
            panel.addView(search);
            List<Installed> rows=new ArrayList<>(items);
            ListView games=new ListView(this);
            panel.addView(games,new LinearLayout.LayoutParams(-1,dp(340)));
            BaseAdapter adapter=new BaseAdapter(){
                public int getCount(){return rows.size();}
                public Installed getItem(int i){return rows.get(i);}
                public long getItemId(int i){return i;}
                public View getView(int i,View recycled,ViewGroup parent){
                    Installed app=getItem(i);
                    LinearLayout line=row(),text=column();pad(line,2,12);
                    TextView name=label(app.name,16,INK,true);
                    name.setSingleLine();name.setEllipsize(TextUtils.TruncateAt.END);
                    text.addView(name);
                    text.addView(label(app.id,12,GRAY,false));flex(line,text);
                    line.addView(label("  "+app.count+" APK  ›",13,SEA,true));
                    return line;
                }
            };
            games.setAdapter(adapter);
            search.addTextChangedListener(new TextWatcher(){
                public void beforeTextChanged(CharSequence t,int start,int count,int after){}
                public void afterTextChanged(Editable t){}
                public void onTextChanged(CharSequence t,int start,int before,int count){
                    rows.clear();
                    for(Installed item:items)if((item.name+" "+item.id).toLowerCase(Locale.ROOT)
                        .contains(t.toString().trim().toLowerCase(Locale.ROOT)))rows.add(item);
                    adapter.notifyDataSetChanged();
                }
            });
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Cihazdaki oyunlar")
                .setView(panel).setNegativeButton("Kapat",null).show();
            games.setOnItemClickListener((p,v,i,key)->{
                Installed app=rows.get(i);dialog.dismiss();
                work(app.count+" APK okunuyor",true,()->inspectInstalled(app),value->{
                    if(value.warning!=null){
                        log("Birleştirme başarısız · "+value.warning);
                        new AlertDialog.Builder(this).setTitle("Yalnızca ana APK açıldı")
                            .setMessage(value.warning+"\n\nÇeviri ve ZIP aktarımı kullanılabilir. Kurulum paketi oluşturulmadı.")
                            .setNeutralButton("Parçaları kaydet",(x,w)->pick(PARTS))
                            .setPositiveButton("Tamam",null).show();
                    } else log("Kurulu oyun · "+app.count+" APK okundu");
                    clearSource();cached=value.src;cacheSha=value.scan.sha;
                    getPreferences(0).edit().putString("installed."+cacheSha,app.id).apply();
                    open(value.scan);checkpoint();
                });
            });
        });
    }
    void choose() { pick(APK); }
    private LocalFlow cached;
    private String cacheSha="";
    private File built;
    private Uri inputUri;
    void clearSource(){
        if(cached!=null)cached.close();
        cached=null;cacheSha="";inputUri=null;
    }
    void confirmGame() {
        if(project.incomplete){toast("Tüm parçaları içeren arşivi seçin.");return;}
        int ready=0,remaining=0;
        for(Unit u:units) if(u.writable()) {
            if(u.approved)ready++; else remaining++;
        }
        if(ready==0&&!project.merged){toast("Önce bir metni onaylayın.");return;}
        new AlertDialog.Builder(this).setTitle("Cihaz anahtarıyla imzala")
            .setMessage(ready+" Türkçe metin eklenecek. "+remaining+" metin değişmeyecek.\n\nFarklı imzalı mevcut oyunun üzerine kurulamaz. Kayıt kaybını önlemek için ayrı bir test cihazı kullanın.")
            .setNegativeButton("Vazgeç",null).setPositiveButton("Oluştur",(d,w)->{
                if(cached==null||!cached.file.isFile()) {
                    String id=getPreferences(0).getString("installed."+project.sha,null);
                    if(id!=null){
                        work("Kurulu oyun okunuyor",true,()->Installed.read(this,id),src->{
                            clearSource();cached=src;cacheSha=project.sha;buildGame(null);
                        });
                        return;
                    }
                    toast("Projeyi açtığınız APK veya arşivi tekrar seçin.");
                    pick(SOURCE);
                } else buildGame(null);
            }).show();
    }
    LocalFlow prepare(Uri uri)throws Exception {
        try(InputStream in=getContentResolver().openInputStream(uri)){
            return LocalFlow.prepare(in,getCacheDir());
        }
    }
    void buildGame(Uri uri) {
        Scan snapshot=Store.copy(project);
        LocalFlow original=cached;
        work("Paketleniyor ve imza doğrulanıyor",true,()->{
            File output=File.createTempFile("signed-",".apk",getCacheDir());
            boolean complete=false;
            try {
                LocalFlow src=uri==null?original:prepare(uri);
                try {src.build(output,snapshot,DeviceKey.get(snapshot.sha));}
                finally {if(uri!=null)src.close();}
                Scanner.check();
                complete=true;
                return output;
            } catch(LinkageError e) {
                throw new IOException("Android sürümü derleme bileşenini desteklemiyor.",e);
            } finally {if(!complete) output.delete();}
        },output->{
            built=output;
            if(uri!=null)inputUri=uri;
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
        },ok->new AlertDialog.Builder(this).setTitle("İmzalı APK hazır")
            .setMessage("İmza doğrulandı. Kurulum için kaydettiğiniz APK’yı dosya yöneticisinden açın.")
            .setPositiveButton("Tamam",null).show());
    }
    void pick(int kind) {
        Intent i=new Intent(kind==ZIP||kind==SIGNED||kind==PARTS?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(kind==ZIP||kind==PARTS?"application/zip":kind==SIGNED?"application/vnd.android.package-archive":"*/*");
        if(kind==PARTS)i.putExtra(Intent.EXTRA_TITLE,"Orijinal-"+project.sha.substring(0,8)+".zip");
        if(kind==ZIP)i.putExtra(Intent.EXTRA_TITLE,"revanss-tr-"+project.sha.substring(0,8)+".zip");
        if(kind==SIGNED)i.putExtra(Intent.EXTRA_TITLE,"Oyun-TR-"+project.sha.substring(0,8)+".apk");
        try { startActivityForResult(i,kind); } catch(ActivityNotFoundException e){error(e);}
    }
    Prepared inspectInstalled(Installed app)throws Exception {
        LocalFlow src;
        try {src=Installed.read(this,app.id);}
        catch(IOException failure){
            if(app.count<2 || Thread.currentThread().isInterrupted())throw failure;
            File base=new File(getPackageManager().getApplicationInfo(app.id,0).sourceDir);
            try(InputStream in=new FileInputStream(base)){src=LocalFlow.prepare(in,getCacheDir());}
            Prepared value=inspect(src,app.name);
            value.scan.incomplete=true;
            String reason=failure.getMessage();
            value.warning=reason!=null && reason.matches("[\\p{L}0-9 ._:·/-]{1,160}") && !reason.contains("/data/")
                ?reason:"Parçalar birleştirilemedi ("+failure.getClass().getSimpleName()+")";
            value.scan.summary+="\n"+value.warning;
            return value;
        }
        return inspect(src,app.name);
    }
    static final class Prepared implements Closeable {
        String warning;
        final Scan scan;
        final LocalFlow src;
        Prepared(Scan s,LocalFlow f){scan=s;src=f;}
        public void close(){src.close();}
    }
    Prepared inspect(Uri uri)throws Exception {
        ContentResolver resolver=getContentResolver();
        String name="Oyun.apk";
        try(Cursor c=resolver.query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)) {
            if(c!=null&&c.moveToFirst()&&!c.isNull(0)) name=c.getString(0);
        } catch(RuntimeException ignored){}
        return inspect(prepare(uri),name);
    }
    Prepared inspect(LocalFlow src,String name)throws Exception {
        try {
            Scan s=src.scan();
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
                prior.incomplete=s.incomplete; prior.merged=s.merged;
                s=prior;
            }
            if(!old.exists())s.language=Language.tags[Language.guess(s)];
            LocalFlow.fill(s,tools::exact);
            Scanner.check();
            return new Prepared(s,src);
        } catch(Exception | Error e){src.close();throw e;}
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
        else if(request==APK)work("Paket doğrulanıyor ve metinler aranıyor",true,()->inspect(uri),value->{
            clearSource();
            cached=value.src;cacheSha=value.scan.sha;inputUri=uri;
            open(value.scan);checkpoint();
        });
        else if(project==null)toast("Projeyi açıp yeniden deneyin.");
        else if(request==PARTS){
            String id=getPreferences(0).getString("installed."+project.sha,null);
            if(id==null || uri.equals(inputUri)){toast("Kurulu oyunu yeniden seçin.");return;}
            work("Orijinal APK parçaları kaydediliyor",false,()->{
                try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){
                    return Installed.archive(this,id,out);
                }
            },n->toast(n+" orijinal APK kaydedildi. Bu ZIP çeviri içermez."));
        }
        else if(request==SOURCE)buildGame(uri);
        else if(request==IMPORT) {
            Scan copy=Store.copy(project);
            work("Çeviriler eşleştiriliyor",true,()->{
                try(InputStream in=getContentResolver().openInputStream(uri)){
                    Map<String,String> targets=new MemoryReader(copy.language).parse(in);
                    return LocalFlow.fill(copy,u->targets.get(u.source));
                }
            },count->{
                project.units=units=copy.units;tab=0;refresh();
                toast(count+" taslak aktarıldı.");
            });
        }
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
