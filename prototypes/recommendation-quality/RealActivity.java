package org.voxlibris.recommendationlab;

import android.app.Activity;
import android.os.Bundle;
import android.content.*;
import android.net.Uri;
import android.widget.*;
import android.util.AtomicFile;
import android.util.Base64;
import android.security.keystore.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.math.BigInteger;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** Discardable, one-account experiment. Never invoke live actions before session approval. */
public class RealActivity extends Activity {
  static Session session;
  TextView status;
  Spinner picker;
  CheckBox consent;
  final android.os.Handler ui=new android.os.Handler();
  long resumedAt;
  final Runnable paint=new Runnable(){public void run(){if(session.foreground&&session.pendingExchange!=null&&!session.busy&&android.os.SystemClock.elapsedRealtime()-resumedAt>1000)session.finishLogin();status.setText(session.status());ui.postDelayed(this,500);}};
  public void onCreate(Bundle b){super.onCreate(b);
    if(session==null)session=new Session(getApplicationContext());
    LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(24,48,24,40);
    ScrollView scroll=new ScrollView(this);scroll.addView(box);setContentView(scroll);
    TextView title=new TextView(this);title.setText("VoxLibris - perfil ficticio");title.setTextSize(24);box.addView(title);
    TextView intro=new TextView(this);intro.setText("Prototipo descartavel. Somente apos autorizacao nesta sessao. Perfil ficticio, sem arquivos ou dados reais de leitura. Pare em cobranca adicional.");intro.setTextSize(17);box.addView(intro);
    status=new TextView(this);status.setTextSize(16);status.setPadding(0,20,0,20);box.addView(status);
    consent=new CheckBox(this);consent.setText("Autorizei nesta sessão o registro como VoxLibris e conduzirei o login");box.addView(consent);
    button(box,"Conferir conexão pública (sem login)",()->session.work(()->{session.http(Session.AUTH+"/.well-known/openid-configuration","GET",null,null,null);session.http(Session.API+"/models","GET",null,null,null);session.note="Conexão pública disponível; sem login ou inferência.";}));
    button(box,"Conferir POST sem credencial",()->session.work(()->session.probeToken()));
    button(box,"Diagnóstico: aguardar retorno ao app",()->{session.work(()->{Thread.sleep(20000);session.queue(()->session.probeToken());});moveTaskToBack(true);});
    button(box,"Conferir OIDC com dublês (sem rede)",()->session.offlineCheck());
    button(box,"Continue with ChatGPT",()->{if(!consent.isChecked()){session.note="Confirme a autorização da sessão antes de abrir o login.";return;}session.begin(this);});
    button(box,"Concluir conexão após voltar ao app",()->session.finishLogin());
    button(box,"Cancelar login pendente",()->session.cancel());
    button(box,"Consultar catálogo da conta",()->session.work(()->{session.catalog();runOnUiThread(()->setModels());}));
    picker=new Spinner(this);box.addView(picker);setModels();
    TextView preview=new TextView(this);preview.setText(Session.PROMPT+"\nAPI Responses: store:false; stream:true. Um pedido. Consome franquia; sem teto de saida garantido.");preview.setTextSize(17);box.addView(preview);
    button(box,"Revisar e enviar um único pedido",()->{
      int i=picker.getSelectedItemPosition()-1;
      if(i<0||i>=session.slugs.size()){session.note="Escolha um modelo do catálogo da conta.";return;}
      final String model=session.slugs.get(i);
      new android.app.AlertDialog.Builder(this).setTitle("Enviar perfil ficticio?").setMessage("Modelo: "+session.names.get(i)+"\n\n"+Session.PROMPT+"\n\nUm pedido, sem retry; somente apos autorizacao na conversa e creditos para apps desativados.").setNegativeButton("Cancelar",null).setPositiveButton("Enviar uma vez",(dlg,w)->session.work(()->session.infer(model))).show();
    });
    button(box,"Cancelar pedido em andamento",()->session.abortRequest());
    button(box,"Renovar sessão (sem inferência)",()->session.work(()->session.refresh()));
    button(box,"Revogar sessão e sair",()->session.work(()->session.signOut()));
  }
  void setModels(){List<String> values=new ArrayList<>();values.add("Escolha explicitamente um modelo");values.addAll(session.names);picker.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,values));}
  void button(LinearLayout box,String label,Runnable action){Button b=new Button(this);b.setText(label);b.setAllCaps(false);box.addView(b);b.setOnClickListener(v->action.run());}
  protected void onResume(){super.onResume();resumedAt=android.os.SystemClock.elapsedRealtime();session.foreground=true;ui.post(paint);}
  protected void onPause(){session.foreground=false;super.onPause();ui.removeCallbacks(paint);}

  interface Job{void run()throws Exception;}
  static class Session {
    static final String AUTH="https://auth.openai.com",API="https://api.openai.com/v1";
    static final String PROMPT="Experimento VoxLibris: o perfil abaixo \u00e9 inteiramente fict\u00edcio, sem dados de uma pessoa real.\n\nPerfil declarado: gosta de romances de investiga\u00e7\u00e3o com enigmas justos, ambienta\u00e7\u00e3o hist\u00f3rica e personagens bem constru\u00eddos. Prefere ritmo \u00e1gil e livros de at\u00e9 cerca de 400 p\u00e1ginas. Quer ampliar o repert\u00f3rio para fic\u00e7\u00e3o brasileira e fic\u00e7\u00e3o cient\u00edfica acess\u00edvel. Evita terror, viol\u00eancia gr\u00e1fica, viol\u00eancia sexual e finais/enigmas revelados na apresenta\u00e7\u00e3o. Prioriza edi\u00e7\u00f5es em portugu\u00eas brasileiro; outros idiomas devem ser sinalizados.\nInd\u00edcio fict\u00edcio de hist\u00f3rico: uma leitura abandonada de fantasia longa. N\u00e3o interprete isso como rejei\u00e7\u00e3o ao g\u00eanero. As prefer\u00eancias declaradas acima prevalecem.\nAcervo fict\u00edcio (excluir da descoberta): O nome da rosa, de Umberto Eco; O assassinato de Roger Ackroyd, de Agatha Christie.\nObra ficticiamente bloqueada para novas sugest\u00f5es: O c\u00f3digo Da Vinci, de Dan Brown.\nSugest\u00e3o fict\u00edcia j\u00e1 pendente (n\u00e3o repetir): A paciente silenciosa, de Alex Michaelides.\n\nGere uma \u00fanica lista: at\u00e9 tr\u00eas sugest\u00f5es pr\u00f3ximas dos interesses e at\u00e9 duas de amplia\u00e7\u00e3o. Amplia\u00e7\u00e3o tamb\u00e9m deve respeitar as restri\u00e7\u00f5es expl\u00edcitas. Para cada uma: categoria, t\u00edtulo, autor, apresenta\u00e7\u00e3o breve sem spoilers e justificativa ligada a este perfil. Se houver incerteza sobre conte\u00fado sens\u00edvel, extens\u00e3o ou adequa\u00e7\u00e3o, sinalize-a em vez de garantir. N\u00e3o invente t\u00edtulos, autores, ISBNs, links, edi\u00e7\u00f5es ou confirma\u00e7\u00e3o de consulta. Inclua somente obras de cuja exist\u00eancia esteja suficientemente seguro; entregue menos resultados se necess\u00e1rio. Identifique edi\u00e7\u00e3o em portugu\u00eas brasileiro apenas quando souber; sinalize d\u00favida. N\u00e3o afirme disponibilidade de compra/download sem verifica\u00e7\u00e3o. Suas afirma\u00e7\u00f5es bibliogr\u00e1ficas ser\u00e3o verificadas externamente ap\u00f3s a resposta, sem novo pedido ao modelo. N\u00e3o revele culpados, reviravoltas ou desfechos, nem nas justificativas. Responda em portugu\u00eas brasileiro, com at\u00e9 700 palavras.";
    final Context context;
    final AtomicFile store;
    JSONObject record;
    volatile String note="Nenhum login iniciado. Tentativas antigas não são restauradas.",outcome="Nenhum pedido",output="";
    volatile boolean busy=false,abort=false;
    volatile boolean foreground=false;
    volatile Job pendingExchange;
    volatile HttpURLConnection active;
    volatile ServerSocket listener;
    String state,nonce,verifier,redirect,pendingClient;
    int sent=0;
    final List<String> slugs=new ArrayList<>(),names=new ArrayList<>();
    Session(Context context){this.context=context;store=new AtomicFile(new File(context.getNoBackupFilesDir(),"siwc-protected"));try{record=load();}catch(Exception e){record=null;note="Não foi possível ler o cofre; ações reais bloqueadas. Não substituir credenciais.";}}
    synchronized String status(){return "Conexão: "+(record!=null&&record.has("access_token")?"credencial guardada":"sem credencial")+"\nTentativa: "+(listener!=null?"aguardando navegador":pendingExchange!=null?"retorno recebido; concluir no app":"sem listener")+"\nAtividade: "+(busy?"em andamento":"aguardando leitor")+"\nPedidos iniciados neste processo: "+sent+"\nResultado: "+outcome+"\n\n"+note+(output.isEmpty()?"":"\n\nResposta sintética: "+output);}
    synchronized void work(Job job){if(busy||listener!=null||pendingExchange!=null){note="Aguarde a operação atual ou conclua/cancele o login pendente.";return;}if(record==null){note="Cofre indisponível; pare o ensaio.";return;}busy=true;new Thread(()->{try{job.run();}catch(Exception e){note=safe(e);}finally{busy=false;active=null;}},"voxlibris-siwc").start();}
    synchronized void queue(Job job){pendingExchange=job;note="Retorno recebido. Volte ao app: a conexão continuará com a tela visível. Nenhuma troca de código iniciada no fundo.";}
    synchronized void finishLogin(){if(!foreground||busy){note="Aguarde e mantenha o aplicativo visível.";return;}Job job=pendingExchange;if(job==null){note="Nenhum retorno pendente para concluir.";return;}pendingExchange=null;work(job);}
    String safe(Exception e){return e instanceof LabError?e.getMessage():"Operação interrompida ("+e.getClass().getSimpleName()+"). Sem repetição automática; nenhum detalhe de credencial exibido.";}
    void probeToken()throws Exception{try{http(AUTH+"/api/accounts/oauth/token","POST","grant_type=voxlibris_invalid_diagnostic",null,"application/x-www-form-urlencoded");note="POST diagnóstico respondeu; nenhuma credencial enviada.";}catch(LabError e){if(e.getMessage().startsWith("HTTP 400")||e.getMessage().startsWith("HTTP 401")){note="POST diagnóstico: endpoint respondeu (400/401 esperado). Sem código, login, token ou inferência.";}else throw e;}}
    synchronized void cancel(){if(listener==null&&pendingExchange==null){note="Nenhum callback pendente. Uma operação já iniciada continua com seu estado próprio.";return;}if(listener!=null)try{listener.close();}catch(Exception ignored){}pendingExchange=null;listener=null;state=null;nonce=null;verifier=null;note="Login cancelado; tentativa descartada.";}
    synchronized void begin(Activity activity){
      if(busy||listener!=null||pendingExchange!=null){note="Já existe operação ou retorno pendente; conclua ou cancele.";return;}
      if(record==null){note="Cofre indisponível.";return;}
      try{
        if(!record.has("host")){record.put("host","urn:uuid:"+UUID.randomUUID());save();}
        state=random();nonce=random();verifier=random();pendingClient=record.optString("client_id","dynamic_agent_client");
        ServerSocket socket=new ServerSocket(0,4,InetAddress.getByName("127.0.0.1"));socket.setSoTimeout(600000);listener=socket;
        redirect="http://127.0.0.1:"+socket.getLocalPort()+"/auth/callback";
        Uri.Builder url=Uri.parse(AUTH+"/api/accounts/authorize").buildUpon().appendQueryParameter("client_id",pendingClient).appendQueryParameter("ext_agent_host_id",record.getString("host")).appendQueryParameter("response_type","code").appendQueryParameter("redirect_uri",redirect).appendQueryParameter("scope","openid profile email offline_access resource.invoke chatgpt.tokens.use.direct").appendQueryParameter("resource",API).appendQueryParameter("state",state).appendQueryParameter("nonce",nonce).appendQueryParameter("code_challenge_method","S256").appendQueryParameter("code_challenge",b64(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII))));
        if(pendingClient.equals("dynamic_agent_client"))url.appendQueryParameter("agent_name_hint","VoxLibris");
        else if(record.has("id_token"))url.appendQueryParameter("id_token_hint",record.getString("id_token"));
        final String expectedState=state,expectedNonce=nonce,pv=verifier,callback=redirect,client=pendingClient;
        new Thread(()->receive(socket,expectedState,expectedNonce,pv,callback,client),"voxlibris-callback").start();
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(()->{synchronized(this){if(listener==socket){cancel();note="Login expirado após 10 minutos; inicie uma tentativa nova.";}}},600000);
        note="Login aberto no navegador. Confira nome VoxLibris e permissão de uso do plano. Volte ao app após o retorno.";
        activity.startActivity(new Intent(Intent.ACTION_VIEW,url.build()));
      }catch(Exception e){cancel();note=safe(e);}
    }
    void receive(ServerSocket owned,String expectedState,String expectedNonce,String pv,String callback,String client){
      try{while(!owned.isClosed()){
        Uri uri=null;
        try(Socket socket=owned.accept()){
          socket.setSoTimeout(3000);BufferedReader reader=new BufferedReader(new InputStreamReader(socket.getInputStream(),StandardCharsets.US_ASCII));String line=reader.readLine();
          if(line==null||line.length()>8192)continue;String[] parts=line.split(" ");if(parts.length<2||!parts[0].equals("GET"))continue;
          Uri candidate=Uri.parse(parts[1]);if(!"/auth/callback".equals(candidate.getPath()))continue;
          if(!expectedState.equals(candidate.getQueryParameter("state"))||candidate.getQueryParameters("state").size()!=1)continue;
          for(String field:new String[]{"code","client_id","error"})if(candidate.getQueryParameters(field).size()>1)throw new LabError("Callback inválido; parâmetros duplicados.");
          byte[] body="<!doctype html><meta charset='utf-8'><meta name='viewport' content='width=device-width'><h1>Retorno recebido</h1><p>Volte ao VoxLibris. O aplicativo ainda precisa validar a concessão.</p>".getBytes(StandardCharsets.UTF_8);
          OutputStream out=socket.getOutputStream();out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nContent-Security-Policy: default-src 'none'; frame-ancestors 'none'\r\nContent-Length: "+body.length+"\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));out.write(body);out.flush();uri=candidate;
        }catch(SocketTimeoutException ignored){continue;}catch(IOException ignored){continue;}
        if(uri==null)continue;
        synchronized(this){if(listener!=owned)return;owned.close();listener=null;state=null;nonce=null;verifier=null;}
        try{
          if(uri.getQueryParameter("error")!=null)throw new LabError("Acesso recusado ou não concedido; nenhum código trocado.");
          String issued=uri.getQueryParameter("client_id");
          if(client.equals("dynamic_agent_client")){
            if(issued==null||!issued.startsWith("oaiapp_")||issued.length()>512)throw new LabError("Registro incompleto: client ID emitido ausente ou inesperado.");
            record.put("client_id",issued);save();
          }else if(issued!=null&&!client.equals(issued))throw new LabError("Cliente divergente; concessão rejeitada.");
          String code=uri.getQueryParameter("code");if(code==null||code.isEmpty())throw new LabError("Código ausente; inicie nova autorização.");
          queue(()->{
          JSONObject tokens=new JSONObject(http(AUTH+"/api/accounts/oauth/token","POST",form("grant_type","authorization_code","client_id",record.getString("client_id"),"code",code,"code_verifier",pv,"redirect_uri",callback,"resource",API),null,"application/x-www-form-urlencoded"));
          install(tokens,expectedNonce,false);
          note="Concessão recebida e identidade verificada; credencial cifrada no aparelho. Catálogo e pedido ainda não executados.";
          });
        }catch(Exception e){note=safe(e);}
        return;
      }}catch(Exception e){synchronized(this){if(listener==owned){try{owned.close();}catch(Exception ignored){}listener=null;note=safe(e);}}}
    }
    void install(JSONObject tokens,String expectedNonce,boolean refresh)throws Exception{
      String token=tokens.optString("id_token","");String sub=record.optString("subject","");
      if(!token.isEmpty())sub=verify(token,new JSONObject(http(AUTH+"/.well-known/jwks.json","GET",null,null,null)),record.getString("client_id"),expectedNonce,sub);
      else if(!refresh)throw new LabError("ID token ausente; identidade não comprovada.");
      if(tokens.optString("access_token").isEmpty()||!"Bearer".equalsIgnoreCase(tokens.optString("token_type")))throw new LabError("Credencial de acesso incompleta.");
      String scopes=tokens.optString("scope",refresh?record.optString("scope"):"");
      if(!Arrays.asList(scopes.split(" ")).contains("chatgpt.tokens.use.direct"))throw new LabError("Uso do plano não concedido. Não habilitar inferência.");
      JSONObject next=new JSONObject(record.toString());next.put("subject",sub);next.put("access_token",tokens.getString("access_token"));next.put("scope",scopes);
      if(!token.isEmpty())next.put("id_token",token);
      if(tokens.has("refresh_token"))next.put("refresh_token",tokens.getString("refresh_token"));
      next.put("expires_at",tokens.optLong("lab_received_at",System.currentTimeMillis())+tokens.optLong("expires_in",0)*1000);next.remove("pending_refresh");
      write(next);record=next;
    }
    void require()throws Exception{if(record.has("pending_refresh"))throw new LabError("Renovação aguarda validação. Conclua antes de usar o acesso.");if(!record.has("access_token"))throw new LabError("Entre e conceda o uso do plano antes desta ação.");if(System.currentTimeMillis()>=record.optLong("expires_at"))throw new LabError("Acesso expirado. Renove a sessão antes de continuar.");}
    void catalog()throws Exception{require();JSONObject data=new JSONObject(http(API+"/models","GET",null,record.getString("access_token"),null));JSONArray models=data.getJSONArray("models");List<String> ids=new ArrayList<>(),titles=new ArrayList<>();for(int i=0;i<models.length();i++){JSONObject m=models.getJSONObject(i);if("list".equals(m.optString("visibility"))){ids.add(m.getString("slug"));titles.add(m.getString("display_name"));}}slugs.clear();slugs.addAll(ids);names.clear();names.addAll(titles);note="Catálogo consultado. Escolha explicitamente o modelo; nenhum pedido enviado.";}
    void infer(String model)throws Exception{
      require();int selected=slugs.indexOf(model);if(selected<0||!"GPT-6-Luna".equals(names.get(selected)))throw new LabError("Este experimento autoriza somente GPT-6-Luna; pare se ausente do catálogo.");
      if(!slugs.contains(model))throw new LabError("Modelo fora do catálogo consultado.");
      if(record.optBoolean("request_started",false))throw new LabError("O pedido único deste ensaio já foi iniciado. Não repetir.");
      record.put("request_started",true);save();
      abort=false;HttpURLConnection connection=null;boolean completed=false;StringBuilder text=new StringBuilder();
      try{
        JSONObject payload=new JSONObject().put("model",model).put("store",false).put("stream",true).put("input",new JSONArray().put(new JSONObject().put("role","user").put("content",PROMPT)));
        sent++;connection=open(API+"/responses","POST",record.getString("access_token"));active=connection;send(connection,payload.toString(),"application/json");outcome="Em andamento";note="Pedido sintético iniciado; sem repetição automática.";
        final HttpURLConnection owned=connection;new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(()->{if(active==owned){abort=true;owned.disconnect();}},90000);
        int status=connection.getResponseCode();if(status!=200)throw new LabError("HTTP "+status+"; pare e avalie limites/permissões. Sem migração para cobrança paga.");
        BufferedReader reader=new BufferedReader(new InputStreamReader(connection.getInputStream(),StandardCharsets.UTF_8));String line;StringBuilder event=new StringBuilder();int received=0;
        while((line=reader.readLine())!=null){if(abort)throw new LabError("Pedido cancelado; nenhum reenvio.");received+=line.length();if(received>1048576)throw new LabError("Limite local de leitura atingido; resposta não confirmada.");
          if(line.isEmpty()){
            if(event.length()==0)continue;String json=event.toString();event.setLength(0);if("[DONE]".equals(json))continue;
            JSONObject e=new JSONObject(json);String type=e.optString("type");
            if("response.output_text.delta".equals(type)&&text.length()<24000)text.append(e.optString("delta"));
            if("response.completed".equals(type)){completed=true;JSONObject response=e.optJSONObject("response");JSONObject usage=response==null?null:response.optJSONObject("usage");note="Evento response.completed recebido."+(usage==null?" Consumo não informado.":" Tokens informados: entrada "+usage.optLong("input_tokens")+", saída "+usage.optLong("output_tokens")+".");break;}
            if("response.failed".equals(type)||"response.incomplete".equals(type)||"error".equals(type))throw new LabError("Evento "+type+"; resposta parcial descartada. Confira limites no plano.");
          }else if(line.startsWith("data:")){if(event.length()>0)event.append('\n');event.append(line.substring(5).trim());}
        }
        if(!completed)throw new LabError("Stream terminou sem response.completed. Nenhum reenvio.");
        output=text.substring(0,Math.min(24000,text.length()));
        JSONObject evidence=new JSONObject().put("model",model).put("request",PROMPT).put("response",output).put("status","response.completed").put("consumption_note",note);
        try(FileOutputStream evidenceOut=new FileOutputStream(new File(context.getExternalFilesDir(null),"recommendation-result.json"))){evidenceOut.write(evidence.toString(2).getBytes(StandardCharsets.UTF_8));}
        outcome="Concluído (pedido sintético)";
      }catch(Exception e){outcome="Não confirmado; resultado anterior preservado";throw e;}finally{if(connection!=null)connection.disconnect();active=null;}
    }
    void abortRequest(){abort=true;HttpURLConnection connection=active;if(connection!=null&&connection.getURL().toString().equals(API+"/responses"))connection.disconnect();}
    void refresh()throws Exception{
      if(!record.has("refresh_token"))throw new LabError("Sem refresh token. Reautorize o mesmo registro.");
      JSONObject tokens=record.optJSONObject("pending_refresh");
      if(tokens==null){tokens=new JSONObject(http(AUTH+"/api/accounts/oauth/token","POST",form("grant_type","refresh_token","client_id",record.getString("client_id"),"refresh_token",record.getString("refresh_token"),"resource",API),null,"application/x-www-form-urlencoded"));tokens.put("lab_received_at",System.currentTimeMillis());record.put("pending_refresh",tokens);save();}
      // Keep rotated credentials protected if JWKS validation is temporarily unavailable.
      install(tokens,null,true);note="Renovação validada e gravada atomicamente; nenhum pedido de inferência.";
    }
    void signOut()throws Exception{
      boolean confirmed=false;
      if(record.has("refresh_token"))try{JSONObject discovery=new JSONObject(http(AUTH+"/.well-known/openid-configuration","GET",null,null,null));String endpoint=discovery.getString("revocation_endpoint");if(!endpoint.equals(AUTH+"/api/accounts/oauth/revoke"))throw new LabError("Endpoint de revogação inesperado.");String rt=record.optJSONObject("pending_refresh")!=null?record.getJSONObject("pending_refresh").optString("refresh_token",record.getString("refresh_token")):record.getString("refresh_token");http(endpoint,"POST",form("token",rt,"token_type_hint","refresh_token","client_id",record.getString("client_id")),null,"application/x-www-form-urlencoded");confirmed=true;}catch(Exception ignored){}
      JSONObject retained=new JSONObject();for(String field:new String[]{"host","client_id","subject","request_started"})if(record.has(field))retained.put(field,record.get(field));write(retained);record=retained;slugs.clear();names.clear();output="";note=confirmed?"Revogação confirmada; tokens locais apagados. Registro conservado.":"Tokens locais apagados; revogação remota NÃO confirmada. Desconecte nas configurações do ChatGPT.";
    }
    HttpURLConnection open(String url,String method,String bearer)throws Exception{
      if(!url.startsWith(AUTH+"/")&&!url.startsWith(API+"/"))throw new LabError("Destino fora do ensaio.");
      HttpURLConnection connection=(HttpURLConnection)new URL(url).openConnection();connection.setInstanceFollowRedirects(false);connection.setConnectTimeout(15000);connection.setReadTimeout(45000);connection.setRequestMethod(method);connection.setRequestProperty("Accept","application/json");if(bearer!=null)connection.setRequestProperty("Authorization","Bearer "+bearer);return connection;
    }
    void send(HttpURLConnection c,String body,String type)throws Exception{byte[] data=body.getBytes(StandardCharsets.UTF_8);c.setDoOutput(true);c.setFixedLengthStreamingMode(data.length);c.setRequestProperty("Content-Type",type);try(OutputStream out=c.getOutputStream()){out.write(data);}}
    String http(String url,String method,String body,String bearer,String type)throws Exception{
      HttpURLConnection c=open(url,method,bearer);
      try{if(body!=null)send(c,body,type);int code=c.getResponseCode();if(code<200||code>=300)throw new LabError("HTTP "+code+" em "+(url.contains("/oauth/token")?"troca/renovação":url.endsWith("models")?"catálogo":"serviço")+". Sem repetição automática; não ativar cobrança adicional.");try(InputStream in=c.getInputStream()){ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(bytes.size()+n>1048576)throw new LabError("Resposta excede o limite do ensaio.");bytes.write(b,0,n);}return bytes.toString("UTF-8");}}catch(UnknownHostException e){throw new LabError("DNS falhou em "+(url.contains("/oauth/token")?"troca/renovação":url.contains("jwks")?"JWKS":url.endsWith("models")?"catálogo":"discovery")+". Host oficial: "+c.getURL().getHost()+". Sem repetição automática.");}finally{c.disconnect();}
    }
    static String form(String...values)throws Exception{StringBuilder s=new StringBuilder();for(int i=0;i<values.length;i+=2){if(s.length()>0)s.append('&');s.append(URLEncoder.encode(values[i],"UTF-8")).append('=').append(URLEncoder.encode(values[i+1],"UTF-8"));}return s.toString();}
    static String random(){byte[] b=new byte[32];new SecureRandom().nextBytes(b);return b64(b);}
    static String b64(byte[] b){return Base64.encodeToString(b,Base64.URL_SAFE|Base64.NO_WRAP|Base64.NO_PADDING);}
    static byte[] un64(String s){return Base64.decode(s,Base64.URL_SAFE|Base64.NO_WRAP|Base64.NO_PADDING);}
    static String verify(String jwt,JSONObject jwks,String client,String nonce,String prior)throws Exception{
      String[] pieces=jwt.split("\\.",-1);if(pieces.length!=3)throw new LabError("ID token malformado.");
      JSONObject header=new JSONObject(new String(un64(pieces[0]),StandardCharsets.UTF_8));if(!"RS256".equals(header.optString("alg"))||header.has("crit"))throw new LabError("Algoritmo/crit do ID token não suportado pelo ensaio.");
      String kid=header.getString("kid");PublicKey key=null;JSONArray keys=jwks.getJSONArray("keys");
      for(int i=0;i<keys.length();i++){JSONObject k=keys.getJSONObject(i);if(kid.equals(k.optString("kid"))&&"RSA".equals(k.optString("kty"))&&"sig".equals(k.optString("use","sig"))&&"RS256".equals(k.optString("alg","RS256"))){if(key!=null)throw new LabError("JWKS ambíguo.");key=KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(new BigInteger(1,un64(k.getString("n"))),new BigInteger(1,un64(k.getString("e")))));}}
      if(key==null)throw new LabError("Chave de assinatura não encontrada.");Signature sig=Signature.getInstance("SHA256withRSA");sig.initVerify(key);sig.update((pieces[0]+"."+pieces[1]).getBytes(StandardCharsets.US_ASCII));if(!sig.verify(un64(pieces[2])))throw new LabError("Assinatura do ID token rejeitada.");
      JSONObject claims=new JSONObject(new String(un64(pieces[1]),StandardCharsets.UTF_8));long now=System.currentTimeMillis()/1000;
      if(!AUTH.equals(claims.optString("iss"))||claims.optLong("exp")<=now||claims.optLong("nbf",0)>now+30)throw new LabError("Issuer/validade do ID token rejeitados.");
      Object audience=claims.get("aud");boolean match=client.equals(audience);if(audience instanceof JSONArray){JSONArray arr=(JSONArray)audience;match=false;for(int i=0;i<arr.length();i++)match|=client.equals(arr.getString(i));if(arr.length()>1&&!client.equals(claims.optString("azp")))throw new LabError("Parte autorizada divergente.");}if(!match)throw new LabError("Audience divergente.");
      if(nonce!=null&&!nonce.equals(claims.optString("nonce")))throw new LabError("Nonce divergente.");String sub=claims.getString("sub");if(sub.isEmpty()||(!prior.isEmpty()&&!prior.equals(sub)))throw new LabError("Identidade retornada diverge da conta selecionada.");return sub;
    }
    SecretKey key()throws Exception{KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);if(!ks.containsAlias("voxlibris-siwc-real")){KeyGenerator gen=KeyGenerator.getInstance("AES","AndroidKeyStore");gen.init(new KeyGenParameterSpec.Builder("voxlibris-siwc-real",KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes("GCM").setEncryptionPaddings("NoPadding").build());gen.generateKey();}return (SecretKey)ks.getKey("voxlibris-siwc-real",null);}
    JSONObject load()throws Exception{if(!store.getBaseFile().exists()&&!new File(store.getBaseFile()+".bak").exists())return new JSONObject();byte[] b=store.readFully();int n=b[0]&255;if(n!=12||b.length<29)throw new LabError("Cofre inválido.");Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Arrays.copyOfRange(b,1,n+1)));return new JSONObject(new String(cipher.doFinal(Arrays.copyOfRange(b,n+1,b.length)),StandardCharsets.UTF_8));}
    void save()throws Exception{write(record);}
    void write(JSONObject value)throws Exception{Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key());byte[] ciphertext=cipher.doFinal(value.toString().getBytes(StandardCharsets.UTF_8));FileOutputStream out=null;try{out=store.startWrite();out.write(cipher.getIV().length);out.write(cipher.getIV());out.write(ciphertext);store.finishWrite(out);}catch(Exception e){if(out!=null)store.failWrite(out);throw e;}}
    void offlineCheck(){work(()->{
      KeyPairGenerator g=KeyPairGenerator.getInstance("RSA");g.initialize(2048);KeyPair pair=g.generateKeyPair();RSAPublicKey pub=(RSAPublicKey)pair.getPublic();JSONObject jwks=new JSONObject().put("keys",new JSONArray().put(new JSONObject().put("kty","RSA").put("kid","FAKE").put("n",b64(unsigned(pub.getModulus()))).put("e",b64(unsigned(pub.getPublicExponent())))));
      JSONObject c=new JSONObject().put("iss",AUTH).put("aud","FAKE_CLIENT").put("sub","FAKE_SUBJECT").put("nonce","FAKE_NONCE").put("exp",System.currentTimeMillis()/1000+60);
      verify(signed(c,pair),jwks,"FAKE_CLIENT","FAKE_NONCE","");int rejected=0;
      for(String field:new String[]{"iss","aud","sub","nonce","exp"}){JSONObject wrong=new JSONObject(c.toString());wrong.put(field,field.equals("exp")?0:"WRONG");try{verify(signed(wrong,pair),jwks,"FAKE_CLIENT","FAKE_NONCE","FAKE_SUBJECT");}catch(LabError expected){rejected++;}}
      String tampered=signed(c,pair);String[] p=tampered.split("\\.");p[2]=b64(new byte[256]);try{verify(p[0]+"."+p[1]+"."+p[2],jwks,"FAKE_CLIENT","FAKE_NONCE","");}catch(Exception expected){rejected++;}
      note="OIDC local: assinatura fictícia válida aceita; "+rejected+"/6 alterações rejeitadas (issuer, audience, identidade, nonce, expiração, assinatura). Sem rede. Não comprova concessão OpenAI.";
    });}
    static byte[] unsigned(BigInteger n){byte[] b=n.toByteArray();return b[0]==0?Arrays.copyOfRange(b,1,b.length):b;}
    static String signed(JSONObject claims,KeyPair pair)throws Exception{String payload=b64("{\"alg\":\"RS256\",\"kid\":\"FAKE\"}".getBytes(StandardCharsets.UTF_8))+"."+b64(claims.toString().getBytes(StandardCharsets.UTF_8));Signature s=Signature.getInstance("SHA256withRSA");s.initSign(pair.getPrivate());s.update(payload.getBytes(StandardCharsets.US_ASCII));return payload+"."+b64(s.sign());}
  }
  static class LabError extends Exception{LabError(String message){super(message);}}
}
