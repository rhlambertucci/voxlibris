package org.voxlibris.bibliographylab;

import android.app.Activity;
import android.os.Bundle;
import android.os.Build;
import android.os.SystemClock;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.JavascriptInterface;
import org.json.JSONObject;
import org.json.JSONArray;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

// THROWAWAY: fixed public bibliography requests; no account, OAuth, profile or book files.
public class BibliographyActivity extends Activity {
    WebView web;
    final Map<String,JSONObject> cache = new HashMap<>();
    final JSONArray requests = new JSONArray();
    final JSONArray wikiRequests = new JSONArray();
    long lastStart = 0;
    boolean busy = false, started = false, wikiStarted = false;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.getSettings().setBlockNetworkLoads(true); // Network is only the bounded native transport below.
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, String url) {
                try {URL link=new URL(url);if(link.getProtocol().equals("https")&&Arrays.asList("openlibrary.org","www.wikidata.org","foundation.wikimedia.org","archive.org").contains(link.getHost()))startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse(url)));}
                catch(Exception ignored) { }
                return true;
            }
            @Override public void onPageFinished(WebView v, String url) {
                try {
                    started = new File(getExternalFilesDir(null),"requests.json").exists();
                    wikiStarted = new File(getExternalFilesDir(null),"wikidata-requests.json").exists();
                    File old = new File(getExternalFilesDir(null),"evaluation.json");
                    if(old.exists()) emit("restore",new JSONObject(read(new FileInputStream(old))));
                    File wiki = new File(getExternalFilesDir(null),"wikidata-evaluation.json");
                    if(wiki.exists()) emit("restoreWiki",new JSONObject(read(new FileInputStream(wiki))));
                    int scenario=getIntent().getIntExtra("scenario",-1);
                    if(scenario>=0&&scenario<10)emit("showScenario",new JSONObject().put("index",scenario));
                } catch(Exception error) { fatal(error); }
            }
        });
        web.addJavascriptInterface(new Bridge(), "Lab");
        android.widget.FrameLayout root=new android.widget.FrameLayout(this);
        root.addView(web);
        if(Build.VERSION.SDK_INT>=30)root.setOnApplyWindowInsetsListener((view,insets)->{
            android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars());
            view.setPadding(bars.left,bars.top,bars.right,bars.bottom);return insets;
        });
        setContentView(root);
        web.loadUrl("file:///android_asset/demo.html");
    }
    void emit(String fn, JSONObject value) {
        runOnUiThread(() -> web.evaluateJavascript(fn + "(" + value.toString() + ")", null));
    }
    void fatal(Exception error) {
        runOnUiThread(() -> web.evaluateJavascript("fatal({error:"+JSONObject.quote(error.toString())+"})",null));
    }
    void save(String name, String value) throws IOException {
        File file = new File(getExternalFilesDir(null), name);
        try (FileOutputStream out = new FileOutputStream(file)) { out.write(value.getBytes(StandardCharsets.UTF_8)); }
    }
    String read(InputStream input) throws IOException {
        try(InputStream stream=input;ByteArrayOutputStream bytes=new ByteArrayOutputStream()) {
            byte[] buffer=new byte[8192];int count;
            while((count=stream.read(buffer))!=-1) {if(bytes.size()+count>2000000)throw new IOException("Resposta excedeu 2 MB");bytes.write(buffer,0,count);}
            return new String(bytes.toByteArray(),StandardCharsets.UTF_8);
        }
    }
    JSONObject query(String title, String author) throws Exception {
        String url = "https://openlibrary.org/search.json?title=" + URLEncoder.encode(title,"UTF-8")
            + "&author=" + URLEncoder.encode(author,"UTF-8")
            + "&limit=10&lang=pt&fields=key,title,author_name,author_key,editions";
        return fetch(url,title,author,false);
    }
    JSONObject fetch(String url,String title,String author,boolean wiki) throws Exception {
        URL target=new URL(url);
        if(!target.getProtocol().equals("https")||!Arrays.asList("openlibrary.org","www.wikidata.org").contains(target.getHost()))throw new IOException("Destino não permitido");
        if (cache.containsKey(url)) return new JSONObject(cache.get(url).toString()).put("cache",true);
        long wait = 1250 - (SystemClock.elapsedRealtime() - lastStart);
        if (wait > 0) Thread.sleep(wait);
        lastStart = SystemClock.elapsedRealtime();
        JSONObject record = new JSONObject().put("url",url).put("title",title).put("author",author)
            .put("startedAt",new Date().toInstant().toString()).put("cache",false);
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection)new URL(url).openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(15000); connection.setReadTimeout(20000);
            connection.setRequestProperty("User-Agent","VoxLibrisBibliographyPrototype/0.1 (+https://github.com/rhlambertucci/voxlibris)");
            connection.setRequestProperty("Accept","application/json");
            int code = connection.getResponseCode();
            record.put("http",code).put("retryAfter",connection.getHeaderField("Retry-After"));
            InputStream input = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
            if (input != null) try (InputStream stream = input; ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192]; int count;
                while ((count=stream.read(buffer))!=-1) {
                    if (bytes.size()+count>2000000) throw new IOException("Resposta excedeu o limite de 2 MB da bancada");
                    bytes.write(buffer,0,count);
                }
                String body = new String(bytes.toByteArray(),StandardCharsets.UTF_8);
                if (code==200) record.put("body",new JSONObject(body));
                else record.put("error","HTTP " + code); // No HTML scraping or untrusted error content rendered.
            }
        } catch (Exception error) {
            record.put("error",error.getClass().getSimpleName()+": "+error.getMessage());
        } finally { if(connection!=null)connection.disconnect(); }
        record.put("elapsedMs",SystemClock.elapsedRealtime()-lastStart);
        JSONArray log=wiki?wikiRequests:requests;
        log.put(record); cache.put(url,record);
        JSONObject evidence = new JSONObject().put("device",Build.MODEL).put("android",Build.VERSION.RELEASE)
            .put("transport","Android HttpURLConnection, HTTPS direto; sem proxy do computador")
            .put("userAgent","VoxLibrisBibliographyPrototype/0.1 (+https://github.com/rhlambertucci/voxlibris)")
            .put("requests",log);
        save(wiki?"wikidata-requests.json":"requests.json",evidence.toString(2));
        return record;
    }
    JSONObject wikiFetch(String params,String title) throws Exception {
        return fetch("https://www.wikidata.org/w/api.php?format=json&maxlag=5&"+params,title,"",true);
    }
    boolean ok(JSONObject r) {return r.optInt("http")==200&&r.has("body")&&!r.optJSONObject("body").has("error");}
    JSONObject compact(JSONObject record) throws Exception {
        JSONObject result=new JSONObject(record.toString());
        JSONObject body=result.optJSONObject("body");JSONObject items=body==null?null:body.optJSONObject("entities");
        if(items!=null)for(Iterator<String> it=items.keys();it.hasNext();){
            JSONObject item=items.getJSONObject(it.next());JSONObject claims=item.optJSONObject("claims");
            if(claims!=null){JSONObject relevant=new JSONObject();for(String p:new String[]{"P31","P50","P1476","P629"})if(claims.has(p))relevant.put(p,claims.get(p));item.put("claims",relevant);}
        }
        return result; // Full HTTP bodies remain in the on-device request log.
    }
    JSONObject entities(Set<String> ids,boolean authors) throws Exception {
        if(ids.isEmpty())return new JSONObject().put("http",200).put("body",new JSONObject().put("entities",new JSONObject()));
        return wikiFetch("action=wbgetentities&ids="+URLEncoder.encode(String.join("|",ids),"UTF-8")+"&props=info%7Clabels%7Caliases"+(authors?"":"%7Cclaims")+"&languages=pt%7Cen&languagefallback=1","IDs bibliográficos públicos");
    }
    final class Bridge {
        @JavascriptInterface public void startWiki() {
            synchronized(BibliographyActivity.this){if(busy||wikiStarted)return;busy=true;wikiStarted=true;}
            new Thread(()->{
                try {
                    String[] titles={"Um corpo na biblioteca","Morte na Mesopotâmia","O clube do crime das quintas-feiras","A vida invisível de Eurídice Gusmão","A máquina do tempo","O farol de papel de Zzqxv 23"};
                    JSONArray searches=new JSONArray();Set<String> ids=new LinkedHashSet<>();
                    boolean stopped=false;
                    for(String title:titles){
                        JSONObject r=stopped?new JSONObject().put("error","Lote interrompido; nenhuma nova consulta"):wikiFetch("action=wbsearchentities&search="+URLEncoder.encode(title,"UTF-8")+"&language=pt&uselang=pt&type=item&limit=5",title);
                        searches.put(r);
                        if(!ok(r)){stopped=true;continue;}
                        JSONArray found=r.getJSONObject("body").optJSONArray("search");
                        if(found!=null)for(int j=0;j<found.length();j++){String id=found.getJSONObject(j).optString("id");if(id.matches("Q[0-9]+"))ids.add(id);}
                    }
                    JSONObject detail=stopped?new JSONObject().put("error","Consultas interrompidas"):entities(ids,false);
                    Set<String> authorIds=new LinkedHashSet<>();
                    JSONObject payload=new JSONObject().put("searches",searches).put("detail",compact(detail));
                    if(ok(detail)){
                        JSONObject items=detail.getJSONObject("body").getJSONObject("entities");
                        for(Iterator<String> it=items.keys();it.hasNext();){JSONObject item=items.getJSONObject(it.next());JSONObject claims=item.optJSONObject("claims");JSONArray authors=claims==null?null:claims.optJSONArray("P50");if(authors!=null)for(int j=0;j<authors.length();j++){JSONObject snak=authors.getJSONObject(j).optJSONObject("mainsnak");JSONObject value=snak==null?null:snak.optJSONObject("datavalue");if(value!=null&&value.optJSONObject("value")!=null){String id=value.getJSONObject("value").optString("id");if(id.matches("Q[0-9]+"))authorIds.add(id);}}}
                    }
                    payload.put("authors",ok(detail)?compact(entities(authorIds,true)):new JSONObject().put("error","Entidades indisponíveis"));
                    payload.put("requests",wikiRequests.length());emit("receiveWiki",payload);
                }catch(Exception error){fatal(error);}finally{busy=false;}
            },"Wikidata-public-metadata").start();
        }
        @JavascriptInterface public void start() {
            synchronized(BibliographyActivity.this) { if (busy || started) return; busy=true; started=true; }
            new Thread(() -> {
                try {
                    // Title/author pairs are hardcoded: JS cannot request arbitrary destinations or payloads.
                    String[][] candidates = {
                        {"Um corpo na biblioteca","Agatha Christie"},
                        {"Morte na Mesopotâmia","Agatha Christie"},
                        {"O clube do crime das quintas-feiras","Richard Osman"},
                        {"A vida invisível de Eurídice Gusmão","Martha Batalha"},
                        {"A máquina do tempo","H. G. Wells"},
                        {"O farol de papel de Zzqxv 23","Autora Fictícia Zzqxv"}
                    };
                    boolean stopped=false;
                    for(int i=0;i<candidates.length;i++) {
                        JSONObject record;
                        if(stopped) record=new JSONObject().put("error","Lote interrompido após falha; nenhuma consulta realizada").put("skipped",true);
                        else record=query(candidates[i][0],candidates[i][1]);
                        if(record.optInt("http",0)!=200) stopped=true;
                        emit("receive",new JSONObject().put("index",i).put("record",record));
                    }
                    emit("finish",new JSONObject().put("requests",requests.length()));
                } catch(Exception e) { fatal(e); }
                finally { busy=false; }
            },"Bibliographic-public-metadata").start();
        }
        @JavascriptInterface public void record(String json) {
            try { save("evaluation.json",new JSONObject(json).toString(2)); }
            catch(Exception e) { fatal(e); }
        }
        @JavascriptInterface public void recordWiki(String json) {
            try {save("wikidata-evaluation.json",new JSONObject(json).toString(2));}
            catch(Exception error){fatal(error);}
        }
        @JavascriptInterface public void recordDemo(String json) {
            try {JSONObject data=new JSONObject(json);int index=data.getInt("index");if(index>=0&&index<10)save("scenario-"+index+".json",data.toString(2));}
            catch(Exception error){fatal(error);}
        }
    }
}
