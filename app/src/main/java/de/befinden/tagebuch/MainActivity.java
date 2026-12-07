package de.befinden.tagebuch;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.os.*;
import android.graphics.*;
import android.graphics.pdf.PdfDocument;
import android.hardware.biometrics.BiometricPrompt;
import android.hardware.biometrics.BiometricManager;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.speech.RecognizerIntent;
import android.webkit.*;
import android.view.WindowManager;
import android.widget.Toast;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;

public class MainActivity extends Activity {
    private WebView web;
    private LocalAi ai;
    private volatile int aiEpoch;
    private static final int MODEL_IMPORT=44;
    private SharedPreferences prefs;
    private volatile boolean unlocked;
    private volatile long blockedUntil=0;
    private int attempts=0;
    private boolean external=false;
    private byte[] pendingExport;
    private String pendingPassword;
    private static final int EXPORT=41, IMPORT=42, SPEECH=43;
    private static final String KEY="befinden.v1.aes", STORE="state";
    @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        prefs=getSharedPreferences("secure",MODE_PRIVATE);unlocked=!hasPin();ai=new LocalAi(this);
        web=new WebView(this);web.setBackgroundColor(Color.rgb(250,243,250));
        WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setDomStorageEnabled(false);s.setJavaScriptCanOpenWindowsAutomatically(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setWebViewClient(new WebViewClient(){@Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return true;}
          @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){String url=r.getUrl().toString();if(url.startsWith("https://befinden.invalid/")){String f=r.getUrl().getLastPathSegment();if(f!=null&&(f.equals("index.html")||f.equals("generator.js")||f.equals("ui.js")||f.equals("style.css")))try{return new WebResourceResponse(f.endsWith(".js")?"application/javascript":f.endsWith(".css")?"text/css":"text/html","UTF-8",getAssets().open(f));}catch(Exception ignored){}}return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));}});
        web.setWebChromeClient(new WebChromeClient());web.addJavascriptInterface(new Bridge(),"Native");setContentView(web);web.loadUrl("https://befinden.invalid/index.html");
    }
    private boolean hasPin(){return prefs.contains("pinHash");}
    private void event(String name,String value){runOnUiThread(()->web.evaluateJavascript("window.nativeEvent("+JSONObject.quote(name)+","+JSONObject.quote(value==null?"":value)+")",null));}
    private void notifyError(Exception e){event("error", "Vorgang fehlgeschlagen: "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage()));}
    @Override protected void onStop(){super.onStop();if(!external&&hasPin()){unlocked=false;aiEpoch++;ai.cancel();event("lock","");}}
    @Override protected void onDestroy(){ai.close();super.onDestroy();}
    @Override protected void onResume(){super.onResume();if(web!=null&&!unlocked)event("lock","");}
    private static byte[] random(int n){byte[] b=new byte[n];new SecureRandom().nextBytes(b);return b;}
    private static String b64(byte[] b){return android.util.Base64.encodeToString(b,android.util.Base64.NO_WRAP);}
    private static byte[] unb64(String s){return android.util.Base64.decode(s,android.util.Base64.DEFAULT);}
    private static SecretKey derive(String pwd,byte[] salt)throws Exception{PBEKeySpec spec=new PBEKeySpec(pwd.toCharArray(),salt,210000,256);try{return new SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(),"AES");}finally{spec.clearPassword();}}
    private SecretKey deviceKey()throws Exception{KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);if(!ks.containsAlias(KEY)){KeyGenerator kg=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");kg.init(new KeyGenParameterSpec.Builder(KEY,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());kg.generateKey();}return (SecretKey)ks.getKey(KEY,null);}
    private static JSONObject encrypt(byte[] data,SecretKey key)throws Exception{Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key);return new JSONObject().put("iv",b64(c.getIV())).put("data",b64(c.doFinal(data)));}
    private static byte[] decrypt(JSONObject obj,SecretKey key)throws Exception{Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,unb64(obj.getString("iv"))));return c.doFinal(unb64(obj.getString("data")));}
    private synchronized String read()throws Exception{String x=prefs.getString(STORE,"");return x.isEmpty()?"":new String(decrypt(new JSONObject(x),deviceKey()),StandardCharsets.UTF_8);}
    private synchronized void write(String state)throws Exception{validateState(state);String x=encrypt(state.getBytes(StandardCharsets.UTF_8),deviceKey()).toString();if(!prefs.edit().putString(STORE,x).commit())throw new IOException("Speicherung nicht möglich");}
    private static void validateState(String state)throws Exception{if(state.length()>8_000_000)throw new IOException("Tagebuch ist zu groß");JSONObject s=new JSONObject(state);JSONArray entries=s.getJSONArray("entries");for(int i=0;i<entries.length();i++){JSONObject e=entries.getJSONObject(i);if(e.getString("text").length()>500||e.getString("text").trim().isEmpty()||!e.getString("date").matches("\\d{4}-\\d{2}-\\d{2}"))throw new IOException("Ungültiger Tagebucheintrag");}s.getJSONObject("settings");}
    private boolean pinMatches(String pin)throws Exception{return hasPin()&&MessageDigest.isEqual(unb64(prefs.getString("pinHash","")),derive(pin,unb64(prefs.getString("pinSalt",""))).getEncoded());}
    private void bio(){if(Build.VERSION.SDK_INT<28||!hasPin()||!prefs.getBoolean("biometric",false)){event("error","Biometrie ist nicht eingerichtet.");return;}try{BiometricPrompt.Builder builder=new BiometricPrompt.Builder(this).setTitle("Tagebuch entsperren").setSubtitle("Fingerabdruck oder zugelassene starke Biometrie").setNegativeButton("PIN verwenden",getMainExecutor(),(d,w)->{});if(Build.VERSION.SDK_INT>=30)builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG);builder.build().authenticate(new CancellationSignal(),getMainExecutor(),new BiometricPrompt.AuthenticationCallback(){@Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result){unlocked=true;attempts=0;event("unlock","");}@Override public void onAuthenticationError(int code,CharSequence msg){event("message",msg.toString());}});}catch(Exception e){notifyError(e);}}
    private void startExport(String mime,String name,byte[] bytes){pendingExport=bytes;Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime).putExtra(Intent.EXTRA_TITLE,name);external=true;try{startActivityForResult(i,EXPORT);}catch(Exception e){external=false;pendingExport=null;notifyError(e);}}
    private static byte[] pdf(String content)throws Exception{PdfDocument doc=new PdfDocument();Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setTextSize(11);p.setColor(Color.BLACK);int pageNo=0,y=0;PdfDocument.Page page=null;try{for(String paragraph:content.split("\n",-1)){ArrayList<String> lines=new ArrayList<>();String remaining=paragraph;if(remaining.isEmpty())lines.add("");while(!remaining.isEmpty()){int n=p.breakText(remaining,true,515,null);if(n<1)n=1;if(n<remaining.length()){int space=remaining.lastIndexOf(' ',n);if(space>0)n=space;}lines.add(remaining.substring(0,n));remaining=remaining.substring(n).trim();}for(String line:lines){if(page==null||y>790){if(page!=null)doc.finishPage(page);page=doc.startPage(new PdfDocument.PageInfo.Builder(595,842,++pageNo).create());y=45;p.setTextSize(15);page.getCanvas().drawText("Mein tägliches Befinden",40,y,p);p.setTextSize(11);page.getCanvas().drawText("Seite "+pageNo,495,y,p);y=76;}page.getCanvas().drawText(line,40,y,p);y+=17;}}if(page!=null)doc.finishPage(page);ByteArrayOutputStream out=new ByteArrayOutputStream();doc.writeTo(out);return out.toByteArray();}finally{doc.close();}}
    private void openImport(String password){pendingPassword=password;Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);external=true;try{startActivityForResult(i,IMPORT);}catch(Exception e){external=false;pendingPassword=null;notifyError(e);}}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);external=false;try{if(result!=RESULT_OK||data==null){if(request==MODEL_IMPORT)event("aiCancelled","");return;}if(!unlocked)throw new IOException("Bitte zuerst entsperren");if(request==MODEL_IMPORT){if(data.getData()==null){event("aiError","Modelldatei nicht verfügbar.");return;}int epoch=aiEpoch;ai.importModel(data.getData(),(name,value)->runOnUiThread(()->{if(unlocked&&epoch==aiEpoch&&!isDestroyed())event(name,value);}));}else if(request==EXPORT){if(pendingExport==null)throw new IOException("Exportdaten fehlen");try(OutputStream out=getContentResolver().openOutputStream(data.getData(),"w")){if(out==null)throw new IOException("Datei nicht verfügbar");out.write(pendingExport);}event("message","Datei gespeichert.");}else if(request==IMPORT){if(pendingPassword==null)throw new IOException("Passwort fehlt");try(InputStream in=getContentResolver().openInputStream(data.getData())){if(in==null)throw new IOException("Datei nicht verfügbar");ByteArrayOutputStream buf=new ByteArrayOutputStream();byte[] part=new byte[8192];int n;while((n=in.read(part))!=-1){if(buf.size()+n>16_000_000)throw new IOException("Datei zu groß");buf.write(part,0,n);}JSONObject obj=new JSONObject(buf.toString("UTF-8"));if(!"BefindenBackup1".equals(obj.getString("format")))throw new IOException("Unbekanntes Sicherungsformat");String state=new String(decrypt(obj,derive(pendingPassword,unb64(obj.getString("salt")))),StandardCharsets.UTF_8);write(state);event("restored","");}}else if(request==SPEECH){ArrayList<String> matches=data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);if(matches!=null&&!matches.isEmpty())event("speech",matches.get(0));}}catch(Exception e){notifyError(e);}finally{if(request==EXPORT)pendingExport=null;if(request==IMPORT)pendingPassword=null;}}
    public class Bridge {
        @JavascriptInterface public boolean aiReady(){return ai.ready();}
        @JavascriptInterface public boolean aiBusy(){return ai.busy();}
        @JavascriptInterface public void aiCancel(){if(unlocked)ai.cancel();}
        @JavascriptInterface public void aiDownload(){if(!unlocked)return;runOnUiThread(()->{
            try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(LocalAi.MODEL_URL)));}
            catch(Exception e){event("error","Kein Browser verfügbar.");}
        });}
        @JavascriptInterface public void aiImport(){if(!unlocked)return;runOnUiThread(()->{
            if(ai.busy()){event("aiError","Ein Vorgang läuft bereits.");return;}
            external=true;
            try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),MODEL_IMPORT);}
            catch(Exception e){external=false;event("aiError","Dateiauswahl nicht verfügbar.");}
        });}
        @JavascriptInterface public void aiGenerate(String prompt, int seed, String request) {
            runOnUiThread(() -> {
                if (!unlocked || isDestroyed()) return;
                if (prompt == null || request == null || prompt.length() > 16000) {
                    event("aiError", "Eingabe zu umfangreich oder ungültig.");
                    return;
                }
                int epoch = aiEpoch;
                ai.generate(prompt, seed, request, (name, value) -> runOnUiThread(() -> {
                    if (unlocked && epoch == aiEpoch && !isDestroyed()) event(name, value);
                }));
            });
        }
        @JavascriptInterface public String status(){try{return new JSONObject().put("locked",!unlocked).put("hasPin",hasPin()).put("biometric",prefs.getBoolean("biometric",false)).put("bioSupported",Build.VERSION.SDK_INT>=28).put("systemDark",(getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES).toString();}catch(Exception e){return "{}";}}
        @JavascriptInterface public String load(){if(!unlocked)return "";try{return read();}catch(Exception e){notifyError(e);return "!ERROR";}}
        @JavascriptInterface public String save(String state){if(!unlocked)return "Gesperrt";try{write(state);return "";}catch(Exception e){return "Speicherung fehlgeschlagen: "+e.getClass().getSimpleName();}}
        @JavascriptInterface public synchronized String unlock(String pin){try{if(SystemClock.elapsedRealtime()<blockedUntil)return "Zu viele Versuche. Bitte 30 Sekunden warten.";if(pinMatches(pin)){unlocked=true;attempts=0;return "";}if(++attempts>=5){attempts=0;blockedUntil=SystemClock.elapsedRealtime()+30000;}return "PIN nicht korrekt.";}catch(Exception e){return "Entsperren fehlgeschlagen.";}}
        @JavascriptInterface public String setPin(String oldPin,String newPin){if(!unlocked)return "Gesperrt";try{if(hasPin()&&!pinMatches(oldPin))return "Bisherige PIN nicht korrekt.";if(newPin.isEmpty()){prefs.edit().remove("pinHash").remove("pinSalt").remove("biometric").commit();return "";}if(!newPin.matches("[0-9]{6,12}"))return "Bitte 6 bis 12 Ziffern eingeben.";byte[] salt=random(16);if(!prefs.edit().putString("pinSalt",b64(salt)).putString("pinHash",b64(derive(newPin,salt).getEncoded())).commit())return "PIN konnte nicht gespeichert werden.";return "";}catch(Exception e){return "PIN konnte nicht gespeichert werden.";}}
        @JavascriptInterface public String setBiometric(boolean on){if(!unlocked||!hasPin())return "Bitte zuerst eine PIN festlegen.";if(on&&Build.VERSION.SDK_INT<28)return "Auf diesem Gerät nicht unterstützt.";if(on&&Build.VERSION.SDK_INT>=30&&getSystemService(BiometricManager.class).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)!=BiometricManager.BIOMETRIC_SUCCESS)return "Keine starke Biometrie eingerichtet.";prefs.edit().putBoolean("biometric",on).commit();return "";}
        @JavascriptInterface public void biometric(){runOnUiThread(()->bio());}
        @JavascriptInterface public void lock(){if(hasPin()){unlocked=false;aiEpoch++;ai.cancel();event("lock","");}}
        @JavascriptInterface public void copy(String text){if(!unlocked)return;runOnUiThread(()->{((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Befindlichkeitsnotiz",text));event("message","Notiz kopiert.");});}
        @JavascriptInterface public void share(String text){if(!unlocked)return;runOnUiThread(()->{Intent i=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,text);startActivity(Intent.createChooser(i,"Notiz teilen"));});}
        @JavascriptInterface public void speech(){if(!unlocked)return;runOnUiThread(()->{new AlertDialog.Builder(MainActivity.this).setTitle("Spracheingabe").setMessage("Der Android-Sprachdienst kann je nach Gerät eine Internetverbindung verwenden. Die App fordert Offline-Erkennung an, kann sie aber nicht garantieren.").setNegativeButton("Abbrechen",null).setPositiveButton("Starten",(d,w)->{Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE,"de-DE").putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);external=true;try{startActivityForResult(i,SPEECH);}catch(Exception e){external=false;event("error","Kein Sprachdienst verfügbar. Bitte Tastatur verwenden.");}}).show();});}
        @JavascriptInterface public void exportText(String text,boolean asPdf){if(!unlocked)return;runOnUiThread(()->{try{startExport(asPdf?"application/pdf":"text/plain",asPdf?"Befinden.pdf":"Befinden.txt",asPdf?pdf(text):text.getBytes(StandardCharsets.UTF_8));}catch(Exception e){notifyError(e);}});}
        @JavascriptInterface public void backup(String password){if(!unlocked)return;runOnUiThread(()->{try{if(password.length()<10)throw new IOException("Mindestens 10 Zeichen für das Sicherungspasswort");String state=read();if(state.isEmpty())throw new IOException("Noch keine Daten gespeichert");byte[] salt=random(16);JSONObject obj=encrypt(state.getBytes(StandardCharsets.UTF_8),derive(password,salt)).put("format","BefindenBackup1").put("salt",b64(salt));startExport("application/octet-stream","Befinden-Sicherung.bef",obj.toString().getBytes(StandardCharsets.UTF_8));}catch(Exception e){notifyError(e);}});}
        @JavascriptInterface public void restore(String password){if(unlocked)runOnUiThread(()->openImport(password));}
    }
}
