'use strict';

const plan = JSON.parse(document.getElementById('plan-data').textContent);
const $ = id => document.getElementById(id);
const world = $('world');
const viewport = $('viewport');
const nodes = new Map();
const enabled = new Set(plan.objects.map(o => o.type));
// Explicit model identities keep connected fences together without merging nearby unrelated rows.
const entries = plan.entries || plan.objects.map(o => ({...o, memberIds: [o.id], colors: [o.color]}));
const logicalByMember = new Map();
for (const entry of entries) for (const id of entry.memberIds) logicalByMember.set(id, entry);
const groupKey = o => o.type === 'Kaablid' ? 'plaanisepp_cables' : (o.group || 'Määramata');
const hiddenObjects = new Set(plan.objects.filter(o => o.hidden ?? !o.visible).map(o => o.id));
const hiddenGroups = new Set(plan.objects.filter(o => o.groupHidden).map(groupKey));
const initialHiddenObjects = new Set(hiddenObjects);
const initialHiddenGroups = new Set(hiddenGroups);
const initialEnabled = new Set(enabled);
const collapsedGroups = new Set();
const groupNodes = new Map();
const rowNodes = new Map();
let scale = 1, tx = 0, ty = 0, selected = null;
let namesVisible = false;
let focusedLabel = null;
const labels = new Map();
const mapData = $('map-data').textContent;
const printMapReady = mapData ? new Promise(resolve => {
    const image = new Image(); image.onload = image.onerror = resolve; image.src = mapData;
    if (image.complete) resolve();
}) : Promise.resolve();

function svg(tag, attrs, parent = world) {
    const node = document.createElementNS('http://www.w3.org/2000/svg', tag);
    for (const [key, value] of Object.entries(attrs)) node.setAttribute(key, value);
    parent.append(node);
    return node;
}

// Same density adjustment and 1–1.6 screen-size range as desktop adaptiveMapPixels.
function adaptive(base) {
    const zoom = Math.max(scale, .1);
    const density = Math.max(1, plan.pixelsPerMeter / 6.45);
    return Math.min(base * 1.6, Math.max(base, base * density * zoom)) / zoom;
}

function marker(parent, symbol, color) {
    const background = svg('rect', {x: 0, y: 0, width: 28, height: 28, rx: 6, fill: color}, parent);
    const icon = svg('g', {fill: 'white', 'pointer-events': 'none'}, parent);
    switch (symbol) {
        case 'WC':
            svg('circle', {cx: 10, cy: 8, r: 3}, icon);
            svg('circle', {cx: 18, cy: 8, r: 3}, icon);
            svg('rect', {x: 7, y: 12, width: 6, height: 10}, icon);
            svg('rect', {x: 15, y: 12, width: 6, height: 10}, icon);
            break;
        case 'SECURITY':
            svg('polygon', {points: '14,5 22,8 20,17 14,23 8,17 6,8'}, icon);
            break;
        case 'INFO':
            svg('circle', {cx: 14, cy: 14, r: 9}, icon);
            svg('text', {x: 14, y: 20, fill: '#111827', 'text-anchor': 'middle', 'font-size': 18, 'font-weight': 'bold'}, icon).textContent = 'i';
            break;
        case 'START_FINISH':
            svg('line', {x1: 9, y1: 6, x2: 9, y2: 23, stroke: 'white', 'stroke-width': 2}, icon);
            svg('polygon', {points: '10,6 22,9 10,13'}, icon);
            break;
        case 'SAUNA':
            for (const [x, y] of [[10, 5], [14, 4], [18, 5]])
                svg('line', {x1: x, y1: y, x2: x, y2: y + 5, stroke: 'white', 'stroke-width': 1.5}, icon);
            svg('polygon', {points: '6,14 14,7 22,14'}, icon);
            svg('rect', {x: 8, y: 14, width: 12, height: 8}, icon);
            break;
        case 'MEMBER':
            svg('circle', {cx: 14, cy: 8, r: 4}, icon);
            svg('rect', {x: 9, y: 14, width: 10, height: 9, rx: 3}, icon);
            break;
    }
    return background;
}

const measure = document.createElement('canvas').getContext('2d');
function wrap(text, fontSize, bold) {
    measure.font = `${bold ? 'bold ' : ''}${fontSize}px system-ui`;
    const lines = [];
    for (const paragraph of text.split('\n')) {
        let line = '';
        for (const word of paragraph.split(/\s+/)) {
            const candidate = line ? line + ' ' + word : word;
            if (measure.measureText(candidate).width <= 246) { line = candidate; continue; }
            if (line) lines.push(line);
            line = '';
            // Also wrap a single long word; arbitrary plan text must stay inside its box.
            for (const char of word) {
                if (line && measure.measureText(line + char).width > 246) { lines.push(line); line = ''; }
                line += char;
            }
        }
        lines.push(line);
    }
    return lines;
}

function textBox(o, parent) {
    const title = wrap(o.name, o.fontSize, true);
    const body = o.notes ? wrap(o.notes, o.fontSize, false) : [];
    let width = 1;
    for (const [lines, bold] of [[title, true], [body, false]]) {
        measure.font = `${bold ? 'bold ' : ''}${o.fontSize}px system-ui`;
        for (const line of lines) width = Math.max(width, measure.measureText(line).width);
    }
    width = Math.min(260, width + 14);
    const lineHeight = o.fontSize * 1.25;
    const height = 9 + (title.length + body.length) * lineHeight + (body.length ? 3 : 0);
    const box = svg('rect', {width, height, rx: 4, fill: 'white', 'fill-opacity': o.opacity,
        stroke: o.color, 'stroke-opacity': o.opacity, 'stroke-width': 1}, parent);
    let y = 4 + o.fontSize;
    for (const [lines, bold] of [[title, true], [body, false]]) {
        for (const line of lines) {
            svg('text', {x: 7, y, fill: bold ? o.color : '#111827', 'font-size': o.fontSize,
                'font-weight': bold ? 'bold' : 'normal', opacity: o.textOpacity, 'pointer-events': 'none'}, parent).textContent = line;
            y += lineHeight;
        }
        if (bold && body.length) y += 3;
    }
    return {box, width, height};
}

function render(o) {
    const logical = logicalByMember.get(o.id);
    const g = svg('g', {'data-id': o.id, class: 'object', role: 'button',
        tabindex: logical.id === o.id ? 0 : -1, 'aria-label': logical.name, 'aria-pressed': 'false'});
    const state = {g, o, resize: () => {}};
    const style = {fill: o.color, stroke: '#17263c', 'stroke-width': 1};
    if (o.shape !== 'text') g.setAttribute('opacity', o.opacity * (o.type === 'Kaablid' ? .85 : ['Aiad', 'Jooned'].includes(o.type) ? .9 : 1));
    let n;
    if (o.shape === 'rect') {
        const x = o.anchor === 'corner' ? o.x : o.x - o.width / 2;
        const y = o.anchor === 'corner' ? o.y : o.y - o.height / 2;
        const shape = svg('g', {transform: `rotate(${o.rotation} ${x + o.width / 2} ${y + o.height / 2})`}, g);
        n = svg('rect', {x, y, width: o.width, height: o.height, ...style}, shape);
        state.resize = () => n.setAttribute('stroke-width', adaptive(1));
        if (o.preset === 'DJ_TRUCK') {
            n.setAttribute('fill', '#1d4ed8'); n.setAttribute('stroke', '#dc2626');
            svg('text', {x: x + o.width / 2, y: y + o.height / 2, 'dominant-baseline': 'middle',
                'text-anchor': 'middle', fill: '#dc2626', 'font-weight': 'bold', 'font-size': o.height * .5}, shape).textContent = 'DJ';
        }
    } else if (o.shape === 'polygon' || o.shape === 'polyline') {
        const points = o.points.map(p => p.join(',')).join(' ');
        n = svg(o.shape, {points, fill: o.shape === 'polygon' ? o.color : 'none',
            stroke: o.shape === 'polygon' ? '#111827' : o.color}, g);
        const dividers = [];
        if (o.type === 'Aiad' && o.segments > 0) {
            for (let i = 0; i <= o.segments; i++) dividers.push(svg('line', {stroke: o.color, 'pointer-events': 'none'}, g));
        }
        state.resize = () => {
            n.setAttribute('stroke-width', adaptive(o.strokeWidth || 1.5));
            if (o.dashed) n.setAttribute('stroke-dasharray', `${adaptive(8)} ${adaptive(6)}`);
            const angle = o.rotation * Math.PI / 180;
            dividers.forEach((line, i) => {
                const [a, b] = o.points;
                const x = a[0] + (b[0] - a[0]) * i / o.segments;
                const y = a[1] + (b[1] - a[1]) * i / o.segments;
                const dx = -Math.sin(angle) * adaptive(6), dy = Math.cos(angle) * adaptive(6);
                for (const [key, value] of Object.entries({x1: x - dx, y1: y - dy, x2: x + dx, y2: y + dy, 'stroke-width': adaptive(2)}))
                    line.setAttribute(key, value);
            });
        };
        if (o.shape === 'polyline') svg('polyline', {points, fill: 'none', stroke: 'transparent',
            'stroke-width': 18, 'vector-effect': 'non-scaling-stroke'}, g);
    } else if (o.shape === 'marker') {
        const shape = svg('g', {}, g);
        n = marker(shape, o.symbol, o.color);
        // JavaFX scales the 28px marker about its original centre, not its top-left corner.
        state.resize = () => shape.setAttribute('transform',
            `translate(${o.x + 14} ${o.y + 14}) rotate(${o.rotation}) scale(${adaptive(32) / 32}) translate(-14 -14)`);
    } else if (o.shape === 'text') {
        const reference = o.reference ? svg('line', {stroke: o.color, 'stroke-opacity': .7,
            'stroke-width': 1.5, 'stroke-dasharray': '6 4', 'vector-effect': 'non-scaling-stroke', 'pointer-events': 'none'}, g) : null;
        const shape = svg('g', {}, g);
        const box = textBox(o, shape); n = box.box;
        state.resize = () => {
            const k = adaptive(o.fontSize) / o.fontSize;
            shape.setAttribute('transform', `translate(${o.x} ${o.y}) scale(${k}) rotate(${o.rotation} ${box.width / 2} ${box.height / 2})`);
            if (reference) {
                // Clip the leader at the rotated text box boundary.
                const cx = o.x + box.width * k / 2, cy = o.y + box.height * k / 2;
                const angle = o.rotation * Math.PI / 180, cos = Math.cos(angle), sin = Math.sin(angle);
                const dx = o.reference[0] - cx, dy = o.reference[1] - cy;
                const lx = dx * cos + dy * sin, ly = -dx * sin + dy * cos;
                const ratio = Math.min(1, 1 / Math.max(Math.abs(lx) / (box.width * k / 2), Math.abs(ly) / (box.height * k / 2)));
                for (const [key, value] of Object.entries({x1: o.reference[0], y1: o.reference[1], x2: cx + dx * ratio, y2: cy + dy * ratio}))
                    reference.setAttribute(key, value);
            }
        };
    } else {
        n = svg('circle', {cx: o.x, cy: o.y, r: o.width / 2, ...style}, g);
        state.resize = () => {
            n.setAttribute('r', o.adaptive ? adaptive(o.width) / 2 : o.width / 2);
            n.setAttribute('stroke-width', adaptive(1));
        };
    }
    svg('title', {}, g).textContent = o.name;
    g.addEventListener('keydown', e => {
        if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); show(o); }
    });
    state.n = n;
    // A separate outline preserves the object's color and follows its own local transforms.
    const halo = n.cloneNode(false);
    halo.setAttribute('class', 'selection-halo');
    halo.setAttribute('fill', 'none');
    halo.setAttribute('stroke', '#f59e0b');
    halo.setAttribute('stroke-opacity', '1');
    halo.setAttribute('stroke-linejoin', 'round');
    halo.setAttribute('stroke-linecap', 'round');
    halo.setAttribute('vector-effect', 'non-scaling-stroke');
    halo.setAttribute('pointer-events', 'none');
    halo.removeAttribute('stroke-dasharray');
    halo.style.display = 'none';
    n.before(halo);
    state.halo = halo;
    nodes.set(o.id, state);
    g.style.display = o.visible ? '' : 'none';
    state.resize();
}

$('title').textContent = plan.name || 'Nimetu plaan';
$('profile').textContent = ({ORGANIZER: 'Korraldajavaade', TECHNICIAN: 'Tehnikavaade', PERMIT: 'Loataotluse vaade'}[plan.profile]) + ' · ainult vaatamiseks';
$('exported').textContent = plan.exportedAt ? 'Eksporditud ' + new Intl.DateTimeFormat('et-EE', {dateStyle: 'medium', timeStyle: 'short'}).format(new Date(plan.exportedAt)) : '';
if (plan.map.src) svg('image', {href: mapData || plan.map.src, x: 0, y: 0, width: plan.map.width, height: plan.map.height});
$('status').textContent = plan.map.src ? 'Lohista · suumi kahe sõrmega' : 'Aluskaart puudub';
plan.objects.forEach(render);
for (const entry of entries) {
    if (entry.type === 'Tekstid') continue;
    const label = svg('text', {class: 'map-name', 'text-anchor': 'start', 'dominant-baseline': 'text-before-edge', 'aria-hidden': 'true'});
    label.textContent = entry.name; labels.set(entry.id, label);
}

function updateLabels() {
    for (const entry of entries) {
        const label = labels.get(entry.id); if (!label) continue;
        const object = nodes.get(entry.id)?.o;
        const anchor = object?.label;
        const visible = entry.memberIds.some(id => nodes.get(id).g.style.display !== 'none');
        label.style.display = visible && anchor && ((namesVisible && (plan.profile === 'PERMIT' || anchor.visible)) || focusedLabel === entry.id) ? '' : 'none';
        if (!anchor) continue;
        // Desktop stores map offsets separately from adaptive screen-space placement.
        const factor = adaptive(32) / 32;
        label.setAttribute('x', anchor.x + anchor.dx * factor);
        label.setAttribute('y', anchor.y + anchor.dy * factor);
        label.setAttribute('font-size', adaptive(anchor.fontSize));
        label.setAttribute('stroke-width', adaptive(2));
    }
}
$('names-toggle').onclick = () => {
    namesVisible = !namesVisible; $('names-toggle').setAttribute('aria-pressed', String(namesVisible)); update();
};
function update() {
    world.setAttribute('transform', `translate(${tx} ${ty}) scale(${scale})`);
    for (const state of nodes.values()) {
        state.resize();
        if (logicalByMember.get(state.o.id)?.id !== selected) continue;
        for (const key of ['x', 'y', 'width', 'height', 'rx', 'ry', 'cx', 'cy', 'r', 'points', 'transform']) {
            if (state.n.hasAttribute(key)) state.halo.setAttribute(key, state.n.getAttribute(key));
        }
        const matrix = state.n.getScreenCTM();
        const stroke = Number(state.n.getAttribute('stroke-width') || 0) * (matrix ? Math.hypot(matrix.a, matrix.b) : scale);
        // Three screen pixels outside the original stroke, even inside adaptive text/marker groups.
        state.halo.setAttribute('stroke-width', stroke + 6);
    }
    updateLabels();
    updateScaleBar();
}
function niceDistance(value) {
    const power = 10 ** Math.floor(Math.log10(Math.max(value, .000001)));
    const normalized = value / power;
    return (normalized >= 5 ? 5 : normalized >= 2 ? 2 : 1) * power;
}
function updateScaleBar() {
    const meters = niceDistance(110 / Math.max(scale * plan.pixelsPerMeter, .000001));
    $('scale-line').style.width = `${meters * plan.pixelsPerMeter * scale}px`;
    $('scale-label').textContent = meters >= 1000 ? `${meters / 1000} km` : `${Number(meters.toFixed(2))} m`;
}
function fit() {
    // Re-evaluate adaptive annotation bounds after changing the zoom.
    for (let i = 0; i < 3; i++) {
        update();
        const b = world.getBBox(), left = Math.min(0, b.x), top = Math.min(0, b.y);
        const w = Math.max(b.x + b.width, plan.map.width, 100) - left;
        const h = Math.max(b.y + b.height, plan.map.height, 100) - top;
        scale = Math.max(.001, Math.min((viewport.clientWidth - 36) / w, (viewport.clientHeight - 36) / h));
        tx = (viewport.clientWidth - w * scale) / 2 - left * scale;
        ty = (viewport.clientHeight - h * scale) / 2 - top * scale;
    }
    update();
}
function zoom(f, x = viewport.clientWidth / 2, y = viewport.clientHeight / 2) {
    const next = Math.max(.001, Math.min(40, scale * f));
    tx = x - (x - tx) * next / scale; ty = y - (y - ty) * next / scale;
    scale = next; update();
}
function para(text) {
    const p = document.createElement('p'); p.textContent = text; $('details').append(p);
}
function show(o) {
    o = logicalByMember.get(o.id) || o;
    selected = o.id; focusedLabel = o.id;
    for (const [id, state] of nodes) {
        const active = o.memberIds.includes(id);
        state.halo.style.display = active ? '' : 'none';
        state.g.setAttribute('aria-pressed', String(active));
    }
    syncRows(); update(); revealRow(o);
    $('objectName').textContent = o.name; $('details').replaceChildren();
    para(o.type + (o.group ? ' · ' + o.group : ''));
    if (o.widthMeters) para(`Mõõdud: ${o.widthMeters} × ${o.heightMeters} m`);
    if (o.lengthMeters) para(`Pikkus: ${Number(o.lengthMeters.toFixed(1))} m` + (o.segments ? ` · ${o.segments} aeda` : ''));
    if (o.parts) para(`${o.parts} osa` + ('stoneCount' in o ? ` · ${o.stoneCount} aiakivi` : ''));
    if (o.connector) para(o.connector);
    if (o.lengths) para('Kaablitükid: ' + o.lengths);
    if (o.notes) para(o.notes);
    for (const i of o.inventory || []) para(`${i.name} × ${i.quantity}${i.notes ? ' · ' + i.notes : ''}`);
    for (const e of o.equipment || []) para(e.name + ('requiredWatts' in e ? ` · ${e.requiredWatts} W` : ''));
    if ('capacityWatts' in o) para(`Võimsus: ${o.capacityWatts} W`);
    for (const c of o.connections || []) para(`Toide: ${c.source} · ${c.connector}\n${c.notes}\n${c.lengths}`);
    $('info').hidden = false;
    updateOverlayLayout();
}
function clearSelection() {
    selected = null; focusedLabel = null; $('info').hidden = true;
    for (const state of nodes.values()) {
        state.halo.style.display = 'none'; state.g.setAttribute('aria-pressed', 'false');
    }
    syncRows(); updateOverlayLayout(); update();
}
function go(o) {
    o = logicalByMember.get(o.id) || o;
    if (mobile() && !$('objects-panel').hidden) setPanel(false, false);
    revealObject(o);
    applyVisibility();
    // Fit the entire logical object (including every fence row), not just the touched row.
    update();
    for (let i = 0; i < 3; i++) {
        const boxes = o.memberIds.map(id => nodes.get(id).g.getBBox());
        const left = Math.min(...boxes.map(b => b.x)), top = Math.min(...boxes.map(b => b.y));
        const right = Math.max(...boxes.map(b => b.x + b.width)), bottom = Math.max(...boxes.map(b => b.y + b.height));
        scale = Math.min(scale, (viewport.clientWidth - 48) / Math.max(right - left, 1), viewport.clientHeight * .48 / Math.max(bottom - top, 1));
        scale = Math.max(.001, scale);
        tx = viewport.clientWidth / 2 - (left + right) / 2 * scale;
        ty = viewport.clientHeight * .30 - (top + bottom) / 2 * scale;
        update();
    }
    update(); show(o);
    if (mobile()) $('close').focus({preventScroll: true});
}
for (const type of enabled) {
    const label = document.createElement('label'), c = document.createElement('input');
    c.type = 'checkbox'; c.checked = true; c.value = type;
    c.onchange = () => {
        c.checked ? enabled.add(type) : enabled.delete(type);
        applyVisibility();
    };
    label.append(c, document.createTextNode(type)); $('layers').append(label);
}

// Visibility is recomputed from independent object/group/layer state and explicit dependencies.
function isVisible(id, visiting = new Set()) {
    const o = nodes.get(id)?.o;
    if (!o || visiting.has(id) || hiddenObjects.has(id) || hiddenGroups.has(groupKey(o)) || !enabled.has(o.type)) return false;
    const next = new Set(visiting); next.add(id);
    return (o.dependsOn || []).every(parent => isVisible(parent, next));
}
function revealObject(entry, visited = new Set()) {
    for (const id of entry.memberIds) {
        if (visited.has(id)) continue;
        visited.add(id);
        const o = nodes.get(id)?.o;
        if (!o) continue;
        hiddenObjects.delete(id); hiddenGroups.delete(groupKey(o)); enabled.add(o.type);
        for (const parent of o.dependsOn || []) {
            const dependency = logicalByMember.get(parent);
            if (dependency) revealObject(dependency, visited);
        }
    }
    document.querySelectorAll('#layers input').forEach(c => c.checked = enabled.has(c.value));
}
function applyVisibility() {
    for (const o of plan.objects) nodes.get(o.id).g.style.display = isVisible(o.id) ? '' : 'none';
    syncRows(); update();
}
function revealRow(entry) {
    const key = groupKey(entry);
    if (collapsedGroups.delete(key) || !rowNodes.has(entry.id)) {
        $('objects-search').value = ''; renderList();
    }
    if (!$('objects-panel').hidden) rowNodes.get(entry.id)?.scrollIntoView({block: 'nearest'});
}
function paintEye(button, visible) {
    button.replaceChildren();
    const icon = svg('svg', {viewBox: '0 0 24 24', width: 20, height: 20, fill: 'none',
        stroke: 'currentColor', 'stroke-width': 1.7, 'aria-hidden': 'true'}, button);
    svg('path', {d: 'M2 12 Q12 1 22 12 Q12 23 2 12Z'}, icon);
    svg('circle', {cx: 12, cy: 12, r: 3}, icon);
    if (!visible) svg('path', {d: 'M3 3 L21 21', 'stroke-width': 2.5}, icon);
}
function visibilityButton(label, action) {
    const button = document.createElement('button'); button.className = 'visibility-toggle';
    button.setAttribute('aria-label', label); button.onclick = action;
    return button;
}
function syncRows() {
    for (const [key, {eye, label}] of groupNodes) {
        const visible = !hiddenGroups.has(key);
        paintEye(eye, visible);
        eye.setAttribute('aria-pressed', String(visible));
        eye.setAttribute('aria-label', `${visible ? 'Peida' : 'Näita'} grupp: ${label}`);
    }
    for (const entry of entries) {
        const row = rowNodes.get(entry.id);
        if (!row) continue;
        const visible = entry.memberIds.some(id => nodes.get(id).g.style.display !== 'none');
        row.classList.toggle('is-selected', selected === entry.id);
        row.setAttribute('aria-pressed', String(selected === entry.id));
        const eye = row.parentElement.querySelector('.visibility-toggle');
        paintEye(eye, visible);
        eye.setAttribute('aria-label', `${visible ? 'Peida' : 'Näita'} objekt: ${entry.name}`);
        eye.setAttribute('aria-pressed', String(visible));
        row.querySelector('.row-state').textContent = [!visible ? 'peidetud' : '', entry.locked ? 'lukus' : '', entry.groupLocked ? 'grupilukk' : ''].filter(Boolean).join(' · ');
    }
}

function renderList() {
    const query = $('objects-search').value.trim().toLocaleLowerCase('et');
    const matches = entries.filter(o => [o.name, o.group, o.typeName, o.detail].join(' ').toLocaleLowerCase('et').includes(query));
    $('objects-list').replaceChildren(); rowNodes.clear(); groupNodes.clear();
    $('objects-count').textContent = `${matches.length} / ${entries.length}`;
    const groups = new Map();
    for (const entry of matches) {
        const group = groupKey(entry);
        if (!groups.has(group)) groups.set(group, []);
        groups.get(group).push(entry);
    }
    for (const [name, members] of [...groups].sort(([a], [b]) => (a === 'plaanisepp_cables' ? 1 : b === 'plaanisepp_cables' ? -1 : a.localeCompare(b, 'et')))) {
        const section = document.createElement('section');
        section.dataset.group = name;
        const header = document.createElement('div'); header.className = 'group-header';
        const title = document.createElement('button'); title.className = 'group-collapse';
        const label = name === 'plaanisepp_cables' ? 'Kaablid' : name;
        const body = document.createElement('div'); body.hidden = collapsedGroups.has(name);
        const refresh = () => {
            title.textContent = `${body.hidden ? '▸' : '▾'} ${label} (${members.length})`;
            title.setAttribute('aria-expanded', String(!body.hidden));
        };
        title.onclick = () => {
            body.hidden = !body.hidden;
            body.hidden ? collapsedGroups.add(name) : collapsedGroups.delete(name); refresh();
        };
        refresh();
        const eye = visibilityButton(`Peida grupp: ${label}`, () => {
            hiddenGroups.has(name) ? hiddenGroups.delete(name) : hiddenGroups.add(name);
            applyVisibility();
        });
        groupNodes.set(name, {eye, label});
        header.append(title, eye); section.append(header, body);
        for (const entry of members) {
            const row = document.createElement('button'); row.className = 'object-row'; row.dataset.entryId = entry.id;
            const symbol = svg('svg', {viewBox: '0 0 16 16', class: 'legend-icon', 'aria-hidden': 'true'}, row);
            for (const stroke of entry.icon || []) {
                const points = [];
                for (let i = 0; i < stroke.length; i += 2) points.push(`${stroke[i]},${stroke[i + 1]}`);
                svg('polyline', {points: points.join(' '), fill: 'none', stroke: 'currentColor', 'stroke-width': 1.5,
                    'stroke-linecap': 'round', 'stroke-linejoin': 'round'}, symbol);
            }
            const colors = document.createElement('span'); colors.className = 'row-colors';
            for (const color of entry.colors || []) {
                const swatch = document.createElement('span'); swatch.className = 'row-color'; swatch.style.backgroundColor = color;
                swatch.title = color; colors.append(swatch);
            }
            const text = document.createElement('span'); text.className = 'row-copy';
            const name = document.createElement('span'); name.className = 'row-name'; name.textContent = entry.name;
            const detail = document.createElement('span'); detail.className = 'row-detail';
            detail.textContent = [entry.typeName || entry.type, entry.detail].filter(Boolean).join(' · ');
            const state = document.createElement('span'); state.className = 'row-state';
            text.append(name, detail, state); row.append(colors, text);
            row.onclick = () => go(entry);
            const wrapper = document.createElement('div'); wrapper.className = 'object-list-row';
            const eye = visibilityButton(`Peida objekt: ${entry.name}`, () => {
                if (entry.memberIds.some(id => isVisible(id))) entry.memberIds.forEach(id => hiddenObjects.add(id));
                else revealObject(entry);
                applyVisibility();
            });
            wrapper.append(row, eye); body.append(wrapper);
            rowNodes.set(entry.id, row);
        }
        $('objects-list').append(section);
    }
    if (!matches.length) $('objects-list').textContent = query ? 'Vasteid ei leitud' : 'Plaanis pole objekte';
    syncRows();
}

function mobile() { return window.matchMedia('(max-width: 699px)').matches; }
function setPanel(open, focus = true) {
    $('objects-panel').hidden = !open;
    $('objects-toggle').setAttribute('aria-expanded', String(open));
    layout();
    if (focus) (open ? $('objects-search') : $('objects-toggle')).focus({preventScroll: true});
}
$('objects-toggle').onclick = () => setPanel($('objects-panel').hidden);
$('objects-close').onclick = () => setPanel(false);
$('objects-search').addEventListener('input', renderList);
$('objects-panel').addEventListener('keydown', e => {
    if (e.key === 'Escape') { e.preventDefault(); setPanel(false); }
    if (e.key === 'Tab' && mobile()) {
        const controls = [...$('objects-panel').querySelectorAll('button, input')].filter(n => n.getClientRects().length);
        const first = controls[0], last = controls.at(-1);
        if (e.shiftKey && document.activeElement === first) { e.preventDefault(); last.focus(); }
        if (!e.shiftKey && document.activeElement === last) { e.preventDefault(); first.focus(); }
    }
});

const pointers = new Map();
let start = null, moved = false;
function local(e) {
    const r = viewport.getBoundingClientRect(); return {x: e.clientX - r.left, y: e.clientY - r.top};
}
viewport.addEventListener('pointerdown', e => {
    if (e.button !== 0) return;
    pointers.set(e.pointerId, local(e)); viewport.setPointerCapture(e.pointerId);
    if (pointers.size === 1) { start = {...local(e), id: e.target.closest('[data-id]')?.dataset.id}; moved = false; }
    else moved = true;
});
viewport.addEventListener('pointermove', e => {
    if (!pointers.has(e.pointerId)) return;
    const old = [...pointers.values()]; pointers.set(e.pointerId, local(e)); const now = [...pointers.values()];
    if (start && Math.hypot(local(e).x - start.x, local(e).y - start.y) > 5) moved = true;
    if (now.length === 1) { tx += now[0].x - old[0].x; ty += now[0].y - old[0].y; update(); }
    else if (now.length === 2) {
        const mid = a => ({x: (a[0].x + a[1].x) / 2, y: (a[0].y + a[1].y) / 2});
        const dist = a => Math.hypot(a[0].x - a[1].x, a[0].y - a[1].y);
        const a = mid(old), b = mid(now);
        if (dist(old) > 0) zoom(dist(now) / dist(old), a.x, a.y);
        tx += b.x - a.x; ty += b.y - a.y; update();
    }
});
function end(e) {
    if (!pointers.has(e.pointerId)) return;
    pointers.delete(e.pointerId);
    if (!moved && start?.id) {
        const o = plan.objects.find(o => o.id === start.id); if (o) show(o);
    } else if (!moved && start && !start.id) clearSelection();
    if (!pointers.size) start = null;
}
viewport.addEventListener('pointerup', end);
viewport.addEventListener('pointercancel', e => { moved = true; end(e); });
viewport.addEventListener('lostpointercapture', e => pointers.delete(e.pointerId));
viewport.addEventListener('wheel', e => { e.preventDefault(); const p = local(e); zoom(Math.exp(-e.deltaY * .002), p.x, p.y); }, {passive: false});
$('fit').onclick = fit; $('plus').onclick = () => zoom(1.4); $('minus').onclick = () => zoom(1 / 1.4);
$('reset').onclick = () => {
    hiddenObjects.clear(); initialHiddenObjects.forEach(id => hiddenObjects.add(id));
    hiddenGroups.clear(); initialHiddenGroups.forEach(group => hiddenGroups.add(group));
    enabled.clear(); initialEnabled.forEach(type => enabled.add(type));
    collapsedGroups.clear(); selected = null; focusedLabel = null; namesVisible = false;
    $('names-toggle').setAttribute('aria-pressed', 'false'); $('info').hidden = true;
    for (const state of nodes.values()) {
        state.halo.style.display = 'none'; state.g.setAttribute('aria-pressed', 'false');
    }
    document.querySelectorAll('#layers input').forEach(c => c.checked = enabled.has(c.value));
    $('objects-search').value = ''; renderList(); applyVisibility(); setPanel(!mobile(), false); fit();
};
$('close').onclick = clearSelection;
function updateOverlayLayout() {
    $('scale-bar').style.bottom = $('info').hidden ? '12px' : `${$('info').offsetHeight + 24}px`;
}
function layout() {
    const top = $('layers').getBoundingClientRect().bottom;
    const widthBefore = viewport.clientWidth;
    const side = !mobile() && !$('objects-panel').hidden ? Math.min(360, window.innerWidth * .36) : 0;
    viewport.style.top = top + 'px'; viewport.style.left = side + 'px';
    $('objects-panel').style.top = mobile() ? '0px' : top + 'px';
    $('objects-panel').style.width = mobile() ? '100%' : side + 'px';
    const modal = mobile() && !$('objects-panel').hidden;
    $('objects-panel').setAttribute('role', modal ? 'dialog' : 'complementary');
    if (modal) $('objects-panel').setAttribute('aria-modal', 'true'); else $('objects-panel').removeAttribute('aria-modal');
    for (const id of ['toolbar', 'layers', 'viewport', 'info']) $(id).inert = modal;
    $('info').style.left = side + 12 + 'px';
    $('info').style.maxWidth = `calc(100vw - ${side + 24}px)`;
    tx += (viewport.clientWidth - widthBefore) / 2;
    updateOverlayLayout();
    update();
}
window.addEventListener('resize', () => { layout(); fit(); });
renderList(); applyVisibility(); setPanel(!mobile(), false); fit();

// Print a separate complete map, leaving the interactive pan/zoom and selection untouched.
function preparePrint() {
    $('print-title').textContent = plan.name || 'Nimetu plaan';
    $('print-profile').textContent = $('profile').textContent;
    $('print-exported').textContent = $('exported').textContent;
    const savedScale = scale;
    // Use a stable print scale for adaptive symbols and labels regardless of the current zoom.
    scale = Math.min(1000 / Math.max(plan.map.width, 100), 600 / Math.max(plan.map.height, 100));
    update();
    const clone = $('canvas').cloneNode(true); clone.removeAttribute('id');
    const group = clone.querySelector('#world'); group.removeAttribute('id'); group.removeAttribute('transform');
    clone.querySelectorAll('.selection-halo').forEach(n => n.remove());
    clone.querySelectorAll('[tabindex]').forEach(n => n.removeAttribute('tabindex'));
    clone.querySelectorAll('[data-id]').forEach(n => n.removeAttribute('data-id'));
    const clonedMap = clone.querySelector('image');
    if (clonedMap && mapData) {
        clonedMap.setAttribute('href', mapData);
        clonedMap.setAttributeNS('http://www.w3.org/1999/xlink', 'xlink:href', mapData);
    }
    $('print-map').replaceChildren(clone);
    const box = world.getBBox();
    const left = Math.min(0, box.x), top = Math.min(0, box.y);
    const width = Math.max(plan.map.width, box.x + box.width, 100) - left;
    const height = Math.max(plan.map.height, box.y + box.height, 100) - top;
    scale = savedScale; update();
    clone.setAttribute('viewBox', `${left - 12} ${top - 12} ${width + 24} ${height + 24}`);
    const printMeters = niceDistance(width * .15 / plan.pixelsPerMeter);
    const printWidth = printMeters * plan.pixelsPerMeter;
    const scaleGroup = svg('g', {'aria-hidden': 'true'}, group);
    const sx = left + width * .04, sy = top + height * .94;
    svg('rect', {x: sx - width * .012, y: sy - height * .055,
        width: printWidth + width * .024, height: height * .075, rx: width * .006,
        fill: 'white', 'fill-opacity': .88}, scaleGroup);
    svg('path', {d: `M${sx} ${sy - height * .012}V${sy}H${sx + printWidth}V${sy - height * .012}`,
        fill: 'none', stroke: '#17263c', 'stroke-width': width * .002}, scaleGroup);
    const scaleText = svg('text', {x: sx + printWidth / 2, y: sy - height * .018,
        'text-anchor': 'middle', 'font-size': width * .014, fill: '#17263c', stroke: 'white',
        'stroke-width': width * .004, 'paint-order': 'stroke'}, scaleGroup);
    scaleText.textContent = printMeters >= 1000 ? `${printMeters / 1000} km` : `${Number(printMeters.toFixed(2))} m`;
    $('print-legend').replaceChildren();
    const heading = document.createElement('h2'); heading.textContent = 'Objektid'; $('print-legend').append(heading);
    for (const entry of entries) {
        if (!entry.memberIds.some(id => isVisible(id))) continue;
        const row = document.createElement('p');
        row.textContent = entry.name + ' · ' + (entry.typeName || entry.type)
            + (entry.widthMeters ? ` · ${entry.widthMeters} × ${entry.heightMeters} m` : '')
            + (entry.lengthMeters ? ` · ${Number(entry.lengthMeters.toFixed(1))} m` : '');
        const icon = svg('svg', {viewBox: '0 0 16 16', class: 'legend-icon'}, row);
        for (const stroke of entry.icon || []) {
            const points = []; for (let i = 0; i < stroke.length; i += 2) points.push(`${stroke[i]},${stroke[i + 1]}`);
            svg('polyline', {points: points.join(' '), fill: 'none', stroke: '#111827', 'stroke-width': 1.5}, icon);
        }
        const colors = document.createElement('span'); colors.className = 'row-colors';
        for (const color of entry.colors || []) {
            const swatch = document.createElement('span'); swatch.className = 'row-color'; swatch.style.backgroundColor = color;
            colors.append(swatch);
        }
        row.prepend(icon, colors);
        $('print-legend').append(row);
    }
}
window.addEventListener('beforeprint', preparePrint);
$('print').onclick = async () => {
    await printMapReady; preparePrint();
    await new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)));
    window.print();
};
