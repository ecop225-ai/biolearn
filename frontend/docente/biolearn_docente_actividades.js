/* ================================================================
   BIOLearn — biolearn_docente_actividades.js
   Actividades conectadas al backend (migración 012). Conserva la interfaz del prototipo (tarjeta por
   actividad, enunciado, entregas con calificación y retroalimentación, vista previa «como estudiante») y agrega:
   - Ampliar plazo para todo el curso, con motivo (queda en el historial y se avisa a los estudiantes).
   - Prórroga para un estudiante puntual (incapacidad, calamidad…), con motivo.
   - Seguimiento por estudiante: fecha límite que le aplica y estado de su entrega.
   Reglas del backend: titular y colaboradores gestionan y califican; los invitados solo consultan.
   Nada se borra: la actividad se cierra (ya no recibe entregas) o se desactiva (los estudiantes no la ven).
   Usa pedirApi, subirArchivoDocente, urlCompleta, cargarCursosDocente y DOC_CURSOS de biolearn_docente_contenido.js.
================================================================ */
/* Listas del editor enriquecido dentro de las instrucciones (sin esto las viñetas quedaban sobre el borde). */
(function () {
  if (document.getElementById('act-html-estilos')) return;
  const s = document.createElement('style');
  s.id = 'act-html-estilos';
  s.textContent = '.act-html ul,.act-html ol{padding-left:22px;margin:6px 0}.act-html li{margin:2px 0}.act-html img{max-width:100%;height:auto}';
  document.head.appendChild(s);
})();

let ACT_LISTA = [];
let ACT_LECCIONES = [];
let ACT_DET = {};            // idActividad → detalle (entregas, prórrogas, historial, estudiantes)
let ACT_ABIERTA = {};        // idActividad → pestaña abierta: 'entregas' | 'estudiantes' | 'historial'
let ACT_FILTRO = {};         // idActividad → 'todas' | 'pendientes' | 'calificadas'
let ACT_EDITABLE = false;

const ACT_TIPO_LABEL = { tarea: 'Tarea', proyecto: 'Proyecto', investigacion: 'Investigación', ejercicio: 'Ejercicio', otro: 'Otro' };
const ACT_ESTADO_ENTREGA = {
  sin_entregar: ['Sin entregar', 'pill-clay'], entregada: ['Pendiente de calificar', 'pill-ambar'],
  revisada: ['Calificada', 'pill-verde'], devuelta: ['Devuelta para corregir', 'pill-azul'], rechazada: ['Rechazada', 'pill-clay']
};

function fmtFechaAct(iso) {
  if (!iso) return '—';
  return new Date(iso).toLocaleString('es-CO', { day: '2-digit', month: 'short', year: 'numeric', hour: 'numeric', minute: '2-digit' });
}
function valorFechaInput(iso) { return iso ? String(iso).slice(0, 16) : ''; }
function numAct(n) { return Number(n || 0).toLocaleString('es-CO', { maximumFractionDigits: 2 }); }
function pillEntrega(estado) { const p = ACT_ESTADO_ENTREGA[estado] || [estado, 'pill-gris']; return '<span class="pill ' + p[1] + '">' + esc(p[0]) + '</span>'; }
function pillEstadoActividad(estado) {
  const m = { activa: ['Recibe entregas', 'pill-verde'], cerrada: ['Cerrada', 'pill-gris'], inactiva: ['Inactiva · oculta', 'pill-ambar'] }[estado] || [estado, 'pill-gris'];
  return '<span class="pill ' + m[1] + '">' + esc(m[0]) + '</span>';
}
function actividadLista(id) { return ACT_LISTA.find(a => a.id === Number(id)); }

/* ---------------------------------------------------------------- vista */
function pickerActividadesHTML(cursoId, leccionId) {
  return '<div class="context-picker">' +
    '<select id="doc-act-curso" onchange="setCtx(\'act\',\'curso\',this.value)"><option value="">Selecciona un curso</option>' +
    DOC_CURSOS.map(c => '<option value="' + c.id + '"' + (String(c.id) === String(cursoId) ? ' selected' : '') + '>' + esc(c.nombre) + '</option>').join('') + '</select>' +
    '<select id="doc-act-leccion" onchange="setCtx(\'act\',\'leccion\',this.value)"' + (!cursoId ? ' disabled' : '') + '>' +
    '<option value="">' + (cursoId ? 'Selecciona una lección' : 'Primero elige un curso') + '</option>' +
    ACT_LECCIONES.map((l, i) => '<option value="' + l.id + '"' + (String(l.id) === String(leccionId) ? ' selected' : '') + '>' + (i + 1) + '. ' + esc(l.nombre) + '</option>').join('') +
    '</select></div>';
}

function renderActividades(cont) {
  const cursoId = window.ctx_act_curso || '', leccionId = window.ctx_act_leccion || '';
  cont.innerHTML = '<div class="section-header"><div><h2>Actividades</h2><p class="subtitle">Crea tareas, amplía plazos cuando algo retrase la formación, revisa las entregas y califica con retroalimentación.</p></div>' +
    '<button class="btn btn-primary" id="doc-act-nueva" onclick="abrirModalActividad()" style="display:none">+ Nueva actividad</button></div>' +
    '<div id="doc-act-picker"></div><p class="context-hint" id="doc-act-info"></p><div id="doc-act-lista"></div>';
  renderModalActividad(); renderModalActividadPreview(); renderModalPlazo(); renderModalProrroga();
  cargarCursosDocente().then(async () => {
    ACT_LECCIONES = [];
    if (cursoId && cursoActualDoc(cursoId)) {
      ACT_LECCIONES = (await pedirApi('GET', '/api/cursos/' + cursoId + '/lecciones')).filter(l => l.estado !== 'archivada');
    }
    document.getElementById('doc-act-picker').innerHTML = pickerActividadesHTML(cursoId, leccionId);
    if (!leccionId) { document.getElementById('doc-act-lista').innerHTML = '<div class="empty-state">Selecciona un curso y una lección para ver o crear actividades.</div>'; return; }
    await cargarActividadesDocente();
  }).catch(err => { document.getElementById('doc-act-lista').innerHTML = '<div class="empty-state">' + esc(err.message) + '</div>'; });
}

async function cargarActividadesDocente() {
  const c = cursoActualDoc(window.ctx_act_curso);
  const l = ACT_LECCIONES.find(x => String(x.id) === String(window.ctx_act_leccion));
  ACT_EDITABLE = !!(c && c.puedeEditarContenido);
  document.getElementById('doc-act-nueva').style.display = ACT_EDITABLE ? '' : 'none';
  document.getElementById('doc-act-info').innerHTML = (l ? 'Lección ' + esc(l.estado) + (l.estado !== 'activa' ? ' · los estudiantes verán sus actividades cuando la lección esté activa' : '') : '') +
    (c && !c.puedeEditarContenido ? ' · <span style="color:var(--clay)">Solo lectura</span>' : '');
  try {
    ACT_LISTA = await pedirApi('GET', '/api/lecciones/' + window.ctx_act_leccion + '/actividades');
    await Promise.all(Object.keys(ACT_ABIERTA).filter(id => actividadLista(id)).map(id => cargarDetalleActividad(id)));
    pintarActividadesDocente();
  } catch (err) { document.getElementById('doc-act-lista').innerHTML = '<div class="empty-state">' + esc(err.message) + '</div>'; }
}

async function cargarDetalleActividad(id) { ACT_DET[id] = await pedirApi('GET', '/api/actividades/' + id); return ACT_DET[id]; }

function pintarActividadesDocente() {
  const lista = document.getElementById('doc-act-lista');
  if (!lista) return;
  if (!ACT_LISTA.length) { lista.innerHTML = '<div class="empty-state">Esta lección aún no tiene actividades.' + (ACT_EDITABLE ? ' Crea la primera con «+ Nueva actividad».' : '') + '</div>'; return; }
  lista.innerHTML = ACT_LISTA.map(a => actividadDocenteHTML(a)).join('');
}

function actividadDocenteHTML(a) {
  const abierta = ACT_ABIERTA[a.id];
  const det = ACT_DET[a.id];
  let html = '<div class="card mb-14 doc-actividad" data-nombre="' + esc(a.nombre) + '" style="background:var(--bone)' + (a.estado === 'inactiva' ? ';opacity:.75' : '') + '">';
  html += '<div class="flex justify-between items-start mb-4 flex-wrap gap-8"><div class="flex gap-8 flex-wrap"><span class="pill pill-ambar">✏️ ' + esc(ACT_TIPO_LABEL[a.tipo] || a.tipo) + '</span>' + pillEstadoActividad(a.estado) + '</div>' +
    '<div class="flex gap-8 flex-wrap"><button class="btn btn-ghost btn-xs" onclick="abrirModalActividadPreview(' + a.id + ')">👁 Ver como estudiante</button>' +
    (ACT_EDITABLE ? '<button class="btn btn-ghost btn-xs" onclick="abrirModalActividad(' + a.id + ')" title="Editar">✏️ Editar</button>' : '') + '</div></div>';
  html += '<h3 style="font-size:20px;margin:8px 0 6px">' + esc(a.nombre) + '</h3>';
  if (a.descripcion) html += '<p class="text-sm muted" style="margin:0 0 8px">' + esc(a.descripcion) + '</p>';
  html += '<div class="flex gap-14 flex-wrap text-sm muted mb-14 act-resumen">' +
    '<span>📅 Vence ' + fmtFechaAct(a.fechaLimite) + (a.plazoAmpliado ? ' <span class="pill pill-azul" title="El plazo general se amplió; mira el historial">Plazo ampliado</span>' : '') + '</span>' +
    (a.fechaDisponible ? '<span>🔓 Disponible desde ' + fmtFechaAct(a.fechaDisponible) + '</span>' : '') +
    '<span>⭐ Valor: ' + numAct(a.puntajeMaximo) + ' pts</span>' +
    '<span>' + (a.permiteEntregaTardia ? 'Admite entregas tardías' : 'Sin entregas tardías') + '</span>' +
    '<span>📥 ' + a.totalEntregas + ' entrega(s)</span>' +
    (a.sinCalificar > 0 ? '<span class="pill pill-ambar">' + a.sinCalificar + ' sin calificar</span>' : '') + '</div>';

  if (ACT_EDITABLE) {
    html += '<div class="flex gap-8 flex-wrap mb-14">' +
      (a.estado !== 'inactiva' ? '<button class="btn btn-ghost btn-sm" onclick="abrirModalPlazo(' + a.id + ')">🗓 Ampliar plazo</button>' +
        '<button class="btn btn-ghost btn-sm" onclick="abrirModalProrroga(' + a.id + ')">⏳ Prórroga a un estudiante</button>' : '') +
      (a.estado === 'activa' ? '<button class="btn btn-ghost btn-sm" onclick="cambiarEstadoActividad(' + a.id + ',\'cerrada\')">🔒 Cerrar entregas</button>' : '') +
      (a.estado === 'cerrada' ? '<button class="btn btn-amber btn-sm" onclick="cambiarEstadoActividad(' + a.id + ',\'activa\')">🔓 Reabrir entregas</button>' : '') +
      (a.estado !== 'inactiva' ? '<button class="btn btn-ghost btn-sm" style="color:var(--clay)" onclick="cambiarEstadoActividad(' + a.id + ',\'inactiva\')">Desactivar</button>'
        : '<button class="btn btn-amber btn-sm" onclick="cambiarEstadoActividad(' + a.id + ',\'activa\')">Activar</button>') +
      '</div>';
  }

  html += '<button class="btn btn-ghost btn-sm act-toggle" onclick="toggleDetalleActividad(' + a.id + ')">' + (abierta ? 'Ocultar entregas y estudiantes ▲' : '📥 Ver entregas, estudiantes y plazos ▼') + '</button>';
  if (abierta) html += '<div style="margin-top:14px">' + (det ? detalleActividadHTML(det, abierta) : '<div class="empty-state">Cargando...</div>') + '</div>';
  html += '</div>';
  return html;
}

function detalleActividadHTML(a, pestana) {
  let html = '<div class="flex gap-8" style="background:var(--panel);border:1px solid var(--line);border-radius:12px;padding:8px;margin-bottom:14px;width:fit-content;flex-wrap:wrap">';
  [['entregas', '📥 Entregas (' + a.entregas.length + ')'], ['estudiantes', '👥 Estudiantes y prórrogas (' + a.estudiantes.length + ')'], ['historial', '🗓 Historial de plazos (' + a.cambiosPlazo.length + ')']].forEach(([k, label]) => {
    const activo = pestana === k;
    html += '<button onclick="cambiarPestanaActividad(' + a.id + ',\'' + k + '\')" style="padding:7px 14px;border-radius:8px;font-size:12.5px;font-weight:700;cursor:pointer;border:none;background:' + (activo ? 'var(--blue-soft)' : 'transparent') + ';color:' + (activo ? 'var(--blue)' : 'var(--ink-soft)') + '">' + label + '</button>';
  });
  html += '</div>';
  if (pestana === 'estudiantes') return html + estudiantesActividadHTML(a);
  if (pestana === 'historial') return html + historialPlazosHTML(a);
  return html + entregasActividadHTML(a);
}

function entregasActividadHTML(a) {
  const filtro = ACT_FILTRO[a.id] || 'todas';
  const pendientes = a.entregas.filter(e => e.estado === 'entregada');
  const calificadas = a.entregas.filter(e => e.estado !== 'entregada');
  const lista = filtro === 'pendientes' ? pendientes : filtro === 'calificadas' ? calificadas : a.entregas;
  let html = '<div class="flex gap-8 flex-wrap mb-14">';
  [['todas', 'Todas (' + a.entregas.length + ')'], ['pendientes', 'Pendientes (' + pendientes.length + ')'], ['calificadas', 'Revisadas (' + calificadas.length + ')']].forEach(([k, label]) => {
    const activo = filtro === k;
    html += '<button onclick="setFiltroActividad(' + a.id + ',\'' + k + '\')" style="padding:6px 12px;border-radius:20px;font-size:12.5px;font-weight:700;cursor:pointer;border:1px solid ' + (activo ? 'var(--blue)' : 'var(--line)') + ';background:' + (activo ? 'var(--blue-soft)' : 'transparent') + ';color:' + (activo ? 'var(--blue)' : 'var(--ink-soft)') + '">' + label + '</button>';
  });
  html += '</div>';
  if (!lista.length) return html + '<div class="empty-state">' + (a.entregas.length ? 'No hay entregas en este filtro.' : 'Todavía no hay entregas.') + '</div>';
  lista.forEach(e => {
    const iniciales = (e.estudiante || '?').split(' ').map(p => p[0]).slice(0, 2).join('');
    html += '<div class="card mb-14 act-entrega" data-estudiante="' + esc(e.estudiante) + '" style="padding:0;overflow:hidden">' +
      '<div class="flex justify-between items-center flex-wrap gap-8" style="padding:14px 18px;background:' + (e.estado === 'entregada' ? 'var(--blue-soft)' : 'transparent') + '">' +
      '<div class="flex items-center gap-10"><div style="width:34px;height:34px;border-radius:50%;background:var(--sage-soft);color:var(--sage);display:flex;align-items:center;justify-content:center;font-weight:700;font-size:13px">' + esc(iniciales) + '</div>' +
      '<span style="font-weight:700;font-size:14.5px">' + esc(e.estudiante) + '</span></div>' +
      '<div class="flex items-center gap-10 flex-wrap">' + pillEntrega(e.estado) +
      '<span class="text-sm muted">Entregada: ' + fmtFechaAct(e.fechaEntrega) + (e.esTardia ? ' <strong style="color:var(--clay)">(tardía)</strong>' : '') + '</span></div></div>';
    html += '<div style="padding:18px">' +
      '<div class="text-sm muted" style="font-weight:700;text-transform:uppercase;margin-bottom:6px">📝 Comentario del estudiante</div>' +
      '<p class="text-sm mb-14">' + esc(e.comentarioEstudiante || 'El estudiante no incluyó comentario, solo el archivo.') + '</p>' +
      '<div class="flex justify-between items-center" style="background:var(--bone);border-radius:10px;padding:10px 14px;margin-bottom:16px">' +
      '<span class="text-sm">📄 ' + esc(e.nombreArchivo) + (e.tamanioKb ? ' <span class="muted">(' + numAct(e.tamanioKb / 1024) + ' MB)</span>' : '') + '</span>' +
      '<a class="text-sm" style="color:var(--blue);font-weight:700" href="' + esc(urlCompleta(e.archivoUrl)) + '" target="_blank" rel="noopener">Ver archivo →</a></div>';
    if (ACT_EDITABLE) {
      const resultado = e.estado === 'devuelta' ? 'devuelta' : e.estado === 'rechazada' ? 'rechazada' : 'aprobada';
      html += '<div class="flex gap-14 flex-wrap"><div style="flex:2;min-width:220px" class="campo"><label for="grade-retro-' + e.id + '">Retroalimentación al estudiante *</label>' +
        '<textarea id="grade-retro-' + e.id + '" rows="2" placeholder="Escribe una retroalimentación constructiva...">' + esc(e.comentarioRevisor || '') + '</textarea></div>' +
        '<div style="width:120px" class="campo"><label for="grade-nota-' + e.id + '">Nota / ' + numAct(a.puntajeMaximo) + '</label><input type="number" id="grade-nota-' + e.id + '" min="0" max="' + a.puntajeMaximo + '" step="0.1" value="' + (e.calificacion != null ? e.calificacion : '') + '"></div></div>' +
        '<div class="campo"><label for="grade-sug-' + e.id + '">Sugerencias de mejora (opcional)</label><textarea id="grade-sug-' + e.id + '" rows="2" placeholder="Ej: Revisa el artículo científico de la lección...">' + esc(e.sugerencias || '') + '</textarea></div>' +
        '<div class="flex justify-between items-center flex-wrap gap-10">' +
        '<select id="grade-estado-' + e.id + '" style="width:auto;min-width:250px">' +
        '<option value="aprobada"' + (resultado === 'aprobada' ? ' selected' : '') + '>✅ Aprobada (queda calificada)</option>' +
        '<option value="devuelta"' + (resultado === 'devuelta' ? ' selected' : '') + '>🔄 Devolver para corregir</option>' +
        '<option value="rechazada"' + (resultado === 'rechazada' ? ' selected' : '') + '>❌ Rechazada</option></select>' +
        '<button class="btn btn-primary" onclick="calificarYNotificar(' + a.id + ',' + e.id + ')">📤 ' + (e.estado === 'entregada' ? 'Calificar y notificar' : 'Actualizar calificación') + '</button></div>' +
        '<p class="text-sm muted" style="margin:8px 0 0">«Devolver para corregir» deja que el estudiante vuelva a entregar, aunque el plazo haya pasado; la nota es opcional.</p>';
    } else if (e.estado !== 'entregada') {
      html += '<p class="text-sm"><strong>Retroalimentación:</strong> ' + esc(e.comentarioRevisor || '—') + '</p>';
    }
    if (e.estado !== 'entregada' && e.fechaRevision) {
      html += '<div style="margin-top:14px;background:var(--sage-soft);border-radius:10px;padding:10px 14px;font-size:12.5px;color:var(--sage)">✓ ' +
        (e.estado === 'devuelta' ? 'Devuelta para corregir' : e.estado === 'rechazada' ? 'Rechazada' : 'Calificada') +
        (e.calificacion != null ? ' con ' + numAct(e.calificacion) + ' / ' + numAct(a.puntajeMaximo) : '') +
        ' el ' + fmtFechaAct(e.fechaRevision) + (e.revisor ? ' por ' + esc(e.revisor) : '') + ' · el estudiante recibió la notificación.</div>';
    }
    html += '</div></div>';
  });
  return html;
}

function estudiantesActividadHTML(a) {
  if (!a.estudiantes.length) return '<div class="empty-state">El curso no tiene estudiantes con acceso todavía.</div>';
  let html = '<p class="text-sm muted" style="margin:0 0 10px">Fecha límite general: <strong>' + fmtFechaAct(a.fechaLimite) + '</strong> · Las prórrogas solo cambian la fecha del estudiante elegido.</p>' +
    '<div class="tabla-wrap" style="overflow-x:auto"><table class="tabla act-estudiantes"><thead><tr><th>Estudiante</th><th>Su fecha límite</th><th>Entrega</th><th>Nota</th>' + (ACT_EDITABLE ? '<th></th>' : '') + '</tr></thead><tbody>';
  a.estudiantes.forEach(s => {
    const p = a.prorrogas.find(x => x.idEstudiante === s.idEstudiante);
    html += '<tr data-estudiante="' + esc(s.estudiante) + '"><td><strong>' + esc(s.estudiante) + '</strong><div class="text-sm muted">' + esc(s.correo || '') + '</div></td>' +
      '<td>' + fmtFechaAct(s.fechaLimite) + (s.conProrroga ? '<div class="text-sm" style="color:var(--blue)">⏳ Prórroga' + (p ? ': ' + esc(p.motivo) : '') + '</div>' : '') + '</td>' +
      '<td>' + pillEntrega(s.estadoEntrega) + '</td><td>' + (s.calificacion != null ? numAct(s.calificacion) + ' / ' + numAct(a.puntajeMaximo) : '—') + '</td>' +
      (ACT_EDITABLE ? '<td style="white-space:nowrap">' + (a.estado !== 'inactiva' && ['sin_entregar', 'entregada', 'devuelta'].includes(s.estadoEntrega)
        ? '<button class="btn btn-ghost btn-xs" onclick="abrirModalProrroga(' + a.id + ',' + s.idEstudiante + ')">' + (s.conProrroga ? 'Cambiar prórroga' : 'Dar prórroga') + '</button>' : '') +
        (s.conProrroga ? ' <button class="btn btn-ghost btn-xs" style="color:var(--clay)" onclick="quitarProrrogaActividad(' + a.id + ',' + s.idEstudiante + ',\'' + esc(s.estudiante).replace(/'/g, '') + '\')">Quitar</button>' : '') + '</td>' : '') +
      '</tr>';
  });
  return html + '</tbody></table></div>';
}

function historialPlazosHTML(a) {
  let html = '<p class="text-sm muted" style="margin:0 0 10px">Cada ampliación del plazo general queda registrada con su motivo y se avisa a los estudiantes.</p>';
  if (!a.cambiosPlazo.length) return html + '<div class="empty-state">La fecha límite no se ha cambiado.</div>';
  return html + a.cambiosPlazo.map(c => '<div class="card mb-8" style="box-shadow:none;padding:12px 14px">' +
    '<div class="text-sm"><strong>' + fmtFechaAct(c.fechaAnterior) + ' → ' + fmtFechaAct(c.fechaNueva) + '</strong></div>' +
    '<div class="text-sm" style="margin-top:4px">Motivo: ' + esc(c.motivo) + '</div>' +
    '<div class="text-sm muted" style="margin-top:4px">' + esc(c.docente || '') + ' · ' + fmtFechaAct(c.cambiadoEn) + '</div></div>').join('');
}

async function toggleDetalleActividad(id) {
  if (ACT_ABIERTA[id]) { delete ACT_ABIERTA[id]; pintarActividadesDocente(); return; }
  ACT_ABIERTA[id] = 'entregas';
  pintarActividadesDocente();
  try { await cargarDetalleActividad(id); pintarActividadesDocente(); }
  catch (err) { toast(err.message, true); delete ACT_ABIERTA[id]; pintarActividadesDocente(); }
}
function cambiarPestanaActividad(id, pestana) { ACT_ABIERTA[id] = pestana; pintarActividadesDocente(); }
function setFiltroActividad(id, key) { ACT_FILTRO[id] = key; pintarActividadesDocente(); }

/** Tras una acción: guarda el detalle que devuelve la API y refresca los contadores de la lista. */
async function refrescarActividad(det) {
  ACT_DET[det.id] = det;
  const i = ACT_LISTA.findIndex(x => x.id === det.id);
  const resumen = { ...det }; delete resumen.entregas; delete resumen.estudiantes; delete resumen.prorrogas; delete resumen.cambiosPlazo;
  if (i >= 0) ACT_LISTA[i] = resumen; else ACT_LISTA.push(resumen);
  pintarActividadesDocente();
}

async function calificarYNotificar(actId, entId) {
  const retro = document.getElementById('grade-retro-' + entId).value.trim();
  const notaTxt = document.getElementById('grade-nota-' + entId).value;
  const resultado = document.getElementById('grade-estado-' + entId).value;
  if (!retro) { toast('Escribe la retroalimentación para el estudiante', true); return; }
  if (notaTxt === '' && resultado !== 'devuelta') { toast('Escribe la nota antes de calificar', true); return; }
  try {
    const det = await pedirApi('PATCH', '/api/entregas/' + entId + '/calificacion', {
      resultado, calificacion: notaTxt === '' ? null : Number(notaTxt), comentario: retro,
      sugerencias: document.getElementById('grade-sug-' + entId).value.trim()
    });
    const e = det.entregas.find(x => x.id === entId);
    await refrescarActividad(det);
    toast((resultado === 'devuelta' ? 'Entrega devuelta a ' : 'Calificación enviada a ') + (e ? e.estudiante : 'el estudiante') + ' y notificada');
  } catch (err) { toast(err.message, true); }
}

async function cambiarEstadoActividad(id, estado) {
  const a = actividadLista(id);
  const hacer = async () => {
    try {
      const det = await pedirApi('PATCH', '/api/actividades/' + id + '/estado', { estado });
      await refrescarActividad(det);
      toast({ activa: 'La actividad vuelve a recibir entregas', cerrada: 'Entregas cerradas', inactiva: 'Actividad desactivada: los estudiantes ya no la ven' }[estado]);
    } catch (err) { toast(err.message, true); }
  };
  if (estado === 'inactiva') confirmarAccion('¿Desactivar <strong>' + esc(a.nombre) + '</strong>? Los estudiantes dejarán de verla; las entregas y notas se conservan y puedes activarla de nuevo.', hacer, 'Desactivar');
  else if (estado === 'cerrada') confirmarAccion('¿Cerrar las entregas de <strong>' + esc(a.nombre) + '</strong>? Nadie podrá entregar, ni siquiera con prórroga, hasta que la reabras o amplíes el plazo.', hacer, 'Cerrar entregas');
  else hacer();
}

/* ---------------------------------------------------------------- crear y editar */
function abrirModalActividad(id) {
  const a = id ? (ACT_DET[id] || actividadLista(id)) : null;
  const disponibleYa = a && (!a.fechaDisponible || new Date(a.fechaDisponible) <= new Date());
  document.getElementById('act-modal-titulo').textContent = a ? 'Editar actividad' : 'Nueva actividad';
  document.getElementById('act-id').value = a ? a.id : '';
  document.getElementById('act-nombre').value = a ? a.nombre : '';
  document.getElementById('act-descripcion').value = a ? (a.descripcion || '') : '';
  setTimeout(function () { rteSetValue('act-instrucciones', a ? (a.instrucciones || '') : ''); }, 0);
  document.getElementById('act-tipo').value = a ? a.tipo : 'tarea';
  document.getElementById('act-fecha-disp').value = a ? valorFechaInput(a.fechaDisponible) : '';
  const limite = document.getElementById('act-fecha-limite');
  limite.value = a ? valorFechaInput(a.fechaLimite) : '';
  limite.disabled = !!disponibleYa;
  document.getElementById('act-fecha-limite-hint').textContent = disponibleYa
    ? 'Los estudiantes ya ven esta actividad: cambia la fecha con «🗓 Ampliar plazo» (queda el motivo y se les avisa).' : '';
  document.getElementById('act-puntaje').value = a ? a.puntajeMaximo : 10;
  document.getElementById('act-tardia').checked = a ? !!a.permiteEntregaTardia : false;
  window._actArchivo = a && a.archivoReferenciaUrl ? { url: a.archivoReferenciaUrl, nombre: a.archivoReferenciaNombre } : null;
  pintarArchivoReferencia();
  abrirModal('modal-actividad');
}

function pintarArchivoReferencia() {
  const f = window._actArchivo;
  document.getElementById('act-archivo-label').innerHTML = f
    ? '<span style="display:inline-flex;align-items:center;gap:6px;background:var(--bone);border:1px solid var(--line);border-radius:20px;padding:4px 10px;font-size:12px;margin-top:6px">📎 ' + esc(f.nombre) +
      ' <button type="button" class="btn-text" style="background:none;border:0;cursor:pointer;color:var(--clay)" onclick="window._actArchivo=null;pintarArchivoReferencia()" title="Quitar">✕</button></span>' : '';
}

function subirArchivoActividad() {
  const input = document.createElement('input');
  input.type = 'file'; input.accept = '.pdf,.png,.jpg,.jpeg';
  input.onchange = async function () {
    const f = input.files && input.files[0];
    if (!f) return;
    if (f.size > 10 * 1024 * 1024) { toast(f.name + ' supera el límite de 10 MB', true); return; }
    try {
      toast('Subiendo ' + f.name + '...');
      window._actArchivo = { url: await subirArchivoDocente(f), nombre: f.name };
      pintarArchivoReferencia();
    } catch (err) { toast(err.message, true); }
  };
  input.click();
}

function renderModalActividad() {
  if (document.getElementById('modal-actividad')) return;
  const div = document.createElement('div');
  div.innerHTML =
    '<div class="modal-overlay" id="modal-actividad"><div class="modal grande"><div class="modal-header"><h3 id="act-modal-titulo">Nueva actividad</h3><button class="modal-close" onclick="cerrarModal(\'modal-actividad\')">✕</button></div>' +
    '<div class="modal-body"><input type="hidden" id="act-id">' +
    '<div class="campo"><label for="act-nombre">Nombre *</label><input type="text" id="act-nombre" maxlength="250" placeholder="Ej: Taller de cruces de Punnett"></div>' +
    '<div class="campo"><label for="act-descripcion">Descripción corta</label><textarea id="act-descripcion" rows="2" maxlength="2000"></textarea></div>' +
    '<div class="campo"><label>Instrucciones para el estudiante</label>' + richTextEditorHTML('act-instrucciones', 'Escribe las instrucciones de la actividad...') + '</div>' +
    '<div class="grid-2"><div class="campo"><label for="act-tipo">Tipo</label><select id="act-tipo"><option value="tarea">Tarea</option><option value="proyecto">Proyecto</option><option value="investigacion">Investigación</option><option value="ejercicio">Ejercicio</option><option value="otro">Otro</option></select></div>' +
    '<div class="campo"><label for="act-puntaje">Puntaje máximo (1 a 100)</label><input type="number" id="act-puntaje" min="1" max="100" step="0.1"></div>' +
    '<div class="campo"><label for="act-fecha-disp">Disponible desde (opcional)</label><input type="datetime-local" id="act-fecha-disp"><p class="hint" style="margin:4px 0 0">Si la dejas vacía, los estudiantes la ven de inmediato.</p></div>' +
    '<div class="campo"><label for="act-fecha-limite">Fecha límite *</label><input type="datetime-local" id="act-fecha-limite"><p class="hint" id="act-fecha-limite-hint" style="margin:4px 0 0;color:var(--blue)"></p></div></div>' +
    '<label class="flex items-center gap-8 text-sm mb-14" style="cursor:pointer"><input type="checkbox" id="act-tardia" style="width:auto"> Permitir entregas tardías (quedan marcadas como tardías)</label>' +
    '<div class="campo"><label>Archivo de referencia (opcional)</label><p class="hint" style="margin:0 0 6px">Una plantilla, un esquema o una guía. PDF, PNG o JPG de máximo 10 MB.</p>' +
    '<button type="button" class="btn btn-ghost btn-sm" onclick="subirArchivoActividad()">⬆ Subir archivo</button><div id="act-archivo-label"></div></div></div>' +
    '<div class="modal-btns"><button class="btn btn-ghost" onclick="cerrarModal(\'modal-actividad\')">Cancelar</button><button class="btn btn-primary" id="act-guardar" onclick="guardarActividad()">Guardar</button></div></div></div>';
  document.body.appendChild(div.firstElementChild);
}

async function guardarActividad() {
  const id = document.getElementById('act-id').value;
  const nombre = document.getElementById('act-nombre').value.trim();
  const limiteEl = document.getElementById('act-fecha-limite');
  if (!nombre) { toast('Escribe el nombre de la actividad', true); return; }
  if (!id && !limiteEl.value) { toast('Elige la fecha límite', true); return; }
  const cuerpo = {
    nombre, descripcion: document.getElementById('act-descripcion').value.trim(), instrucciones: rteGetValue('act-instrucciones'),
    tipo: document.getElementById('act-tipo').value,
    puntajeMaximo: Number(document.getElementById('act-puntaje').value) || 10,
    permiteEntregaTardia: document.getElementById('act-tardia').checked,
    archivoReferenciaUrl: window._actArchivo ? window._actArchivo.url : '',
    archivoReferenciaNombre: window._actArchivo ? window._actArchivo.nombre : ''
  };
  const disp = document.getElementById('act-fecha-disp').value;
  if (disp) cuerpo.fechaDisponible = disp;
  if (!limiteEl.disabled && limiteEl.value) cuerpo.fechaLimite = limiteEl.value;
  const boton = document.getElementById('act-guardar');
  boton.disabled = true;
  try {
    const det = id ? await pedirApi('PATCH', '/api/actividades/' + id, cuerpo)
      : await pedirApi('POST', '/api/lecciones/' + window.ctx_act_leccion + '/actividades', cuerpo);
    cerrarModal('modal-actividad');
    await refrescarActividad(det);
    toast(id ? 'Actividad «' + nombre + '» actualizada' : 'Actividad «' + nombre + '» creada');
  } catch (err) { toast(err.message, true); }
  finally { boton.disabled = false; }
}

/* ---------------------------------------------------------------- ampliar plazo (todo el curso) */
function renderModalPlazo() {
  if (document.getElementById('modal-plazo')) return;
  const div = document.createElement('div');
  div.innerHTML =
    '<div class="modal-overlay" id="modal-plazo"><div class="modal"><div class="modal-header"><h3>🗓 Ampliar plazo para todo el curso</h3><button class="modal-close" onclick="cerrarModal(\'modal-plazo\')">✕</button></div>' +
    '<div class="modal-body"><input type="hidden" id="plazo-id">' +
    '<p class="text-sm" id="plazo-actual" style="margin-top:0"></p>' +
    '<div class="campo"><label for="plazo-fecha">Nueva fecha límite *</label><input type="datetime-local" id="plazo-fecha"></div>' +
    '<div class="campo"><label for="plazo-motivo">Motivo *</label><textarea id="plazo-motivo" rows="3" maxlength="500" placeholder="Ej: Paro de transporte en la ciudad; falla de conectividad en el colegio; jornada institucional."></textarea></div>' +
    '<p class="text-sm muted" style="margin:0">El cambio queda en el historial de la actividad y se avisa a los estudiantes con notificación y correo. Si la actividad estaba cerrada, vuelve a recibir entregas.</p></div>' +
    '<div class="modal-btns"><button class="btn btn-ghost" onclick="cerrarModal(\'modal-plazo\')">Cancelar</button><button class="btn btn-primary" id="plazo-guardar" onclick="guardarPlazo()">Ampliar plazo</button></div></div></div>';
  document.body.appendChild(div.firstElementChild);
}

function abrirModalPlazo(id) {
  const a = actividadLista(id);
  document.getElementById('plazo-id').value = id;
  document.getElementById('plazo-actual').innerHTML = '«' + esc(a.nombre) + '» vence el <strong>' + fmtFechaAct(a.fechaLimite) + '</strong> · La nueva fecha debe ser posterior.';
  document.getElementById('plazo-fecha').value = '';
  document.getElementById('plazo-motivo').value = '';
  abrirModal('modal-plazo');
}

async function guardarPlazo() {
  const id = document.getElementById('plazo-id').value;
  const fecha = document.getElementById('plazo-fecha').value;
  const motivo = document.getElementById('plazo-motivo').value.trim();
  if (!fecha) { toast('Elige la nueva fecha límite', true); return; }
  if (!motivo) { toast('Escribe el motivo del cambio de plazo', true); return; }
  const boton = document.getElementById('plazo-guardar');
  boton.disabled = true;
  try {
    const det = await pedirApi('PATCH', '/api/actividades/' + id + '/plazo', { fechaLimite: fecha, motivo });
    cerrarModal('modal-plazo');
    ACT_ABIERTA[det.id] = 'historial';
    await refrescarActividad(det);
    toast('Plazo ampliado hasta el ' + fmtFechaAct(det.fechaLimite) + '; se avisó a los estudiantes');
  } catch (err) { toast(err.message, true); }
  finally { boton.disabled = false; }
}

/* ---------------------------------------------------------------- prórroga individual */
function renderModalProrroga() {
  if (document.getElementById('modal-prorroga')) return;
  const div = document.createElement('div');
  div.innerHTML =
    '<div class="modal-overlay" id="modal-prorroga"><div class="modal"><div class="modal-header"><h3>⏳ Prórroga para un estudiante</h3><button class="modal-close" onclick="cerrarModal(\'modal-prorroga\')">✕</button></div>' +
    '<div class="modal-body"><input type="hidden" id="pro-actividad">' +
    '<p class="text-sm" id="pro-actual" style="margin-top:0"></p>' +
    '<div class="campo"><label for="pro-estudiante">Estudiante *</label><select id="pro-estudiante"></select></div>' +
    '<div class="campo"><label for="pro-fecha">Su nueva fecha límite *</label><input type="datetime-local" id="pro-fecha"></div>' +
    '<div class="campo"><label for="pro-motivo">Motivo *</label><textarea id="pro-motivo" rows="3" maxlength="500" placeholder="Ej: Incapacidad médica del 2 al 6 de diciembre."></textarea></div>' +
    '<p class="text-sm muted" style="margin:0">Solo cambia la fecha de ese estudiante; se le avisa con notificación y correo. Si después amplías el plazo general a una fecha posterior, rige la más tardía.</p></div>' +
    '<div class="modal-btns"><button class="btn btn-ghost" onclick="cerrarModal(\'modal-prorroga\')">Cancelar</button><button class="btn btn-primary" id="pro-guardar" onclick="guardarProrroga()">Dar prórroga</button></div></div></div>';
  document.body.appendChild(div.firstElementChild);
}

async function abrirModalProrroga(id, idEstudiante) {
  try {
    const det = ACT_DET[id] || await cargarDetalleActividad(id);
    const elegibles = det.estudiantes.filter(s => ['sin_entregar', 'entregada', 'devuelta'].includes(s.estadoEntrega));
    if (!elegibles.length) { toast('No hay estudiantes a los que se les pueda dar prórroga (todos tienen su entrega calificada o el curso no tiene estudiantes)', true); return; }
    document.getElementById('pro-actividad').value = id;
    document.getElementById('pro-actual').innerHTML = '«' + esc(det.nombre) + '» vence para el curso el <strong>' + fmtFechaAct(det.fechaLimite) + '</strong> · La prórroga debe terminar después.';
    document.getElementById('pro-estudiante').innerHTML = '<option value="">Selecciona un estudiante</option>' + elegibles.map(s =>
      '<option value="' + s.idEstudiante + '"' + (s.idEstudiante === idEstudiante ? ' selected' : '') + '>' + esc(s.estudiante) + (s.conProrroga ? ' · ya tiene prórroga hasta ' + fmtFechaAct(s.fechaLimite) : '') + '</option>').join('');
    const p = idEstudiante ? det.prorrogas.find(x => x.idEstudiante === idEstudiante) : null;
    document.getElementById('pro-fecha').value = p ? valorFechaInput(p.fechaLimite) : '';
    document.getElementById('pro-motivo').value = p ? p.motivo : '';
    abrirModal('modal-prorroga');
  } catch (err) { toast(err.message, true); }
}

async function guardarProrroga() {
  const id = document.getElementById('pro-actividad').value;
  const idEstudiante = Number(document.getElementById('pro-estudiante').value);
  const fecha = document.getElementById('pro-fecha').value;
  const motivo = document.getElementById('pro-motivo').value.trim();
  if (!idEstudiante) { toast('Elige el estudiante', true); return; }
  if (!fecha) { toast('Elige la nueva fecha límite del estudiante', true); return; }
  if (!motivo) { toast('Escribe el motivo de la prórroga', true); return; }
  const boton = document.getElementById('pro-guardar');
  boton.disabled = true;
  try {
    const det = await pedirApi('PUT', '/api/actividades/' + id + '/prorrogas', { idEstudiante, fechaLimite: fecha, motivo });
    cerrarModal('modal-prorroga');
    ACT_ABIERTA[det.id] = 'estudiantes';
    await refrescarActividad(det);
    const s = det.estudiantes.find(x => x.idEstudiante === idEstudiante);
    toast('Prórroga registrada' + (s ? ' para ' + s.estudiante : '') + '; se le avisó');
  } catch (err) { toast(err.message, true); }
  finally { boton.disabled = false; }
}

function quitarProrrogaActividad(id, idEstudiante, nombre) {
  confirmarAccion('¿Quitar la prórroga de <strong>' + esc(nombre) + '</strong>? Volverá a regir la fecha límite del curso.', async function () {
    try {
      const det = await pedirApi('DELETE', '/api/actividades/' + id + '/prorrogas/' + idEstudiante);
      await refrescarActividad(det);
      toast('Prórroga retirada; se avisó al estudiante');
    } catch (err) { toast(err.message, true); }
  }, 'Quitar prórroga');
}

/* ---------------------------------------------------------------- vista previa «como estudiante» */
function abrirModalActividadPreview(id) {
  const a = ACT_DET[id] || actividadLista(id);
  document.getElementById('ap-tipo-pill').textContent = '✏️ ' + (ACT_TIPO_LABEL[a.tipo] || a.tipo);
  document.getElementById('ap-nombre').textContent = a.nombre;
  document.getElementById('ap-nombre2').textContent = a.nombre;
  document.getElementById('ap-vence').textContent = fmtFechaAct(a.fechaLimite);
  document.getElementById('ap-vence2').textContent = fmtFechaAct(a.fechaLimite);
  document.getElementById('ap-puntaje').textContent = numAct(a.puntajeMaximo);
  document.getElementById('ap-puntaje2').textContent = numAct(a.puntajeMaximo) + ' pts';
  document.getElementById('ap-disponible').textContent = a.fechaDisponible ? fmtFechaAct(a.fechaDisponible) : 'Ya disponible';
  document.getElementById('ap-tipo').textContent = a.descripcion || (ACT_TIPO_LABEL[a.tipo] || a.tipo);
  document.getElementById('ap-tardia').textContent = a.permiteEntregaTardia ? 'Permitida' : 'No permitida';
  document.getElementById('ap-instrucciones').innerHTML = a.instrucciones || '<span class="muted">El docente todavía no ha escrito instrucciones detalladas.</span>';
  document.getElementById('ap-archivo-wrap').style.display = a.archivoReferenciaUrl ? 'flex' : 'none';
  document.getElementById('ap-archivo').textContent = a.archivoReferenciaUrl ? '📄 ' + (a.archivoReferenciaNombre || 'Archivo de referencia') : '';
  document.getElementById('ap-archivo-link').href = a.archivoReferenciaUrl ? urlCompleta(a.archivoReferenciaUrl) : '#';
  abrirModal('modal-actividad-preview');
}

function renderModalActividadPreview() {
  if (document.getElementById('modal-actividad-preview')) return;
  const div = document.createElement('div');
  div.innerHTML =
    '<div class="modal-overlay" id="modal-actividad-preview"><div class="modal grande"><div class="modal-header"><h3>Vista previa del estudiante</h3><button class="modal-close" onclick="cerrarModal(\'modal-actividad-preview\')">✕</button></div>' +
    '<div class="modal-body">' +
    '<div style="background:#F7F3EC;border-radius:14px;padding:24px;border:1px solid #EFE6DA">' +
    '<span id="ap-tipo-pill" style="display:inline-flex;align-items:center;gap:6px;background:var(--amber-soft);color:#8A611E;font-size:12.5px;font-weight:700;padding:5px 12px;border-radius:20px;margin-bottom:14px">✏️ Tarea</span>' +
    '<h2 style="font-family:\'Fraunces\',serif;font-size:23px;color:#2C4A42;margin:0 0 8px" id="ap-nombre"></h2>' +
    '<div class="flex items-center gap-14 flex-wrap" style="font-size:13px;color:#6B5B45;margin-bottom:18px">' +
    '<span>📅 Vence: <strong id="ap-vence"></strong></span><span>⭐ Valor: <strong id="ap-puntaje"></strong> puntos</span>' +
    '<span style="background:var(--clay-soft);color:var(--clay);font-weight:700;padding:3px 10px;border-radius:20px;font-size:12px">Pendiente de entrega</span></div>' +
    '<div style="background:linear-gradient(135deg,#B25943,#C08A3E);border-radius:14px;padding:20px 24px;margin-bottom:18px">' +
    '<div style="color:#fff;font-weight:700;font-size:17px;margin-bottom:4px">✏️ <span id="ap-nombre2"></span></div><div style="color:rgba(255,255,255,.85);font-size:13px" id="ap-tipo"></div></div>' +
    '<div class="flex gap-14 flex-wrap" style="font-size:13px;color:#6B5B45;margin-bottom:18px">' +
    '<span>📅 Disponible desde: <strong id="ap-disponible"></strong></span><span>⏰ Vence: <strong style="color:var(--clay)" id="ap-vence2"></strong></span><span>⭐ Puntaje: <strong id="ap-puntaje2"></strong></span></div>' +
    '<p style="font-size:13px;color:#6B5B45;margin-bottom:18px">📎 Entrega tardía: <strong id="ap-tardia"></strong></p>' +
    '<div style="background:#fff;border-radius:12px;padding:18px;border:1px solid #EFE6DA;margin-bottom:18px;border-left:4px solid var(--amber)">' +
    '<div style="font-size:12.5px;font-weight:700;color:#8A611E;text-transform:uppercase;letter-spacing:.3px;margin-bottom:8px">📋 Instrucciones</div>' +
    '<div style="font-size:13.5px;color:var(--ink);margin:0" id="ap-instrucciones" class="act-html"></div>' +
    '<div id="ap-archivo-wrap" class="flex justify-between items-center" style="display:none;background:#F7F3EC;border-radius:10px;padding:10px 14px;margin-top:12px"><span style="font-size:13px" id="ap-archivo"></span><a id="ap-archivo-link" target="_blank" rel="noopener" style="font-size:12.5px;color:var(--blue);font-weight:700">Descargar →</a></div></div>' +
    '<div style="font-size:13px;font-weight:700;color:#2C4A42;margin-bottom:8px">📎 Adjuntar archivo de entrega</div>' +
    '<div style="border:2px dashed #E0D3BE;border-radius:12px;padding:34px 20px;text-align:center;margin-bottom:18px">' +
    '<div style="font-size:34px;margin-bottom:8px">📁</div><div style="font-weight:700;font-size:14px">Haz clic para seleccionar tu archivo</div>' +
    '<div style="font-size:11.5px;color:#8A6A4E;margin-top:4px">PDF, PNG o JPG · Máx. 10 MB</div></div>' +
    '<div style="font-size:13px;font-weight:700;color:#2C4A42;margin-bottom:8px">💬 Comentario para el docente (opcional)</div>' +
    '<textarea disabled placeholder="Agrega un mensaje o aclaración sobre tu entrega..." rows="2" style="margin-bottom:16px;background:#fff"></textarea>' +
    '<div class="flex justify-end gap-10">' +
    '<button disabled style="background:var(--sage);border:none;border-radius:9px;padding:9px 16px;font-weight:700;color:#fff;font-size:13.5px;opacity:.85">📤 Entregar</button></div>' +
    '</div>' +
    '<p class="text-sm muted" style="margin-top:14px">Así se verá para el estudiante. Los botones están desactivados porque estás viendo la vista previa como docente.</p></div>' +
    '<div class="modal-btns"><button class="btn btn-ghost" onclick="cerrarModal(\'modal-actividad-preview\')">Cerrar</button></div></div></div>';
  document.body.appendChild(div.firstElementChild);
}
