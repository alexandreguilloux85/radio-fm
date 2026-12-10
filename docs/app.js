const el = id => document.getElementById(id);
let stations = [], selected = 0, player = null, installPrompt;
const cards = [];
let titleRequest, titleTimer;
function displayTitle(title = '') {
  const station = stations[selected];
  if (station.id === 'nostalgie' && /^(\d{5,})\s*-\s*\1$/.test(title)) title = '';
  el('programme').textContent = title;
  el('programme').hidden = !title;
  if ('mediaSession' in navigator) navigator.mediaSession.metadata = new MediaMetadata({
    title: station.name, artist: title || 'Radio FM • Direct',
    artwork: [{src:'logos/' + station.id + '.png', sizes:'256x256', type:'image/png'}]
  });
}
function fipTitle(feed, now = Date.now() / 1000) {
  if (feed.stationName !== 'fip') return '';
  for (const song of [feed.now, feed.next]) {
    if (!(song?.startTime > 0 && song.startTime <= now && now < song.endTime)) continue;
    const title = song.firstLine?.title?.trim();
    if (title) return [song.secondLine?.title?.trim(), title].filter(Boolean).join(' — ');
  }
  return '';
}
async function icyTitle(station, signal) {
  const response = await fetch(station.url, {
    headers:{'Icy-MetaData':'1'}, cache:'no-store', signal
  });
  const interval = Number(response.headers.get('icy-metaint'));
  if (!response.ok || interval <= 0 || interval > 65536) return '';
  const reader = response.body.getReader();
  const prefix = new Uint8Array(interval + 1 + 4080);
  let used = 0;
  while (used < prefix.length) {
    const {value, done} = await reader.read();
    if (done) break;
    const n = Math.min(value.length, prefix.length - used);
    prefix.set(value.subarray(0,n),used);
    used += n;
    if (used <= interval) continue;
    const end = interval + 1 + 16 * prefix[interval];
    if (used < end) continue;
    const bytes = prefix.subarray(interval + 1,end);
    let text;
    try { text = new TextDecoder('utf-8',{fatal:true}).decode(bytes); }
    catch { text = new TextDecoder('windows-1252').decode(bytes); }
    return /StreamTitle='(.*?)';/s.exec(text)?.[1]?.trim() || '';
  }
  return '';
}
async function refreshTitle(audio, station) {
  if (player !== audio) return;
  const controller = new AbortController();
  titleRequest = controller;
  const timeout = setTimeout(() => controller.abort(), 12000);
  let title = '';
  try {
    if (station.id === 'fip') {
      const response = await fetch(station.metadataUrl, {cache:'no-store', signal:controller.signal});
      if (response.ok) title = fipTitle(await response.json());
    } else if (station.metadataHls) {
      title = await hlsTitle(station.metadataHls,controller.signal);
    } else {
      title = await icyTitle(station, controller.signal);
    }
  } catch { /* Le direct continue si les titres sont indisponibles. */ }
  finally {
    clearTimeout(timeout);
    controller.abort();
    if (player === audio) {
      displayTitle(title);
      titleTimer = setTimeout(() => refreshTitle(audio,station),60000);
    }
  }
}
function state(label, playing = false) {
  el('state').textContent = label;
  document.body.classList.toggle('playing', playing);
  el('toggle').firstElementChild.textContent = player ? 'Ⅱ' : '▶';
  el('toggle').setAttribute('aria-label', (player ? 'Arrêter ' : 'Écouter ') + stations[selected].name);
  if ('mediaSession' in navigator) navigator.mediaSession.playbackState = playing ? 'playing' : 'paused';
}
function select(index) {
  selected = index;
  const station = stations[index];
  el('name').textContent = station.name;
  displayTitle();
  cards.forEach((card, i) => card.setAttribute('aria-pressed', String(i === index)));
  document.body.style.setProperty('--position', (2 + 96 * index / (stations.length - 1)) + '%');
  try { localStorage.setItem('radio-fm-station', station.id); } catch {}
}
function stop(label = 'À l’arrêt') {
  const old = player;
  player = null;
  clearTimeout(titleTimer);
  titleRequest?.abort();
  displayTitle();
  if (old) { old.pause(); old.removeAttribute('src'); old.load(); }
  state(label);
}
function play(index) {
  stop();
  select(index);
  const audio = new Audio();
  player = audio;
  const report = (message, active) => { if (player === audio) state(message, active); };
  const failed = () => { if (player === audio) stop('Direct indisponible · Réessayer'); };
  audio.onplaying = () => report('En direct', true);
  audio.onwaiting = () => report('Connexion au direct…');
  audio.onerror = failed;
  audio.onended = failed;
  audio.onpause = () => { if (player === audio && audio.paused) stop(); };
  state('Connexion au direct…');
  audio.src = stations[index].url;
  audio.play().then(() => {
    if (stations[index].icy || stations[index].id === 'fip') refreshTitle(audio,stations[index]);
  }).catch(failed);
}
async function init() {
  const response = await fetch('stations.json');
  if (!response.ok) throw Error();
  stations = await response.json();
  stations.forEach((station, i) => {
    const card = document.createElement('button');
    card.className = 'station';
    const logo = new Image(); logo.src = 'logos/' + station.id + '.png'; logo.alt = '';
    card.setAttribute('aria-label', 'Écouter ' + station.name);
    card.append(logo); el('stations').append(card); cards.push(card);
    card.onclick = () => play(i);
  });
  let id;
  try { id = localStorage.getItem('radio-fm-station'); } catch {}
  select(Math.max(0, stations.findIndex(s => s.id === id)));
  state('Prêt à écouter');
  el('toggle').disabled = false;
  el('toggle').onclick = () => player ? stop() : play(selected);
  if ('mediaSession' in navigator) {
    for (const [action, handler] of Object.entries({play:()=>play(selected), pause:()=>stop(), stop:()=>stop(),
      previoustrack:()=>play((selected+stations.length-1)%stations.length), nexttrack:()=>play((selected+1)%stations.length)})) {
      try { navigator.mediaSession.setActionHandler(action,handler); } catch {}
    }
  }
}
init().catch(()=>{el('state').textContent = 'Stations indisponibles · Recharge la page';});
window.addEventListener('beforeinstallprompt', e => {e.preventDefault(); installPrompt=e; el('install').hidden=false;});
el('install').onclick = async () => { if (installPrompt) await installPrompt.prompt(); installPrompt=null; el('install').hidden=true; };
window.addEventListener('appinstalled',()=>{el('install').hidden=true;});
if ('serviceWorker' in navigator) navigator.serviceWorker.register('./sw.js').catch(()=>{});
