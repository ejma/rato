package es.emiliomazuecos.rato;
import java.io.*; import java.nio.file.*; import java.time.*; import java.util.*; import org.json.*;

public class CoreTest {
    static ZoneId Z = ZoneId.of("Europe/Madrid"); static int n;
    static void eq(String w, Object a, Object b){ n++; if(!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(w+": "+a+" != "+b); }
    static long at(String s){ return LocalDateTime.parse(s).atZone(Z).toInstant().toEpochMilli(); }
    static Core.Ev e(String t,int ty,String p,String c){ return new Core.Ev(at(t),ty,p,c); }
    static long ms(TreeMap<LocalDate,Core.Day> d,String day,String p){ Core.Day x=d.get(LocalDate.parse(day)); return x==null||!x.apps.containsKey(p)?0:x.apps.get(p)[0]; }
    static long op(TreeMap<LocalDate,Core.Day> d,String day,String p){ return d.get(LocalDate.parse(day)).apps.get(p)[1]; }
    static final long M=60000;

    public static void main(String[] a) throws Exception {
        String D="2026-12-28T";
        // cambio de actividad dentro de la app y STOPPED tardío: no corta ni duplica
        List<Core.Ev> l=Arrays.asList(e(D+"10:00:00",1,"yt","Home"),e(D+"10:05:00",2,"yt","Home"),e(D+"10:05:00",1,"yt","Watch"),
            e(D+"10:05:01",23,"yt","Home"),e(D+"10:20:00",2,"yt","Watch"),e(D+"10:20:00",1,"launch","L"),e(D+"10:20:01",23,"yt","Watch"));
        TreeMap<LocalDate,Core.Day> r=Core.compute(l,at(D+"11:00:00"),Z,new HashSet<String>(Arrays.asList("yt")),null);
        eq("20 min",ms(r,"2026-12-28","yt"),20*M); eq("1 apertura",op(r,"2026-12-28","yt"),1); eq("launcher fuera",ms(r,"2026-12-28","launch"),0);
        // misma clase dos veces (vídeo -> otro vídeo): el STOPPED de la primera no cierra la segunda
        l=Arrays.asList(e(D+"10:00:00",1,"yt","W"),e(D+"10:05:00",2,"yt","W"),e(D+"10:05:00",1,"yt","W"),e(D+"10:05:01",23,"yt","W"),e(D+"10:15:00",2,"yt","W"));
        eq("misma clase",ms(Core.compute(l,at(D+"11:00:00"),Z,null,null),"2026-12-28","yt"),15*M);
        // cierre forzado: STOPPED sin PAUSED
        l=Arrays.asList(e(D+"10:00:00",1,"yt","W"),e(D+"10:07:00",23,"yt","W"));
        eq("crash",ms(Core.compute(l,at(D+"11:00:00"),Z,null,null),"2026-12-28","yt"),7*M);
        // pantalla apagada sin PAUSED, y PAUSED tardío
        l=Arrays.asList(e(D+"10:00:00",1,"yt","W"),e(D+"10:09:00",16,"android",""),e(D+"10:09:01",2,"yt","W"),e(D+"10:30:00",18,"android",""));
        r=Core.compute(l,at(D+"11:00:00"),Z,null,null); eq("pantalla",ms(r,"2026-12-28","yt"),9*M); eq("desbloqueos",r.get(LocalDate.parse("2026-12-28")).unlocks,1);
        // batería agotada: cuenta hasta el último evento, no hasta el arranque
        l=Arrays.asList(e(D+"10:00:00",1,"yt","W"),e(D+"10:03:00",5,"x",""),e(D+"14:00:00",27,"android",""));
        eq("bateria",ms(Core.compute(l,at(D+"15:00:00"),Z,null,null),"2026-12-28","yt"),3*M);
        // cruza medianoche + horas
        l=Arrays.asList(e("2026-12-27T23:40:00",1,"yt","W"),e(D+"00:25:00",2,"yt","W"));
        r=Core.compute(l,at(D+"11:00:00"),Z,null,null); eq("antes",ms(r,"2026-12-27","yt"),20*M); eq("después",ms(r,"2026-12-28","yt"),25*M);
        eq("hora 23",r.get(LocalDate.parse("2026-12-27")).hours[23],20*M); eq("hora 0",r.get(LocalDate.parse("2026-12-28")).hours[0],25*M);
        // sigue abierta ahora
        Set<String> fg=new HashSet<String>();
        l=Arrays.asList(e(D+"10:00:00",1,"yt","W")); eq("abierta",ms(Core.compute(l,at(D+"10:12:00"),Z,null,fg),"2026-12-28","yt"),12*M); eq("fg",fg,"[yt]");
        // cambio de hora (25 oct 2026, día de 25 h)
        l=Arrays.asList(e("2026-10-25T01:30:00",1,"yt","W"),e("2026-10-25T04:00:00",2,"yt","W"));
        r=Core.compute(l,at("2026-10-26T10:00:00"),Z,null,null); eq("cambio hora",ms(r,"2026-10-25","yt"),210*M);
        long hs=0; for(long h:r.get(LocalDate.parse("2026-10-25")).hours) hs+=h; eq("suma horas",hs,210*M);

        // historial: día incompleto no entra, y no se pisa con menos datos
        JSONObject st=Core.emptyState(); LocalDate T=LocalDate.parse("2026-12-28");
        TreeMap<LocalDate,Core.Day> d=new TreeMap<>();
        for(int i=0;i<=8;i++){ Core.Day x=new Core.Day(); x.app("yt")[0]=60*M; d.put(T.minusDays(i),x);} 
        Core.merge(st,d,T.minusDays(8),at("2026-12-20T09:00:00"),at(D+"12:00:00"),Z);
        eq("incompleto fuera",st.getJSONObject("days").has("2026-12-20"),false); eq("completo",st.getJSONObject("days").has("2026-12-21"),true);
        d.get(T.minusDays(3)).app("yt")[0]=10*M; Core.merge(st,d,T.minusDays(8),0,at(D+"12:00:00"),Z);
        eq("no pisa",Core.total(st.getJSONObject("days").getJSONObject("2026-12-25")),60*M);
        d.get(T).app("yt")[0]=20*M;

        // objetivos: límite, edición con fecha, racha, batir la media
        JSONObject g=new JSONObject().put("name","YT").put("apps",new JSONArray().put("yt")).put("mode","limit").put("min",45);
        Core.saveGoal(st,g,LocalDate.parse("2026-12-24"),"g1"); // 45 min: 24..27 usados 60 => fallos
        JSONObject v=Core.goalView(st.getJSONObject("days"),st.getJSONArray("goals").getJSONObject(0),T);
        eq("racha 0",v.getInt("streak"),0); eq("fallos",v.getInt("done"),4);
        Core.saveGoal(st,g.put("id","g1").put("min",70),LocalDate.parse("2026-12-26"),"x");
        v=Core.goalView(st.getJSONObject("days"),st.getJSONArray("goals").getJSONObject(0),T);
        eq("no reescribe el pasado",v.getInt("done")+"/"+v.getInt("met"),"4/2"); eq("racha 2",v.getInt("streak"),2); eq("cerca",v.getJSONObject("today").getString("s"),"near");
        Core.saveGoal(st,new JSONObject().put("name","Todo").put("apps",new JSONArray().put("*")).put("mode","beat").put("pct",10),T,"g2");
        v=Core.goalView(st.getJSONObject("days"),st.getJSONArray("goals").getJSONObject(1),T);
        eq("batir 10%",v.getJSONObject("today").getLong("target"),54*M); eq("superado",v.getJSONObject("today").getString("s"),"over");
        // avisos: una vez por nivel
        List<Core.Alert> al=Core.alerts(st,T); eq("2 avisos",al.size(),2); System.out.println("  aviso: "+al.get(0).title+" | "+al.get(0).text); System.out.println("  aviso: "+al.get(1).title+" | "+al.get(1).text);
        eq("no repite",Core.alerts(st,T).size(),0);
        eq("siguiente",Core.nextCheck(st,T,new HashSet<String>(Arrays.asList("yt"))),10*M+1500);
        Core.deleteGoal(st,"g1"); eq("borrado",st.getJSONArray("goals").length(),1); eq("sin más",Core.nextCheck(st,T,new HashSet<String>()),-1);
        // desbloqueos: límite fijo, batir la media, avisos y rangos
        JSONObject du=st.getJSONObject("days"); for(int i=1;i<=7;i++) du.getJSONObject(T.minusDays(i).toString()).put("u",50); du.getJSONObject(T.toString()).put("u",38);
        Core.saveGoal(st,new JSONObject().put("name","Desbloqueos").put("metric","unlocks").put("mode","limit").put("n",45),T.minusDays(2),"u1");
        v=Core.goalView(du,st.getJSONArray("goals").getJSONObject(1),T);
        eq("unl",v.getJSONObject("today").getString("s")+v.getJSONObject("today").getLong("used")+"/"+v.getJSONObject("today").getLong("target"),"near38/45"); eq("unl pasado",v.getInt("done")+"/"+v.getInt("met"),"2/0");
        al=Core.alerts(st,T); eq("unl aviso",al.size()+" "+al.get(0).title+" "+al.get(0).text,"1 Desbloqueos: quedan 7 Llevas 38 de 45 desbloqueos hoy.");
        eq("unl espera",Core.nextCheck(st,T,new HashSet<String>()),5*M); du.getJSONObject(T.toString()).put("u",43); eq("unl espera corta",Core.nextCheck(st,T,new HashSet<String>()),2*M);
        du.getJSONObject(T.toString()).put("u",45); eq("justo en el límite no es pasarse",Core.goalDay(du,st.getJSONArray("goals").getJSONObject(1),T,true).getString("s"),"near");
        du.getJSONObject(T.toString()).put("u",46); eq("unl superado",Core.alerts(st,T).get(0).title,"Desbloqueos: límite superado");
        Core.saveGoal(st,new JSONObject().put("id","u1").put("name","Desbloqueos").put("metric","unlocks").put("mode","beat").put("pct",10),T,"x");
        v=Core.goalView(du,st.getJSONArray("goals").getJSONObject(1),T); eq("unl batir",v.getJSONObject("today").getLong("target"),45); eq("unl id",v.getString("metric"),"unlocks");
        try{ Core.saveGoal(st,new JSONObject().put("name","x").put("metric","unlocks").put("mode","limit").put("n",0),T,"q"); throw new AssertionError("0 desbloqueos"); }catch(JSONException ok){ n++; }
        try{ Core.saveGoal(st,new JSONObject().put("name","x").put("apps",new JSONArray()),T,"q"); throw new AssertionError("vacío"); }catch(JSONException ok){ n++; }
        System.out.println(n+" comprobaciones correctas");
        demo(a[0]);
    }

    /** Eventos simulados de 9 días -> mismo recorrido que en el móvil -> JSON para revisar las pantallas. */
    static void demo(String out) throws Exception {
        String[][] P={{"com.google.android.youtube","YouTube"},{"com.instagram.android","Instagram"},{"com.whatsapp","WhatsApp"},{"com.android.chrome","Chrome"},{"com.google.android.gm","Gmail"},{"com.linkedin.android","LinkedIn"},{"com.spotify.music","Spotify"},{"com.google.android.apps.maps","Maps"},{"com.google.android.apps.photos","Fotos"},{"com.zhiliaoapp.musically","TikTok"}};
        int[] W={22,14,25,14,8,7,3,3,2,8}, L={13,8,3,5,2,4,1,6,2,11};
        Random R=new Random(7); long now=at("2026-12-28T18:33:00"); List<Core.Ev> ev=new ArrayList<>(); LocalDate T=LocalDate.parse("2026-12-28");
        for(int i=9;i>=0;i--){ long t=Core.dayStart(T.minusDays(i),Z)+(7*60+R.nextInt(50))*M, end=Core.dayStart(T.minusDays(i),Z)+(23*60+40)*M;
            while(true){ t+=(long)(R.nextDouble()*R.nextDouble()*110*M)+M; if(t>=Math.min(end,now)) break;
                ev.add(new Core.Ev(t,18,"android","")); int k=1+R.nextInt(3);
                while(k-->0){ int w=R.nextInt(106),j=0; while(w>=W[j]) w-=W[j++]; long len=(long)((0.15+R.nextDouble()*1.5)*L[j]*M*(i==0?0.75:1)); if(t+len>now) len=Math.max(1,now-t);
                    ev.add(new Core.Ev(t,1,P[j][0],"A")); t+=len; ev.add(new Core.Ev(t,2,P[j][0],"A")); ev.add(new Core.Ev(t+300,23,P[j][0],"A")); t+=1000; }
                ev.add(new Core.Ev(t,16,"android","")); } }
        List<Core.Ev> in=new ArrayList<>(); for(Core.Ev e:ev) if(e.t<=now) in.add(e);
        JSONObject st=Core.emptyState(); TreeMap<LocalDate,Core.Day> d=Core.compute(in,now,Z,null,null);
        Core.merge(st,d,T.minusDays(8),in.get(0).t,now,Z);
        // historial antiguo ya guardado por la app
        for(int i=9;i<=40;i++){ Core.Day x=new Core.Day(); for(int j=0;j<P.length;j++) x.app(P[j][0])[0]=(long)(W[j]*L[j]*M/7.0*(0.7+R.nextDouble()*0.9)); st.getJSONObject("days").put(T.minusDays(i).toString(),Core.dayJson(x)); }
        JSONObject lb=st.getJSONObject("labels"); for(String[] p:P) lb.put(p[0],p[1]);
        Core.saveGoal(st,new JSONObject().put("name","YouTube").put("apps",new JSONArray().put(P[0][0])).put("mode","limit").put("min",120),T.minusDays(6),"g1");
        Core.saveGoal(st,new JSONObject().put("name","Vídeo y redes").put("apps",new JSONArray().put(P[0][0]).put(P[1][0]).put(P[9][0])).put("mode","limit").put("min",110),T.minusDays(12),"g2");
        Core.saveGoal(st,new JSONObject().put("name","Todo el móvil").put("apps",new JSONArray().put("*")).put("mode","beat").put("pct",10),T.minusDays(20),"g3");
        Core.saveGoal(st,new JSONObject().put("name","Desbloqueos").put("metric","unlocks").put("mode","limit").put("n",30),T.minusDays(6),"g4");
        st.put("notify",true);
        JSONObject v=Core.view(st,d,now,Z).put("perm",true).put("notifPerm",true); JSONArray ap=new JSONArray(); for(String[] p:P) ap.put(p[0]); v.put("apps",ap);
        Files.write(Paths.get(out),v.toString().getBytes("UTF-8"));
        for(int i=0;i<4;i++){ JSONObject g=v.getJSONArray("goals").getJSONObject(i); System.out.println("  "+g.getString("name")+" "+g.getJSONObject("today")+" racha "+g.getInt("streak")+" mejor "+g.getInt("best")); }
        System.out.println("  hoy "+Core.dur(Core.total(st.getJSONObject("days").getJSONObject("2026-12-28")))+", media a esta hora "+Core.dur(v.getLong("avgNow")));
    }
}
