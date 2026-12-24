const assert=require('node:assert/strict');
const {search}=require('../word-search.js');
const grid=['КОХ','АТР','МНЕ'].map(s=>[...s]);
const words=['КОТ','КОКО','ХРЕ','кот','К-О-Т'];
assert.deepEqual(search(grid,words).hits.find(x=>x.word==='КОТ').cells,[[0,0],[0,1],[1,1]]);
assert(!search(grid,words).hits.some(x=>x.word==='КОКО'));
assert(!search(grid,words,{turns:false}).hits.some(x=>x.word==='КОТ'));
const large=['КОТ','ДОМ','РЕКА','ЛИСА','МОРЕ','СОН','ДУБ'];
for(let i=0;i<200000;i++){let n=i,s='';for(let j=0;j<6;j++){s+=String.fromCharCode(1040+n%32);n=Math.floor(n/32)}large.push(s)}
const result=search(['КОТДОМ','АРЕКАС','ЛИСАТЬ','МОРЕНО','СОНДУБ'].map(s=>[...s]),large,{turns:false});
assert(large.slice(0,7).every(w=>result.hits.some(x=>x.word===w)));
assert(search(grid,words,{visitLimit:1}).limited);
console.log('Tests passed: turn, straight, reuse prevention, 200k+ dictionary, bounded search.');
