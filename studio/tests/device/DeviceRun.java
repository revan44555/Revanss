package tr.revanss;

import android.app.Instrumentation;
import android.os.Bundle;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import java.util.*;
import java.io.*;

public final class DeviceRun extends Instrumentation {
    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }
    @Override public void onStart() {
        Bundle result=new Bundle();
        try {
            Context app=getTargetContext();
            File input=new File(app.getCacheDir(),"device-test.apk");
            File output=new File(app.getExternalFilesDir(null),"tested.apk");
            try(InputStream in=getContext().getAssets().open("game.apk");
                OutputStream out=new FileOutputStream(input)){
                GameBuild.copy(in,out);
            }
            Scan project=Scanner.scan(input);
            GameTest.translate(project,getContext().getAssets().open("translations.tsv"));
            Store.save(app.getCacheDir(),project);
            Scan loaded=Store.load(new File(app.getCacheDir(),project.sha+".rvs"));
            GameBuild.build(input,output,loaded,DeviceKey.get(loaded.sha));
            android.content.pm.ApplicationInfo info=app.getPackageManager()
                .getPackageArchiveInfo(output.getAbsolutePath(),0).applicationInfo;
            info.sourceDir=info.publicSourceDir=output.getAbsolutePath();
            Resources res=app.getPackageManager().getResourcesForApplication(info);
            Configuration config=new Configuration(res.getConfiguration());
            config.setLocale(new Locale("tr","TR"));
            res.updateConfiguration(config,res.getDisplayMetrics());
            int id=res.getIdentifier("title","string","tr.revanss.garden");
            if(!"Yıldız Bahçesi".equals(res.getString(id)))throw new AssertionError(res.getString(id));
            config.setLocale(Locale.US);
            res.updateConfiguration(config,res.getDisplayMetrics());
            if(!"Star Garden".equals(res.getString(id)))throw new AssertionError(res.getString(id));
            try(InputStream archive=getContext().getAssets().open("input.xapk");
                LocalFlow src=LocalFlow.prepare(archive,app.getCacheDir())) {
                Scan merged=src.scan();
                if(!src.merged)throw new AssertionError("Split not detected");
                for(Unit u:merged.units)if(u.key.equals("title"))u.target="Oyuna başla";
                if(LocalFlow.approveClean(merged)!=1)throw new AssertionError("Automatic approval failed");
                File single=new File(app.getExternalFilesDir(null),"merged.apk");
                src.build(single,merged,DeviceKey.get(merged.sha));
                android.content.pm.ApplicationInfo item=app.getPackageManager()
                    .getPackageArchiveInfo(single.getAbsolutePath(),0).applicationInfo;
                item.sourceDir=item.publicSourceDir=single.getAbsolutePath();
                Resources localized=app.getPackageManager().getResourcesForApplication(item);
                config.setLocale(new Locale("tr","TR"));
                localized.updateConfiguration(config,localized.getDisplayMetrics());
                int title=localized.getIdentifier("title","string","tr.revanss.fixture");
                if(!"Oyuna başla".equals(localized.getString(title)))throw new AssertionError("Split translation");
            }
            input.delete();
            result.putString("status","BUILD_OK");
            finish(-1,result);
        } catch(Throwable e){
            result.putString("failure",android.util.Log.getStackTraceString(e));
            finish(0,result);
        }
    }
}
