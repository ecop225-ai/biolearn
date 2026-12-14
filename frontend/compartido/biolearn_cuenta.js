/* ================================================================
   BIOLearn — compartido/biolearn_cuenta.js
   Lo comparten los cinco portales:
   · Cambio de contraseña en «Mi perfil» con tres casillas (actual, nueva y repetir).
     Usa PUT /api/auth/cambiar-password, que comprueba la contraseña actual en el servidor.
   · Enlace «Ayuda · Manual de usuario» en el menú lateral: abre en PDF el manual del rol
     de quien lo consulta.
================================================================ */

/* ----------------------------- Manual de usuario -----------------------------
   Cada rol tiene su propio manual (solo lo que ese rol usa). Solo se ofrece dentro de la plataforma. */
const BL_MANUALES = {
  administrador: 'BioLearn_Manual_Administrador.pdf', docente: 'BioLearn_Manual_Docente.pdf',
  estudiante: 'BioLearn_Manual_Estudiante.pdf', contador: 'BioLearn_Manual_Contador.pdf', supervisor: 'BioLearn_Manual_Representante.pdf',
};

function abrirManual(rol) {
  window.open('../ayuda/' + (BL_MANUALES[rol] || BL_MANUALES.estudiante), '_blank', 'noopener');
}

/** Botón del menú lateral, justo encima de «Cerrar sesión». */
function botonAyudaSidebar(rol) {
  const icono = '<svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">' +
    '<circle cx="12" cy="12" r="10"/><path d="M9.09 9a3 3 0 0 1 5.83 1c0 2-3 3-3 3"/><line x1="12" y1="17" x2="12.01" y2="17"/></svg>';
  return '<button class="sb-item" id="sb-ayuda" style="margin:0 12px 4px;width:calc(100% - 24px)" ' +
    'title="Abre el manual de usuario en una pestaña nueva" onclick="abrirManual(\'' + rol + '\')">' + icono +
    '<span class="sb-item-label">Ayuda · Manual de usuario</span></button>';
}

/* ----------------------------- Cambio de contraseña ----------------------------- */
function blApiBase() {
  if (typeof API_BASE !== 'undefined') return API_BASE;
  return ['localhost', '127.0.0.1', ''].includes(location.hostname) ? 'http://localhost:8080' : location.origin;
}

function blCampoClave(id, etiqueta, autocompletar) {
  return '<div class="campo"><label for="' + id + '">' + etiqueta + '</label>' +
    '<div style="position:relative"><input type="password" id="' + id + '" autocomplete="' + autocompletar + '" ' +
    'oninput="blRevisarClave()" style="padding-right:42px">' +
    '<button type="button" class="btn-text" aria-label="Mostrar u ocultar" onclick="blVerClave(\'' + id + '\', this)" ' +
    'style="position:absolute;right:8px;top:50%;transform:translateY(-50%);background:none;border:0;cursor:pointer;font-size:16px">👁</button></div></div>';
}

/** Bloque «Seguridad» de Mi perfil. */
function htmlSeguridadCuenta() {
  const item = (id, texto) => '<li id="' + id + '" style="color:#6B7079">○ ' + texto + '</li>';
  return '<h3 style="font-family:\'Fraunces\',serif;font-size:17px;margin:26px 0 16px">🔑 Cambiar contraseña</h3>' +
    blCampoClave('clave-actual', 'Contraseña actual', 'current-password') +
    blCampoClave('clave-nueva', 'Nueva contraseña', 'new-password') +
    blCampoClave('clave-repetir', 'Repetir nueva contraseña', 'new-password') +
    '<ul id="clave-reglas" style="list-style:none;padding:0;margin:0 0 14px;font-size:13px;line-height:1.7">' +
    item('regla-largo', 'Mínimo 8 caracteres') + item('regla-mayus', 'Al menos una letra mayúscula') +
    item('regla-numero', 'Al menos un número') + item('regla-coinciden', 'Las contraseñas nuevas coinciden') + '</ul>' +
    '<div id="clave-mensaje" role="alert" style="font-size:13px;margin:0 0 10px"></div>' +
    '<button class="btn btn-primary" id="btn-cambiar-clave" onclick="cambiarContrasena()">Actualizar contraseña</button>' +
    '<p class="text-sm muted" style="margin:14px 0 0">¿No recuerdas tu contraseña actual? ' +
    '<button class="btn-text" style="background:none;border:0;padding:0;color:inherit;text-decoration:underline;cursor:pointer" ' +
    'onclick="solicitarCambioClave()">Te enviamos un enlace a tu correo</button>.</p>';
}

function blVerClave(id, boton) {
  const campo = document.getElementById(id);
  if (!campo) return;
  campo.type = campo.type === 'password' ? 'text' : 'password';
  boton.textContent = campo.type === 'password' ? '👁' : '🙈';
}

function blReglasClave() {
  const nueva = (document.getElementById('clave-nueva') || {}).value || '';
  const repetir = (document.getElementById('clave-repetir') || {}).value || '';
  return {
    'regla-largo': nueva.length >= 8,
    'regla-mayus': /[A-Z]/.test(nueva),
    'regla-numero': /\d/.test(nueva),
    'regla-coinciden': nueva.length > 0 && nueva === repetir,
  };
}

function blRevisarClave() {
  const reglas = blReglasClave();
  Object.keys(reglas).forEach(id => {
    const li = document.getElementById(id);
    if (!li) return;
    li.style.color = reglas[id] ? '#2E7D5B' : '#6B7079';
    li.textContent = (reglas[id] ? '✓ ' : '○ ') + li.textContent.slice(2);
  });
  const msg = document.getElementById('clave-mensaje');
  if (msg) msg.textContent = '';
}

function blMensajeClave(texto, esError) {
  const msg = document.getElementById('clave-mensaje');
  if (msg) { msg.textContent = texto; msg.style.color = esError ? '#B3261E' : '#2E7D5B'; }
}

async function cambiarContrasena() {
  const actual = document.getElementById('clave-actual').value;
  const nueva = document.getElementById('clave-nueva').value;
  const repetir = document.getElementById('clave-repetir').value;
  if (!actual) { blMensajeClave('Escribe tu contraseña actual.', true); return; }
  const reglas = blReglasClave();
  if (!reglas['regla-largo'] || !reglas['regla-mayus'] || !reglas['regla-numero']) {
    blMensajeClave('La nueva contraseña debe tener mínimo 8 caracteres, al menos una mayúscula y al menos un número.', true); return;
  }
  if (!reglas['regla-coinciden']) { blMensajeClave('La nueva contraseña y su confirmación no coinciden.', true); return; }
  if (nueva === actual) { blMensajeClave('La nueva contraseña debe ser diferente de la actual.', true); return; }

  const token = sessionStorage.getItem('biolearn_token');
  if (!token) { blMensajeClave('Tu sesión expiró. Inicia sesión de nuevo.', true); return; }

  const boton = document.getElementById('btn-cambiar-clave');
  if (boton) { boton.disabled = true; boton.textContent = 'Actualizando...'; }
  try {
    const r = await fetch(blApiBase() + '/api/auth/cambiar-password', {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json', 'Authorization': 'Bearer ' + token },
      body: JSON.stringify({ contrasenaActual: actual, nuevaContrasena: nueva, confirmarContrasena: repetir }),
    });
    if (r.status === 401) {
      if (typeof manejarSesionExpirada === 'function') manejarSesionExpirada(r);
      else blMensajeClave('Tu sesión expiró. Inicia sesión de nuevo.', true);
      return;
    }
    let datos = {};
    try { datos = await r.json(); } catch (e) { datos = {}; }
    if (!r.ok) {
      const detalle = (datos.detalles && datos.detalles.length) ? ' ' + datos.detalles.map(d => d.split(': ').slice(1).join(': ') || d).join(' ') : '';
      blMensajeClave((datos.mensaje || 'No se pudo actualizar la contraseña.') + detalle, true);
      return;
    }
    ['clave-actual', 'clave-nueva', 'clave-repetir'].forEach(id => { document.getElementById(id).value = ''; });
    blRevisarClave();
    blMensajeClave('✓ ' + (datos.mensaje || 'Tu contraseña se actualizó correctamente.') + ' Úsala la próxima vez que inicies sesión.', false);
    if (typeof toast === 'function') toast('Contraseña actualizada');
  } catch (e) {
    blMensajeClave('No se pudo conectar con el servidor. Intenta de nuevo en unos minutos.', true);
  } finally {
    if (boton) { boton.disabled = false; boton.textContent = 'Actualizar contraseña'; }
  }
}

/* ─── Ruta del portal: la sección actual queda en la dirección de la página (…prototipo.html#actividades).
   Así, al recargar la página se vuelve a la misma sección y los botones «atrás» y «adelante» del navegador
   llevan a la sección anterior o siguiente. Solo se aceptan las secciones del menú de cada portal. ─── */
function rutaLeer(permitidas) {
  let k = '';
  try { k = decodeURIComponent((location.hash || '').slice(1)); } catch (e) { k = ''; }
  return permitidas.indexOf(k) >= 0 ? k : null;
}
function rutaGuardar(seccion) {
  if (location.hash === '#' + seccion) return;
  try { history.pushState({ biolearn: seccion }, '', '#' + seccion); } catch (e) {}
}
/* Al iniciar el portal: devuelve la sección de la dirección (si es válida) y escucha «atrás» y «adelante».
   ir(seccion, true) es el goTo del portal; el segundo argumento evita guardar de nuevo la sección. */
function rutaIniciar(permitidas, actual, ir) {
  const inicial = rutaLeer(permitidas) || actual;
  try { history.replaceState({ biolearn: inicial }, '', location.hash ? '#' + inicial : location.pathname + location.search); } catch (e) {}
  window.addEventListener('popstate', function (e) {
    const s = e.state && e.state.biolearn;
    if (s && permitidas.indexOf(s) >= 0) ir(s, true);   // un enlace «#» sin sección no cambia nada
  });
  return inicial;
}

/* Antes había una copia igual en cada portal; queda una sola aquí (revisión I-03, 14/12/2026).
   DEF-042 · Mi perfil: los botones «Guardar cambios» y «Actualizar contraseña» del prototipo mostraban un mensaje de éxito sin guardar nada.
   Los datos personales quedan de solo lectura (los corrige el administrador) y el cambio de contraseña usa el enlace de un solo uso
   de la API (POST /api/auth/recuperar-password), el mismo de «Olvidé contraseña». */
async function solicitarCambioClave() {
  let correo = '';
  try { correo = (JSON.parse(sessionStorage.getItem('biolearn_usuario') || '{}').correo) || ''; } catch (e) { correo = ''; }
  if (!correo) { toast('No se encontró el correo de tu sesión; usa «Olvidé contraseña» en la pantalla de inicio.'); return; }
  const base = (typeof API_BASE !== 'undefined') ? API_BASE : (['localhost', '127.0.0.1', ''].includes(location.hostname) ? 'http://localhost:8080' : location.origin);
  try {
    const r = await fetch(base + '/api/auth/recuperar-password', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ correo: correo }) });
    if (!r.ok) throw new Error('HTTP ' + r.status);
    toast('Te enviamos a ' + correo + ' un enlace para cambiar la contraseña (vence en 30 minutos).');
  } catch (e) { toast('No se pudo solicitar el enlace. Intenta de nuevo en unos minutos.'); }
}
