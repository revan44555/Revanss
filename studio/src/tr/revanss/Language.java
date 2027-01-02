package tr.revanss;

import java.util.Locale;

final class Language {
    static final String[] tags={"und","en","de","fr","es","it","pt","ru","ja","ko","zh","ar","pl"};
    static final String[] names={"Otomatik / çok dilli","İngilizce","Almanca","Fransızca","İspanyolca","İtalyanca","Portekizce","Rusça","Japonca","Korece","Çince","Arapça","Lehçe"};
    private static final String[] words={"","play game settings score start quit continue back exit the your new save load cancel level retry","spielen spiel einstellungen zurück beenden speichern das und","jouer partie paramètres retour quitter sauvegarder les une","jugar partida ajustes volver salir guardar los una","gioca partita impostazioni indietro esci salva gli","jogar configurações voltar sair salvar novo"};
    static int guess(Scan s) {
        // Some games contain parallel dialogue in several scripts. A single
        // guessed filter would silently omit matching rows from multilingual TMX.
        int latin=0, other=0;
        for(Unit u:s.units) {
            if(!u.hermes() && !u.origin.startsWith("RN:"))continue;
            for(int i=0;i<u.source.length();i++){
                char c=u.source.charAt(i);
                if(!Character.isLetter(c))continue;
                if(c>='a'&&c<='z'||c>='A'&&c<='Z')latin++;
                else if(c>='\u0400'&&c<='\u04ff'||c>='\u0600'&&c<='\u06ff'||
                        c>='\u3040'&&c<='\u9fff'||c>='\uac00'&&c<='\ud7af')other++;
                break;
            }
            if(latin>=8 && other>=8)return 0;
        }
        int[] votes=new int[tags.length];
        int seen=0;
        for(Unit u:s.units) {
            if(u.origin.endsWith(".dex"))continue;
            if(++seen>300)break;
            String t=u.source.toLowerCase(Locale.ROOT);
            if(t.matches("(?s).*?[ぁ-ヿ].*"))votes[8]+=3;
            else if(t.matches("(?s).*?[一-鿿].*"))votes[10]++;
            if(t.matches("(?s).*?[а-я].*"))votes[7]++;
            if(t.matches("(?s).*?[가-힣].*"))votes[9]++;
            if(t.matches("(?s).*?[ء-ي].*"))votes[11]++;
            for(String w:t.split("[^\\p{L}]+"))if(w.length()>1)
                for(int i=1;i<words.length;i++)if((" "+words[i]+" ").contains(" "+w+" "))votes[i]++;
        }
        int best=0;
        for(int i=1;i<votes.length;i++)if(votes[i]>votes[best])best=i;
        for(int i=1;i<votes.length;i++)if(i!=best&&votes[i]==votes[best])return 0;
        return votes[best]>=2?best:0;
    }
}
