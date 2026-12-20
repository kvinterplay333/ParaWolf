const $=s=>document.querySelector(s);let mode='mark',lastFound=[],photoUrl='';
document.querySelectorAll('.tab').forEach(b=>b.addEventListener('click',()=>{document.querySelectorAll('.tab').forEach(x=>x.classList.toggle('active',x===b));mode=b.dataset.mode;render(lastFound)}));
$('#photo').addEventListener('change',e=>{const file=e.target.files[0];if(!file)return;if(photoUrl)URL.revokeObjectURL(photoUrl);photoUrl=URL.createObjectURL(file);$('#preview').src=photoUrl;$('#preview').hidden=false;$('#recognize').disabled=false;$('#ocrStatus').textContent='Фото загружено. Нажми «Распознать буквы на фото».'});
const nativeOverlay=()=>{
  const cap=window.Capacitor;
  if(!cap || cap.getPlatform?.()!=='android' || !cap.isNativePlatform?.()) return null;
  return cap.Plugins?.ParaWolfOverlay || null;
};
function nativeUnavailable(){
  return 'Системный запрос Android недоступен в версии сайта/PWA. Нужен установленный APK ParaWolf с нативным Android-плагином.';
}
window.addEventListener('DOMContentLoaded',()=>{
  if(!nativeOverlay()){
    const status=$('#shareStatus');
    if(status) status.textContent=nativeUnavailable();
  }
});
$('#overlayEnable')?.addEventListener('click',async()=>{try{const p=nativeOverlay();if(!p)throw new Error(nativeUnavailable());await p.enableOverlay();$('#shareStatus').textContent='Окно включено. Теперь нажми «Начать» для системного запроса демонстрации экрана.';}catch(e){$('#shareStatus').textContent=e.message||'Не удалось включить окно.'}});
$('#screenStart')?.addEventListener('click',async()=>{try{const p=nativeOverlay();if(!p)throw new Error(nativeUnavailable());$('#shareStatus').textContent='Ожидаю подтверждение Android…';await p.startScreenCapture();$('#shareStatus').textContent='Демонстрация экрана запущена. Android показывает системный индикатор захвата.';}catch(e){$('#shareStatus').textContent=e.message||'Демонстрация не запущена.'}});
$('#screenStop')?.addEventListener('click',async()=>{try{await nativeOverlay()?.stopScreenCapture();$('#shareStatus').textContent='Демонстрация остановлена.';}catch(e){$('#shareStatus').textContent=e.message||'Не удалось остановить.'}});
function normalize(s){return s.toLocaleUpperCase('ru-RU').replace(/Ё/g,'Е').replace(/[^А-ЯA-Z0-9]/g,'')}
function parseGrid(s){return s.trim().split(/
+/).map(line=>Array.from(normalize(line))).filter(r=>r.length)}
$('#recognize').onclick=async()=>{const file=$('#photo').files[0];if(!file)return;const btn=$('#recognize');btn.disabled=true;$('#ocrStatus').textContent='Загружаю распознавание…';try{if(!window.Tesseract)throw new Error('Не удалось загрузить OCR. Проверь интернет и обнови страницу.');const result=await Tesseract.recognize(file,'rus+eng',{logger:m=>{if(m.status==='recognizing text')$('#ocrStatus').textContent='Распознаю текст: '+Math.round((m.progress||0)*100)+'%'}});const lines=(result.data.lines||[]).map(line=>normalize(line.text)).filter(line=>line.length>=2);if(!lines.length)throw new Error('Не удалось распознать строки. Попробуй сделать фото ровнее и ближе.');$('#grid').value=lines.join('
');$('#ocrStatus').textContent='Готово! Проверь каждую строку — распознавание может путать похожие буквы.';}catch(err){$('#ocrStatus').textContent=err.message||'Ошибка распознавания.';}finally{btn.disabled=false}};
$('#sample').onclick=()=>{$('#grid').value='КОТДОМ
АРЕКАС
ЛИСАТЬ
МОРЕНО
СОНДУБ';$('#words').value='КОТ, ДОМ, РЕКА, ЛИСА, МОРЕ, СОН, ДУБ';$('#status').textContent='Пример загружен. Нажми «Найти слова».'};
function solve(){const grid=parseGrid($('#grid').value),words=$('#words').value.split(/[\s,;]+/).map(normalize).filter(Boolean);if(!grid.length||!words.length){$('#status').textContent='Добавь буквы сетки и список слов.';return}const h=grid.length,w=Math.max(...grid.map(r=>r.length));if(grid.some(r=>r.length!==w)){$('#status').textContent='В строках разное число букв. Исправь сетку: в каждой строке должно быть одинаковое количество.';return}const dirs=[[-1,-1],[-1,0],[-1,1],[0,-1],[0,1],[1,-1],[1,0],[1,1]],found=[];for(const word of [...new Set(words)]){let match=null;outer:for(let y=0;y<h;y++)for(let x=0;x<w;x++)for(const [dy,dx] of dirs){const cells=[];for(let i=0;i<word.length;i++){const yy=y+dy*i,xx=x+dx*i;if(yy<0||yy>=h||xx<0||xx>=w||grid[yy][xx]!==word[i])break;cells.push([yy,xx]);if(i===word.length-1){match={word,cells};break outer}}}found.push(match||{word,cells:null})}lastFound=found;render(found,grid);const overlay=nativeOverlay();if(overlay){overlay.showWords({words:found.filter(x=>x.cells).map(x=>x.word)}).catch(()=>{});}$('#status').textContent='Поиск завершён. Найдено '+found.filter(x=>x.cells).length+' из '+found.length+' слов.'}
function render(found,grid){if(!grid)grid=parseGrid($('#grid').value);const hits=new Set();found.filter(x=>x.cells).forEach(x=>x.cells.forEach(([y,x])=>hits.add(y+','+x)));const board=$('#board');board.innerHTML='';if(!grid.length)return;const w=grid[0].length,el=document.createElement('div');el.className='board';el.style.gridTemplateColumns='repeat('+w+',minmax(0,1fr))';grid.forEach((row,y)=>row.forEach((ch,x)=>{const c=document.createElement('div');c.className='cell'+(mode==='mark'&&hits.has(y+','+x)?' hit':'');c.textContent=ch;el.append(c)}));board.append(el);const yes=found.filter(x=>x.cells),no=found.filter(x=>!x.cells);$('#count').textContent=yes.length+' из '+found.length+' найдено';const list=$('#found');list.innerHTML='';yes.forEach(x=>{const s=document.createElement('span');s.className='word';s.textContent='✓ '+x.word;list.append(s)});no.forEach(x=>{const s=document.createElement('span');s.className='word missing';s.textContent='Не найдено: '+x.word;list.append(s)});$('#copy').hidden=!yes.length}
$('#solve').onclick=solve;$('#copy').onclick=()=>{const text=lastFound.filter(x=>x.cells).map(x=>x.word).join('
');navigator.clipboard?.writeText(text).then(()=>$('#status').textContent='Список скопирован.').catch(()=>$('#status').textContent=text)};
