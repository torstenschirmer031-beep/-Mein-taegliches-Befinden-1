"""Chromium smoke test using a mock Android bridge; does not test native Android APIs."""
from pathlib import Path
from shutil import which
from playwright.sync_api import sync_playwright
ASSETS=Path(__file__).resolve().parents[1]/'app/src/main/assets'
MOCK='''(()=>{let stored='',pin='',locked=false,bio=false,busy=false,sequence=0,timer;window.__calls=[];window.Native={aiReady:()=>true,aiBusy:()=>busy,aiGenerate:(prompt,seed,request)=>{
busy=true;window.nativeEvent('aiStage','Gemma formuliert');
timer=setTimeout(()=>{busy=false;sequence++;const text=prompt.includes('Rückenschmerzen')?
(sequence%2?'Ich hatte Rückenschmerzen und eine schöne Zeit mit meiner Familie.':'Ich genoss die Zeit mit meiner Familie, obwohl ich Rückenschmerzen hatte.'):
'Ich habe gut geschlafen.';window.nativeEvent('aiResult',JSON.stringify({request,text}));},window.__slow?5000:20);
},aiCancel:()=>{clearTimeout(timer);busy=false;setTimeout(()=>window.nativeEvent('aiCancelled','Vorgang abgebrochen.'),0);},status:()=>JSON.stringify({locked,hasPin:!!pin,biometric:bio,bioSupported:true,systemDark:false}),load:()=>stored,save:s=>{if(locked)return 'Gesperrt';stored=s;return ''},copy:s=>__calls.push(['copy',s]),share:s=>__calls.push(['share',s]),speech:()=>window.nativeEvent('speech','Ich habe gut geschlafen.'),exportText:(s,p)=>__calls.push(['export',s,p]),backup:s=>__calls.push(['backup',s]),restore:s=>__calls.push(['restore',s]),setPin:(old,p)=>{if(pin&&old!==pin)return 'PIN falsch';pin=p;return ''},setBiometric:v=>{bio=v;return ''},unlock:p=>{if(p!==pin)return 'PIN falsch';locked=false;return ''},biometric:()=>{locked=false;window.nativeEvent('unlock','')},lock:()=>{locked=true;window.nativeEvent('lock','')}}})()'''
with sync_playwright() as pw:
    browser=pw.chromium.launch(executable_path=which('chromium'),headless=True,args=['--no-sandbox'])
    page=browser.new_page(viewport={'width':393,'height':873},device_scale_factor=1)
    errors=[];page.on('pageerror',lambda e: errors.append(str(e)))
    page.on('dialog',lambda d:d.accept())
    import re
    html=(ASSETS/'index.html').read_text()
    html=re.sub(r'<meta http-equiv="Content-Security-Policy"[^>]*>','',html)
    html=html.replace('<link rel="stylesheet" href="style.css">','<style>'+(ASSETS/'style.css').read_text()+'</style>')
    html=html.replace('<script defer src="generator.js"></script><script defer src="ui.js"></script>','')
    html=html.replace('</body>','<script>'+MOCK+';</script><script>'+(ASSETS/'generator.js').read_text()+'</script><script>'+(ASSETS/'ui.js').read_text()+'</script></body>')
    page.set_content(html)
    assert page.locator('#app').is_visible()
    page.locator('#raw').fill('Schlecht geschlafen, Rückenschmerzen, aber schöne Zeit mit meiner Familie.')
    page.locator('#generate').click(); page.wait_for_function("document.querySelector('#result').value.length > 0"); note=page.locator('#result').input_value();assert 'Rückenschmerzen' in note and len(note)<=500
    page.locator('#rewrite').click()
    page.wait_for_function("(previous) => document.querySelector('#result').value !== previous", arg=note)
    page.evaluate('window.__slow=true'); page.locator('#rewrite').click()
    assert page.locator('#aiProgress').is_visible()
    page.locator('#aiCancel').click(); page.locator('#aiProgress').wait_for(state='hidden')
    assert page.locator('#result').input_value()!=note
    page.evaluate('window.__slow=false')
    page.locator('#positive').check();page.locator('summary').click();page.get_by_role('button',name='Zufrieden',exact=True).click();page.locator('#generate').click();page.locator('#save').click();assert 'gespeichert' in page.locator('#notice').inner_text()
    page.locator('#copy').click();page.locator('#share').click();assert page.evaluate('__calls.map(c=>c[0])')==['copy','share']
    page.locator('#newEntry').click();page.locator('#speech').click();assert 'gut geschlafen' in page.locator('#raw').input_value();page.locator('#generate').click();page.locator('#save').click()
    page.locator('[data-view=journal]').click();assert page.locator('.entry').count()==2
    page.locator('[data-filter=positive]').click();assert page.locator('.entry').count()==1
    page.locator('#search').fill('Rückenschmerzen');assert page.locator('.entry').count()==1
    page.locator('.entry').get_by_role('button',name='Bearbeiten').click();page.locator('#edit').click();page.locator('#result').fill('Ich hatte einen schönen Moment.');page.locator('#save').click()
    page.locator('[data-view=journal]').click();page.locator('#search').fill('');page.locator('#pdf').click();page.locator('#txt').click();assert page.evaluate('__calls.filter(c=>c[0]==="export").length')==2
    page.locator('[data-view=stats]').click();assert '2' in page.locator('#statSummary').inner_text();assert 'Zufrieden' in page.locator('#bars').inner_text()
    page.locator('[data-view=settings]').click();page.locator('#theme').select_option('dark');assert page.locator('html').get_attribute('data-theme')=='dark';page.locator('#font').select_option('1.12');page.locator('#profileItems').get_by_role('button',name='Depressionen').click();page.locator('#profileSave').click()
    page.locator('#newPin').fill('123456');page.locator('#repeatPin').fill('123456');page.locator('#pinSave').click();assert page.locator('#lockNow').is_visible();page.locator('#biometric').check();page.locator('#backupPw').fill('example-password');page.locator('#backup').click();assert page.evaluate('__calls.some(c=>c[0]==="backup")')
    page.locator('#lockNow').click();assert page.locator('#locked').is_visible() and not page.locator('#app').is_visible();page.locator('#unlockPin').fill('000000');page.locator('#unlockBtn').click();assert page.locator('#locked').is_visible();page.locator('#unlockPin').fill('123456');page.locator('#unlockBtn').click();assert page.locator('#app').is_visible();page.locator('[data-view=journal]').click();page.locator('[data-filter=all]').click();assert page.locator('.entry').count()==2
    page.locator('[data-view=settings]').click();page.locator('#theme').select_option('light');page.locator('#font').select_option('1');page.locator('[data-view=write]').click();page.locator('#raw').fill('Schlecht geschlafen, aber schöne Zeit mit meiner Familie.');page.locator('#generate').click();page.locator('#notice').evaluate('(e)=>e.hidden=true');page.evaluate('window.scrollTo(0,0)');page.wait_for_function("document.querySelector('#result').value.length > 0")
    assert not errors,errors
    print('UI-Smoke-Test bestanden: Notiz, Varianten, Bearbeitung, Speichern, Teilen/Kopieren, Suche, Positivfilter, Verlauf, Darstellung, Profil, PIN-Sperre und Exportaufrufe (Android-Bridge simuliert).')
    browser.close()
