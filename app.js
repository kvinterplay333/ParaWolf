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
let busy=false, polling=false, waiting=false, workerPromise=null, importedText='', importedSize=0, importing=false;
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
const options=()=>({turns:$('#searchMode').value!=='straight',language:$('#language').value,minLength:Number($('#minLength').value)||3,rows:Number($('#rows').value)||0,cols:Number($('#cols').value)||0});
async function streamDictionary(p,text,kind){
  if(!text.trim())throw new Error('Словарь пуст');
  if(new Blob([text]).size>32*1024*1024)throw new Error('Словарь больше 32 МБ');
  for(let offset=0;offset<text.length;){
    let end=Math.min(offset+32000,text.length);
    if(end<text.length&&/[\uD800-\uDBFF]/.test(text[end-1]))end--;
    await p.saveWordsChunk({kind,text:text.slice(offset,end),first:offset===0,last:end===text.length});
    offset=end;
    $('#dictionaryStatus').textContent='Сохранение словаря: '+Math.round(offset/text.length*100)+'%';
  }
}
function dictionaryLabel(message){$('#dictionaryStatus').textContent=message;$('#clearDictionary').hidden=!importedSize;}
$('#dictionary').onchange=async()=>{const file=$('#dictionary').files[0];if(!file)return;importing=true;$('#dictionary').disabled=true;
  try{
    if(file.size>32*1024*1024)throw new Error('Максимальный размер — 32 МБ');
    const text=await file.text();if(!text.trim())throw new Error('Файл пуст');
    const p=nativeOverlay();if(p)await streamDictionary(p,text,'custom');
    importedText=text;importedSize=file.size;$('#words').value='';
    dictionaryLabel('Импортирован '+file.name+' ('+Math.round(file.size/1024)+' КБ).');
  }catch(e){dictionaryLabel(e.message||'Не удалось импортировать TXT');}
  finally{importing=false;$('#dictionary').disabled=false;$('#dictionary').value='';}
};
$('#clearDictionary').onclick=async()=>{if(importing||waiting)return;try{await nativeOverlay()?.clearDictionary();importedText='';importedSize=0;dictionaryLabel('Используется встроенный словарь.');}catch(e){dictionaryLabel(e.message)}};
window.addEventListener('DOMContentLoaded',async()=>{try{const info=await nativeOverlay()?.dictionaryInfo();if(info?.size){importedSize=info.size;dictionaryLabel('TXT сохранён на устройстве ('+Math.round(info.size/1024)+' КБ).');}}catch(e){}});
$('#screenStart').onclick=async()=>{if(waiting||importing)return;waiting=true;$('#screenStart').disabled=true;try{
  const p=nativeOverlay();if(!p)throw new Error(nativeUnavailable());
  const config=options();
  if(!((config.rows===0&&config.cols===0)||(Number.isInteger(config.rows)&&Number.isInteger(config.cols)&&config.rows>=2&&config.rows<=25&&config.cols>=2&&config.cols<=25)))throw new Error('Укажи обе стороны сетки (2–25) или оставь пустыми.');
  let source='builtin';
  const pasted=$('#words').value;
  if(pasted.trim()){source='pasted';share('Сохраняю список в файл…');await streamDictionary(p,pasted,'pasted');}
  else if(importedSize)source='custom';
  share('Ожидаю подтверждение Android…');await p.startScreenCapture({...config,source});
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
const dictionaryCache=new Map();
async function loadDictionary(language){
  if(!dictionaryCache.has(language)){
    const pending=fetch('./wordlists/'+language+'.txt').then(response=>{if(!response.ok)throw new Error('Не удалось загрузить словарь.');return response.text()});
    dictionaryCache.set(language,pending);pending.catch(()=>dictionaryCache.delete(language));
  }
  return dictionaryCache.get(language);
}
function gridError(grid){if(!grid.length)return 'Добавь буквы сетки.';if(!grid[0].length||grid.some(row=>row.length!==grid[0].length))return 'В строках разное число букв.';if(grid.length>40||grid[0].length>40)return 'Слишком большая сетка.';return ''}
async function searchGrid(forceBuiltin=false){
  const grid=parseGrid($('#grid').value),error=gridError(grid);
  if(error){$('#status').textContent=error;return}
  if(busy||importing||waiting)return;
  busy=true;$('#solve').disabled=true;$('#autoSolve').disabled=true;
  $('#status').textContent='Проверяю словарь и поле…';
  try{
    const config=options();
    let dictionary=forceBuiltin?'':$('#words').value.trim();
    if(!dictionary&&!forceBuiltin&&importedSize){if(!importedText)throw new Error('Для поиска по фото выбери TXT заново; захват экрана использует уже сохранённый файл.');dictionary=importedText;}
    if(!dictionary)dictionary=await loadDictionary(config.language);
    // Yield to update the status before starting bounded synchronous search.
    await new Promise(resolve=>setTimeout(resolve,30));
    const result=WordSearch.search(grid,WordSearch.tokens(dictionary),config);
    lastFound=result.hits;render(lastFound,grid);
    const overlay=nativeOverlay();if(overlay&&lastFound.length)overlay.showWords({words:lastFound.slice(0,12).map(x=>x.word)}).catch(e=>share(e.message));
    $('#status').textContent='Найдено '+lastFound.length+' слов. Подходящих словарных кандидатов: '+result.dictionarySize.toLocaleString('ru-RU')+(result.limited?' (достигнут лимит поиска; показан частичный результат).':'.');
  }catch(e){$('#status').textContent=e.message||'Не удалось выполнить поиск.'}
  finally{busy=false;$('#solve').disabled=false;$('#autoSolve').disabled=false;}
}
function solve(){return searchGrid(false)}
function autoSolve(){return searchGrid(false)}
function render(found,grid){if(!grid)grid=parseGrid($('#grid').value);const hits=new Set();found.filter(x=>x.cells).forEach(x=>x.cells.forEach(([y,x])=>hits.add(y+','+x)));const board=$('#board');board.innerHTML='';if(!grid.length)return;const w=grid[0].length,el=document.createElement('div');el.className='board';el.style.gridTemplateColumns='repeat('+w+',minmax(0,1fr))';grid.forEach((row,y)=>row.forEach((ch,x)=>{const c=document.createElement('div');c.className='cell'+(mode==='mark'&&hits.has(y+','+x)?' hit':'');c.textContent=ch;el.append(c)}));board.append(el);const yes=found.filter(x=>x.cells),no=found.filter(x=>!x.cells);$('#count').textContent=yes.length+' из '+found.length+' найдено';const list=$('#found');list.innerHTML='';yes.slice(0,500).forEach(x=>{const s=document.createElement('span');s.className='word';s.textContent='✓ '+x.word;list.append(s)});no.forEach(x=>{const s=document.createElement('span');s.className='word missing';s.textContent='Не найдено: '+x.word;list.append(s)});$('#copy').hidden=!yes.length}
$('#solve').onclick=solve;$('#autoSolve').onclick=autoSolve;$('#copy').onclick=()=>{const text=lastFound.filter(x=>x.cells).map(x=>x.word).join('\n');navigator.clipboard?.writeText(text).then(()=>$('#status').textContent='Список скопирован.').catch(()=>$('#status').textContent=text)};
