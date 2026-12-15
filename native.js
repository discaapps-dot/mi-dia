'use strict';
/* =====================================================================
   Puente con la app instalable de Android (carpeta android/).

   La app muestra esta misma web y le suma lo que un navegador no puede:
   despertar el celular y hablar a la hora del aviso. El reparto es:
   - Esta web calcula QUÉ avisar y CUÁNDO, y se lo pasa con schedule().
   - Android guarda esa lista, pone las alarmas, suena, habla y repite.
   - Cuando suena una, Android abre la app y esta web muestra el aviso.

   En un navegador común window.MiDiaNative no existe y nada de esto corre.
   ===================================================================== */
const Native = window.MiDiaNative || null;
const inBackground = !!Native && Native.isBackground();

/* ---------- Agenda -> alarmas ---------- */
const NATIVE_DAYS = 10;

function upcomingAlerts(now = new Date()) {
  if (!state.settings.alerts) return [];
  const out = [];
  for (let i = 0; i < NATIVE_DAYS; i++) {
    for (const o of alertList(addDays(now, i))) {
      for (const s of stagesOf(o)) {
        if (s.to <= now || s.from >= s.to) continue;
        out.push({
          id: `${o.key}|${s.stage}|${+s.from}`,
          key: o.key,
          stage: s.stage,
          at: +s.from,
          until: +s.to,
          title: `${STAGES[s.stage].emoji} ${STAGES[s.stage].title}`,
          name: o.a.name,
          times: timesFor(s.stage),
          // Se calcula como si ya fuera la hora del aviso ("Salimos en 20 minutos")
          text: alertSpeech(o, s.stage, s.from),
        });
      }
    }
  }
  return out.sort((a, b) => a.at - b.at).slice(0, 200);
}

let scheduleTimer = null;
function pushSchedule(now = false) {
  if (!Native) return;
  clearTimeout(scheduleTimer);
  const run = () => Native.schedule(JSON.stringify({ rate: Number(state.settings.rate) || 1, every: repeatEvery(), times: repeatTimes(), alerts: upcomingAlerts() }));
  if (now) run(); else scheduleTimer = setTimeout(run, 300);
}

// La app abre esta página cada tanto sin mostrarla, para traer los cambios que
// los padres hicieron en otro dispositivo. Al terminar hay que avisarle.
function finishBackground() {
  if (!inBackground) return;
  pushSchedule(true);
  Native.backgroundDone();
}

/* ---------- Avisos que dispara Android ---------- */
let nativeOnce = null;
function openNativeAlert(key, stage) {
  const now = new Date();
  const occ = key === 'test'
    ? { ...occurrence({ id: 'test', kind: 'rutina', name: 'Aviso de prueba', pic: emo('👋'), items: [] }, now, hhmm(now)), key }
    : [...alertList(now), ...alertList(addDays(now, -1))].find(o => o.key === key);
  if (!occ && state.done[key]) return Native.ack(); // ya lo había marcado como hecho
  if (!occ || !STAGES[stage]) return;
  $('#start').hidden = true;
  if (currentAlert && !currentAlert.native && !currentAlert.test) alertQueue.length = 0;
  currentAlert = { occ, stage, native: true };
  renderAlert();
  // Las apps 1.3 y anteriores repiten todos los avisos: si este va una sola vez, se frena
  // antes de la primera repetición. La pantalla queda con los dibujos hasta que toque 👍.
  clearTimeout(nativeOnce);
  if (timesFor(stage) === 0) nativeOnce = setTimeout(() => Native.ack(), repeatEvery() > 1 ? 100000 : 50000);
}

/* ---------- Escuchar ---------- */
let nativeHeard = '';
function nativeListen() {
  if (listening) { Native.stopListening(); return; }
  nativeHeard = '';
  Native.stopSpeaking();
  listening = true;
  $('#micBtn').classList.add('listening');
  Native.listen();
}
function nativeListenEnd(error) {
  listening = false;
  $('#micBtn').classList.remove('listening');
  if (nativeHeard) return showAnswer(answer(nativeHeard), nativeHeard);
  const say = {
    permission: 'Necesito permiso para usar el micrófono.',
    network: 'No puedo escucharte sin internet. Usá los botones.',
    unavailable: 'Este celular no tiene reconocimiento de voz. Usá los botones.',
  }[error] || 'No te escuché. Probá de nuevo.';
  showAnswer({ say, pics: [{ pic: emo(error === 'permission' ? '🎤' : '👂'), label: '' }] });
}

/* ---------- Mensajes de Android ---------- */
window.nativeEvent = (type, data) => {
  if (type === 'alert') openNativeAlert(data.key, data.stage);
  else if (type === 'heard') {
    nativeHeard = data.text || nativeHeard;
    const box = $('#answer');
    box.hidden = false;
    box.innerHTML = `<div class="answer-heard">“${esc(nativeHeard)}”</div>`;
  } else if (type === 'listenEnd') nativeListenEnd(data.error);
  else if (type === 'resume') {
    renderKid();
    pushSchedule();
    if (!$('#parent').hidden && pTab === 'settings') renderParent();
  }
};

/* ---------- Permisos (en Ajustes) ---------- */
const PERMS = [
  ['notifications', 'Mostrar avisos', 'Sin esto no puede avisar nada.'],
  ['alarms', 'Alarmas a la hora exacta', 'Para que no se atrasen.'],
  ['fullScreen', 'Aviso en pantalla completa', 'Para que aparezca con el celular bloqueado.'],
  ['overlay', 'Abrirse sola sobre otras apps', 'Para que aparezca aunque él esté usando otra cosa.'],
  ['battery', 'Sin ahorro de batería', 'Para que el celular no frene los avisos.'],
  ['mic', 'Micrófono', 'Para que él pueda hablarle.'],
];
function nativeSection() {
  const st = JSON.parse(Native.status());
  const missing = PERMS.filter(([k]) => !st[k]).length;
  return `
    <p class="hint">${missing ? `Faltan <b>${missing}</b> permisos. Tocá “Activar” en cada uno.` : '✓ Está todo listo: avisa aunque la app esté cerrada o el celular bloqueado.'}</p>
    <div class="list perms">
      ${PERMS.map(([k, name, why]) => `
        <div class="row">
          <span class="perm-state" aria-hidden="true">${st[k] ? '✅' : '⚠️'}</span>
          <div class="grow"><div class="title">${name}</div><div class="sub">${why}</div></div>
          ${st[k] ? '' : `<button class="btn small primary" data-do="perm" data-v="${k}">Activar</button>`}
        </div>`).join('')}
    </div>
    <p class="hint">Para probarlo de verdad: tocá el botón y bloqueá el celular. Tiene que sonar al minuto.</p>
    <div class="btn-row"><button class="btn" data-do="native-test">⏱ Probar un aviso en 1 minuto</button></div>
    <p class="hint">El aviso usa el volumen de <b>alarma</b> del celular, no el de música. Versión de la app: ${esc(st.version)}.</p>`;
}

/* ---------- Link de invitación abierto en el navegador del celular ----------
   El QR se abre en Chrome: si en este celular está la app, hay que unir la app. */
function offerApp(code) {
  return new Promise(resolve => {
    const el = document.createElement('div');
    el.className = 'overlay choose';
    el.innerHTML = `
      <div class="pin-box">
        <h2>¿Dónde querés unir la agenda?</h2>
        <p class="hint">Si instalaste la app Mi Día en este celular, elegí la app.</p>
        <div class="choose-btns">
          <a class="btn primary" href="intent://unir/${code}#Intent;scheme=midia;package=io.github.discaapps.midia;end">En la app Mi Día</a>
          <button class="btn">En este navegador</button>
        </div>
      </div>`;
    el.addEventListener('click', e => {
      if (e.target.closest('a')) { el.remove(); resolve(false); }
      else if (e.target.closest('button')) { el.remove(); resolve(true); }
    });
    document.body.appendChild(el);
  });
}
