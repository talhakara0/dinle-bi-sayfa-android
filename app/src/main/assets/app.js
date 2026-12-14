"use strict"
const $=s=>document.querySelector(s), N=window.Native
let db,books=[],page='home',previous='home',book,lines=[],live={},filter='Tümü',query='',modal='',draft,recording=false,toastTimer
const esc=t=>String(t??'').replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;').replaceAll('"','&quot;').replaceAll("'","&#39;")
const ico=n=>'<i aria-hidden="true" data-lucide="'+n+'"></i>'
const btn=(key,body,cls='',label='')=>'<button type="button" data-a="'+esc(key)+'" class="'+cls+'" '+(label?'aria-label="'+esc(label)+'"':'')+'>'+body+'</button>'
const icon=(key,n,label,cls='')=>btn(key,ico(n),cls,label)
const opt=(key,t,r='')=>btn(key,'<span>'+esc(t)+'</span><small>'+esc(r)+'</small>','option')
const fmt=x=>{let n=Math.max(0,Math.floor(x/1000));return Math.floor(n/60)+':'+String(n%60).padStart(2,'0')}
const duration=x=>x<60000?fmt(x):Math.floor(x/3600000)?Math.floor(x/3600000)+' sa '+Math.floor(x/60000)%60+' dk':Math.floor(x/60000)+' dk'
function toast(text){$('#toast').textContent=text;clearTimeout(toastTimer);toastTimer=setTimeout(()=>$('#toast').textContent='',3300)}
function busy(t){$('#busy').textContent=t}
function paint(){lucide.createIcons()}
function refresh(){
 db=JSON.parse(N.library());books=db.books.sort((a,b)=>(b.at||b.added)-(a.at||a.added))
 document.documentElement.classList.toggle('dark',db.dark)
 if(book)book=find(book.id)
}
function prefs(){N.settings(db.dark,db.goal,db.speed);document.documentElement.classList.toggle('dark',db.dark)}
const find=id=>books.find(b=>b.id===id)
const percent=b=>b.done?100:Math.min(99,Math.floor(100*(b.i+Math.min(.99,b.ms/(b.duration/b.count)))/b.count))
const track=b=>'<span class="track"><b style="width:'+percent(b)+'%"></b></span>'
const chIdx=(b,i=b.i)=>Math.max(0,b.chapters.findLastIndex(c=>c.i<=i))
const chName=b=>b.chapters[chIdx(b)].title
function cover(b){
 if(['custom','page'].includes(b.cover)&&b[b.cover])return '<span class="cover"><img alt="'+esc(b.title)+'" src="/'+b.id+'/'+b.cover+'.jpg?v='+(b.revision||0)+'"></span>'
 return '<span class="cover type">'+ico('audio-lines')+'<b>'+esc(b.title)+'</b><span>'+esc(b.author)+'</span></span>'
}
function tile(b,rail=false){
 return btn('open:'+b.id,cover(b)+(rail?track(b):'<span class="row small">'+(b.done?'Bitti '+ico('check'):b.at?track(b)+'%'+percent(b):'Başlanmadı')+'</span>'),'tile',b.title)
}
function empty(t,d,add=false){return '<div class="empty">'+ico('book-open')+'<h2>'+esc(t)+'</h2><p>'+esc(d)+'</p>'+(add?btn('add',ico('plus')+'PDF ekle','primary'):'')+'</div>'}
function home(){
 const h=books.filter(b=>b.at&&!b.done).sort((a,b)=>b.at-a.at)
 const b=h[0]||books.find(b=>!b.done)||books[0]
 let s='<header><div class="brand row">'+ico('audio-lines')+'Dinle Bi’ Sayfa</div><div class="row">'+icon('theme',db.dark?'sun':'moon','Tema değiştir')+icon('add','plus','PDF ekle','round')+'</div></header>'
 if(!b)return s+empty('İlk kitabını ekle','PDF’ni seç. Kitabın ve sesin bu cihazda kalır.',true)
 s+='<div class="hero">'+btn('open:'+b.id,cover(b),'front',b.title)+'<h1>'+esc(b.title)+'</h1><p>'+esc(b.author)+'</p>'+btn('start:'+b.id,ico('play')+(b.done?'Baştan dinle':b.at?'Devam et':'Dinle'),'primary')+'<small>'+esc(chName(b))+' · '+(b.done?'Bitti':b.at?'%'+percent(b)+' tamamlandı':b.pages+' sayfa')+'</small></div>'
 const rest=h.length>1?h.slice(1):books.filter(x=>x!==b)
 return s+(rest.length?'<div class="row between"><h2>'+(h.length>1?'Son dinlediklerin':'Kitaplığından')+'</h2>'+btn('library','Tümü '+ico('chevron-right'),'small')+'</div><div class="rail">'+rest.map(x=>tile(x,true)).join('')+'</div>':'')
}
function result(){
 const list=books.filter(b=>({'Tümü':true,'Devam eden':b.at&&!b.done,'Favoriler':b.favorite,'Bitenler':b.done,'Okunacak':!b.at}[filter]||filter==='@'+b.collection)&&[b.title,b.author].join(' ').toLocaleLowerCase('tr').includes(query.toLocaleLowerCase('tr')))
 return list.length?'<div class="grid">'+list.map(b=>tile(b)).join('')+'</div>':empty('Kitap bulunamadı','Aramayı veya filtreyi değiştir.')
}
function library(){
 const filters=['Tümü','Devam eden','Favoriler','Bitenler','Okunacak',...new Set(books.filter(b=>b.collection).map(b=>'@'+b.collection))]
 return '<header><h1>Kitaplığım</h1>'+btn('add',ico('plus')+' PDF ekle')+'</header>'+(books.length?'<label class="search row">'+ico('search')+'<input id="query" placeholder="Kitap veya yazar ara" value="'+esc(query)+'"></label><div class="tabs">'+filters.map((f,i)=>btn('filter:'+encodeURIComponent(f),esc(f.replace(/^@/,'')),filter===f?'on':'')).join('')+'</div><div id="results">'+result()+'</div>':empty('Kitaplığın boş','Birden fazla PDF seçebilirsin.',true))
}
function mini(){
 const b=find(live.id)||books.filter(b=>b.at&&!b.done).sort((a,b)=>b.at-a.at)[0]
 if(!b||b.done||page==='player')return ''
 return '<div class="mini">'+cover(b)+btn('open:'+b.id,esc(b.title)+'<br><small>'+esc(chName(b))+' · %'+percent(b)+'</small>','flex')+icon('mini:'+b.id,live.running?'pause':'play','Dinle veya duraklat','round primary')+track(b)+'</div>'
}
function nav(){return '<nav>'+[['home','house','Ana sayfa'],['library','library-big','Kitaplık'],['notes','bookmark','Ayraçlar'],['stats','chart-no-axes-column','İstatistik']].map(([k,i,t])=>btn(k,ico(i)+t,page===k?'on':'')).join('')+'</nav>'}
function render(){
 $('main').innerHTML='<section class="'+page+'">'+({home,library,notes,stats,player}[page])()+'</section>'+(page==='player'?'':mini()+nav())
 paint()
 if(page==='player')sync()
}
function show(key,title,html){
 modal=key;$('#modal').innerHTML='<div class="sheet"><header><h2>'+esc(title)+'</h2>'+icon('close','x','Kapat','round')+'</header>'+html+'</div>';paint()
}
function closeSheet(){modal='';$('#modal').innerHTML=''}
function goBack(){if(recording){N.voice(book.id,0,0);return}if(modal)return closeSheet();if(page==='home')return N.exit();navigate(page==='player'?previous:'home')}
function navigate(p){closeSheet();refresh();page=p;render()}
function imported(id,n){
 busy('');query='';filter='Tümü';navigate('library')
 if(id&&n===1)edit(find(id))
}
function edit(b){
 draft={...b}
 show('edit','Kitap bilgileri','<div class="col"><div class="preview">'+cover(draft)+'</div><label>Kitap adı<input id="title" maxlength="160" value="'+esc(b.title)+'"></label><label>Yazar<input id="author" placeholder="İsteğe bağlı" maxlength="120" value="'+esc(b.author)+'"></label><label>Koleksiyon<input id="collection" maxlength="60" placeholder="İsteğe bağlı" value="'+esc(b.collection)+'"></label><label>Kapak · isteğe bağlı<select id="cover">'+[['type','Başlıktan oluştur'],['page','PDF’in ilk sayfası'],['custom','Seçtiğim görsel']].filter(([k])=>k==='type'||b[k]).map(([k,t])=>'<option value="'+k+'" '+(b.cover===k?'selected':'')+'>'+t+'</option>').join('')+'</select></label>'+btn('pick',ico('image')+'Galeriden kapak seç')+btn('save','Kaydet','primary')+'</div>')
}
function form(){for(const k of ['title','author','collection','cover'])draft[k]=$('#'+k).value.trim()}
function customReady(id){if(modal!=='edit'||draft.id!==id)return;form();edit({...draft,custom:true,cover:'custom',revision:Date.now()})}
function saveBook(b){N.save(b.id,JSON.stringify(b));refresh();closeSheet();render()}
function openBook(id,start=false){
 if(page!=='player')previous=page
 refresh();book=find(id);lines=JSON.parse(N.parts(id));page='player';closeSheet();render()
 if(start)N.play(id,-1,0)
}
document.addEventListener('input',e=>{
 if(e.target.id==='query'){query=e.target.value;$('#results').innerHTML=result();paint()}
 if(e.target.id==='searchText')textResults()
 if(['cover','title','author'].includes(e.target.id)){form();$('.preview').innerHTML=cover(draft);paint()}
})
document.addEventListener('click',e=>{
 if(e.target.id==='modal'&&!recording)return closeSheet()
 const target=e.target.closest('button[data-a]');if(!target)return
 const [k,v]=target.dataset.a.split(':')
 if(k==='close')return goBack()
 if(['home','library','notes','stats'].includes(k))return navigate(k)
 if(k==='theme'){db.dark=!db.dark;prefs();render();return}
 if(k==='add')return N.pick('')
 if(k==='pick')return N.pick(draft.id)
 if(k==='save'){form();if(!draft.title)return toast('Kitap adını yaz');saveBook(draft);return}
 if(k==='filter'){filter=decodeURIComponent(v);render();$('.tabs .on').scrollIntoView({block:'nearest',inline:'nearest'});return}
 if(k==='open'||k==='start')return openBook(v,k==='start')
 if(k==='mini')return live.running?N.control('pause',0):N.play(v,-1,0)
 action(k,v)
})
