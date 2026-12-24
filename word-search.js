/* Shared browser solver: compact trie, prefix pruning, bounded DFS. */
(function(root){
  const normalizeWord=s=>{const t=s.trim().replace(/^\uFEFF/,'').toUpperCase().replace(/Ё/g,'Е');return /^[А-ЯA-Z]{2,40}$/.test(t)?t:''};
  function* tokens(text){for(const m of text.matchAll(/[^\s,;]+/g))yield m[0]}
  function search(grid,words,{turns=true,minLength=3,visitLimit=3000000,timeLimit=5000}={}){
    const h=grid.length,w=grid[0].length,flat=grid.flat(),allowed=new Set(flat);
    const first=[0],next=[0],chars=[''],terminal=[false];let dictionarySize=0;
    function child(n,c){let i=first[n];while(i&&chars[i]!==c)i=next[i];return i}
    for(const raw of words){
      const word=normalizeWord(raw);
      if(word.length<minLength||word.length>flat.length||[...word].some(c=>!allowed.has(c)))continue;
      let n=0;
      for(const c of word){let i=child(n,c);if(!i){i=first.length;first.push(0);next.push(first[n]);chars.push(c);terminal.push(false);first[n]=i}n=i}
      if(!terminal[n]){terminal[n]=true;dictionarySize++}
    }
    const dirs=turns?[[-1,0],[1,0],[0,-1],[0,1]]:[[-1,-1],[-1,0],[-1,1],[0,-1],[0,1],[1,-1],[1,0],[1,1]];
    const neighbors=flat.map((_,p)=>dirs.map(([dy,dx])=>[Math.floor(p/w)+dy,p%w+dx]).filter(([y,x])=>y>=0&&y<h&&x>=0&&x<w).map(([y,x])=>y*w+x));
    const maxLength=Math.min(40,flat.length),path=new Int32Array(maxLength),used=new Uint8Array(flat.length),found=new Map(),deadline=Date.now()+timeLimit;
    let visits=0,limited=false;
    function stop(){if(visits>=visitLimit||found.size>=5000||((visits&1023)===0&&Date.now()>deadline))limited=true;return limited}
    function record(n,len){if(!terminal[n])return;const a=Array.from(path.slice(0,len)),word=a.map(i=>flat[i]).join('');if(!found.has(word))found.set(word,{word,cells:a.map(i=>[Math.floor(i/w),i%w])})}
    function walk(p,n,d){if(stop())return;visits++;path[d]=p;used[p]=1;record(n,d+1);if(d+1<maxLength&&first[n])for(const q of neighbors[p]){if(!used[q]){const k=child(n,flat[q]);if(k)walk(q,k,d+1)}if(limited)break}used[p]=0}
    outer:for(let p=0;p<flat.length;p++){
      if(stop())break;const node=child(0,flat[p]);if(!node)continue;
      if(turns)walk(p,node,0);
      else for(const [dy,dx] of dirs){let n=node;for(let i=0;i<maxLength;i++){const y=Math.floor(p/w)+dy*i,x=p%w+dx*i;if(y<0||y>=h||x<0||x>=w||stop())break;const q=y*w+x;if(i)n=child(n,flat[q]);if(!n)break;path[i]=q;visits++;record(n,i+1)}if(limited)break outer}
    }
    return {hits:[...found.values()].sort((a,b)=>b.word.length-a.word.length||a.word.localeCompare(b.word)),dictionarySize,limited,visits};
  }
  const api={search,normalizeWord,tokens};
  if(typeof module!=='undefined'&&module.exports)module.exports=api;else root.WordSearch=api;
})(typeof globalThis!=='undefined'?globalThis:this);
