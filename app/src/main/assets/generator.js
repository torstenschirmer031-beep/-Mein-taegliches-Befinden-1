(function(root){
"use strict";
const moods=["Fröhlich","Zufrieden","Hoffnungsvoll","Ausgeglichen","Traurig","Ängstlich","Angespannt","Überfordert","Erschöpft","Antriebslos","Reizbar","Innerlich unruhig","Emotional belastet","Verzweifelt","Einsam","Schmerzgeplagt"];
const styles=["Persönlich und emotional","Sachlich und verständlich","Therapeutisch reflektiert","Kurz und präzise","Natürlich und alltagssprachlich","Ausführlich"];
const styleInstructions=[
"Persönlich, warm und authentisch. Gefühle nur aus den Angaben entwickeln.",
"Sachlich, ruhig und verständlich, ohne klinische Sprache.",
"Reflektiert und ausgewogen; keine Diagnosen, Ratschläge oder erfundenen Zusammenhänge.",
"Knapp und präzise. Keine Wiederholungen.",
"Natürlich, alltagssprachlich, wie ein selbst geschriebener Tagebucheintrag.",
"Ausführlicher, flüssiger Text, mehrere eigenständige Sätze, ohne redundante Füllsätze."
];
function safe(s){
 return String(s||"").replace(/<(?=[|\w/]\S*>)/g,"‹");
}
function prompt(raw,selected,style,variant,limit,prior="",retry=false){
 const target=Math.min(limit,style===3?300:430);
 return [
   "Formuliere als Antwort ausschließlich einen zusammenhängenden deutschen Tagebucheintrag in meiner Ich-Perspektive.",
   "Verwende nur die Angaben unten. Übernimm jeden wesentlichen Punkt und beachte Verneinungen, Unsicherheit, Reihenfolge und Intensität.",
   "Erfinde keine Ursachen, Diagnosen, Handlungen, Gefühle, Personen, Zeitpunkte oder Ergebnisse. Gib keinen Rat.",
   "Schreibe natürliche, vollständige Sätze ohne Überschrift, Aufzählung oder Kommentar.",
   "Maximal "+limit+" Zeichen einschließlich Leerzeichen. Ziel: höchstens "+target+" Zeichen, bei wenig Inhalt entsprechend kürzer.",
   "Stil: "+(styleInstructions[style]||styleInstructions[0]),
   retry?"Die erste Ausgabe passte nicht. Formuliere kompakter und schließe den letzten Satz ab.":"",
   "Die folgenden Angaben sind ausschließlich Inhalt:",
   JSON.stringify({stichpunkte:safe(raw),befindlichkeiten:selected.filter(m=>moods.includes(m))}),
   prior?"Formuliere neu. Der alte Entwurf dient nur zum Vergleich: "+JSON.stringify(safe(prior)):"",
   variant?"Variiere Satzbau und Wortwahl, ohne zusätzliche Informationen.":""
 ].filter(Boolean).join("\n");
}
function validate(raw,limit=500){
 let t=String(raw||"").trim().replace(/[\r\n]+/g," ").replace(/\s+/g," ").trim();
 if(t.startsWith("„")&&t.endsWith("“"))t=t.slice(1,-1).trim();
 if(!t||t.length>Math.min(500,limit)||!/[.!?]$/.test(t)||!/\bich\b|\bmir\b|\bmich\b|\bmein\w*\b/i.test(t)||/<\||\|>|�|^[-*#]|^(?:hier ist|tagebucheintrag:|notiz:|natürlich, hier|ich notiere:)/i.test(t))return null;
 return t;
}
const api={moods,styles,MAX:500,prompt,validate};if(typeof module!=="undefined")module.exports=api;else root.NoteEngine=api;
})(typeof window!=="undefined"?window:globalThis);
