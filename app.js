(() => {
  const $ = id => document.getElementById(id);
  const KEY_DATA = 'ledger.accounts.v1', KEY_PREF = 'ledger.preferences.v1';
  let accounts = read(KEY_DATA, []), prefs = read(KEY_PREF, {}), filter = 'all', client = null, session = null;
  const config = window.LEDGER_CONFIG || {};
  const configured = window.supabase && config.supabaseUrl && config.supabaseAnonKey && !config.supabaseAnonKey.startsWith('YOUR_');
  if (configured) client = window.supabase.createClient(config.supabaseUrl, config.supabaseAnonKey);
  function read(k, fallback){try{return JSON.parse(localStorage.getItem(k)) ?? fallback}catch{return fallback}}
  function save(){localStorage.setItem(KEY_DATA,JSON.stringify(accounts));localStorage.setItem(KEY_PREF,JSON.stringify(prefs))}
  function toast(msg){const el=$('toast');el.textContent=msg;el.classList.add('show');setTimeout(()=>el.classList.remove('show'),2800)}
  function money(v,c){return new Intl.NumberFormat('ar',{minimumFractionDigits:2,maximumFractionDigits:2}).format(Math.abs(v))+' '+(c||'YER')}
  function key(a){return a.account_number || a.customer_name.trim().toLowerCase()}
  function render(){
    const q=$('search').value.trim().toLowerCase();
    const shown=accounts.filter(a=>!prefs[key(a)]?.is_blocked)
      .filter(a=>filter==='all'||(filter==='credit'&&a.balance>0)||(filter==='debit'&&a.balance<0)||(filter==='favorites'&&prefs[key(a)]?.is_favorite))
      .filter(a=>(a.customer_name+' '+(a.account_number||'')).toLowerCase().includes(q));
    $('accountList').innerHTML=shown.map(a=>{const k=key(a),p=prefs[k]||{};return `
      <article class="account-card"><div class="account-head"><div><div class="account-name">${esc(a.customer_name)}</div><div class="account-number">${esc(a.account_number||'بدون رقم حساب')}</div></div><span class="muted">${a.balance>0?'دائن':a.balance<0?'مدين':'متوازن'}</span></div>
      <div class="balance ${a.balance>0?'credit':a.balance<0?'debit':''}">${a.balance<0?'−':''}${money(a.balance,a.currency)}</div>
      <div class="card-actions"><button class="icon-button ${p.is_favorite?'on':''}" data-action="favorite" data-key="${escAttr(k)}">${p.is_favorite?'★ مفضلة':'☆ أضف للمفضلة'}</button><button class="icon-button" data-action="block" data-key="${escAttr(k)}">إخفاء الحساب</button></div></article>`}).join('');
    $('emptyState').classList.toggle('hidden',shown.length>0);
    $('visibleCount').textContent=shown.length+' حساب';
    $('totalCount').textContent=accounts.length.toLocaleString('ar');
    $('creditTotal').textContent=money(accounts.filter(a=>a.balance>0).reduce((s,a)=>s+a.balance,0),'');
    $('debitTotal').textContent=money(accounts.filter(a=>a.balance<0).reduce((s,a)=>s+Math.abs(a.balance),0),'');
    $('favoriteCount').textContent=accounts.filter(a=>prefs[key(a)]?.is_favorite).length.toLocaleString('ar');
  }
  function esc(s){return String(s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]))}
  function escAttr(s){return esc(s)}
  function parseCSV(text){
    const first=text.split(/\r?\n/,1)[0]||'', delim=(first.match(/;/g)||[]).length>(first.match(/,/g)||[]).length?';':',';
    const rows=[];let row=[],cell='',quoted=false;
    for(let i=0;i<text.length;i++){const c=text[i];if(c==='"'&&quoted&&text[i+1]==='"'){cell+='"';i++}else if(c==='"'){quoted=!quoted}else if(c===delim&&!quoted){row.push(cell.trim());cell=''}else if((c==='\n'||c==='\r')&&!quoted){if(c==='\r'&&text[i+1]==='\n')i++;row.push(cell.trim());if(row.some(x=>x!==''))rows.push(row);row=[];cell=''}else cell+=c}
    row.push(cell.trim());if(row.some(x=>x!==''))rows.push(row);return rows;
  }
  function normalizeNum(v){let s=String(v??'').trim().replace(/[\s٬]/g,'').replace(/[٫]/g,'.').replace(/[،]/g,'');if(!s)return null;
    if(s.includes(',')&&!s.includes('.'))s=s.replace(',','.');s=s.replace(/[^0-9.()\-]/g,'');if(/^\(.*\)$/.test(s))s='-'+s.slice(1,-1);const n=Number(s);return Number.isFinite(n)?n:null}
  function importCSV(raw){
    const rows=parseCSV(raw.replace(/^\uFEFF/,''));if(rows.length<2)throw Error('الملف فارغ أو لا يحتوي صفوف بيانات');
    const headers=rows[0].map(x=>x.toLowerCase().trim());
    const find=names=>headers.findIndex(h=>names.includes(h));
    const ni=find(['customer_name','name','اسم العميل','اسم','العميل']), ai=find(['account_number','account','رقم الحساب','رقم_الحساب']), bi=find(['balance','amount','الرصيد','المبلغ']), ci=find(['currency','العملة']);
    if(ni<0||bi<0)throw Error('تعذر تحديد أعمدة الاسم والرصيد. راجع README لمعرفة أسماء الأعمدة.');
    const map=new Map();let skipped=0;
    rows.slice(1).forEach(r=>{const name=(r[ni]||'').trim(),balance=normalizeNum(r[bi]);if(!name||balance===null){skipped++;return}
      const account_number=ai>=0?(r[ai]||'').trim():'';const a={account_number,customer_name:name,balance,currency:ci>=0&&r[ci]?r[ci].trim().toUpperCase():'YER'};
      map.set(account_number||name.toLowerCase(),a)});
    if(!map.size)throw Error('لم يتم العثور على سجلات صالحة. لم يتم تغيير البيانات الحالية.');
    accounts=[...map.values()];save();render();toast('تم استيراد '+accounts.length+' حساب. تم تجاوز '+skipped+' سجل غير صالح.');
  }
  document.querySelectorAll('.tab').forEach(b=>b.addEventListener('click',()=>{document.querySelectorAll('.tab').forEach(x=>x.classList.remove('active'));b.classList.add('active');filter=b.dataset.filter;render()}));
  $('search').addEventListener('input',render);
  $('shuffle').addEventListener('click',()=>{for(let i=accounts.length-1;i>0;i--){const j=Math.floor(Math.random()*(i+1));[accounts[i],accounts[j]]=[accounts[j],accounts[i]]}render()});
  $('csvFile').addEventListener('change',async e=>{const f=e.target.files[0];if(!f)return;try{importCSV(await f.text())}catch(err){toast(err.message||'تعذر قراءة الملف')}e.target.value=''});
  $('accountList').addEventListener('click',e=>{const b=e.target.closest('button[data-action]');if(!b)return;const k=b.dataset.key;prefs[k]=prefs[k]||{};if(b.dataset.action==='favorite')prefs[k].is_favorite=!prefs[k].is_favorite;else prefs[k].is_blocked=!prefs[k].is_blocked;save();render()});
  $('authToggle').addEventListener('click',()=>$('authPanel').classList.toggle('hidden'));
  async function auth(mode){if(!client){toast('أضف Publishable/anon key في config.js أولاً');return}const email=$('email').value.trim(),password=$('password').value;if(!email||!password){toast('أدخل البريد الإلكتروني وكلمة المرور');return}
    const res=mode==='signup'?await client.auth.signUp({email,password}):await client.auth.signInWithPassword({email,password});
    if(res.error){$('authMessage').textContent=res.error.message;return}session=res.data.session;$('authMessage').textContent=mode==='signup'?'تم إنشاء الحساب. تحقق من بريدك إذا طُلب ذلك.':'تم تسجيل الدخول.';updateCloud();if(session)toast('تم تسجيل الدخول بنجاح')}
  $('signIn').addEventListener('click',()=>auth('signin'));$('signUp').addEventListener('click',()=>auth('signup'));
  function updateCloud(){$('cloudStatus').textContent=session?'متصل بالسحابة':configured?'غير مسجل الدخول':'وضع محلي';$('authToggle').textContent=session?'الحساب متصل':'تسجيل الدخول'}
  async function sync(){
    if(!client){toast('أكمل إعداد المفتاح العام في config.js');return}
    const {data:{session:s}}=await client.auth.getSession();session=s;if(!session){toast('سجّل الدخول أولاً');$('authPanel').classList.remove('hidden');updateCloud();return}
    const today=new Date().toISOString().slice(0,10),uid=session.user.id;
    const payload=accounts.map(a=>({user_id:uid,account_number:a.account_number||null,customer_name:a.customer_name,balance:a.balance,currency:a.currency,imported_on:today}));
    const {error:delError}=await client.from('accounts').delete().eq('imported_on',today);
    if(delError){toast('تعذرت تهيئة المزامنة: '+delError.message);return}
    if(payload.length){const {error}=await client.from('accounts').insert(payload);if(error){toast('فشلت المزامنة: '+error.message);return}}
    const prefRows=Object.entries(prefs).filter(([,p])=>p.is_favorite||p.is_blocked).map(([account_key,p])=>({user_id:uid,account_key,is_favorite:!!p.is_favorite,is_blocked:!!p.is_blocked}));
    if(prefRows.length){const {error}=await client.from('account_preferences').upsert(prefRows,{onConflict:'user_id,account_key'});if(error){toast('تمت مزامنة الأرصدة دون التفضيلات: '+error.message);return}}
    toast('اكتملت مزامنة '+payload.length+' حساب');updateCloud();
  }
  $('sync').addEventListener('click',sync);
  if(client){client.auth.getSession().then(({data})=>{session=data.session;updateCloud()});client.auth.onAuthStateChange((_event,s)=>{session=s;updateCloud()})}else updateCloud();
  render();
})();