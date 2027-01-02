package tr.revanss;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.text.*;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.security.KeyStore;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

import static java.nio.charset.StandardCharsets.UTF_8;

// All edits happen on the UI thread. The worker returns drafts only.
final class Tools {
    private final Main a;
    private final SharedPreferences config, terms, history;
    private static final String DEFAULT = "https://integrate.api.nvidia.com/v1/chat/completions";
    private static final String DEFAULT_MODEL = "qwen/qwen4-35b-a3b";
    private static final String ALIAS = "revanss.chat";
    private Job current;

    Tools(Main activity) {
        a = activity;
        config = a.getSharedPreferences("chat", 0);
        terms = a.getSharedPreferences("terms", 0);
        history = a.getSharedPreferences("memory", 0);
    }

    private int dp(int size) {
        return Math.round(size * a.getResources().getDisplayMetrics().density);
    }

    private EditText field(LinearLayout box, String label, String initial, int max) {
        TextView title = new TextView(a);
        title.setText(label);
        title.setPadding(0, dp(12), 0, 0);
        box.addView(title);
        EditText input = new EditText(a);
        input.setTextSize(16);
        input.setFilters(new InputFilter[]{ new InputFilter.LengthFilter(max) });
        input.setText(initial);
        box.addView(input);
        return input;
    }

    private LinearLayout box() {
        LinearLayout layout = new LinearLayout(a);
        layout.setPadding(dp(20), dp(4), dp(20), dp(8));
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private AlertDialog.Builder form(String title, LinearLayout box) {
        ScrollView scroll = new ScrollView(a);
        scroll.addView(box);
        return new AlertDialog.Builder(a).setTitle(title).setView(scroll)
            .setNegativeButton("Vazgeç", null);
    }

    void settings() {
        LinearLayout panel = box();
        String old = config.getString("url", DEFAULT);
        LinearLayout providers=a.row();
        panel.addView(providers);
        EditText url = field(panel, "OpenAI uyumlu HTTPS adresi", old, 512);
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        EditText model = field(panel, "Model kimliği", config.getString("model", DEFAULT_MODEL), 180);
        model.setHint(DEFAULT_MODEL);
        model.setSingleLine(true);
        EditText token = field(panel, "API anahtarı", "", 2048);
        token.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        token.setSaveEnabled(false);
        token.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        if (config.contains("secret")) token.setHint("Kayıtlı anahtarı koru");
        String router="https://openrouter.ai/api/v1/chat/completions";
        a.flex(providers,a.action("NVIDIA",Main.PALE,()->{
            token.setText("");url.setText(DEFAULT);model.setText(DEFAULT_MODEL);
            token.setHint(old.equals(DEFAULT)&&config.contains("secret")?"Kayıtlı anahtarı koru":"NVIDIA anahtarı");
        }));
        a.flex(providers,a.action("OpenRouter",Main.PALE,()->{
            token.setText("");url.setText(router);model.setText("openrouter/free");
            token.setHint(old.equals(router)&&config.contains("secret")?"Kayıtlı anahtarı koru":"OpenRouter anahtarı");
        }));
        TextView info = new TextView(a);
        info.setText("Yalnızca güvendiğiniz bir adres kullanın. Adres değişirse yeni anahtar gerekir. Her gönderim öncesinde onayınız alınır.");
        panel.addView(info);
        AlertDialog dialog = form("Çeviri sağlayıcısı", panel)
            .setPositiveButton("Kaydet", null)
            .setNeutralButton("Anahtarı sil", (d,w) -> {
                config.edit().remove("secret").apply();
                a.toast("Anahtar silindi");
            }).show();
        dialog.getButton(-1).setOnClickListener(v -> {
            String endpoint = url.getText().toString().trim();
            String id = model.getText().toString().trim();
            String key = token.getText().toString().trim();
            try {
                URI uri = new URI(endpoint);
                if (!"https".equals(uri.getScheme()) || uri.getHost() == null ||
                    uri.getUserInfo()!=null || uri.getFragment()!=null || uri.getQuery()!=null)
                    throw new IllegalArgumentException();
            } catch (Exception ex) {
                url.setError("Geçerli, sorgusuz bir HTTPS adresi girin");
                return;
            }
            if (!id.matches("[!-~]+")) {
                model.setError("Boşluksuz model kimliği girin");
                return;
            }
            if (!key.matches("[!-~]+") &&
                !(key.isEmpty() && old.equals(endpoint) && config.contains("secret"))) {
                token.setError("Geçerli bir anahtar girin");
                return;
            }
            try {
                SharedPreferences.Editor editor = config.edit();
                if (!key.isEmpty()) editor.putString("secret", protect(key, endpoint, true));
                editor.putString("model", id).putString("url", endpoint).apply();
                dialog.dismiss();
                a.toast("Sağlayıcı kaydedildi");
            } catch (Exception ex) {
                a.toast("Android anahtar deposuna erişilemedi");
            }
        });
    }

    // Bind ciphertext to the exact provider URL so keys cannot follow edits.
    private static String protect(String data, String endpoint, boolean save) throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey key = (SecretKey) store.getKey(ALIAS, null);
        if (save && key == null) {
            KeyGenerator generator = KeyGenerator.getInstance("AES", "AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding").setKeySize(256).build());
            key = generator.generateKey();
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        if (save) {
            cipher.init(Cipher.ENCRYPT_MODE, key);
            cipher.updateAAD(endpoint.getBytes(UTF_8));
            return Base64.getEncoder().encodeToString(cipher.getIV()) + "." +
                Base64.getEncoder().encodeToString(cipher.doFinal(data.getBytes(UTF_8)));
        }
        int split = data.indexOf('.');
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128,
            Base64.getDecoder().decode(data.substring(0, split))));
        cipher.updateAAD(endpoint.getBytes(UTF_8));
        return new String(cipher.doFinal(Base64.getDecoder().decode(data.substring(split+1))), UTF_8);
    }

    void memory() { library(history); }
    void glossary() { library(terms); }

    // Encode arbitrary APK text to avoid illegal XML control characters in preferences.
    private String encode(String s) { return Base64.getEncoder().encodeToString(s.getBytes(UTF_8)); }
    private String decode(String s) { return new String(Base64.getDecoder().decode(s), UTF_8); }

    String exact(Unit u) {
        return decode(history.getString(encode(u.source), ""));
    }

    void remember(Unit u) {
        if (u.approved && !u.target.trim().isEmpty() && u.source.length() <= 8192 && u.target.length() <= 8192)
            history.edit().putString(encode(u.source), encode(u.target)).apply();
    }

    private String matches(Unit u) {
        StringBuilder out = new StringBuilder();
        String source = Terminology.fold(u.source);
        for (Map.Entry<String,?> entry : terms.getAll().entrySet()) {
            String word = decode(entry.getKey());
            if (!Terminology.contains(source, word)) continue;
            if (out.length() > 0) out.append(" · ");
            out.append(word).append(" → ").append(decode((String)entry.getValue()));
            if (out.length() >= 512) break;
        }
        return out.toString();
    }

    String hint(Unit u) {
        String saved = exact(u);
        String glossary = matches(u);
        return (saved.isEmpty() ? "" : "Bellek • " + saved) +
            (glossary.isEmpty() ? "" : (saved.isEmpty() ? "" : "\n") + "Sözlük • " + glossary);
    }

    private void library(SharedPreferences store) {
        LinearLayout panel = box();
        EditText filter = field(panel, "Kaynakta veya çeviride ara", "", 256);
        ListView list = new ListView(a);
        panel.addView(list, -1, dp(240));
        List<String> keys = new ArrayList<>();
        for (String k : store.getAll().keySet()) keys.add(decode(k));
        Collections.sort(keys, String.CASE_INSENSITIVE_ORDER);
        List<String> visible = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (String source : keys) labels.add(source + "\n→ " + decode(store.getString(encode(source), "")));
        if (keys.isEmpty()) filter.setHint("Henüz kayıt yok");
        ArrayAdapter<String> rows = new ArrayAdapter<>(a, android.R.layout.simple_list_item_1);
        list.setAdapter(rows);
        Runnable render = () -> {
            visible.clear();
            rows.setNotifyOnChange(false);
            rows.clear();
            String q = filter.getText().toString().toLowerCase(Locale.ROOT);
            for (int i = 0; i < labels.size(); i++) {
                String row = labels.get(i);
                if (q.isEmpty() || row.toLowerCase(Locale.ROOT).contains(q)) {
                    visible.add(keys.get(i));
                    rows.add(row.length()>256 ? row.substring(0,256)+"…" : row);
                }
            }
            rows.notifyDataSetChanged();
        };
        filter.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) {}
            public void afterTextChanged(Editable e) { render.run(); }
        });
        render.run();
        String title = store == history ? "Çeviri belleği" : "Terim sözlüğü";
        AlertDialog dialog = new AlertDialog.Builder(a).setTitle(title + " · " + keys.size())
            .setView(panel).setNegativeButton("Kapat",null)
            .setPositiveButton("Yeni kayıt", (d,w)->edit(store,null)).show();
        list.setOnItemClickListener((p,v,i,id)->{
            dialog.dismiss();
            edit(store, visible.get(i));
        });
    }

    private void edit(SharedPreferences store, String old) {
        LinearLayout panel = box();
        int limit = store==terms ? 160 : 8192;
        EditText source = field(panel, "Kaynak", old==null ? "" : old, limit);
        EditText target = field(panel, "Türkçe", old==null ? "" : decode(store.getString(encode(old),"")), limit);
        AlertDialog.Builder builder = form(old==null ? "Yeni kayıt" : "Kaydı düzenle", panel)
            .setPositiveButton("Kaydet", null);
        if (old != null) builder.setNeutralButton("Sil", (d,w) ->
            new AlertDialog.Builder(a).setTitle("Bu kayıt silinsin mi?")
                .setNegativeButton("Vazgeç",null).setPositiveButton("Sil",(x,y)-> {
                    store.edit().remove(encode(old)).apply();
                    library(store);
                }).show());
        AlertDialog dialog = builder.show();
        dialog.getButton(-1).setOnClickListener(v->{
            String s = source.getText().toString();
            String t = target.getText().toString();
            if (s.trim().isEmpty() || t.trim().isEmpty()) {
                a.toast("Her iki alanı da doldurun");
                return;
            }
            if (store == terms) {
                for (String key : store.getAll().keySet()) {
                    String existing = decode(key);
                    if (!existing.equals(old) && Terminology.fold(s).equals(Terminology.fold(existing))) {
                        source.setError("Bu terim zaten kayıtlı");
                        return;
                    }
                }
            }
            if (!s.equals(old) && store.contains(encode(s))) {
                source.setError("Bu kaynak zaten kayıtlı");
                return;
            }
            SharedPreferences.Editor editor = store.edit();
            if (old!=null) editor.remove(encode(old));
            editor.putString(encode(s),encode(t)).apply();
            dialog.dismiss();
            library(store);
        });
    }

    void suggest(Unit u) {
        if (u.approved) { a.toast("Önce onayı kaldırın"); return; }
        if (u.source.length() > 4096) { a.toast("Kaynak 4096 karakteri aşıyor"); return; }
        String local = exact(u);
        if (local.isEmpty()) {
            confirm(Collections.singletonList(u));
            return;
        }
        new AlertDialog.Builder(a).setTitle("Bellekte tam eşleşme")
            .setMessage(local+"\n\nMevcut taslak değiştirilecek.")
            .setNegativeButton("Vazgeç",null)
            .setNeutralButton("Yapay zekâ", (d,w)->confirm(Collections.singletonList(u)))
            .setPositiveButton("Kullan",(d,w)->{u.target=local; a.refresh();}).show();
    }

    void batch() {
        Scan copy=Store.copy(a.project);
        a.work("Bellek eşleştiriliyor",true,()->LocalFlow.fill(copy,this::exact),count->{
            if(count>0) {
                a.units=a.project.units=copy.units;
                a.refresh();
                a.toast(count+" taslak bellekten dolduruldu.");
            }
            List<Unit> remote=new ArrayList<>();
            for(Unit u:a.units)if(!u.approved && u.target.isEmpty() && u.source.length()<=4096 && u.writable())
                remote.add(u);
            if(!remote.isEmpty())confirm(remote);
            else if(count==0)a.toast("Uygun boş metin yok.");
        });
    }

    private void confirm(List<Unit> items) {
        if (!config.contains("secret")) { settings(); return; }
        String endpoint = config.getString("url", DEFAULT);
        String model = config.getString("model", DEFAULT_MODEL);
        LinearLayout panel=box();
        TextView info=new TextView(a);
        CheckBox all=new CheckBox(a), context=new CheckBox(a), review=new CheckBox(a);
        Runnable update=()->{
            int n=all.isChecked()?items.size():Math.min(items.size(),50);
            info.setText(endpoint+"\n"+model+"\n\n"+n+" metin, dil kodu ve ilgili sözlük terimleri gönderilecek. "+
                "En çok "+(n*(review.isChecked()?2:1))+" istek yapılır. Ücret oluşabilir. APK gönderilmez. Sonuçlar taslak olarak kaydedilir.");
        };
        panel.addView(info);
        if(items.size()>50) {
            all.setText("Tümünü çevir • "+items.size()+" metni sırayla gönder");
            all.setOnCheckedChangeListener((v,b)->update.run());
            panel.addView(all);
        }
        context.setText("Bağlam ekle • Aynı JSON konuşmasından kısa kaynak satırları ve ilgili onaylı örnekler de gönderilir.");
        review.setChecked(true);
        review.setText("Sadece şüpheli çevirileri tekrar denetle • Hata veya uyarıda ilk yanıt da gönderilir.");
        review.setOnCheckedChangeListener((v,b)->update.run());
        update.run();
        EditText note=field(panel,"Sahne ve üslup notu (isteğe bağlı, bu grupla gönderilir)","",480);
        note.setHint("Ör. İki kardeş tartışıyor. Birbirlerine sen diyorlar.");
        panel.addView(context);
        panel.addView(review);
        form("Çeviriye izin veriyor musunuz?",panel)
            .setPositiveButton("Gönder",(d,w)->{
                if (current!=null) return;
                List<Unit> selected=all.isChecked()?items:items.subList(0,Math.min(50,items.size()));
                current = new Job(selected, endpoint, model,context.isChecked(),review.isChecked(),note.getText().toString().trim());
                current.start();
            }).show();
    }

    void close() {
        if (current!=null) current.stop(false);
    }

    private final class Job implements Runnable {
        final List<Unit> items;
        final String endpoint, model, note;
        final boolean context, review;
        int processed, rejected;
        final Map<Unit,String> drafts = new LinkedHashMap<>();
        final AlertDialog dialog;
        final Thread thread = new Thread(this,"Revanss-translation");
        volatile HttpsURLConnection connection;
        volatile boolean stopped;
        Job(List<Unit> items, String endpoint, String model, boolean context, boolean review, String note) {
            this.note=note;
            this.context=context;
            this.review=review;
            this.items=items;
            this.endpoint=endpoint;
            this.model=model;
            dialog=new AlertDialog.Builder(a).setTitle("Türkçe çeviri")
                .setMessage("Bağlanılıyor…").setCancelable(false)
                .setNegativeButton("Durdur",(d,w)->stop(true)).create();
        }
        void start() {
            a.log("Çeviri başladı · "+items.size()+" satır");
            dialog.show();
            thread.start();
        }
        void stop(boolean apply) {
            stopped=true;
            thread.interrupt();
            HttpsURLConnection active=connection;
            if (active!=null) new Thread(active::disconnect).start();
            if (apply) finish("Durduruldu");
            else { dialog.dismiss(); current=null; }
        }
        void finish(String status) {
            if (current!=this) return;
            current=null;
            dialog.dismiss();
            if (a.isDestroyed() || a.isFinishing()) return;
            if(items.size()==1 && drafts.containsKey(items.get(0)) && !items.get(0).target.isEmpty()) {
                Unit row=items.get(0);
                String proposal=drafts.get(row);
                LinearLayout panel=box();
                TextView diff=new TextView(a);
                Unit check=new Unit(row.key,row.source,row.origin);
                check.target=proposal;
                diff.setText("Kaynak\n"+row.source+"\n\nMevcut taslak\n"+row.target+
                    "\n\nYeni öneri\n"+proposal+"\n\n"+a.issues(check));
                panel.addView(diff);
                form("Çevirileri karşılaştır",panel).setPositiveButton("Öneriyi kullan",(d,w)->{
                    row.target=proposal;
                    a.refresh();
                }).show();
                return;
            }
            int flagged=0;
            for (Map.Entry<Unit,String> entry : drafts.entrySet()) {
                Unit u=entry.getKey();
                u.target=entry.getValue();
                if (!Quality.warnings(u).isEmpty()) flagged++;
            }
            if (!drafts.isEmpty()) a.refresh();
            a.log(status+" · "+drafts.size()+" taslak · "+flagged+" uyarı · "+rejected+" ret");
            a.toast(status+" · "+drafts.size()+" taslak · "+flagged+" uyarı · "+rejected+" biçim hatası atlandı");
        }
        public void run() {
            String status="Tamamlandı";
            try {
                String token=protect(config.getString("secret",""), endpoint, false);
                for (Unit u : items) {
                    if (stopped) return;
                    Translation task=new Translation(u,a.units,a.project.language,matches(u),context);
                    if(!note.isEmpty()) task.fields.put("sceneAndStyle",note);
                    String text=task.run((system,input)->translate(system,input,token),review);
                    a.runOnUiThread(()->{
                        if (stopped || current!=this) return;
                        if(text==null) rejected++; else drafts.put(u,text);
                        dialog.setMessage((++processed)+" / "+items.size()+" işlendi");
                        if(items.size()>50 && processed%50==0) {
                            for(Map.Entry<Unit,String> e:drafts.entrySet())
                                if(e.getKey().target.isEmpty())e.getKey().target=e.getValue();
                            a.checkpoint();
                        }
                    });
                }
            } catch (SocketTimeoutException e) {
                status="Zaman aşımı";
            } catch (HttpFailure e) {
                status="Sağlayıcı hatası "+e.status;
            } catch (java.security.GeneralSecurityException e) {
                status="Anahtarı yeniden kaydedin";
            } catch (Exception | StackOverflowError e) {
                status="Bağlantı veya yanıt hatası";
            }
            String result=status;
            a.runOnUiThread(()->finish(result));
        }

        String translate(String system,Map<String,Object> input,String key) throws Exception {
            if(stopped) throw new InterruptedException();
            JSONArray messages=new JSONArray().put(new JSONObject().put("role","system").put("content",system))
                .put(new JSONObject().put("role","user").put("content",new JSONObject(input).toString()));
            byte[] body=new JSONObject().put("model",model).put("messages",messages)
                .put("stream",false).put("max_tokens",2048).toString().getBytes(UTF_8);
            HttpsURLConnection c=(HttpsURLConnection)new URL(endpoint).openConnection();
            connection=c;
            try {
                c.setConnectTimeout(12000);
                c.setReadTimeout(45000);
                c.setInstanceFollowRedirects(false);
                c.setRequestMethod("POST");
                c.setRequestProperty("Authorization","Bearer "+key);
                c.setRequestProperty("Content-Type","application/json; charset=utf-8");
                c.setFixedLengthStreamingMode(body.length);
                c.setDoOutput(true);
                if (stopped) throw new InterruptedException();
                try (OutputStream stream=c.getOutputStream()) { stream.write(body); }
                int code=c.getResponseCode();
                if (code!=200) throw new HttpFailure(code);
                ByteArrayOutputStream data=new ByteArrayOutputStream();
                try (InputStream stream=c.getInputStream()) {
                    byte[] buf=new byte[4096];
                    int n;
                    while ((n=stream.read(buf))!=-1) {
                        if (stopped || data.size()+n>131072) throw new IOException();
                        data.write(buf,0,n);
                    }
                }
                JSONObject choice=new JSONObject(data.toString("UTF-8"))
                    .getJSONArray("choices").getJSONObject(0);
                Object value=choice.getJSONObject("message").get("content");
                if (!(value instanceof String) || !"stop".equals(choice.optString("finish_reason","stop")))
                    throw new IOException();
                String answer=(String)value;
                if (answer.trim().isEmpty() || answer.length()>8192) throw new IOException();
                return answer;
            } finally {
                connection=null;
                c.disconnect();
            }
        }
    }

    private static final class HttpFailure extends Exception {
        final int status;
        HttpFailure(int code) { status=code; }
    }
}
