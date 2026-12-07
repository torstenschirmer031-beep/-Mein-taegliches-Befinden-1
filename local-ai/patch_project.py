from pathlib import Path
import shutil
root=Path("project")
source=Path("local-ai")
assets=root/"app/src/main/assets"
java=root/"app/src/main/java/de/befinden/tagebuch"
shutil.copyfile(source/"LocalAi.java",java/"LocalAi.java")
shutil.copyfile(source/"engine.js",assets/"generator.js")
def change(s,a,b):
    if s.count(a)!=1: raise RuntimeError("Patch anchor not unique: "+a[:80])
    return s.replace(a,b)
p=root/"app/build.gradle"
s=p.read_text()
s=change(s,"versionCode 1; versionName '1.0'","versionCode 5; versionName '2.1'")
s=change(s,"    compileSdk 35","    compileSdk 35\n    ndkVersion '27.2.12479018'\n    defaultConfig { ndk { abiFilters 'arm64-v8a' } }\n    externalNativeBuild { cmake { path file('../../local-ai/CMakeLists.txt'); version '3.22.1' } }")
p.write_text(s)
p=java/"MainActivity.java";s=p.read_text()
s=change(s,"    private WebView web;","    private WebView web;\n    private LocalAi ai;\n    private volatile int aiEpoch;\n    private static final int MODEL_IMPORT=44;")
s=change(s,'prefs=getSharedPreferences("secure",MODE_PRIVATE);unlocked=!hasPin();','prefs=getSharedPreferences("secure",MODE_PRIVATE);unlocked=!hasPin();ai=new LocalAi(this);')
s=change(s,'if(!external&&hasPin()){unlocked=false;event("lock","");}','if(!external&&hasPin()){unlocked=false;aiEpoch++;event("lock","");}')
s=change(s,'if(request==EXPORT){if(pendingExport==null)','if(request==MODEL_IMPORT){ai.importModel(data.getData(),(name,value)->{if(unlocked)event(name,value);});}else if(request==EXPORT){if(pendingExport==null)')
s=change(s,'    public class Bridge {','''    public class Bridge {
        @JavascriptInterface public boolean aiReady(){return ai.ready();}
        @JavascriptInterface public boolean aiBusy(){return ai.busy();}
        @JavascriptInterface public void aiCancel(){ai.cancel();}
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
        @JavascriptInterface public void aiGenerate(String prompt,int seed,String request){
            if(!unlocked)return;
            if(prompt.length()>12000){event("aiError","Eingabe zu umfangreich.");return;}
            int epoch=aiEpoch;
            ai.generate(prompt,seed,request,(name,value)->{if(unlocked&&epoch==aiEpoch)event(name,value);});
        }''')
s=change(s,'if(hasPin()){unlocked=false;event("lock","");}','if(hasPin()){unlocked=false;aiEpoch++;event("lock","");}')
# strict offline: do not delegate dictation to a cloud-capable service
start=s.index('        @JavascriptInterface public void speech()')
end=s.index('        @JavascriptInterface public void exportText',start)
s=s[:start]+'''        @JavascriptInterface public void speech(){event("message","Spracheingabe ist in dieser strikt offline arbeitenden Version deaktiviert.");}
'''+s[end:]
p.write_text(s)
p=assets/"index.html";s=p.read_text()
s=change(s,'<button id="speech" class="quiet small">🎙 Spracheingabe</button>','<button id="speech" class="quiet small" hidden>Spracheingabe</button><div class="card"><h3>Lokale KI</h3><p id="modelState" class="muted">Sprachmodell nicht importiert.</p><p id="aiProgress" role="status" hidden></p><button id="aiCancel" hidden>Generierung abbrechen</button><div class="actions"><button id="modelDownload">Modell herunterladen (1,12 GB)</button><button id="modelImport">Modell importieren</button></div><p class="muted">Einmaliger Download im Browser. Danach ohne Internet. Keine Notiz wird übertragen.</p></div>')
s=change(s,'<button id="rewrite">↻ Neu formulieren</button>','<button id="rewrite">↻ Neu formulieren</button><button id="alternative">Alternative</button><button id="emotional">Emotionaler</button><button id="factual">Sachlicher</button><button id="expanded">Ausführlicher</button><button id="clearText">Eingabe und Ergebnis löschen</button>')
s=change(s,'Version 1.0 · Lokales regelbasiertes Formulierungssystem','Version 2.1 · Lokale KI mit Zeitlimit')
p.write_text(s)
p=assets/"ui.js";s=p.read_text()
s=change(s,"font:'1',style:0","font:'1',style:5")
s=change(s,"String(state.settings.style||0)","String(state.settings.style??5)")
s=change(s,"function setLocked(){","function setLocked(){pendingAi=null;stopTimer();N.aiCancel();")
s=change(s,"window.nativeEvent=(name,value)=>{","window.nativeEvent=(name,value)=>{if(name.startsWith('ai')){aiEvent(name,value);return;}")
start=s.index('function generate(rewrite=false,shorter=false)')
end=s.index('function saveEntry()',start)
s=s[:start]+'''let pendingAi=null,aiTimer=null;
function stopTimer(){clearInterval(aiTimer);aiTimer=null;$('aiProgress').hidden=true;$('aiCancel').hidden=true;}
function startTimer(){stopTimer();const begin=Date.now();$('aiProgress').hidden=false;$('aiCancel').hidden=false;$('aiProgress').textContent='Lokale Berechnung gestartet · 0 s';aiTimer=setInterval(()=>{let seconds=Math.floor((Date.now()-begin)/1000);$('aiProgress').textContent='Lokale Berechnung · '+seconds+' s · Limit 60 s';if(seconds>=65){N.aiCancel();pendingAi=null;stopTimer();aiButtons(false);notice('Zeitlimit überschritten. Bitte App bei Bedarf neu starten.',true);}},1000);}
function refreshModel(){const ready=typeof N.aiReady==='function'&&N.aiReady();$('modelState').textContent=ready?'Sprachmodell bereit – vollständig offline.':'Einmalig Modell herunterladen und importieren.';}
function aiButtons(busy){['generate','rewrite','shorten','alternative','emotional','factual','expanded','clearText','newEntry','modelImport','modelDownload'].forEach(id=>$(id).disabled=busy);if(!busy){stopTimer();count();}}
function requestAi(){let p=pendingAi;if(!p)return;N.aiGenerate(E.prompt(p.raw,p.moods,p.style,p.variant,p.limit,p.prior,p.attempt>0),Math.floor(Math.random()*2147483647),p.id);}
function aiEvent(name,value){
 if(name==='aiReady'){refreshModel();aiButtons(false);notice(value);return;}
 if(name==='aiError'){pendingAi=null;aiButtons(false);refreshModel();notice(value,true);return;}
 if(name!=='aiResult'||!pendingAi)return;
 let r;try{r=JSON.parse(value);}catch(e){pendingAi=null;aiButtons(false);notice('Ungültige Modellausgabe.',true);return;}
 let p=pendingAi;if(r.request!==p.id)return;
 let t=E.validate(r.text,p.limit);
 // No hidden automatic retries: the user controls every generation.
 pendingAi=null;aiButtons(false);
 if(!t||t===p.prior){notice('Das Modell hat keine geeignete neue Notiz erzeugt. Bitte erneut versuchen oder die Notiz manuell bearbeiten.',true);return;}
 $('result').value=t;$('result').readOnly=true;$('edit').textContent='✎ Bearbeiten';
 $('genWarning').textContent='Bitte Inhalt und Vollständigkeit prüfen. Auch ein lokales Sprachmodell kann Angaben missverstehen.';$('genWarning').hidden=false;count();$('resultCard').scrollIntoView({behavior:'smooth',block:'nearest'});
}
function generate(rewrite=false,shorter=false,forcedStyle=null){
 if(pendingAi||N.aiBusy()){notice('Ein Vorgang läuft bereits.');return;}
 let raw=$('raw').value.trim(),old=$('result').value.trim();
 if(!raw&&!selected.size&&!old){notice('Bitte Stichpunkte oder Befindlichkeiten eingeben.',true);return;}
 if(!N.aiReady()){notice('Bitte zunächst das lokale Sprachmodell importieren.',true);return;}
 if(!raw&&!selected.size)raw=old;
 if(rewrite)variant++;
 let st=forcedStyle===null?Number($('style').value):forcedStyle;
 if(forcedStyle!==null)$('style').value=String(forcedStyle);
 let limit=shorter&&old?Math.max(1,Math.min(500,Math.floor(old.length*.75))):500;
 pendingAi={raw,moods:[...selected],style:shorter?3:st,variant,limit,prior:rewrite?old:'',attempt:0,id:String(Date.now())+'-'+Math.random()};
 aiButtons(true);startTimer();notice('Lokale KI formuliert deine Notiz …');requestAi();
}
''' +s[end:]
s=change(s,"$('rewrite').onclick=()=>generate(true);","$('rewrite').onclick=()=>generate(true);$('alternative').onclick=()=>generate(true);$('emotional').onclick=()=>generate(true,false,0);$('factual').onclick=()=>generate(true,false,1);$('expanded').onclick=()=>generate(true,false,5);$('clearText').onclick=()=>{if(confirm('Ungespeicherte Eingabe und Ergebnis löschen?'))resetEntry($('date').value||localDate());};$('aiCancel').onclick=()=>{N.aiCancel();pendingAi=null;aiButtons(false);notice('Generierung abgebrochen.');};$('modelDownload').onclick=()=>N.aiDownload();$('modelImport').onclick=()=>{aiButtons(true);N.aiImport();};refreshModel();")
# File picker cancellation must not leave the controls disabled. Android emits a dedicated event (see below).
s=change(s,"function aiEvent(name,value){","function aiEvent(name,value){if(name==='aiCancelled'){aiButtons(false);refreshModel();return;}")
p.write_text(s)
p=java/"MainActivity.java";s=p.read_text()
s=change(s,"if(result!=RESULT_OK||data==null)return;","if(result!=RESULT_OK||data==null){if(request==MODEL_IMPORT)event(\"aiCancelled\",\"\");return;}")
p.write_text(s)
