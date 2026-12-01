/* ================================================================
   BIOLearn — biolearn_estudiante_actividades.js
   Actividades del estudiante conectadas al backend (migración 012): las de las lecciones activas de sus cursos
   con acceso, ordenadas por su fecha límite (la de su prórroga si el docente le dio una).
   - Entrega: sube el archivo (PDF, PNG o JPG de máximo 10 MB) con POST /api/archivos y lo envía con
     PUT /api/estudiante/actividades/{id}/entrega. Puede reemplazarlo mientras no esté calificado o si el
     docente se lo devolvió para corregir.
   - Ve su nota, la retroalimentación y las sugerencias del docente.
   Usa pedirApiEst, authHeadersEst, API_BASE y urlEst de biolearn_estudiante_inscripciones.js (se cargan después,
   pero estas funciones solo se llaman al dibujar).
================================================================ */
/* Listas del editor enriquecido dentro de las instrucciones (sin esto las viñetas quedaban sobre el borde). */
(function () {
  if (document.getElementById('act-html-estilos')) return;
  const s = document.createElement('style');
  s.id = 'act-html-estilos';
  s.textContent = '.act-html ul,.act-html ol{padding-left:22px;margin:6px 0}.act-html li{margin:2px 0}.act-html img{max-width:100%;height:auto}';
  document.head.appendChild(s);
})();

let ACT_ARCHIVO_TMP = {};       // idActividad → { url, nombre, kb }
let ACT_FILTRO_GLOBAL = 'pendientes';
let EST_ACTIVIDADES = [];
let ACT_CURSO_FILTRO = '';
let ACT_EST_REENTREGA = {};     // idActividad → true si el estudiante abrió el formulario para reemplazar su entrega

const ACT_TIPO_EST = { tarea: 'Tarea', proyecto: 'Proyecto', investigacion: 'Investigación', ejercicio: 'Ejercicio', otro: 'Otro' };

function fmtFechaActEst(iso) {
  if (!iso) return '—';
  return new Date(iso).toLocaleString('es-CO', { day: '2-digit', month: 'short', year: 'numeric', hour: 'numeric', minute: '2-digit' });
}
function numActEst(n) { return Number(n || 0).toLocaleString('es-CO', { maximumFractionDigits: 2 }); }

/** Estado que ve el estudiante: pendiente, por_iniciar, vencida, entregada, devuelta, calificada, rechazada o cerrada. */
function estadoActividadEst(a) {
  if (a.miEntrega) return a.miEntrega.estado === 'revisada' ? 'calificada' : a.miEntrega.estado;
  if (!a.disponible) return 'por_iniciar';
  if (a.estado === 'cerrada') return 'cerrada';
  return a.vencida && !a.puedeEntregar ? 'vencida' : 'pendiente';
}
const ACT_PILL_EST = {
  pendiente: ['Pendiente', 'pill-ambar'], por_iniciar: ['Aún no disponible', 'pill-gris'], vencida: ['Plazo vencido', 'pill-clay'],
  entregada: ['Entregada · por calificar', 'pill-azul'], devuelta: ['Devuelta para corregir', 'pill-ambar'],
  calificada: ['Calificada', 'pill-verde'], rechazada: ['Rechazada', 'pill-clay'], cerrada: ['Cerrada', 'pill-gris']
};
function pillActEst(e) { const p = ACT_PILL_EST[e] || [e, 'pill-gris']; return '<span class="pill ' + p[1] + '">' + esc(p[0]) + '</span>'; }

function diasParaEst(iso) {
  const ms = new Date(iso) - new Date();
  if (ms < 0) return null;
  const h = Math.floor(ms / 3600000);
  if (h < 24) return h <= 1 ? 'vence en menos de 2 horas' : 'vence en ' + h + ' horas';
  const d = Math.floor(h / 24);
  return d === 1 ? 'queda 1 día' : 'quedan ' + d + ' días';
}

function actividadCardHTML(a) {
  const estado = estadoActividadEst(a);
  const restante = a.miFechaLimite && !a.miEntrega ? diasParaEst(a.miFechaLimite) : null;
  let html = '<div class="card mb-14 est-actividad" data-nombre="' + esc(a.nombre) + '" data-id="' + a.id + '">' +
    '<div class="flex justify-between items-start mb-8 gap-8"><div><span style="display:inline-flex;align-items:center;gap:6px;background:var(--amber-soft);color:#8A611E;font-size:12px;font-weight:700;padding:4px 10px;border-radius:20px;margin-bottom:8px">✏️ ' + esc(ACT_TIPO_EST[a.tipo] || a.tipo) + '</span>' +
    '<h3 style="font-size:18px;margin:0">' + esc(a.nombre) + '</h3>' +
    '<div class="text-sm muted" style="margin-top:4px">' + esc(a.curso) + ' · ' + esc(a.leccion) + '</div></div>' + pillActEst(estado) + '</div>' +
    '<div class="flex gap-14 flex-wrap text-sm muted mb-14 act-fechas">' +
    (a.disponible ? '' : '<span>🔓 Disponible desde ' + fmtFechaActEst(a.fechaDisponible) + '</span>') +
    '<span>📅 Vence ' + fmtFechaActEst(a.miFechaLimite) + (restante ? ' · <strong style="color:' + (/horas|1 día/.test(restante) ? 'var(--clay)' : 'var(--ink-soft)') + '">' + restante + '</strong>' : '') + '</span>' +
    '<span>⭐ Valor: ' + numActEst(a.puntajeMaximo) + ' pts</span>' + (a.permiteEntregaTardia ? '<span>Admite entrega tardía</span>' : '') + '</div>';
  if (a.miProrroga) {
    html += '<div class="act-prorroga" style="background:var(--blue-soft);border-radius:10px;padding:10px 14px;margin-bottom:14px;font-size:13px">⏳ Tu docente te dio plazo hasta el <strong>' + fmtFechaActEst(a.miProrroga.fechaLimite) + '</strong>' +
      (a.miProrroga.motivo ? ' · Motivo: ' + esc(a.miProrroga.motivo) : '') + '</div>';
  }
  if (a.descripcion) html += '<p class="text-sm" style="margin:0 0 12px">' + esc(a.descripcion) + '</p>';
  if (a.disponible) {
    html += '<div style="background:var(--bone);border-radius:10px;padding:14px;margin-bottom:14px;border-left:4px solid var(--amber)">' +
      '<div class="text-sm" style="font-weight:700;color:#8A611E;text-transform:uppercase;margin-bottom:6px">Instrucciones</div>' +
      '<div class="text-sm act-html" style="margin:0">' + (a.instrucciones || '<span class="muted">Tu docente no agregó instrucciones adicionales.</span>') + '</div>';
    if (a.archivoReferenciaUrl) html += '<div class="flex justify-between items-center" style="background:#fff;border-radius:8px;padding:8px 12px;margin-top:10px"><span class="text-sm">📄 ' + esc(a.archivoReferenciaNombre || 'Archivo de referencia') + '</span>' +
      '<a class="text-sm" style="color:var(--blue);font-weight:700" href="' + esc(urlEst(a.archivoReferenciaUrl)) + '" target="_blank" rel="noopener">Descargar →</a></div>';
    html += '</div>';
  }

  const e = a.miEntrega;
  if (e) {
    html += '<div class="act-mi-entrega" style="background:var(--blue-soft);border-radius:10px;padding:14px;margin-bottom:' + (a.puedeEntregar ? '14px' : '0') + '">' +
      '<div class="text-sm" style="font-weight:700;color:var(--blue-deep);margin-bottom:6px">Tu entrega</div>' +
      '<div class="text-sm flex items-center gap-6 mb-8 flex-wrap">📄 <a href="' + esc(urlEst(e.archivoUrl)) + '" target="_blank" rel="noopener">' + esc(e.nombreArchivo) + '</a> · ' + fmtFechaActEst(e.fechaEntrega) +
      (e.esTardia ? ' <strong style="color:var(--clay)">(tardía)</strong>' : '') + '</div>' +
      (e.comentarioEstudiante ? '<p class="text-sm muted" style="margin:0 0 8px">Tu comentario: ' + esc(e.comentarioEstudiante) + '</p>' : '');
    if (e.estado === 'entregada') {
      html += '<p class="text-sm muted" style="margin:0">Tu docente aún no ha calificado esta entrega.' + (a.puedeEntregar ? ' Si te equivocaste de archivo, puedes reemplazarlo.' : '') + '</p>';
    } else {
      if (e.calificacion != null) html += '<div class="act-nota" style="font-size:20px;font-weight:800;color:var(--blue-deep);margin-bottom:6px">' + numActEst(e.calificacion) + ' / ' + numActEst(a.puntajeMaximo) + '</div>';
      if (e.estado === 'devuelta') html += '<p class="text-sm" style="margin:0 0 6px;color:#8A611E;font-weight:700">🔄 Tu docente te pide corregirla y volver a entregarla.</p>';
      html += '<div class="text-sm" style="font-weight:700;margin-bottom:4px">Retroalimentación del docente' + (e.revisor ? ' (' + esc(e.revisor) + ')' : '') + ':</div><p class="text-sm" style="margin:0">' + esc(e.comentarioRevisor || '—') + '</p>' +
        (e.sugerencias ? '<p class="text-sm muted" style="margin-top:6px"><strong>Sugerencias:</strong> ' + esc(e.sugerencias) + '</p>' : '');
    }
    html += '</div>';
  }

  const mostrarFormulario = a.puedeEntregar && (!e || e.estado === 'devuelta' || ACT_EST_REENTREGA[a.id]);
  if (a.puedeEntregar && e && e.estado === 'entregada' && !ACT_EST_REENTREGA[a.id]) {
    html += '<div class="flex justify-end"><button class="btn btn-ghost btn-sm" onclick="ACT_EST_REENTREGA[' + a.id + ']=true;pintarActividadesEst()">🔁 Reemplazar mi entrega</button></div>';
  } else if (mostrarFormulario) {
    const archivo = ACT_ARCHIVO_TMP[a.id];
    const tarde = a.vencida && a.permiteEntregaTardia && !(e && e.estado === 'devuelta');
    html += (tarde ? '<div style="background:var(--amber-soft);border-radius:10px;padding:10px 14px;margin-bottom:12px;font-size:13px">⚠️ El plazo ya pasó: tu entrega quedará marcada como tardía.</div>' : '') +
      '<div class="text-sm" style="font-weight:700;color:var(--blue-deep);margin-bottom:8px">📎 ' + (e ? 'Nuevo archivo de entrega' : 'Adjuntar archivo de entrega') + '</div>' +
      '<div onclick="subirArchivoEntrega(' + a.id + ')" class="act-zona-archivo" style="border:2px dashed var(--line);border-radius:12px;padding:24px 20px;text-align:center;margin-bottom:14px;cursor:pointer">' +
      (archivo ? '<div style="font-size:13.5px;font-weight:700">📄 ' + esc(archivo.nombre) + '</div><div class="text-sm muted" style="margin-top:4px">Haz clic para cambiarlo</div>' :
        '<div style="font-size:28px;margin-bottom:6px">📁</div><div style="font-weight:700;font-size:13.5px">Haz clic para seleccionar tu archivo</div><div class="text-sm muted" style="margin-top:4px">PDF, PNG o JPG · Máx. 10 MB</div>') +
      '</div>' +
      '<div class="campo"><label for="act-comentario-' + a.id + '">Comentario para el docente (opcional)</label><textarea id="act-comentario-' + a.id + '" rows="2" maxlength="2000" placeholder="Agrega un mensaje o aclaración sobre tu entrega..."></textarea></div>' +
      '<div class="flex justify-end gap-8">' + (ACT_EST_REENTREGA[a.id] ? '<button class="btn btn-ghost" onclick="delete ACT_EST_REENTREGA[' + a.id + '];delete ACT_ARCHIVO_TMP[' + a.id + '];pintarActividadesEst()">Cancelar</button>' : '') +
      '<button class="btn btn-primary" id="act-entregar-' + a.id + '" onclick="entregarActividad(' + a.id + ')" ' + (!archivo ? 'disabled' : '') + '>📤 ' + (e ? 'Enviar de nuevo' : 'Entregar') + '</button></div>';
  } else if (!a.puedeEntregar && a.motivoNoEntrega && !(e && e.estado !== 'entregada')) {
    html += '<div class="empty-state act-no-entrega" style="margin-top:' + (e ? '12px' : '0') + '">' + esc(a.motivoNoEntrega) + '</div>';
  }
  html += '</div>';
  return html;
}

function subirArchivoEntrega(actId) {
  const input = document.createElement('input');
  input.type = 'file'; input.accept = '.pdf,.png,.jpg,.jpeg';
  input.onchange = async function () {
    const f = input.files && input.files[0];
    if (!f) return;
    if (f.size > 10 * 1024 * 1024) { toast(f.name + ' supera el tamaño máximo de 10 MB', true); return; }
    try {
      toast('Subiendo ' + f.name + '...');
      const fd = new FormData(); fd.append('archivo', f);
      const h = authHeadersEst(); if (!h) return; delete h['Content-Type'];
      const r = await fetch(API_BASE + '/api/archivos', { method: 'POST', headers: h, body: fd });
      const data = await r.json().catch(() => ({}));
      if (!r.ok) throw new Error((data.mensaje || 'No se pudo subir el archivo') + (data.detalles && data.detalles.length ? ' (' + data.detalles.join('; ') + ')' : ''));
      ACT_ARCHIVO_TMP[actId] = { url: data.url, nombre: f.name, kb: Math.max(1, Math.round(f.size / 1024)) };
      pintarActividadesEst();
      toast('Archivo listo; pulsa «Entregar» para enviarlo');
    } catch (err) { toast(err.message, true); }
  };
  input.click();
}

async function entregarActividad(actId) {
  const archivo = ACT_ARCHIVO_TMP[actId];
  if (!archivo) { toast('Adjunta primero el archivo de tu entrega', true); return; }
  const comentarioEl = document.getElementById('act-comentario-' + actId);
  const boton = document.getElementById('act-entregar-' + actId);
  if (boton) boton.disabled = true;
  try {
    const a = await pedirApiEst('PUT', '/api/estudiante/actividades/' + actId + '/entrega', {
      archivoUrl: archivo.url, nombreArchivo: archivo.nombre, tamanioKb: archivo.kb, comentario: comentarioEl ? comentarioEl.value.trim() : ''
    });
    delete ACT_ARCHIVO_TMP[actId]; delete ACT_EST_REENTREGA[actId];
    const i = EST_ACTIVIDADES.findIndex(x => x.id === a.id);
    if (i >= 0) EST_ACTIVIDADES[i] = a;
    pintarActividadesEst();
    if (typeof pintarActividadesLeccionEst === 'function' && document.getElementById('est-leccion-actividades')) pintarActividadesLeccionEst();
    toast(a.miEntrega && a.miEntrega.esTardia ? 'Entrega enviada (tardía) · tu docente la revisará' : 'Actividad entregada · tu docente la revisará pronto');
  } catch (err) { toast(err.message, true); if (boton) boton.disabled = false; }
}

/* ---------------------------------------------------------------- vista «Actividades» */
function renderActividades(cont) {
  EST_ACT_LECCION_ID = null;   // al volver a la lección se recargan (pudo entregar desde aquí)
  cont.innerHTML = '<div class="section-header"><div><h2>Actividades</h2><p class="subtitle">Tareas de tus cursos, ordenadas por la fecha en que vencen</p></div></div>' +
    '<div id="act-est-filtros"></div><div id="act-est-lista"><div class="card muted" style="padding:30px;text-align:center">Cargando tus actividades…</div></div>';
  pedirApiEst('GET', '/api/estudiante/actividades').then(lista => {
    EST_ACTIVIDADES = lista || [];
    pintarActividadesEst();
  }).catch(err => { document.getElementById('act-est-lista').innerHTML = '<div class="empty-state">' + esc(err.message) + '</div>'; });
}

const ACT_FILTROS_EST = [
  ['pendientes', 'Por entregar', a => ['pendiente', 'devuelta'].includes(estadoActividadEst(a))],
  ['entregadas', 'Entregadas', a => estadoActividadEst(a) === 'entregada'],
  ['calificadas', 'Calificadas', a => ['calificada', 'rechazada'].includes(estadoActividadEst(a))],
  ['todas', 'Todas', () => true]
];

function pintarActividadesEst() {
  const filtros = document.getElementById('act-est-filtros');
  const lista = document.getElementById('act-est-lista');
  if (!filtros || !lista) return;
  const cursos = [...new Map(EST_ACTIVIDADES.map(a => [a.idCurso, a.curso])).entries()];
  const delCurso = EST_ACTIVIDADES.filter(a => !ACT_CURSO_FILTRO || String(a.idCurso) === String(ACT_CURSO_FILTRO));
  let html = '<div class="flex gap-8 flex-wrap items-center" style="margin-bottom:18px">';
  ACT_FILTROS_EST.forEach(([key, label, f]) => {
    const activo = ACT_FILTRO_GLOBAL === key;
    html += '<button onclick="setFiltroActividadGlobal(\'' + key + '\')" style="padding:7px 14px;border-radius:20px;font-size:13px;font-weight:700;cursor:pointer;border:1px solid ' + (activo ? 'var(--blue)' : 'var(--line)') + ';background:' + (activo ? 'var(--blue-soft)' : 'transparent') + ';color:' + (activo ? 'var(--blue-deep)' : 'var(--ink-soft)') + '">' + label + ' (' + delCurso.filter(f).length + ')</button>';
  });
  if (cursos.length > 1) {
    html += '<select onchange="ACT_CURSO_FILTRO=this.value;pintarActividadesEst()" style="width:auto;margin-left:auto"><option value="">Todos mis cursos</option>' +
      cursos.map(([id, nombre]) => '<option value="' + id + '"' + (String(id) === String(ACT_CURSO_FILTRO) ? ' selected' : '') + '>' + esc(nombre) + '</option>').join('') + '</select>';
  }
  filtros.innerHTML = html + '</div>';
  const f = (ACT_FILTROS_EST.find(x => x[0] === ACT_FILTRO_GLOBAL) || ACT_FILTROS_EST[3])[2];
  const visibles = delCurso.filter(f);
  lista.innerHTML = visibles.length ? visibles.map(actividadCardHTML).join('')
    : '<div class="empty-state">' + (EST_ACTIVIDADES.length ? 'No hay actividades en este filtro.' : 'Tus cursos todavía no tienen actividades.') + '</div>';
}
function setFiltroActividadGlobal(f) { ACT_FILTRO_GLOBAL = f; pintarActividadesEst(); }

/** Desde una lección: abre «Actividades» con esa actividad a la vista. */
function irAActividadEst(id) {
  ACT_FILTRO_GLOBAL = 'todas'; ACT_CURSO_FILTRO = '';
  goTo('actividades');
  setTimeout(function esperar() {
    const card = document.querySelector('.est-actividad[data-id="' + id + '"]');
    if (card) { card.scrollIntoView({ behavior: 'smooth', block: 'start' }); card.style.boxShadow = '0 0 0 3px var(--amber)'; }
    else if (!document.getElementById('act-est-lista') || /Cargando/.test(document.getElementById('act-est-lista').textContent)) setTimeout(esperar, 250);
  }, 250);
}

/* ---------------------------------------------------------------- actividades dentro de la lección */
let EST_ACT_LECCION = [];
let EST_ACT_LECCION_ID = null;   // lección cuyas actividades están cargadas (no se piden de nuevo en cada repintado)
function htmlActividadesLeccionEst() { return '<div id="est-leccion-actividades"></div>'; }

function cargarActividadesLeccionEst(l) {
  pedirApiEst('GET', '/api/estudiante/cursos/' + l.idCurso + '/actividades').then(lista => {
    EST_ACT_LECCION = (lista || []).filter(a => a.idLeccion === l.id);
    pintarActividadesLeccionEst();
  }).catch(() => { EST_ACT_LECCION = []; });
}

function pintarActividadesLeccionEst() {
  const cont = document.getElementById('est-leccion-actividades');
  if (!cont) return;
  if (!EST_ACT_LECCION.length) { cont.innerHTML = ''; return; }
  cont.innerHTML = '<div class="text-sm" style="font-weight:700;color:var(--ink-soft);text-transform:uppercase;letter-spacing:.3px;margin:22px 0 10px">✏️ Actividades de esta lección</div>' +
    EST_ACT_LECCION.map(a => {
      const est = estadoActividadEst(a);
      return '<div class="flex items-center gap-14 flex-wrap est-leccion-actividad" style="background:var(--panel);border-radius:12px;border:1px solid var(--line);border-left:4px solid var(--amber);padding:12px 16px;margin-bottom:10px">' +
        '<div style="flex:1;min-width:180px"><div style="font-weight:600">' + esc(a.nombre) + '</div><div class="text-sm muted">Vence ' + fmtFechaActEst(a.miFechaLimite) +
        (a.miEntrega && a.miEntrega.calificacion != null ? ' · Nota ' + numActEst(a.miEntrega.calificacion) + ' / ' + numActEst(a.puntajeMaximo) : '') + '</div></div>' +
        pillActEst(est) + '<button class="btn btn-ghost btn-sm" onclick="irAActividadEst(' + a.id + ')">' + (['pendiente', 'devuelta'].includes(est) ? 'Entregar →' : 'Ver →') + '</button></div>';
    }).join('');
}
