const $ = id => document.getElementById(id);
const cv = $('cv');
const cx = cv.getContext('2d', { willReadFrequently: true });
const TOOLS = ['pencil', 'brush', 'eraser', 'line', 'rect', 'oval', 'fill', 'pick', 'text'];
const ICONS = {
  pencil: 'M4 20l2-6L17 3l4 4L10 18z', brush: 'M20 3l-9 10M8 13a4 4 0 100 8c-2 0-4 0-5 0 2-2 1-8 5-8z',
  eraser: 'M3 15L13 5l7 7-8 8H8zM8 10l7 7', line: 'M4 20L20 4', rect: 'M3 5h18v14H3z',
  oval: 'M3 12a9 8 0 1018 0 9 8 0 10-18 0', fill: 'M4 11l7-7 7 7-7 7zM19 16v3', pick: 'M4 20l10-10M12 6l6 6M15 5l2-2 4 4-2 2',
  text: 'M5 5h14M12 5v15', new: 'M6 3h8l5 5v13H6z', open: 'M3 19V5h6l3 3h9v11z', save: 'M4 4h13l3 3v13H4zM8 20v-7h8v7',
  undo: 'M9 4L4 9l5 5M4 9h11a5 5 0 015 5v5', redo: 'M15 4l5 5-5 5M20 9H9a5 5 0 00-5 5v5',
  theme: 'M12 3a9 9 0 100 18 9 9 0 100-18M12 3v18'
};
const WORDS = {
  new: 'New|Baru|Nuevo|جديد|新建', open: 'Open|Buka|Abrir|فتح|打开', save: 'Save|Simpan|Guardar|حفظ|保存',
  undo: 'Undo|Urungkan|Deshacer|تراجع|撤销', redo: 'Redo|Ulangi|Rehacer|إعادة|重做', theme: 'Theme|Tema|Tema|السمة|主题',
  size: 'Size|Ukuran|Tamaño|الحجم|粗细', filled: 'Filled|Isi penuh|Relleno|مملوء|填充', pencil: 'Pencil|Pensil|Lápiz|قلم|铅笔',
  brush: 'Brush|Kuas|Pincel|فرشاة|画笔', eraser: 'Eraser|Penghapus|Borrador|ممحاة|橡皮', line: 'Line|Garis|Línea|خط|直线',
  rect: 'Rectangle|Persegi|Rectángulo|مستطيل|矩形', oval: 'Oval|Oval|Óvalo|بيضاوي|椭圆', fill: 'Fill|Ember cat|Cubo|تعبئة|填色',
  pick: 'Pick color|Pipet|Cuentagotas|قطارة|取色', text: 'Text|Teks|Texto|نص|文字',
  unsaved: 'Discard unsaved changes?|Buang perubahan yang belum disimpan?|¿Descartar los cambios?|تجاهل التغييرات؟|放弃未保存的更改？',
  error: 'Operation failed|Operasi gagal|La operación falló|فشلت العملية|操作失败'
};
let lang = Number(localStorage.getItem('lang') ?? (navigator.language.startsWith('id') ? 1 : 0));
let theme = Number(localStorage.getItem('theme') ?? 0);
let tool = 'pencil', start = null, base = null, dirty = false;
let undo = [], redo = [];
const t = key => WORDS[key].split('|')[lang];
const snap = () => cx.getImageData(0, 0, cv.width, cv.height);

function show(img) {
  cv.width = img.width; cv.height = img.height;
  cx.putImageData(img, 0, 0); zoom();
}
function zoom() { cv.style.width = cv.width * $('zoom').value + 'px'; }
function remember() {
  undo.push(snap()); if (undo.length > 20) undo.shift();
  redo = []; dirty = true;
}
function history(from, to) {
  if (!from.length || start) return;
  to.push(snap()); show(from.pop()); dirty = true;
}
function blank() {
  cv.width = 1000; cv.height = 650;
  cx.fillStyle = '#fff'; cx.fillRect(0, 0, cv.width, cv.height);
  undo = []; redo = []; dirty = false; zoom();
}
const canDiscard = () => !dirty || confirm(t('unsaved'));

function draw(a, b) {
  const size = Number($('size').value);
  cx.strokeStyle = cx.fillStyle = tool === 'eraser' ? '#ffffff' : $('ink').value;
  cx.lineWidth = tool === 'brush' || tool === 'eraser' ? size * 3 : size;
  cx.lineCap = cx.lineJoin = 'round';
  cx.beginPath();
  if (tool === 'rect') cx.rect(Math.min(a.x, b.x), Math.min(a.y, b.y), Math.abs(a.x - b.x), Math.abs(a.y - b.y));
  else if (tool === 'oval') cx.ellipse((a.x + b.x) / 2, (a.y + b.y) / 2, Math.abs(a.x - b.x) / 2, Math.abs(a.y - b.y) / 2, 0, 0, 7);
  else { cx.moveTo(a.x, a.y); cx.lineTo(b.x, b.y); }
  if ($('filled').checked && (tool === 'rect' || tool === 'oval')) cx.fill(); else cx.stroke();
}

function flood(p) {
  const w = cv.width, h = cv.height, img = snap();
  const px = new Uint32Array(img.data.buffer);
  const hex = $('ink').value;
  const rgb = parseInt(hex.slice(1), 16);
  const color = (0xff000000 | (rgb & 0xff) << 16 | (rgb & 0xff00) | rgb >> 16) >>> 0;
  const first = p.y * w + p.x, old = px[first];
  if (old === color) return;
  remember();
  const stack = [first];
  px[first] = color;
  const push = i => { if (px[i] === old) { px[i] = color; stack.push(i); } };
  while (stack.length) {
    const i = stack.pop();
    if (i % w > 0) push(i - 1);
    if (i % w < w - 1) push(i + 1);
    if (i >= w) push(i - w);
    if (i < w * (h - 1)) push(i + w);
  }
  cx.putImageData(img, 0, 0);
}

const point = e => ({
  x: Math.floor(e.offsetX * cv.width / cv.clientWidth),
  y: Math.floor(e.offsetY * cv.height / cv.clientHeight)
});
const isShape = () => ['line', 'rect', 'oval'].includes(tool);

cv.onpointerdown = e => {
  if (e.button !== 0) return;
  const p = point(e);
  const inside = p.x >= 0 && p.y >= 0 && p.x < cv.width && p.y < cv.height;
  if (tool === 'fill') { if (inside) flood(p); return; }
  if (tool === 'pick') {
    if (inside) $('ink').value = '#' + [...cx.getImageData(p.x, p.y, 1, 1).data.slice(0, 3)].map(v => v.toString(16).padStart(2, '0')).join('');
    return;
  }
  if (tool === 'text') {
    const s = prompt(t('text'));
    if (s) {
      remember();
      cx.fillStyle = $('ink').value;
      cx.font = (12 + $('size').value * 3) + 'px system-ui, sans-serif';
      cx.fillText(s, p.x, p.y);
    }
    return;
  }
  remember();
  cv.setPointerCapture(e.pointerId);
  start = p; base = snap();
  if (!isShape()) draw(p, p);
};
cv.onpointermove = e => {
  if (!start) return;
  const p = point(e);
  if (isShape()) { cx.putImageData(base, 0, 0); draw(start, p); }
  else { draw(start, p); start = p; }
};
cv.onpointerup = cv.onpointercancel = () => { start = base = null; };

function save() {
  const type = $('format').value;
  cv.toBlob(blob => {
    if (!blob) return alert(t('error'));
    const a = document.createElement('a');
    a.href = URL.createObjectURL(blob);
    a.download = 'litepaint.' + (type === 'jpeg' ? 'jpg' : type);
    a.click();
    setTimeout(() => URL.revokeObjectURL(a.href), 10000);
    dirty = false;
  }, 'image/' + type, 0.92);
}
$('file').onchange = async e => {
  const file = e.target.files[0];
  e.target.value = '';
  if (!file) return;
  try {
    const bmp = await createImageBitmap(file);
    if (bmp.width > 8000 || bmp.height > 8000) throw new Error('too large');
    blank();
    cv.width = bmp.width; cv.height = bmp.height;
    cx.fillStyle = '#fff'; cx.fillRect(0, 0, cv.width, cv.height);
    cx.drawImage(bmp, 0, 0); zoom();
  } catch { alert(t('error')); }
};

const ACTIONS = {
  new: () => { if (canDiscard()) blank(); },
  open: () => { if (canDiscard()) $('file').click(); },
  save,
  undo: () => history(undo, redo),
  redo: () => history(redo, undo),
  theme: () => { theme = (theme + 1) % 3; localStorage.setItem('theme', theme); apply(); }
};
function button(parent, key, action) {
  const b = document.createElement('button');
  b.dataset.key = key;
  b.innerHTML = `<svg viewBox="0 0 24 24"><path d="${ICONS[key]}"/></svg>`;
  b.onclick = action;
  parent.append(b);
}
function apply() {
  document.body.className = ['', 'dark', 'gradient'][theme];
  document.documentElement.dir = lang === 3 ? 'rtl' : 'ltr';
  document.querySelectorAll('[data-t]').forEach(el => el.textContent = t(el.dataset.t));
  document.querySelectorAll('[data-key]').forEach(b => {
    b.title = t(b.dataset.key);
    b.classList.toggle('on', b.dataset.key === tool);
  });
}

Object.entries(ACTIONS).forEach(([key, action]) => button($('actions'), key, action));
$('actions').style.cssText = 'display:flex;gap:6px';
TOOLS.forEach(key => button($('tools'), key, () => { tool = key; apply(); }));
['#000000', '#ffffff', '#808080', '#e53935', '#fb8c00', '#fdd835', '#43a047', '#00acc1', '#1e88e5', '#8e24aa'].forEach(c => {
  const b = document.createElement('button');
  b.className = 'swatch'; b.style.background = c; b.title = c;
  b.onclick = () => { $('ink').value = c; };
  $('colors').append(b);
});
$('zoom').onchange = zoom;
$('lang').value = lang;
$('lang').onchange = e => { lang = Number(e.target.value); localStorage.setItem('lang', lang); apply(); };
onkeydown = e => {
  if (!e.ctrlKey && !e.metaKey) return;
  const action = { z: 'undo', y: 'redo', s: 'save', o: 'open' }[e.key.toLowerCase()];
  if (action) { e.preventDefault(); ACTIONS[action](); }
};
onbeforeunload = e => { if (dirty) e.preventDefault(); };
blank();
apply();
