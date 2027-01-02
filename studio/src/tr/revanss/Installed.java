package tr.revanss;

import android.content.*;
import android.content.pm.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;

final class Installed {
    final String id,name;
    final boolean game;
    final int count;

    Installed(PackageManager pm,ApplicationInfo info) {
        id=info.packageName;
        name=info.loadLabel(pm).toString().replaceAll("[\\p{Cntrl}]+"," ").trim();
        game=info.category==ApplicationInfo.CATEGORY_GAME || (info.flags&ApplicationInfo.FLAG_IS_GAME)!=0;
        count=1+(info.splitSourceDirs==null?0:info.splitSourceDirs.length);
    }

    static List<Installed> list(Context c) {
        PackageManager pm=c.getPackageManager();
        Map<String,Installed> games=new HashMap<>();
        Intent launch=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for(ResolveInfo r:pm.queryIntentActivities(launch,0)){
            Scanner.check();
            ApplicationInfo info=r.activityInfo.applicationInfo;
            if(!info.packageName.equals(c.getPackageName())&&!games.containsKey(info.packageName))
                games.put(info.packageName,new Installed(pm,info));
        }
        List<Installed> result=new ArrayList<>(games.values());
        result.sort((a,b)->a.game==b.game?a.name.compareToIgnoreCase(b.name):a.game?-1:1);
        return result;
    }

    // Preserve the original signed files, even when their modules cannot be flattened.
    static int archive(Context context,String id,OutputStream dest)throws Exception {
        if(dest==null)throw new IOException("Hedef açılamadı.");
        ApplicationInfo info=context.getPackageManager().getApplicationInfo(id,0);
        List<String> paths=new ArrayList<>();
        paths.add(info.sourceDir);
        if(info.splitSourceDirs!=null)Collections.addAll(paths,info.splitSourceDirs);
        try(ZipOutputStream zip=new ZipOutputStream(new BufferedOutputStream(dest))){
            zip.setLevel(0);
            for(int i=0;i<paths.size();i++){
                Scanner.check();
                File file=new File(paths.get(i));
                zip.putNextEntry(new ZipEntry(i==0?"base.apk":"split-"+i+".apk"));
                try(InputStream input=new FileInputStream(file)){
                    GameBuild.copy(input,zip);
                }
                zip.closeEntry();
            }
        }
        return paths.size();
    }

    static LocalFlow read(Context c,String id)throws Exception {
        ApplicationInfo info=c.getPackageManager().getApplicationInfo(id,0);
        File base=new File(info.sourceDir);
        if(info.splitSourceDirs==null || info.splitSourceDirs.length==0){
            try(InputStream in=new FileInputStream(base)){return LocalFlow.prepare(in,c.getCacheDir());}
        }
        List<File> parts=new ArrayList<>();
        parts.add(base);
        for(String path:info.splitSourceDirs)parts.add(new File(path));
        File output=File.createTempFile("scan",".apk",c.getCacheDir());
        try {
            SplitMerge.merge(parts,output);
            return new LocalFlow(output,true);
        } catch(Exception | Error failure){output.delete();throw failure;}
    }
}
