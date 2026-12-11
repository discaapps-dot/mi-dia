#!/usr/bin/env bash
# Prueba en un celular virtual: con la app cerrada y la pantalla apagada, el aviso
# tiene que sonar, hablar y aparecer en pantalla. Deja capturas y registro en prueba/.
set -u
PKG=io.github.discaapps.midia
mkdir -p prueba
fail() { echo "❌ $1"; shot falla; adb logcat -d -s MiDia:V AndroidRuntime:E > prueba/registro.txt; tail -60 prueba/registro.txt; exit 1; }
shot() { adb exec-out screencap -p > "prueba/$1.png"; }
log() { adb logcat -d -s MiDia:V AndroidRuntime:E; }
js() { adb shell am broadcast -n $PKG/.DebugReceiver --es js "$(printf '%s' "$1" | base64 -w0)" > /dev/null; }
wait_log() { # texto, segundos
  for _ in $(seq 1 "$2"); do log | grep -q -- "$1" && return 0; sleep 1; done
  return 1
}

adb install -r -g android/app/build/outputs/apk/debug/app-debug.apk || fail "no se instaló"
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
adb logcat -c
adb shell am start -W -n $PKG/.MainActivity
wait_log "agenda:" 60 || fail "la web no cargó o no mandó la agenda"
sleep 3; shot 1-inicio
echo "✅ la app abre y manda la agenda"

# Una rutina dentro de 2 minutos
js 'const t=new Date(Date.now()+120000);state.settings.name="Prueba";state.settings.every=1;state.settings.veces=1;state.activities=[{id:"p",kind:"rutina",name:"Lavarse los dientes",aliases:"",say:"",pic:emo("🪥"),time:hhmm(t),times:[hhmm(t)],repeat:"weekly",days:[0,1,2,3,4,5,6],items:[]}];save();renderKid();hhmm(t)'
sleep 4; log | tail -5

# App cerrada (sin proceso) y pantalla apagada
adb shell input keyevent KEYCODE_HOME; sleep 2
# Se mata el proceso de verdad, como hace Android cuando necesita memoria
adb root > /dev/null; adb wait-for-device; sleep 2
PID=$(adb shell pidof $PKG | tr -d '\r')
[ -n "$PID" ] && adb shell kill -9 $PID; sleep 2
[ -z "$(adb shell pidof $PKG | tr -d '\r')" ] || fail "el proceso sigue vivo: la prueba no serviría"
echo "✅ la app quedó cerrada (sin proceso)"
adb shell input keyevent KEYCODE_SLEEP
adb logcat -c
wait_log "alarma" 150 || fail "la alarma no sonó"
[ "$(adb shell pidof $PKG | tr -d '\r')" != "$PID" ] || fail "es el mismo proceso de antes"
echo "✅ la alarma sonó con la app cerrada"
wait_log "habla" 30 && echo "✅ habló: $(log | grep habla | tail -1)" || echo "⚠️ el celular virtual no pudo hablar"
sleep 15; shot 2-aviso
# Nadie toca 👍: al minuto lo tiene que repetir
for _ in $(seq 1 80); do [ "$(log | grep -c "habla (")" -ge 2 ] && break; sleep 1; done
[ "$(log | grep -c "habla (")" -ge 2 ] || fail "no repitió el aviso"
echo "✅ lo repitió porque no tocó 👍"
adb shell dumpsys power | grep -q "mWakefulness=Awake" || fail "la pantalla no se prendió"
adb shell dumpsys activity activities | grep -i "ResumedActivity" | grep -q "$PKG" || fail "el aviso no apareció en pantalla"
echo "✅ se prendió la pantalla y apareció el aviso"

# Tocar 👍 termina el aviso
js 'const r=currentAlert&&currentAlert.native&&currentAlert.occ.a.name;closeAlert();"cerrado "+r'
wait_log "cerrado Lavarse los dientes" 10 || fail "la web no mostró el aviso correcto"
wait_log "fin del aviso" 10 || fail "el aviso no terminó al tocar el botón"
echo "✅ el botón termina el aviso"

# Tras reiniciar el proceso por un cambio de hora, la próxima alarma sigue puesta
adb shell dumpsys alarm | grep -q "$PKG" || fail "no quedó puesta la alarma siguiente"
echo "✅ quedó puesta la alarma de mañana"

# Revisión en segundo plano
adb shell input keyevent KEYCODE_HOME; sleep 2
adb shell cmd jobscheduler run -f $PKG 1
wait_log "revisión terminada" 75 || fail "la revisión en segundo plano no terminó"
echo "✅ revisa cambios en segundo plano"
log | grep -q "FATAL" && fail "la app se cerró por un error"
log > prueba/registro.txt
echo "TODO BIEN"
