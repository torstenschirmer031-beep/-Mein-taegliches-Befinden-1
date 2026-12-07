const fs=require("fs"),{spawnSync}=require("child_process"),E=require("./engine.js");
const samples=[
["müde",["müd"]],["traurig",["traurig"]],["zufrieden",["zufrieden"]],["einsam",["einsam"]],["Schlafprobleme",["schlaf"]],["Kopfschmerzen",["kopfschmerz"]],["Wut",["wüt|wut"]],["Hoffnung",["hoff"]],["unruhig",["unruh"]],["Erschöpfung",["erschöpf"]],
["mit Katze gespielt, schön, Sorgen wegen Miete, angespannt",["katz","spiel","miet","sorg|angst","anspann|angespannt"]],
["schlecht geschlafen, Nackenschmerzen, traurig, keine Motivation, Küche teilweise geschafft",["schlaf","nacken","traurig","motivation|antrieb","küch"]],
["Arzttermin, enttäuscht, weiterverwiesen, Zukunftsangst, unsicher",["arzt","enttäusch","weiter|verwies","zukunft","unsich"]],
["Zeit mit Bruder, gelacht, Knieschmerzen, trotzdem schöner Tag",["bruder","lach","knie","schön"]],
["spazieren gegangen, Sonne genossen",["spazier","sonn"]],["Freundin angerufen, gute Unterhaltung",["freundin","gespräch|unterhalt|telefon|anruf"]],["gebacken, stolz auf Ergebnis",["back","stolz"]],["Buch gelesen, entspannend",["buch|les","entspann"]],["Familienbesuch, viel gelacht",["famil","lach"]],["gemalt, zufrieden",["mal","zufrieden"]],
["Angst vor Rechnung, nichts gehört vom Amt",["rechnung","amt","angst|sorg"]],["Termin abgesagt, enttäuscht",["termin","absag","enttäusch"]],["keine Energie, Wäsche liegen geblieben",["energie|kraft","wäsche"]],["Streit mit Schwester, traurig",["streit","schwester","traurig"]],["schlecht getrunken, schwindelig",["trink|getrunken","schwindel"]],
["schleht geschlaffen, müde",["schlaf","müd"]],["rükenschmerzen, haushalt geschafft",["rücken","haushalt"]],["angst wegen prufung, unruig",["prüf","angst|sorg","unruh"]],["mit kumpel telefonirt, gefreut",["kumpel|freund","telefon","freu"]],["keine motiwation, traurig",["motivation|antrieb","traurig"]],
["beim Einkaufen überfordert, später zu Hause ruhig",["einkauf","überforder","ruh"]],["Therapiegespräch anstrengend, aber hilfreich",["therap","anstreng","hilf"]],["Arbeit erledigt, danach erschöpft",["arbeit","erschöpf"]],["Garten gepflegt, glücklich, abends Fußschmerzen",["garten","glück","fuß|fuss"]],["schöne Musik gehört, Sorgen um Mutter",["musik","mutter","sorg"]],
["Bewerbung abgeschickt, hoffnungsvoll, nervös",["bewerb","hoff","nervös"]],["kein Appetit, trotzdem gefrühstückt",["appetit","frühstück"]],["Albtraum, danach Angst, wenig Schlaf",["albtraum","angst","schlaf"]],["Schmerzen im Handgelenk, konnte schreiben",["handgelenk","schreib"]],["Rechnung bezahlt, erleichtert",["rechnung","erleichter"]],
["Bus verpasst, gestresst, später Termin erreicht",["bus","stress","termin"]],["Freund hat zugehört, dankbar, vorher traurig",["freund","zuhör","dank","traurig"]],["Zwangsgedanken, innere Unruhe, Ruhepause gemacht",["zwang","unruh","pause"]],["Panik vor Termin, Termin trotzdem wahrgenommen",["panik","termin"]],["Migräne, viel gelegen, abends besser",["migräne","lieg|geleg","besser"]],
["schönes Frühstück, Spaziergang, Streit, nachdenklich",["frühstück","spazier","streit","nachdenk"]],["aufgeräumt, gekocht, müde, zufrieden",["räum","koch","müd","zufrieden"]],["Unsicherheit über Zukunft, Besuch von Freundin, schönes Gespräch",["zukunft","unsich","freundin","gespräch"]],["schlecht geschlafen, Schmerzen im Bein, Einkaufen geschafft, stolz",["schlaf","bein","einkauf","stolz"]],["traurig, einsam, Nachricht bekommen, gefreut",["traurig","einsam","nachricht","freu"]]
];
const binary=process.argv[2],model=process.argv[3],report=[];
if(!binary||!model||samples.length!==50)throw Error("50 Testfälle und Modell erforderlich");
for(let i=0;i<samples.length;i++){
 const [raw,keys]=samples[i];let chosen=null,outputs=[];
 for(let retry=0;retry<2;retry++){
  const result=spawnSync(binary,[model,String(8300+i*5+retry)],{input:E.prompt(raw,[],5,0,500,"",retry>0),encoding:"utf8",timeout:180000,maxBuffer:8*1024*1024});
  const t=E.validate(result.stdout,500);
  outputs.push({output:result.stdout||"",exit:result.status,error:result.error?.message||null});
  if(result.status===0&&t){chosen=t;break;}
 }
 const missing=keys.filter(k=>!new RegExp(k,"i").test(chosen||""));
 report.push({id:i+1,input:raw,result:chosen,characters:chosen?.length||0,missing,technicalPass:!!chosen&&!missing.length,attempts:outputs,semanticReview:"offen"});
 fs.writeFileSync("Qualitaetsbericht.json",JSON.stringify(report,null,2));
 console.log((i+1)+"/50 "+(chosen?"gültig "+chosen.length+" Zeichen":"ungültig")+"; fehlende Prüfbegriffe: "+missing.join(","));
}
const passed=report.filter(r=>r.technicalPass).length;
console.log("Technische/lexikalische Mindestprüfung: "+passed+"/50. Inhaltstreue, Stil und Grammatik benötigen separate menschliche Prüfung.");
fs.writeFileSync("Teststatus.txt","Ausgeführt: "+report.length+"/50\nTechnische/lexikalische Mindestprüfung: "+passed+"/50\nSemantische Abnahme: OFFEN\n");
if(passed!==50)process.exitCode=1;
