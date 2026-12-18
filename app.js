(() => {
  const $ = id => document.getElementById(id);
  const KEY_DATA = 'ledger.accounts.v1', KEY_PREF = 'ledger.preferences.v1', KEY_SESSION = 'ledger.session.v1';
  localStorage.removeItem('ledger.access.v1');
  let accounts = read(KEY_DATA, []), prefs = read(KEY_PREF, {}), filter = 'all', sessionToken = localStorage.getItem(KEY_SESSION) || '', syncing = false;
  const config = window.LEDGER_CONFIG || {};
  async function requestNotificationPermissionOnLaunch(){
    try{
      const plugin=window.Capacitor?.Plugins?.LocalNotifications;
      if(!plugin || !window.Capacitor?.isNativePlatform?.()) return;
      let permission=await plugin.checkPermissions();
      if(permission.display!=='granted' && permission.display!=='denied'){
        permission=await plugin.requestPermissions();
      }else if(permission.display==='prompt' || permission.display==='prompt-with-rationale'){
        permission=await plugin.requestPermissions();
      }
      if(permission.display==='granted') console.info('تم تفعيل إذن الإشعارات');
      else console.info('إذن الإشعارات غير مفعل');
    }catch(error){console.warn('تعذر طلب إذن الإشعارات:',error)}
  }
  requestNotificationPermissionOnLaunch();
  const endpoint = config.syncUrl || (config.supabaseUrl ? config.supabaseUrl.replace(/\/$/, '') + '/functions/v1/ledger-sync' : '');
  function read(k, fallback){try{return JSON.parse(localStorage.getItem(k)) ?? fallback}catch{return fallback}}
  function save(){localStorage.setItem(KEY_DATA,JSON.stringify(accounts));localStorage.setItem(KEY_PREF,JSON.stringify(prefs))}
  function toast(msg){const el=$('toast');el.textContent=msg;el.classList.add('show');setTimeout(()=>el.classList.remove('show'),2800)}
  function money(v,c){const labels={YER:'ريال يمني',YRN:'ريال يمني جديد',SAR:'ريال سعودي',USD:'دولار'};return new Intl.NumberFormat('ar',{minimumFractionDigits:2,maximumFractionDigits:2}).format(Math.abs(v))+' '+(labels[c||'YER']||c||'YER')}
  function key(a){return a.account_number ? a.account_number+':'+(a.currency||'YER') : a.customer_name.trim().toLowerCase()+':'+(a.currency||'YER')}
  function render(){
    const q=$('search').value.trim().toLowerCase();
    const shown=accounts.filter(a=>!prefs[key(a)]?.is_blocked)
      .filter(a=>filter==='all'||(filter==='credit'&&a.balance>0)||(filter==='debit'&&a.balance<0)||(filter==='favorites'&&prefs[key(a)]?.is_favorite))
      .filter(a=>(a.customer_name+' '+(a.account_number||'')).toLowerCase().includes(q));
    $('accountList').innerHTML=shown.map(a=>{const k=key(a),p=prefs[k]||{};return `
      <article class="account-card"><div class="account-head"><div><div class="account-name">${esc(a.customer_name)}</div><div class="account-number">${esc(a.account_number||'بدون رقم حساب')}</div></div><span class="muted">${a.balance>0?'دائن':a.balance<0?'مدين':'متوازن'}</span></div>
      <div class="balance ${a.balance>0?'credit':a.balance<0?'debit':''}">${a.balance===null||a.balance===undefined?'الرصيد غير محدد':(a.balance<0?'−':'')+money(a.balance,a.currency)}</div>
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
  function setStatus(text){$('cloudStatus').textContent=text}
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
      map.set((account_number||name.toLowerCase())+':'+a.currency,a)});
    if(!map.size)throw Error('لم يتم العثور على سجلات صالحة. لم يتم تغيير البيانات الحالية.');
    const incoming=[...map.values()], merged=new Map(accounts.map(a=>[key(a),a]));let added=0,changed=0;
    incoming.forEach(a=>{const k=key(a),old=merged.get(k);if(!old)added++;else if(Number(old.balance)!==Number(a.balance)||old.customer_name!==a.customer_name)changed++;merged.set(k,a)});
    accounts=[...merged.values()];save();render();toast('تمت مزامنة '+incoming.length+' حساب • جديد: '+added+' • تغيّر: '+changed+' • محفوظ سابقاً: '+(accounts.length-incoming.length)+'. تم تجاوز '+skipped+' سجل غير صالح.');
    if(sessionToken) sync();
  }
  async function request(method, body){
    const headers={'x-ledger-session':sessionToken,'apikey':config.supabaseAnonKey,'Content-Type':'application/json'};
    const res=await fetch(endpoint,{method,headers,...(body?{body:JSON.stringify(body)}:{})});
    const data=await res.json().catch(()=>({}));
    if(!res.ok)throw Error(data.error||'تعذر الاتصال بالسحابة ('+res.status+')');
    return data;
  }
  async function authorize(code){
    const res=await fetch(endpoint,{method:'POST',headers:{'apikey':config.supabaseAnonKey,'Content-Type':'application/json'},body:JSON.stringify({action:'authorize',access_code:code})});
    const data=await res.json().catch(()=>({}));
    if(!res.ok)throw Error(data.error||'رمز الوصول غير صحيح');
    return data.session_token;
  }
  function preferenceRows(){return Object.entries(prefs).filter(([,p])=>p.is_favorite||p.is_blocked).map(([account_key,p])=>({account_key,is_favorite:!!p.is_favorite,is_blocked:!!p.is_blocked}))}
  function today(){const d=new Date();return [d.getFullYear(),String(d.getMonth()+1).padStart(2,'0'),String(d.getDate()).padStart(2,'0')].join('-')}
  async function sync(){
    if(!sessionToken||syncing)return;
    syncing=true;setStatus('جارٍ المزامنة…');
    try{
      const payload=accounts.map(a=>({account_key:key(a),account_number:a.account_number||null,customer_name:a.customer_name,balance:a.balance,currency:a.currency||'YER'}));
      const result=await request('POST',{accounts:payload,preferences:preferenceRows(),imported_on:today()});
      setStatus('متصل • '+result.count+' حساب');
    }catch(err){setStatus('تعذر الاتصال');toast(err.message)}
    finally{syncing=false}
  }
  async function connect(){
    const candidate=$('accessKey').value.trim();
    if(candidate.length<32){toast('رمز الوصول غير مكتمل');return}
    $('accessKey').value='';
    try{
      setStatus('جارٍ التحقق…');
      sessionToken=await authorize(candidate);localStorage.setItem(KEY_SESSION,sessionToken);
      const remote=await request('GET');
      const merged={...prefs};
      for(const p of remote.preferences||[])merged[p.account_key]={is_favorite:p.is_favorite,is_blocked:p.is_blocked};
      prefs=merged;
      if(remote.accounts?.length){
        accounts=remote.accounts.map(a=>({account_number:a.account_number||'',customer_name:a.customer_name,balance:Number(a.balance),currency:a.currency||'YER'}));
        save();render();
      }else if(accounts.length){
        if(confirm('السحابة فارغة، هل تريد رفع الحسابات الموجودة على هذا الجهاز لتصبح مشتركة بين أجهزتك؟')) await sync();
      }
      $('accessPanel').classList.add('hidden');$('changeAccess').classList.remove('hidden');
      setStatus('متصل • '+accounts.length+' حساب');toast('تم ربط هذا الجهاز بدفتر الأرصدة');
    }catch(err){sessionToken='';localStorage.removeItem(KEY_SESSION);setStatus('غير متصل');toast(err.message)}
  }
  document.querySelectorAll('.tab').forEach(b=>b.addEventListener('click',()=>{document.querySelectorAll('.tab').forEach(x=>x.classList.remove('active'));b.classList.add('active');filter=b.dataset.filter;render()}));
  $('search').addEventListener('input',render);
  $('shuffle').addEventListener('click',()=>{for(let i=accounts.length-1;i>0;i--){const j=Math.floor(Math.random()*(i+1));[accounts[i],accounts[j]]=[accounts[j],accounts[i]]}render()});
  $('csvFile').addEventListener('change',async e=>{const f=e.target.files[0];if(!f)return;try{importCSV(await f.text())}catch(err){toast(err.message||'تعذر قراءة الملف')}e.target.value=''});
  $('accountList').addEventListener('click',e=>{const b=e.target.closest('button[data-action]');if(!b)return;const k=b.dataset.key;prefs[k]=prefs[k]||{};if(b.dataset.action==='favorite')prefs[k].is_favorite=!prefs[k].is_favorite;else prefs[k].is_blocked=!prefs[k].is_blocked;save();render();sync()});
  $('connect').addEventListener('click',connect);
  $('changeAccess').addEventListener('click',()=>{$('accessPanel').classList.remove('hidden');$('changeAccess').classList.add('hidden')});
  $('sync').addEventListener('click',sync);
  if(sessionToken){
    request('GET').then(remote=>{
      for(const p of remote.preferences||[])prefs[p.account_key]={is_favorite:p.is_favorite,is_blocked:p.is_blocked};
      if(remote.accounts?.length){accounts=remote.accounts.map(a=>({account_number:a.account_number||'',customer_name:a.customer_name,balance:Number(a.balance),currency:a.currency||'YER'}));save();render()}
      else save();
      $('accessPanel').classList.add('hidden');
      setStatus('متصل • '+accounts.length+' حساب');$('changeAccess').classList.remove('hidden');
    }).catch(err=>{localStorage.removeItem(KEY_SESSION);sessionToken='';setStatus('يلزم رمز الوصول');$('accessPanel').classList.remove('hidden');toast(err.message)});
  }else setStatus('محلي • غير مربوط');
  render();
})();