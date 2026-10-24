package org.voxlibris.siwclab;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import android.widget.*;
import android.util.AtomicFile;
import android.security.keystore.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** DISCARDABLE. No OpenAI endpoints, real login, JWT validation or inference. */
public class MainActivity extends Activity {
  static final Lab lab = new Lab(); // Survives Activity recreation; never process death.
  TextView status;
  final android.os.Handler ui = new android.os.Handler();
  final Runnable paint = new Runnable() { public void run() { render(); ui.postDelayed(this, 500); } };
  public void onCreate(Bundle b) {
    super.onCreate(b);
    LinearLayout box = new LinearLayout(this); box.setOrientation(1); box.setPadding(24,48,24,32);
    ScrollView scroll = new ScrollView(this); scroll.addView(box); setContentView(scroll);
    TextView title = new TextView(this); title.setText("VoxLibris · ensaio descartável"); title.setTextSize(24); box.addView(title);
    TextView intro = new TextView(this); intro.setText("ETAPA SEM CREDENCIAIS\nTudo é simulado. Nenhuma conta OpenAI será aberta.\nO navegador acessa somente o próprio aparelho. Volte ao aplicativo após o callback."); intro.setTextSize(17); box.addView(intro);
    status = new TextView(this); status.setTextSize(17); status.setPadding(0,24,0,24); box.addView(status);
    button(box,"Abrir preparação da etapa real (não faz login)", () -> startActivity(new Intent(this,RealActivity.class)));
    button(box,"1. Abrir navegador simulado", () -> start(false));
    button(box,"Reautorizar cliente simulado já registrado", () -> start(true));
    button(box,"Cancelar tentativa", () -> lab.stop("Cancelada; nenhuma troca de código"));
    button(box,"Expirar tentativa agora", () -> lab.stop("Tempo esgotado; recomece"));
    button(box,"Recriar tela (comparar com rotação)", () -> recreate());
    button(box,"Verificar guarda protegida com dado fictício", () -> vault(false));
    button(box,"Simular renovação atômica (sem inferência)", () -> vault(true));
    button(box,"Apagar dado fictício local", () -> { new File(getNoBackupFilesDir(),"fake-vault").delete(); lab.note="Dado fictício apagado. Não revoga concessão remota."; });
    button(box,"Simular resposta completa", () -> lab.response("response.completed"));
    for (String kind: new String[]{"401","403","429","response.incomplete","stream interrompido","response.failed após deltas"})
      button(box,"Simular " + kind, () -> lab.response(kind));
    button(box,"Simular identidade/nonce inválidos", () -> { lab.connected=false; lab.stop("Dublê OIDC rejeitado; credencial não instalada"); });
  }
  void button(LinearLayout b, String text, Runnable action) { Button x=new Button(this); x.setText(text); x.setAllCaps(false); x.setMinHeight(56); b.addView(x); x.setOnClickListener(v -> {action.run();render();}); }
  void start(boolean returning) {
    try { lab.start(returning); startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(lab.origin()+"/fake"))); }
    catch(Exception e) { lab.stop("Não foi possível abrir o ensaio local"); }
  }
  protected void onResume(){super.onResume();ui.post(paint);}
  protected void onPause(){super.onPause();ui.removeCallbacks(paint);}
  void render(){ if(status!=null) status.setText(lab.display()); }
  void vault(boolean rotate) {
    // Exercises Android primitives ONLY with a fixed, explicitly fake marker.
    try {
      KeyStore ks=KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
      if(!ks.containsAlias("voxlibris-lab-fake")) {
        KeyGenerator gen=KeyGenerator.getInstance("AES","AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder("voxlibris-lab-fake",KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes("GCM").setEncryptionPaddings("NoPadding").build());gen.generateKey();
      }
      SecretKey key=(SecretKey)ks.getKey("voxlibris-lab-fake",null);
      Cipher enc=Cipher.getInstance("AES/GCM/NoPadding"); enc.init(Cipher.ENCRYPT_MODE,key);
      String marker=rotate?"FAKE_ONLY_ROTATED_NO_INFERENCE":"FAKE_ONLY_NOT_A_CREDENTIAL";
      byte[] ciphertext=enc.doFinal(marker.getBytes(StandardCharsets.UTF_8));
      AtomicFile file=new AtomicFile(new File(getNoBackupFilesDir(),"fake-vault"));
      FileOutputStream out=null;
      try { out=file.startWrite(); out.write(enc.getIV().length);out.write(enc.getIV());out.write(ciphertext);file.finishWrite(out); }
      catch(Exception e) {if(out!=null)file.failWrite(out);throw e;}
      byte[] stored=file.readFully(); int n=stored[0]&255;
      Cipher dec=Cipher.getInstance("AES/GCM/NoPadding"); dec.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,Arrays.copyOfRange(stored,1,n+1)));
      boolean ok=marker.equals(new String(dec.doFinal(Arrays.copyOfRange(stored,n+1,stored.length)),StandardCharsets.UTF_8));
      lab.note=ok?"Dado FICTÍCIO: AES-GCM/Keystore, escrita atômica e releitura OK. Sem inferência.":"Falha na releitura fictícia";
    } catch(Exception e) {lab.note="Guarda fictícia falhou; nenhum segredo real utilizado";}
  }
  static class Lab {
    volatile ServerSocket listener;
    volatile String state="", note="Processo novo: nenhuma tentativa antiga restaurada", result="Nenhum pedido", client="Nenhum";
    volatile boolean connected=false, waiting=false, returning=false;
    volatile int exchanges=0;
    synchronized String origin(){return listener==null?"": "http://127.0.0.1:"+listener.getLocalPort();}
    synchronized void stop(String why){waiting=false;note=why;if(listener!=null)try{listener.close();}catch(Exception ignored){} listener=null;state="";}
    synchronized void start(boolean reauth) throws Exception {
      stop("Preparando tentativa"); returning=reauth;
      byte[] random=new byte[32];new SecureRandom().nextBytes(random); state=android.util.Base64.encodeToString(random,android.util.Base64.URL_SAFE|android.util.Base64.NO_WRAP|android.util.Base64.NO_PADDING);
      listener=new ServerSocket(0,4,InetAddress.getByName("127.0.0.1"));listener.setSoTimeout(120000);
      ServerSocket owned=listener; if(reauth)client="FAKE_ISSUED_VOXLIBRIS";
      waiting=true;note="Aguardando navegador local (120 s). Retorno em /auth/callback. Nenhum OAuth real.";
      new Thread(() -> serve(owned),"fake-loopback").start();
      new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {synchronized(this){if(listener==owned)stop("Tempo esgotado; listener fechado");}},120000);
    }
    void serve(ServerSocket owned){
      try {while(!owned.isClosed()){
        try(Socket socket=owned.accept()){
          socket.setSoTimeout(3000); BufferedReader reader=new BufferedReader(new InputStreamReader(socket.getInputStream(),StandardCharsets.US_ASCII));
          String line=reader.readLine(); if(line==null||line.length()>4096)continue;
          String[] parts=line.split(" "); if(parts.length<2||!parts[0].equals("GET"))continue;
          Uri url=Uri.parse(parts[1]); String path=url.getPath(); String page;
          boolean close=false;
          synchronized(this){
            if(listener!=owned)break;
            if("/fake".equals(path))page=fakePage();
            else if("/auth/callback".equals(path)){
              close=true;
              if(!waiting||!state.equals(url.getQueryParameter("state")))note="State rejeitado; nenhuma troca";
              else if(url.getQueryParameters("state").size()!=1||url.getQueryParameters("client_id").size()>1||url.getQueryParameters("code").size()>1)note="Parâmetros duplicados rejeitados";
              else if(url.getQueryParameter("error")!=null)note="Acesso recusado; nenhuma troca";
              else if(returning&&url.getQueryParameter("client_id")!=null&&!client.equals(url.getQueryParameter("client_id")))note="Cliente divergente rejeitado";
              else if(!returning&&url.getQueryParameter("client_id")==null)note="Registro incompleto; nenhuma troca";
              else if(url.getQueryParameter("code")==null)note="Código ausente; nenhuma troca";
              else {
                if(!returning)client=url.getQueryParameter("client_id"); // Saved before FAKE exchange.
                exchanges++;
                if("EXPIRED".equals(url.getQueryParameter("code")))note="Código expirado; cliente simulado conservado; reautorize";
                else {connected=true;note="Callback local aceito. Troca e OIDC são DUBLÊS, sem validação criptográfica real.";}
              }
              page="<h1>Ensaio local encerrado</h1><p>Volte ao VoxLibris pelo seletor de aplicativos para ver o resultado. Nenhum login real foi realizado.</p>";
            } else page="<h1>Rota fora do ensaio</h1>";
          }
          byte[] bytes=("<!doctype html><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'><body style='font:20px sans-serif;padding:24px'>"+page+"</body>").getBytes(StandardCharsets.UTF_8);
          OutputStream out=socket.getOutputStream();out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nContent-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; frame-ancestors 'none'\r\nContent-Length: "+bytes.length+"\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));out.write(bytes);out.flush();
          if(close){synchronized(this){if(listener==owned)stop(note);}break;}
        } catch(SocketTimeoutException emptyConnection) {
          // Browsers may preconnect without sending a request. Keep waiting.
        } catch(IOException closedConnection) {
          // One abandoned browser connection does not cancel the attempt.
        }
      }} catch(Exception e){synchronized(this){if(listener==owned)stop("Listener encerrado ("+e.getClass().getSimpleName()+"); inicie uma tentativa nova");}}
    }
    String fakePage(){String base="/auth/callback?state="+state;
      return "<h1>Navegador simulado</h1><p>Somente dublês no aparelho. Escolha um resultado e volte ao app.</p>"+
        link(base+"&code=FAKE&client_id=FAKE_ISSUED_VOXLIBRIS","Conceder (fictício)")+
        link(base+"&error=access_denied","Recusar")+
        link("/auth/callback?state=WRONG&code=FAKE","Retorno com state incorreto")+
        link(base+"&code=FAKE&client_id=FAKE_OTHER","Cliente divergente (reautorização)")+
        link(base+"&code=EXPIRED&client_id=FAKE_ISSUED_VOXLIBRIS","Código expirado")+
        link(base+"&code=FAKE","Sem client ID (registro inicial)");
    }
    String link(String href,String label){return "<p><a style='display:block;padding:14px' href='"+href.replace("&","&amp;")+"'>"+label+"</a></p>";}
    synchronized void response(String event){if(!connected){result="Conecte o dublê primeiro; nada enviado";return;}result=event.equals("response.completed")?"DUBLÊ concluído; lista simulada aceita":"DUBLÊ: "+event+"; lista anterior preservada; sem repetição automática";}
    synchronized String display(){return "Tentativa: "+(waiting?"aguardando":"encerrada")+"\nListener: "+(listener==null?"fechado":"127.0.0.1 (somente local)")+"\nCliente fictício: "+client+"\nTrocas fictícias neste processo: "+exchanges+"\nConexão fictícia: "+(connected?"sim":"não")+"\nResultado: "+result+"\n\n"+note+"\n\nRede OpenAI: nenhuma\nPedidos reais: 0";}
  }
}
