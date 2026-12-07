// Ausführliche lokale Textkomposition aus erkannten Erlebnissen und Befindlichkeiten.
generate=(function installNarrative(base, clean, moods) {
 const norm=s=>s.trim().replace(/^(?:und|aber|jedoch|außerdem|gleichzeitig)\s+/i,'').replace(/[.!?]+$/,'').trim();
 const pet={hund:'meinem Hund',katze:'meiner Katze',hunden:'meinen Hunden',katzen:'meinen Katzen',freundin:'einer Freundin',freund:'einem Freund',familie:'meiner Familie'};
 const benefits={übergangsgeld:'meines Übergangsgeldes',krankengeld:'meines Krankengeldes',arbeitslosengeld:'meines Arbeitslosengeldes',bürgergeld:'meines Bürgergeldes',rente:'meiner Rente'};
 const upper=s=>s.charAt(0).toUpperCase()+s.slice(1);
 const actNames={'gespielt':'Spielen','gekuschelt':'Kuscheln','telefoniert':'Telefonat','gesprochen':'Gespräch','gegessen':'gemeinsame Essen','gelacht':'gemeinsame Lachen','spazieren gegangen':'Spaziergang','Zeit verbracht':'gemeinsame Zeit'};
 const sentences=s=>clean(s).split(/\n+|;|[.!?](?=\s|$)|,\s*(?=(?:(?:und|aber|jedoch|außerdem)\s+)?(?:ich\s+|(?:große\s+)?Sorgen\b|Angst\b|Rückenschmerzen\b|Kopfschmerzen\b|schlecht geschlafen\b|gut geschlafen\b))/i).map(norm).filter(Boolean);
 function parse(s) {
  let m, evalMatch=s.match(/,?\s+(?:und\s+)?(?:das|es|die Zeit)\s+(?:war|ist)\s+(schön|wunderschön|angenehm|toll|gut|entspannend)$/i), positive=!!evalMatch;
  let core=evalMatch?s.slice(0,evalMatch.index).replace(/,\s*$/,'').trim():s;
  m=core.match(/^(?:(?:ich\s+)?(?:habe|bin|hab)\s+)?(?:heute\s+)?mit\s+(.+?)\s+(gespielt|gekuschelt|telefoniert|gesprochen|gegessen|gelacht|spazieren gegangen|Zeit verbracht)$/i);
  if(!m){let p=core.match(/^(Hund|Katze|Hunde[n]?|Katzen)\s+(gespielt|gekuschelt|spazieren gegangen)$/i);if(p)m=p;}
  if(m){
   let subject=pet[m[1].toLowerCase()]||m[1],action=m[2].toLowerCase(), verb=action==='spazieren gegangen'?'bin':'habe';
   if(action==='zeit verbracht')action='Zeit verbracht';
   const label='die gemeinsame Zeit mit '+subject;
   return {type:'activity',positive,label,short:'Ich '+verb+' mit '+subject+' '+action+(positive?' und habe diese Zeit als '+evalMatch[1].toLowerCase()+' empfunden':'')+'.',long:[
    'Heute '+verb+' ich mit '+subject+' '+action+'.'+(positive?' Die gemeinsame Zeit habe ich als '+evalMatch[1].toLowerCase()+' empfunden und sie gehört für mich zu den positiven Momenten meines Tages.':''),
    'Ich '+verb+' heute mit '+subject+' '+action+(positive?' und '+(verb==='habe'?'':'habe ')+'die gemeinsame Zeit als '+evalMatch[1].toLowerCase()+' erlebt. Dieses Erlebnis möchte ich als positiven Teil meines heutigen Tages festhalten.':'.')
   ]};
  }
  m=s.match(/^(?:(?:ich\s+)?(?:mache mir|habe|hatte)\s+)?(?:(?:große|viele|starke)\s+)?(Sorgen|Angst|Ängste)\s+(?:bezüglich|bzgl\.?|wegen|um|vor|hinsichtlich)\s+(?:(?:der|die|dem|das|mein(?:e|em|er|en|es)?)\s+)?(?:(?:Zahlung|Auszahlung|Überweisung)\s+(?:(?:des|von|meines|vom|der|meiner)\s+)?)?(Übergangsgeld(?:es)?|Krankengeld(?:es)?|Arbeitslosengeld(?:es)?|Bürgergeld(?:es)?|Rente)$/i);
  if(m){
   let ben=benefits[m[2].toLowerCase().replace(/geldes$/,'geld')],fear=/angst|ängste/i.test(m[1]), label='die Auszahlung '+ben;
   return {type:'worry',label,short:(fear?'Ich habe Angst wegen der Auszahlung ':'Ich mache mir Sorgen wegen der Auszahlung ')+ben+'.',long:[
    'Mich beschäftigt die Frage nach der Auszahlung '+ben+'. '+(fear?'Ich habe Angst':'Ich mache mir Sorgen')+(fear?', weil ich nicht weiß, ob und wann ich das Geld erhalte.':' darüber, ob und wann ich das Geld erhalte.')+' Die damit verbundene Ungewissheit ist für mich belastend.',
    (fear?'Ich habe Angst':'Ich mache mir Sorgen')+' wegen der Auszahlung '+ben+'. Dabei beschäftigt mich besonders die Ungewissheit, ob und wann ich das Geld erhalte.'
   ]};
  }
  m=s.match(/^(?:(?:ich\s+)?(?:mache mir|habe|hatte)\s+)?(?:(große|viele|starke)\s+)?(Sorgen|Angst|Ängste)\s+(wegen|um|vor|bezüglich|hinsichtlich)\s+(.+)$/i);
  if(m){
   let fear=/angst|ängste/i.test(m[2]), topic=m[4], phrase=(m[1]?m[1].toLowerCase()+' ':'')+(fear?'Angst':'Sorgen')+' '+m[3].toLowerCase()+' '+topic;
   let short=(fear?'Ich habe ':'Ich mache mir ')+phrase+'.';
   return {type:'worry',label:phrase,short,long:[short+' Dieses Thema beschäftigt mich und gehört zu den Dingen, die mein heutiges Befinden belasten.',short+' Ich nehme diese '+(fear?'Angst':'Sorgen')+' heute als Teil meines Befindens wahr.']};
  }
  m=s.match(/^(?:(?:ich\s+)?habe\s+)?(?:heute\s+)?(schlecht|sehr schlecht|kaum|wenig|unruhig|gut|sehr gut)\s+geschlafen$/i);
  if(m){let q=m[1].toLowerCase(),pos=/gut/.test(q);return {type:pos?'positive':'burden',label:'mein Schlaf',positive:pos,short:'Ich habe '+q+' geschlafen.',long:['Was meinen Schlaf betrifft, habe ich '+q+' geschlafen. Das möchte ich bei meiner heutigen Einschätzung des Befindens berücksichtigen.','Ich habe '+q+' geschlafen. Mein Schlaf ist deshalb ein Teil meiner heutigen Befindlichkeitsnotiz.']};}
  m=s.match(/^(?:(?:ich\s+)?(?:habe|hatte)\s+)?(?:heute\s+)?((?:(?:starke|leichte|heftige|chronische)\s+)?(?:Rückenschmerzen|Kopfschmerzen|Bauchschmerzen|Nackenschmerzen|Schmerzen))$/i);
  if(m){return {type:'burden',label:m[1],short:'Ich hatte '+m[1]+'.',long:['Körperlich hatte ich heute '+m[1]+'. Diese Beschwerden gehören zu den Aspekten, die ich in meiner heutigen Befindlichkeitsnotiz festhalten möchte.','Ich hatte heute '+m[1]+'. Neben meinem seelischen Befinden ist auch dieser körperliche Aspekt für mich von Bedeutung.']};}
  m=core.match(/^(?:(?:ich\s+)?habe\s+)?(?:heute\s+)?(gekocht|gebacken|gemalt|gebastelt|gelesen|aufgeräumt|geputzt|gearbeitet|telefoniert|gelacht)$/i);
  if(m){let a=m[1].toLowerCase();return {type:'activity',positive,label:'diese Tätigkeit',short:'Ich habe heute '+a+(positive?' und fand das '+evalMatch[1].toLowerCase():'')+'.',long:['Heute habe ich '+a+'.'+(positive?' Dabei habe ich diese Tätigkeit als '+evalMatch[1].toLowerCase()+' empfunden und möchte sie als positives Erlebnis des Tages festhalten.':''),'Ich habe heute '+a+(positive?' und habe diesen Moment als '+evalMatch[1].toLowerCase()+' erlebt.':' .').replace(' .','.') ]};}
  return null;
 }
 return function generateNarrative(raw, selected=[], style=0, variant=0, budget=500, profile=[]){
  let limit=Math.min(500,Math.max(1,budget)), units=sentences(raw), facts=units.map(parse);
  if(!units.length||facts.some(x=>!x))return base(raw,selected,style,variant,budget,profile);
  let distinct=facts.filter((x,i,a)=>a.findIndex(y=>y.short===x.short)===i);
  let extra=selected.filter(m=>moods.includes(m)&&!String(raw).toLowerCase().includes(m.toLowerCase())).map(x=>x.toLowerCase());
  let suffix=extra.length?' Ich fühlte mich '+(extra.length>1?extra.slice(0,-1).join(', ')+' und '+extra.at(-1):extra[0])+'.':'';
  const compact=distinct.map(x=>x.short).join(' ')+suffix;
  if(compact.length>limit)return base(raw,selected,style,variant,budget,profile);
  if(style===3||limit<300)return {text:compact,omitted:0,total:distinct.length,fallback:0};
  const positive=distinct.find(x=>x.positive), worry=distinct.find(x=>x.type==='worry'), mixed=!!(positive&&worry);
  function bridge(s,i){if(i===0)return s; if(/^Mich beschäftigt/.test(s))return s.replace(/^Mich beschäftigt/,'Gleichzeitig beschäftigt mich');if(/^Ich mache mir/.test(s))return s.replace(/^Ich mache mir/,'Gleichzeitig mache ich mir');if(/^Ich habe Angst/.test(s))return s.replace(/^Ich habe Angst/,'Gleichzeitig habe ich Angst');return s;}
  let summaries=mixed?[
   'In meinem heutigen Befinden stehen '+positive.label+' als positives Erlebnis und meine Sorgen nebeneinander.',
   'Für mich war der Tag somit nicht ausschließlich von Sorgen geprägt. Ich habe auch einen schönen Moment erlebt.',
   'Mein heutiges Befinden umfasst damit die schönen Momente des Tages ebenso wie die Dinge, die mich beschäftigen.'
  ]:[''];
  // Each fact is preserved; only whole sentences are added. Choose a fuller
  // version below 500 characters, with variation and no invented symptoms.
  let candidates=[compact];
  for(let offset=0;offset<4;offset++){
   let parts=distinct.map((x,i)=>bridge(x.long[(variant+offset+i)%x.long.length],i));
   let body=parts.join(' ');
   if(body.length+suffix.length<=limit)candidates.push(body+suffix);
   for(let j=0;j<summaries.length;j++){
    let tail=summaries[(j+variant)%summaries.length],full=body+(tail?' '+tail:'')+suffix;
    if(full.length<=limit)candidates.push(full);
   }
  }
  let ranked=[...new Set(candidates)].sort((a,b)=>Math.abs(470-a.length)-Math.abs(470-b.length));
  let full=ranked.filter(x=>x.length>=400);
  let best=full.length?full[variant%full.length]:ranked[0];
  return {text:best,omitted:0,total:distinct.length,fallback:0};
 };
})(generate,clean,moods);
