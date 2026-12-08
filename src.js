import { createClient } from 'https://esm.sh/@supabase/supabase-js@2.49.1';

const C = window.SAARA_CONFIG || {};
const app = document.querySelector('#app');
const $ = (s, root=document) => root.querySelector(s);
const esc = (s='') => String(s).replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const cleanEmail = s => String(s || '').trim().toLowerCase();
let db, user, conversationId=null, messages=[], conversations=[], activeTab='chat', busy=false, wakeRecognition=null, wakeActive=false, currentVoice=null, voiceReplyMode=false, voiceCapture=null, voiceSpeaking=false, voiceMuted=false;

function shellError(title, message) {
  app.innerHTML = '<main class="center-screen"><section class="auth-card"><div class="brand-mark">S</div><h1>'+esc(title)+'</h1><p>'+esc(message)+'</p></section></main>';
}
function login(error='') {
  app.innerHTML = '<main class="center-screen"><section class="auth-card"><div class="brand-mark">S</div><div class="eyebrow">PERSONAL INTELLIGENCE</div><h1>Welcome back.</h1><p class="muted">Open your private SAARA workspace with a secure email link.</p><form id="login-form"><label>Email address<input name="email" type="email" autocomplete="email" required value="'+esc(C.ownerEmail || '')+'"></label><button class="btn primary full" id="login-btn">Send secure sign-in link <span>→</span></button></form><div class="auth-error" id="auth-error">'+esc(error)+'</div><div class="auth-foot">Password-free sign-in · Only the configured owner email is allowed</div></section></main>';
  $('#login-form').onsubmit = async e => {
    e.preventDefault();
    const button=$('#login-btn'), email=cleanEmail(new FormData(e.currentTarget).get('email'));
    if(email!==cleanEmail(C.ownerEmail)){ $('#auth-error').textContent='This private workspace is restricted to its owner email.'; return; }
    button.disabled=true; button.textContent='Sending secure link…'; $('#auth-error').textContent='';
    const {error}=await db.auth.signInWithOtp({email,options:{emailRedirectTo:window.location.href,shouldCreateUser:false}});
    if(error){button.disabled=false;button.innerHTML='Send secure sign-in link <span>→</span>';$('#auth-error').textContent=error.message;return;}
    $('#auth-error').textContent='Secure sign-in link sent. Open the email on this device to enter SAARA.';
    button.disabled=false;button.innerHTML='Send link again <span>→</span>';
  };
}
async function checkOwner() {
  const {data,error}=await db.auth.getUser();
  if(error || !data.user){login('Session could not be verified. Please sign in again.');return;}
  const actual=cleanEmail(data.user.email), expected=cleanEmail(C.ownerEmail);
  if(!actual || actual!==expected){await db.auth.signOut();login('Signed in as '+(actual||'unknown account')+'. This private workspace is configured for '+(expected||'an owner account')+'.');return;}
  user=data.user;
  try { await loadConversations(); if(!conversationId) await createConversation(); await loadMessages(); renderApp(); }
  catch(e){shellError('Workspace could not load',e.message || 'Check your Supabase tables and permissions.');}
}
function initials(){return (user?.email?.split('@')[0] || 'A').slice(0,1).toUpperCase();}
function renderApp(){
  const firstName=(user.email.split('@')[0]||'there').split(/[._-]/)[0];
  app.innerHTML='<div class="app-shell"><aside class="sidebar" id="sidebar"><div class="side-brand"><div class="brand-mark small">S</div><div><b>SAARA</b><span>PERSONAL AI</span></div><button class="icon-btn mobile-close" id="close-sidebar" aria-label="Close menu">×</button></div><button class="new-chat" id="new-chat"><span>＋</span> New conversation</button><div class="side-label">WORKSPACE</div><nav class="nav-list"><button data-tab="chat" class="nav-item"><span>✳</span> Assistant</button><button data-tab="history" class="nav-item"><span>◷</span> Conversations</button><button data-tab="tasks" class="nav-item"><span>☷</span> Tasks & plans</button><button data-tab="memory" class="nav-item"><span>◇</span> Memory</button><button data-tab="settings" class="nav-item"><span>⚙</span> Settings</button></nav><div class="side-spacer"></div><div class="sidebar-note"><div class="online-dot"></div><div><b>Private session</b><span>Your workspace is protected</span></div></div><div class="profile-row"><div class="avatar">'+esc(initials())+'</div><div class="profile-copy"><b>'+esc(user.email.split('@')[0])+'</b><span>Owner account</span></div><button class="icon-btn" id="logout" title="Sign out">↗</button></div></aside><main class="main-area"><header class="topbar"><button class="icon-btn mobile-menu" id="open-sidebar">☰</button><div class="crumb">SAARA <span>/</span> <b id="page-name">Assistant</b></div><div class="top-actions"><span class="secure-pill"><i></i> Private</span><button class="icon-btn" id="top-settings" title="Settings">⚙</button></div></header><section class="content" id="workspace"></section></main></div>';
  document.querySelectorAll('[data-tab]').forEach(b=>b.onclick=()=>goTab(b.dataset.tab));
  $('#new-chat').onclick=createConversation;
  $('#logout').onclick=async()=>{stopWake();await db.auth.signOut();user=null;login();};
  $('#top-settings').onclick=()=>goTab('settings');
  $('#open-sidebar').onclick=()=>$('#sidebar').classList.add('open');
  $('#close-sidebar').onclick=()=>$('#sidebar').classList.remove('open');
  goTab(activeTab);
}
function goTab(tab){activeTab=tab;$('#sidebar').style.display=tab==='chat'?'none':'';document.querySelectorAll('[data-tab]').forEach(b=>b.classList.toggle('active',b.dataset.tab===tab));$('#sidebar').classList.remove('open');const names={chat:'Assistant',history:'Conversations',tasks:'Tasks & plans',memory:'Memory',settings:'Settings'};$('#page-name').textContent=names[tab]||'Assistant';if(tab==='chat')chatView();if(tab==='history')historyView();if(tab==='tasks')tasksView();if(tab==='memory')memoryView();if(tab==='settings')settingsView();}
async function loadConversations(){const r=await db.from('saara_conversations').select('id,title,created_at,updated_at').order('updated_at',{ascending:false}).limit(50);if(r.error)throw r.error;conversations=r.data||[];conversationId=conversations[0]?.id||null;}
async function createConversation(){const r=await db.from('saara_conversations').insert({user_id:user.id,title:'New conversation'}).select('id,title,created_at,updated_at').single();if(r.error){alert(r.error.message);return;}conversations.unshift(r.data);conversationId=r.data.id;messages=[];goTab('chat');}
async function openConversation(id){conversationId=id;const r=await db.from('saara_messages').select('role,content,created_at').eq('conversation_id',id).order('created_at',{ascending:true}).limit(100);if(r.error){alert(r.error.message);return;}messages=r.data||[];goTab('chat');}
async function loadMessages(){if(!conversationId){messages=[];return;}const r=await db.from('saara_messages').select('role,content,created_at').eq('conversation_id',conversationId).order('created_at',{ascending:true}).limit(100);if(r.error)throw r.error;messages=r.data||[];}
function chatView(){
 const w=$('#workspace'),last=[...messages].reverse().find(m=>m.role==='assistant'||m.role==='user');
 w.innerHTML='<div class="voice-home"><header class="voice-top"><div class="voice-status"><i></i><span id="voice-status">STANDBY</span></div><nav><button id="voice-history">◷</button><button id="voice-memory">♧</button><button id="voice-wake">ϟ</button><button id="voice-settings">⚙</button></nav></header><section class="voice-center"><div class="voice-wordmark">S A A R A</div><div class="voice-orb-wrap" id="voice-orb"><div class="voice-orb"><div class="orb-core"></div></div><i class="p p1"></i><i class="p p2"></i><i class="p p3"></i><i class="p p4"></i><i class="p p5"></i><i class="p p6"></i></div><div class="voice-caption" id="voice-caption">'+(last?esc(last.content):'Ready when you are')+'</div><div class="voice-greeting" id="voice-greeting">“Assalaamualaikum. Main SAARA hoon. Bataiye, main aapki kya madad kar sakti hoon?”</div></section><div id="chat-stream" hidden></div><footer class="voice-bottom"><div class="voice-controls"><button id="keyboard-toggle" class="side-control">▤</button><button id="voice-mic" class="main-mic">♩</button><button id="speaker-toggle" class="side-control">◖</button></div><div class="voice-hint" id="voice-hint">Tap to talk</div><div id="keyboard-panel" hidden><form id="composer"><textarea id="prompt" rows="1" maxlength="4000" placeholder="Message SAARA…" required></textarea><button id="send" type="submit">↑</button></form></div><div class="wake-line"><button id="wake">Hey SAARA: Off</button><span>Keep this page open for wake phrase listening</span></div></footer></div>';
 $('#voice-history').onclick=()=>goTab('history');$('#voice-memory').onclick=()=>goTab('memory');$('#voice-settings').onclick=()=>goTab('settings');$('#voice-wake').onclick=toggleWake;$('#wake').onclick=toggleWake;$('#voice-mic').onclick=()=>captureVoiceCommand(false);
 $('#keyboard-toggle').onclick=()=>{const p=$('#keyboard-panel');p.hidden=!p.hidden;if(!p.hidden)$('#prompt').focus();};
 $('#speaker-toggle').onclick=()=>{voiceMuted=!voiceMuted;$('#speaker-toggle').classList.toggle('muted-control',voiceMuted);$('#voice-hint').textContent=voiceMuted?'Voice replies muted':'Voice replies enabled';};
 $('#composer').onsubmit=sendMessage;$('#prompt').addEventListener('input',e=>{e.target.style.height='auto';e.target.style.height=Math.min(e.target.scrollHeight,100)+'px';});
 if(last)$('#voice-greeting').textContent=(last.role==='user'?'You said: ':'SAARA: ')+last.content;
 updateWakeLabel(wakeActive?'Hey SAARA: On':'Hey SAARA: Off');
}

function bubble(m){const isAI=m.role==='assistant';return '<article class="message '+(isAI?'ai':'user')+'"><div class="message-avatar">'+(isAI?'S':esc(initials()))+'</div><div class="message-body"><div class="message-meta">'+(isAI?'SAARA':'You')+' <span>'+(m.created_at?new Date(m.created_at).toLocaleTimeString([],{hour:'2-digit',minute:'2-digit'}):'')+'</span></div><div class="message-text">'+esc(m.content).replace(/\n/g,'<br>')+'</div>'+(isAI?'<button class="copy-reply" data-copy="'+encodeURIComponent(m.content)+'">Copy</button>':'')+'</div></article>';}
async function sendMessage(e){
 e.preventDefault();if(busy)return;const input=$('#prompt'),text=input.value.trim();if(!text)return;
 if(!conversationId){await createConversation();}input.value='';input.style.height='auto';busy=true;
 const stream=$('#chat-stream');stream.querySelector('.welcome-block')?.remove();
 const userMessage={role:'user',content:text,created_at:new Date().toISOString()};messages.push(userMessage);stream.insertAdjacentHTML('beforeend',bubble(userMessage));
 stream.insertAdjacentHTML('beforeend','<div class="thinking" id="thinking"><span></span><span></span><span></span><small>SAARA is thinking</small></div>');stream.scrollTop=stream.scrollHeight;$('#send').disabled=true;
 try{
  const save=await db.from('saara_messages').insert({conversation_id:conversationId,user_id:user.id,role:'user',content:text});if(save.error)throw save.error;
  const {data:{session}}=await db.auth.getSession();if(!session)throw new Error('Your session expired. Please sign in again.');
  const {data,error}=await db.functions.invoke('saara-chat',{body:{message:text,history:messages.slice(-13,-1)},headers:{Authorization:'Bearer '+session.access_token}});
  if(error)throw error;const answer=data?.reply;if(!answer)throw new Error(data?.error||'No reply received from SAARA.');
  const assistantMessage={role:'assistant',content:answer,created_at:new Date().toISOString()};messages.push(assistantMessage);if($('#voice-caption'))$('#voice-caption').textContent='SAARA has replied';if($('#voice-greeting'))$('#voice-greeting').textContent=answer;
  const saved=await db.from('saara_messages').insert({conversation_id:conversationId,user_id:user.id,role:'assistant',content:answer});if(saved.error)throw saved.error;
  const title=text.length>42?text.slice(0,39)+'…':text;
  await db.from('saara_conversations').update({title,updated_at:new Date().toISOString()}).eq('id',conversationId);
  const c=conversations.find(x=>x.id===conversationId);if(c){c.title=title;c.updated_at=new Date().toISOString();}else conversations.unshift({id:conversationId,title,updated_at:new Date().toISOString()});
  $('#thinking')?.remove();stream.insertAdjacentHTML('beforeend',bubble(assistantMessage));stream.scrollTop=stream.scrollHeight;
  voiceReplyMode=false;say(answer,()=>{if(wakeActive)startWakeRecognition();});
 }catch(err){voiceReplyMode=false;$('#thinking')?.remove();let friendly=err?.message||'Please try again.';try{const ctx=err?.context;if(ctx&&typeof ctx.clone==='function'){const payload=await ctx.clone().json();friendly=payload?.error||payload?.message||friendly;}}catch{}const visible='Boss, abhi response nahi aa paaya: '+friendly; if($('#voice-greeting'))$('#voice-greeting').textContent=visible;if($('#voice-caption'))$('#voice-caption').textContent='Connection issue';stream.insertAdjacentHTML('beforeend','<div class="inline-error">'+esc(visible)+'</div>');}
 finally{busy=false;if($('#send'))$('#send').disabled=false;if(wakeActive&&!voiceReplyMode&&!voiceCapture&&!voiceSpeaking)setTimeout(()=>startWakeRecognition(),500);}
}
function historyView(){const w=$('#workspace');w.innerHTML='<div class="page-heading"><div class="eyebrow">YOUR WORKSPACE</div><h1>Conversations</h1><p class="muted">Pick up where you left off.</p></div><div class="list-panel" id="history-list">'+(conversations.length?conversations.map(c=>'<button class="history-item" data-open="'+c.id+'"><span class="history-icon">◷</span><span class="history-copy"><b>'+esc(c.title||'New conversation')+'</b><small>'+new Date(c.updated_at).toLocaleString()+'</small></span><span>→</span></button>').join(''):'<div class="empty-state">No conversations yet. Start a new chat.</div>')+'</div>';document.querySelectorAll('[data-open]').forEach(b=>b.onclick=()=>openConversation(b.dataset.open));}
async function tasksView(){const w=$('#workspace');w.innerHTML='<div class="page-heading"><div class="eyebrow">STAY ON TRACK</div><h1>Tasks & plans</h1><p class="muted">A simple space to capture what matters.</p></div><form id="task-form" class="inline-form"><input id="task-title" maxlength="300" placeholder="Add a task…" required><button class="btn primary">Add task</button></form><div class="list-panel" id="task-list"><div class="empty-state">Loading your tasks…</div></div>';$('#task-form').onsubmit=async e=>{e.preventDefault();const title=$('#task-title').value.trim();if(!title)return;const r=await db.from('saara_tasks').insert({user_id:user.id,title});if(r.error){alert(r.error.message);return;}tasksView();};const r=await db.from('saara_tasks').select('*').order('created_at',{ascending:false}).limit(100);if(r.error){$('#task-list').textContent=r.error.message;return;}$('#task-list').innerHTML=r.data.length?r.data.map(t=>'<div class="task-row '+(t.done?'done':'')+'"><input type="checkbox" data-task="'+t.id+'" '+(t.done?'checked':'')+'><span>'+esc(t.title)+'</span><button class="icon-btn" data-delete-task="'+t.id+'" title="Delete">×</button></div>').join(''):'<div class="empty-state">Nothing on your list yet. Add your first task above.</div>';document.querySelectorAll('[data-task]').forEach(c=>c.onchange=async()=>{const r=await db.from('saara_tasks').update({done:c.checked}).eq('id',c.dataset.task);if(r.error)alert(r.error.message);tasksView();});document.querySelectorAll('[data-delete-task]').forEach(b=>b.onclick=async()=>{if(!confirm('Delete this task?'))return;const r=await db.from('saara_tasks').delete().eq('id',b.dataset.deleteTask);if(r.error)alert(r.error.message);tasksView();});}
async function memoryView(){const w=$('#workspace');w.innerHTML='<div class="page-heading"><div class="eyebrow">PERSONAL CONTEXT</div><h1>SAARA memory</h1><p class="muted">Save helpful preferences and details for future conversations. Avoid passwords or sensitive information.</p></div><form id="memory-form" class="inline-form"><input id="memory-text" maxlength="1000" placeholder="Remember that I prefer…" required><button class="btn primary">Save memory</button></form><div class="list-panel" id="memory-list">Loading memories…</div>';$('#memory-form').onsubmit=async e=>{e.preventDefault();const memory=$('#memory-text').value.trim();if(!memory)return;const r=await db.from('saara_memories').insert({user_id:user.id,memory});if(r.error){alert(r.error.message);return;}memoryView();};const r=await db.from('saara_memories').select('*').order('created_at',{ascending:false}).limit(100);if(r.error){$('#memory-list').textContent=r.error.message;return;}$('#memory-list').innerHTML=r.data.length?r.data.map(m=>'<div class="memory-row"><span>'+esc(m.memory)+'</span><button class="icon-btn" data-delete-memory="'+m.id+'" title="Delete">×</button></div>').join(''):'<div class="empty-state">No saved memories yet.</div>';document.querySelectorAll('[data-delete-memory]').forEach(b=>b.onclick=async()=>{const r=await db.from('saara_memories').delete().eq('id',b.dataset.deleteMemory);if(r.error)alert(r.error.message);memoryView();});}
function settingsView(){const w=$('#workspace');w.innerHTML='<div class="page-heading"><div class="eyebrow">PREFERENCES</div><h1>Settings</h1><p class="muted">Manage how SAARA works on this device.</p></div><div class="settings-card"><div><b>Voice output</b><p class="muted">Choose a voice available in your browser or device.</p></div><select id="voice-select"><option value="">System default voice</option></select><button class="btn" id="test-voice">Test voice</button></div><div class="settings-card"><div><b>Language</b><p class="muted">Speech recognition language.</p></div><select id="speech-language"><option value="hi-IN">Hindi / Hinglish</option><option value="en-IN">English (India)</option></select></div><div class="settings-card"><div><b>Install SAARA</b><p class="muted">Use your browser menu → Install app / Add to Home Screen.</p></div><span class="model-tag">PWA</span></div><div class="settings-card"><div><b>Account</b><p class="muted">'+esc(user.email)+'</p></div><button class="btn" id="settings-logout">Sign out</button></div><p class="settings-foot">Wake phrase listening works only while this page is active and the browser permits microphone access. It is not an always-on background service.</p>';const voices=window.speechSynthesis?.getVoices?.()||[];voices.forEach((v,i)=>$('#voice-select').insertAdjacentHTML('beforeend','<option value="'+i+'">'+esc(v.name)+' · '+esc(v.lang)+'</option>'));$('#voice-select').onchange=e=>{currentVoice=voices[Number(e.target.value)]||null;};$('#test-voice').onclick=()=>say('Namaste Boss. Main SAARA hoon. Kaise madad kar sakti hoon?');$('#settings-logout').onclick=()=>$('#logout').click();}
function updateWakeLabel(label){const el=$('#wake');if(el)el.textContent=label;const s=$('#voice-status');if(s)s.textContent=wakeActive?'LISTENING':(voiceCapture?'LISTENING':'STANDBY');const h=$('#voice-hint');if(h&&!voiceCapture)h.textContent=wakeActive?'Say Hey SAARA':'Tap to talk';}
function say(text,onDone){
 if(voiceMuted){onDone?.();return;}
 const spoken=String(text||'').trim();
 if(!spoken){onDone?.();return;}
 const browserSpeak=()=>{
  if(!('speechSynthesis'in window)||!('SpeechSynthesisUtterance'in window)){
   const h=$('#voice-hint');if(h)h.textContent='Voice output is not supported on this browser';
   onDone?.();return;
  }
  const synth=window.speechSynthesis;
  try{synth.cancel();synth.resume();}catch{}
  voiceSpeaking=true;
  const speakNow=()=>{
   const u=new SpeechSynthesisUtterance(spoken);
   const hindi=/[\\u0900-\\u097F]/.test(spoken),urdu=/[\\u0600-\\u06FF]/.test(spoken);
   const lang=urdu?'ur-PK':hindi?'hi-IN':'en-IN';
   const voices=synth.getVoices()||[];
   const score=v=>{
    const n=(v.name||'').toLowerCase(),l=(v.lang||'').toLowerCase();
    let s=0;
    if(l===lang.toLowerCase())s+=100;
    else if(l.startsWith(lang.slice(0,2).toLowerCase()))s+=65;
    else if(l==='en-in')s+=35;
    if(/female|woman|heera|neerja|swara|lekha|zira|samantha|google.*hindi/i.test(n))s+=30;
    if(/natural|online|neural/i.test(n))s+=20;
    return s;
   };
   const selected=currentVoice||voices.sort((a,b)=>score(b)-score(a))[0];
   u.lang=selected?.lang||lang;if(selected)u.voice=selected;
   u.rate=.94;u.pitch=1.05;u.volume=1;
   let finished=false;
   const finish=(failed)=>{
    if(finished)return;finished=true;voiceSpeaking=false;
    const h=$('#voice-hint');if(h)h.textContent=failed?'Voice playback unavailable · check device voice settings':(wakeActive?'Say Hey SAARA':'Tap to talk');
    if(failed)console.warn('SAARA browser TTS failed');
    onDone?.();
   };
   u.onstart=()=>{const h=$('#voice-hint');if(h)h.textContent='SAARA is speaking…';};
   u.onend=()=>finish(false);u.onerror=()=>finish(true);
   try{synth.speak(u);}catch(e){console.warn('Browser TTS error',e);finish(true);}
  };
  if(synth.getVoices().length)speakNow();
  else{
   let done=false;
   const once=()=>{if(done)return;done=true;synth.removeEventListener?.('voiceschanged',once);speakNow();};
   synth.addEventListener?.('voiceschanged',once);
   setTimeout(once,900);
  }
 };
 const native=window.SAARA_NATIVE_TTS;
 if(native&&typeof native.speak==='function'){
  const id='saara-'+Date.now()+'-'+Math.random().toString(36).slice(2,8);
  window.__saaraNativeTtsCallbacks=window.__saaraNativeTtsCallbacks||{};
  window.__saaraNativeTtsCallbacks[id]=onDone;
  window.__saaraNativeTtsDone=(finishedId,error)=>{
   const callback=window.__saaraNativeTtsCallbacks?.[finishedId];
   if(window.__saaraNativeTtsCallbacks)delete window.__saaraNativeTtsCallbacks[finishedId];
   if(error){voiceSpeaking=false;browserSpeak();return;}
   voiceSpeaking=false;
   const h=$('#voice-hint');if(h)h.textContent=wakeActive?'Say Hey SAARA':'Tap to talk';
   callback?.();
  };
  voiceSpeaking=true;
  const h=$('#voice-hint');if(h)h.textContent='SAARA is speaking…';
  const lang=/[\\u0900-\\u097F]/.test(spoken)?'hi-IN':/[\\u0600-\\u06FF]/.test(spoken)?'ur-PK':'en-IN';
  try{if(native.speak(spoken,id,lang)!==false)return;}catch(e){console.warn('Native TTS unavailable; using browser voice',e);}
  delete window.__saaraNativeTtsCallbacks[id];voiceSpeaking=false;
 }
 browserSpeak();
}
function speechApi(){return window.SpeechRecognition||window.webkitSpeechRecognition;}
function captureVoiceCommand(fromWake=false){
 const nativeSpeech=window.SAARA_NATIVE_SPEECH;
 if(nativeSpeech&&typeof nativeSpeech.startListening==='function'){
  try{window.speechSynthesis?.cancel();}catch{}
  updateWakeLabel(fromWake?'Listening to you…':'Speak now…');$('#voice-orb')?.classList.add('listening');if($('#voice-hint'))$('#voice-hint').textContent='I am listening…';
  voiceCapture={stop:()=>nativeSpeech.stopListening()};
  window.__saaraNativeSpeechResult=(spoken,error)=>{
   voiceCapture=null;$('#voice-orb')?.classList.remove('listening');
   if(spoken){const input=$('#prompt');if(input){input.value=spoken;voiceReplyMode=true;$('#composer')?.requestSubmit();}}
   else {if($('#voice-hint'))$('#voice-hint').textContent=error||'Could not hear you';if(fromWake&&wakeActive)setTimeout(()=>startWakeRecognition(),700);}
  };
  nativeSpeech.startListening($('#speech-language')?.value||'hi-IN');
  return;
 }
 const SR=speechApi();if(!SR){alert('Voice input is not supported in this browser. Open SAARA in Chrome.');return;}
 try{window.speechSynthesis?.cancel();}catch{}
 const r=new SR();voiceCapture=r;r.lang=$('#speech-language')?.value||'hi-IN';r.continuous=false;r.interimResults=false;r.maxAlternatives=1;
 updateWakeLabel(fromWake?'Listening to you…':'Speak now…');$('#voice-orb')?.classList.add('listening');if($('#voice-hint'))$('#voice-hint').textContent='I am listening…';
 let captured=false;
 r.onresult=e=>{const spoken=e.results?.[0]?.[0]?.transcript?.trim();if(!spoken)return;captured=true;const input=$('#prompt');if(!input)return;input.value=spoken;voiceReplyMode=true;$('#composer')?.requestSubmit();};
 r.onerror=e=>{if(e.error==='not-allowed'||e.error==='service-not-allowed'){stopWake();alert('Microphone permission blocked. Allow microphone access for this site in Chrome settings.');}else if(fromWake&&wakeActive){updateWakeLabel('Did not catch that · listening');startWakeRecognition();}else updateWakeLabel(wakeActive?'Hey SAARA: On':'Hey SAARA: Off');};
 r.onend=()=>{voiceCapture=null;$('#voice-orb')?.classList.remove('listening');if(!captured){if(fromWake&&wakeActive)startWakeRecognition();else updateWakeLabel(wakeActive?'Hey SAARA: On':'Hey SAARA: Off');}};
 try{r.start();}catch{voiceCapture=null;updateWakeLabel('Microphone unavailable');}
}
function stopWake(){wakeActive=false;try{wakeRecognition?.stop();}catch{}try{voiceCapture?.stop();}catch{}wakeRecognition=null;voiceCapture=null;voiceReplyMode=false;updateWakeLabel('Hey SAARA: Off');}
function startWakeRecognition(){
 const SR=speechApi();if(!wakeActive||busy||voiceCapture)return;
 if(!SR){stopWake();alert('Wake phrase is not supported in this browser. Try Chrome on Android or desktop.');return;}
 const r=new SR();wakeRecognition=r;r.lang='en-IN';r.continuous=true;r.interimResults=true;
 r.onresult=e=>{let heard='';for(let i=e.resultIndex;i<e.results.length;i++)heard+=e.results[i][0].transcript+' ';const match=heard.toLowerCase().match(/hey\\s*sa+ra|hey\\s*sara|hey\\s*sera|sa+ra\\s*listen|sara\\s*listen|hello\\s*sa+ra|hello\\s*sara|हे\\s*सारा|ए\\s*सारा/i);if(match){try{r.stop();}catch{}wakeRecognition=null;updateWakeLabel('I am listening…');captureVoiceCommand(true);}};
 r.onerror=e=>{if(e.error==='not-allowed'||e.error==='service-not-allowed'){stopWake();alert('Microphone permission blocked. Allow microphone access for this site in Chrome settings.');}};
 r.onend=()=>{if(wakeRecognition===r)wakeRecognition=null;if(wakeActive&&!busy&&!voiceCapture&&!voiceSpeaking)setTimeout(()=>{if(wakeActive&&!busy&&!voiceCapture&&!voiceSpeaking)startWakeRecognition();},500);};
 try{r.start();updateWakeLabel('Hey SAARA: On · listening');}catch{setTimeout(()=>{if(wakeActive&&!busy&&!voiceCapture)startWakeRecognition();},900);}
}
function toggleWake(){if(wakeActive){stopWake();return;}if(!speechApi()){alert('Wake phrase requires a browser with Speech Recognition support. Use Chrome and allow microphone access.');return;}wakeActive=true;updateWakeLabel('Starting microphone…');startWakeRecognition();}
function listen(){captureVoiceCommand(false);}
async function boot(){if(!C.supabaseUrl?.startsWith('https://')||!C.supabaseAnonKey||!C.ownerEmail){shellError('Setup required','Supabase URL, publishable key and owner email must be configured in config.js.');return;}db=createClient(C.supabaseUrl,C.supabaseAnonKey,{auth:{persistSession:true,autoRefreshToken:true,detectSessionInUrl:true}});const {data,error}=await db.auth.getSession();if(error)throw error;if(data.session)await checkOwner();else login();db.auth.onAuthStateChange((event)=>{if(event==='SIGNED_OUT'){user=null;conversationId=null;messages=[];login();}});if('serviceWorker'in navigator)window.addEventListener('load',()=>navigator.serviceWorker.register('./sw.js').catch(()=>{}));
  if(window.speechSynthesis)window.speechSynthesis.onvoiceschanged=()=>{if(currentVoice&& !window.speechSynthesis.getVoices().includes(currentVoice))currentVoice=null;};}
boot().catch(e=>shellError('SAARA could not start',e.message||'Unexpected startup error.'));
