const $=s=>document.querySelector(s);let mode='mark',lastFound=[],photoUrl='';
document.querySelectorAll('.tab').forEach(b=>b.addEventListener('click',()=>{document.querySelectorAll('.tab').forEach(x=>x.classList.toggle('active',x===b));mode=b.dataset.mode;render(lastFound)}));
$('#photo').addEventListener('change',e=>{const file=e.target.files[0];if(!file)return;if(photoUrl)URL.revokeObjectURL(photoUrl);photoUrl=URL.createObjectURL(file);$('#preview').src=photoUrl;$('#preview').hidden=false;$('#recognize').disabled=false;$('#ocrStatus').textContent='Фото загружено. Нажми «Распознать буквы на фото».'});
const nativeOverlay=()=>{
  const cap=window.Capacitor;
  if(!cap || cap.getPlatform?.()!=='android' || !cap.isNativePlatform?.()) return null;
  return cap.isPluginAvailable?.('ParaWolfOverlay') ? cap.Plugins.ParaWolfOverlay : null;
};
function nativeUnavailable(){
  return 'Системный запрос Android недоступен в версии сайта/PWA. Нужен установленный APK ParaWolf с нативным Android-плагином.';
}
const share = message => { $('#shareStatus').textContent = message; };
let busy=false, polling=false, waiting=false, workerPromise=null;
async function syncCapture(){
  if(polling || busy || document.hidden) return;
  const p=nativeOverlay();
  if(!p) { share(nativeUnavailable()); return; }
  polling=true;
  try {
    const state=await p.captureStatus();
    $('#screenStart').disabled=state.active || waiting;
    $('#screenStop').disabled=!state.active && !waiting && !state.overlayAllowed;
    $('#returnGame').hidden=!state.active;
    if(!waiting) share(state.error || (state.active?'Захват включён. Открой игру, нажми лупу и выдели только поле с буквами.': 'Демонстрация не запущена.'));

  } catch(e) { share(e.message || 'Ошибка Android-плагина'); }
  finally { polling=false; }
}
$('#overlayEnable').onclick=async()=>{try{
  const p=nativeOverlay(); if(!p) throw new Error(nativeUnavailable());
  await p.enableOverlay(); share('Окно включено. Нажми «Начать».');
}catch(e){share(e.message||'Не удалось включить окно.');}};
$('#screenStart').onclick=async()=>{if(waiting)return;waiting=true;$('#screenStart').disabled=true;try{
  const p=nativeOverlay(); if(!p)throw new Error(nativeUnavailable());
  const words=[...new Set($('#words').value.split(/[\s,;]+/).map(normalize).filter(Boolean))];
  const autoWords=words.length===0;
  share(autoWords?'Автопоиск включён: проверяю сетку по словарям…':'Ожидаю подтверждение Android…');
  await p.startScreenCapture({words,autoWords});
  share('Запуск захвата…');
}catch(e){share(e.message||'Демонстрация не запущена.');}finally{waiting=false;$('#screenStart').disabled=false;setTimeout(syncCapture,1200);}};
$('#screenStop').onclick=async()=>{try{
  const p=nativeOverlay(); if(!p)throw new Error(nativeUnavailable());
  await p.stopScreenCapture(); share('Демонстрация остановлена.');
}catch(e){share(e.message||'Не удалось остановить.');}};
$('#returnGame').onclick=async()=>{try{await nativeOverlay()?.returnToGame();}catch(e){share(e.message);}};
document.addEventListener('visibilitychange',syncCapture);
window.addEventListener('focus',syncCapture);
window.addEventListener('DOMContentLoaded',()=>{syncCapture();setInterval(syncCapture,1500);});
function normalize(s){return s.toLocaleUpperCase('ru-RU').replace(/Ё/g,'Е').replace(/[^А-ЯA-Z0-9]/g,'')}
function parseGrid(s){return s.trim().split(/\n+/).map(line=>Array.from(normalize(line))).filter(r=>r.length)}
// A screen can also contain headings and the word list; prefer a contiguous rectangular block.
function screenGrid(lines){
  let best=[], run=[];
  for(const line of lines){
    if(line.length<3 || line.length>40){run=[];continue;}
    if(run.length && line.length!==run[0].length)run=[];
    run.push(line);
    if(run.length>=3 && run.length*line.length>best.length*(best[0]?.length||0))best=[...run];
  }
  return best;
}
async function recognizeImage(image,fromScreen=false){
  if(busy)return; busy=true;
  const btn=$('#recognize');btn.disabled=true;
  $('#ocrStatus').textContent='Загружаю распознавание…';
  try{
    if(!window.Tesseract)throw new Error('Не удалось загрузить OCR. Проверь интернет.');
    if(!workerPromise){
      const options={logger:m=>{if(m.status==='recognizing text')$('#ocrStatus').textContent='Распознаю текст: '+Math.round((m.progress||0)*100)+'%'}};
      if(nativeOverlay()){
        options.workerPath=new URL('./ocr/worker.min.js',location.href).href;
        options.corePath=new URL('./ocr/core',location.href).href;
      }
      workerPromise=Tesseract.createWorker('rus+eng',1,options);
      workerPromise.catch(()=>{workerPromise=null;});
    }
    const worker=await workerPromise;
    const result=await worker.recognize(image);
    const lines=(result.data.lines?.length?result.data.lines.map(l=>l.text):result.data.text.split(/\r?\n/)).map(normalize).filter(l=>l.length>=2);
    if(!lines.length)throw new Error('Не удалось распознать строки. Попробуй более чёткий снимок.');
    const grid=fromScreen?screenGrid(lines):lines;
    $('#grid').value=(grid.length?grid:lines).join('\n');
    if(fromScreen && grid.length && $('#words').value.trim()){
      $('#ocrStatus').textContent='Сетка распознана. Проверь буквы и найденные слова.';
      solve();
    }else{
      $('#ocrStatus').textContent=fromScreen?'Проверь сетку и введи слова из задания; затем нажми «Найти слова».':'Готово! Проверь каждую строку — OCR может путать буквы.';
    }
  }catch(e){$('#ocrStatus').textContent=e.message||'Ошибка распознавания.';}
  finally{busy=false;btn.disabled=!$('#photo').files.length;}
}
$('#recognize').onclick=()=>{const file=$('#photo').files[0];if(file)recognizeImage(file);};
$('#sample').onclick=()=>{$('#grid').value='КОТДОМ\nАРЕКАС\nЛИСАТЬ\nМОРЕНО\nСОНДУБ';$('#words').value='КОТ, ДОМ, РЕКА, ЛИСА, МОРЕ, СОН, ДУБ';$('#status').textContent='Пример загружен. Нажми «Найти слова».'};
const dictionaryCache = new Map();
async function loadDictionary(language){
  if(!dictionaryCache.has(language)){
    const pending=fetch('./wordlists/'+language+'.txt').then(response=>{
      if(!response.ok)throw new Error('Не удалось загрузить словарь '+language.toUpperCase()+'.');
      return response.text();
    }).then(text=>new Set(text.split(/\r?\n/).map(normalize).filter(word=>word.length>=3)));
    dictionaryCache.set(language,pending);
    pending.catch(()=>{if(dictionaryCache.get(language)===pending)dictionaryCache.delete(language);});
  }
  return dictionaryCache.get(language);
}
function gridError(grid){
  if(!grid.length)return 'Добавь буквы сетки.';
  const width=grid[0].length;
  if(!width || grid.some(row=>row.length!==width))return 'В строках разное число букв. Исправь сетку: в каждой строке должно быть одинаковое количество.';
  return '';
}
function findDictionaryMatches(grid,wordSet){
  const h=grid.length,w=grid[0].length,maxLength=Math.max(h,w);
  const dirs=[[-1,-1],[-1,0],[-1,1],[0,-1],[0,1],[1,-1],[1,0],[1,1]];
  const matches=new Map();
  for(let y=0;y<h;y++)for(let x=0;x<w;x++)for(const [dy,dx] of dirs){
    let candidate='';
    const cells=[];
    for(let i=0;i<maxLength;i++){
      const yy=y+dy*i,xx=x+dx*i;
      if(yy<0||yy>=h||xx<0||xx>=w)break;
      candidate+=grid[yy][xx];
      cells.push([yy,xx]);
      if(candidate.length>=3&&wordSet.has(candidate)&&!matches.has(candidate)){
        matches.set(candidate,{word:candidate,cells:cells.slice()});
      }
    }
  }
  return [...matches.values()].sort((a,b)=>b.word.length-a.word.length||a.word.localeCompare(b.word));
}
function solve(){
  const grid=parseGrid($('#grid').value),words=$('#words').value.split(/[\s,;]+/).map(normalize).filter(Boolean);
  const error=gridError(grid);
  if(error){$('#status').textContent=error;return}
  if(!words.length){$('#status').textContent='Введи слова вручную или нажми «Автопоиск по словарю».';return}
  const h=grid.length,w=grid[0].length,dirs=[[-1,-1],[-1,0],[-1,1],[0,-1],[0,1],[1,-1],[1,0],[1,1]],found=[];
  for(const word of [...new Set(words)]){
    let match=null;
    outer:for(let y=0;y<h;y++)for(let x=0;x<w;x++)for(const [dy,dx] of dirs){
      const cells=[];
      for(let i=0;i<word.length;i++){
        const yy=y+dy*i,xx=x+dx*i;
        if(yy<0||yy>=h||xx<0||xx>=w||grid[yy][xx]!==word[i])break;
        cells.push([yy,xx]);
        if(i===word.length-1){match={word,cells};break outer}
      }
    }
    found.push(match||{word,cells:null});
  }
  lastFound=found;render(found,grid);
  const overlay=nativeOverlay();
  if(overlay)overlay.showWords({words:found.filter(x=>x.cells).map(x=>x.word)}).catch(e=>{share(e.message||'Не удалось вывести ответы поверх игры.');});
  $('#status').textContent='Поиск завершён. Найдено '+found.filter(x=>x.cells).length+' из '+found.length+' слов.';
}
async function autoSolve(){
  const grid=parseGrid($('#grid').value),error=gridError(grid);
  if(error){$('#status').textContent=error;return}
  const flat=grid.map(row=>row.join('')).join('');
  const languages=[];
  if(/[А-Я]/.test(flat))languages.push('ru');
  if(/[A-Z]/.test(flat))languages.push('en');
  if(!languages.length){$('#status').textContent='В сетке не найдены русские или английские буквы.';return}
  const button=$('#autoSolve');button.disabled=true;
  $('#status').textContent='Загружаю словари. При первом запуске нужен интернет…';
  try{
    const dictionaries=await Promise.all(languages.map(loadDictionary));
    const words=new Set();
    dictionaries.forEach(dictionary=>dictionary.forEach(word=>words.add(word)));
    const found=findDictionaryMatches(grid,words);
    lastFound=found;render(found,grid);
    const overlay=nativeOverlay();
    if(overlay)overlay.showWords({words:found.map(x=>x.word)}).catch(e=>{share(e.message||'Не удалось вывести ответы поверх игры.');});
    $('#status').textContent='Автопоиск завершён. Найдено '+found.length+' слов по словарю ('+words.size.toLocaleString('ru-RU')+' слов в загруженном словаре).';
  }catch(e){$('#status').textContent=e.message||'Не удалось выполнить автопоиск.'}
  finally{button.disabled=false}
}
function render(found,grid){if(!grid)grid=parseGrid($('#grid').value);const hits=new Set();found.filter(x=>x.cells).forEach(x=>x.cells.forEach(([y,x])=>hits.add(y+','+x)));const board=$('#board');board.innerHTML='';if(!grid.length)return;const w=grid[0].length,el=document.createElement('div');el.className='board';el.style.gridTemplateColumns='repeat('+w+',minmax(0,1fr))';grid.forEach((row,y)=>row.forEach((ch,x)=>{const c=document.createElement('div');c.className='cell'+(mode==='mark'&&hits.has(y+','+x)?' hit':'');c.textContent=ch;el.append(c)}));board.append(el);const yes=found.filter(x=>x.cells),no=found.filter(x=>!x.cells);$('#count').textContent=yes.length+' из '+found.length+' найдено';const list=$('#found');list.innerHTML='';yes.forEach(x=>{const s=document.createElement('span');s.className='word';s.textContent='✓ '+x.word;list.append(s)});no.forEach(x=>{const s=document.createElement('span');s.className='word missing';s.textContent='Не найдено: '+x.word;list.append(s)});$('#copy').hidden=!yes.length}
$('#solve').onclick=solve;$('#autoSolve').onclick=autoSolve;$('#copy').onclick=()=>{const text=lastFound.filter(x=>x.cells).map(x=>x.word).join('\n');navigator.clipboard?.writeText(text).then(()=>$('#status').textContent='Список скопирован.').catch(()=>$('#status').textContent=text)};
