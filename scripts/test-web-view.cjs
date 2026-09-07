// Run after :planner-core:webViewBrowserFixture. Requires Playwright and a Chromium browser.
const { chromium } = require(process.env.PLAYWRIGHT_MODULE || 'playwright');
const assert = require('node:assert/strict');
const path = require('node:path');
const { pathToFileURL } = require('node:url');
const folder = path.resolve(process.argv[2] || 'planner-core/build/web-view-fixture');

(async () => {
    const browser = await chromium.launch({executablePath: process.env.BROWSER_EXECUTABLE || undefined, headless: true});
    try {
        const context = await browser.newContext({viewport: {width: 1200, height: 900}, hasTouch: true});
        const page = await context.newPage(), errors = [];
        page.on('pageerror', e => errors.push(e.message));
        await page.goto(pathToFileURL(path.join(folder, 'technician/index.html')).href);
        assert.match(await page.locator('#exported').textContent(), /^Eksporditud /);
        assert.match(await page.locator('#scale-label').textContent(), / (m|km)$/);
        const scaleWidth = await page.locator('#scale-line').evaluate(n => n.getBoundingClientRect().width);
        assert.ok(scaleWidth >= 40 && scaleWidth <= 110);
        assert.equal(await page.locator('[data-id^="cable:"]').count(), 4);
        assert.equal(await page.locator('[data-id="line"] > polyline:not(.selection-halo)').first().getAttribute('stroke'), '#16a34a');
        assert.equal(await page.locator('[data-id="fence"] > polyline:not(.selection-halo)').first().getAttribute('stroke'), '#dc2626');
        assert.equal(await page.locator('[data-id="fence"] > line').count(), 13);
        assert.match(await page.locator('[data-id="text"]').textContent(), /Esimene rida/);
        assert.match(await page.locator('[data-id="text"]').textContent(), /enne üritust/);
        for (const id of ['WC', 'SECURITY', 'INFO', 'START_FINISH', 'SAUNA', 'MEMBER'])
            assert.equal(await page.locator(`[data-id="${id}"] rect:not(.selection-halo)`).first().getAttribute('width'), '28');

        assert.equal(await page.locator('#objects-panel').isVisible(), true);
        assert.ok((await page.locator('#objects-toggle').boundingBox()).x > (await page.locator('#title').boundingBox()).x);
        const panel = await page.locator('#objects-panel').boundingBox();
        assert.equal(panel.x, 0); assert.equal(panel.width, 360);
        assert.equal((await page.locator('#viewport').boundingBox()).x, 360);
        assert.equal(await page.locator('[data-entry-id="fence"]').count(), 1);
        assert.equal(await page.locator('[data-entry-id="fence-continuation"]').count(), 0);
        await page.locator('[data-entry-id="fence"]').click();
        assert.equal(await page.locator('[data-id="fence"]').evaluate(n => getComputedStyle(n).outlineStyle), 'none');
        for (const id of ['fence', 'fence-continuation'])
            assert.equal(await page.locator(`[data-id="${id}"]`).getAttribute('aria-pressed'), 'true');
        assert.match(await page.locator('#details').textContent(), /16 aeda/);
        assert.match(await page.locator('#details').textContent(), /2 osa/);
        const overlayPositions = await page.evaluate(() => ({
            scaleRight: $('scale-bar').getBoundingClientRect().right,
            scaleTop: $('scale-bar').getBoundingClientRect().top,
            viewportRight: viewport.getBoundingClientRect().right,
            viewportTop: viewport.getBoundingClientRect().top
        }));
        assert.ok(overlayPositions.scaleRight <= overlayPositions.viewportRight - 12);
        assert.ok(overlayPositions.scaleTop >= overlayPositions.viewportTop + 12);
        assert.equal(await page.locator('#status').isVisible(), false);
        await page.locator('#close').click();
        await page.evaluate(() => show(nodes.get('tent').o));
        await page.locator('#viewport').click({position: {x: 40, y: 40}});
        assert.equal(await page.locator('.selection-halo:visible').count(), 0);
        assert.equal(await page.locator('#info').isVisible(), false);
        const fencePoint = await page.locator('[data-id="fence-continuation"] > polyline[stroke="transparent"]').evaluate(n => {
            const b = n.getBBox(), p = new DOMPoint(b.x + b.width / 2, b.y + b.height / 2).matrixTransform(n.getScreenCTM());
            return {x: p.x, y: p.y};
        });
        await page.touchscreen.tap(fencePoint.x, fencePoint.y);
        assert.equal(await page.locator('#objectName').textContent(), 'Piirdeaed');
        await page.locator('#close').click();
        await page.locator('#objects-search').fill('Piirdea');
        assert.equal(await page.locator('.object-row').count(), 1);
        await page.locator('#objects-search').fill('');
        await page.locator('#objects-close').click();

        // Visibility controls remain reversible and parent visibility governs linked drawings.
        await page.locator('#objects-toggle').click();
        assert.equal(await page.locator('#objects-list section').last().getAttribute('data-group'), 'plaanisepp_cables');
        const eye = id => page.locator(`[data-entry-id="${id}"]`).locator('..').locator('.visibility-toggle');
        const shown = id => page.locator(`[data-id="${id}"]`).evaluate(n => n.style.display !== 'none');
        await eye('tent').click();
        assert.equal(await shown('tent'), false); assert.equal(await shown('text'), false);
        await page.locator('[data-entry-id="tent"]').click();
        assert.equal(await shown('tent'), true); assert.equal(await shown('text'), true);
        await eye('tent').click(); assert.equal(await shown('tent'), false);
        await eye('tent').click(); assert.equal(await shown('text'), true);
        const cableId = await page.evaluate(() => plan.objects.find(o => o.dependsOn?.includes('power0')).id);
        await eye('power0').click(); assert.equal(await shown(cableId), false);
        await eye('power0').click(); assert.equal(await shown(cableId), true);
        await eye(cableId).click();
        await eye('power0').click(); await eye('power0').click();
        assert.equal(await shown(cableId), false); // Independent cable hiding survives parent toggles.
        await eye(cableId).click();
        const group = page.locator('section[data-group="Määramata"]');
        await eye('WC').click();
        await group.locator('.group-header .visibility-toggle').click();
        assert.equal(await shown('tent'), false); assert.equal(await shown(cableId), false);
        await group.locator('.group-header .visibility-toggle').click();
        assert.equal(await shown('tent'), true); assert.equal(await shown('WC'), false);
        await eye('WC').click();
        await page.locator('#names-toggle').click();
        await page.locator('#reset').click();
        assert.equal(await shown('WC'), true);
        assert.equal(await page.locator('#names-toggle').getAttribute('aria-pressed'), 'false');
        assert.equal(await page.locator('#objects-search').inputValue(), '');
        assert.equal(await page.locator('.selection-halo:visible').count(), 0);
        assert.equal(await page.locator('#objects-panel').isVisible(), true);
        await page.locator('#layers input[value="Telgid"]').uncheck();
        assert.equal(await shown('text'), false); assert.equal(await shown(cableId), false);
        await page.locator('#layers input[value="Telgid"]').check();
        assert.equal(await shown('text'), true); assert.equal(await shown(cableId), true);
        assert.deepEqual(await page.evaluate(() => {
            const o = nodes.get('tent').o;
            o.dependsOn = ['missing']; applyVisibility(); const missing = isVisible('tent');
            o.dependsOn = ['text']; applyVisibility(); const cycle = isVisible('tent');
            delete o.dependsOn; applyVisibility(); return {missing, cycle};
        }), {missing: false, cycle: false});
        await group.locator('.group-collapse').click();
        assert.equal(await page.locator('[data-entry-id="tent"]').isVisible(), false);
        await page.evaluate(() => show(plan.objects.find(o => o.id === 'tent')));
        assert.equal(await page.locator('[data-entry-id="tent"]').isVisible(), true);
        assert.equal(await group.locator('.group-collapse').getAttribute('aria-expanded'), 'true');
        const rowBox = await page.locator('[data-entry-id="tent"]').boundingBox();
        const listBox = await page.locator('#objects-list').boundingBox();
        assert.ok(rowBox.y >= listBox.y && rowBox.y + rowBox.height <= listBox.y + listBox.height);
        const gentle = await page.evaluate(() => {
            scale = .2; update(); go(entries.find(o => o.id === 'WC')); return scale;
        });
        assert.equal(gentle, .2);
        await page.locator('#close').click();
        await page.locator('#objects-close').click();

        await page.locator('#names-toggle').click();
        assert.equal(await page.locator('#names-toggle').getAttribute('aria-pressed'), 'true');
        assert.ok(await page.locator('.map-name:visible').count() > 0);
        const labelState = await page.evaluate(() => {
            const entry = entries.find(o => o.id === 'fence');
            return [...labels.values()].filter(n => n.textContent === entry.name).length;
        });
        assert.equal(labelState, 1);
        for (const zoom of [.02, .1, 1, 4]) {
            const actual = await page.evaluate(z => {
                scale = z; update();
                const label = labels.get('tent');
                return {x: +label.getAttribute('x'), y: +label.getAttribute('y'), font: +label.getAttribute('font-size')};
            }, zoom);
            const k = Math.min(1.6, Math.max(1, Math.max(zoom, .1))) / Math.max(zoom, .1);
            assert.equal(actual.x, 500); assert.ok(Math.abs(actual.y - (350 - 24 * k)) < .001);
            assert.ok(actual.font * zoom < 30);
        }
        await page.evaluate(() => {
            namesVisible = false;
            nodes.get('tent').o.label.visible = false;
            show(nodes.get('tent').o);
        });
        assert.equal(await page.evaluate(() => labels.get('tent').style.display), '');
        await page.locator('#close').click();
        assert.equal(await page.evaluate(() => labels.get('tent').style.display), 'none');
        await page.evaluate(() => { nodes.get('tent').o.label.visible = true; namesVisible = true; update(); });
        const printState = await page.evaluate(() => {
            const original = {scale, tx, ty, selected}; preparePrint();
            return {same: JSON.stringify(original) === JSON.stringify({scale, tx, ty, selected}),
                selection: document.querySelectorAll('#print-map .selection-halo').length,
                viewBox: document.querySelector('#print-map svg').getAttribute('viewBox')};
        });
        assert.equal(printState.same, true); assert.equal(printState.selection, 0);
        assert.ok(printState.viewBox);
        assert.match(await page.locator('#print-exported').textContent(), /^Eksporditud /);
        assert.match(await page.locator('#print-map text').last().textContent(), / (m|km)$/);
        assert.ok((await page.locator('#print-map image').getAttribute('href')).startsWith('data:image/png;base64,'));
        assert.ok(await page.locator('#print-legend .legend-icon').count() > 0);
        assert.ok(await page.locator('#print-legend .row-color').count() > 0);
        await page.evaluate(() => $('print-map').replaceChildren());
        await page.locator('#names-toggle').click();

        // Every outline uses the shape's own geometry/transform, with a constant 3px outer margin.
        for (const id of ['power0', 'WC', 'text']) {
            for (const zoom of [.15, .25, 1, 2, 6]) {
                const outline = await page.evaluate(({id, zoom}) => {
                    show(plan.objects.find(o => o.id === id));
                    scale = zoom; update();
                    const {n, halo} = nodes.get(id), matrix = n.getScreenCTM();
                    const shapeStroke = Number(n.getAttribute('stroke-width') || 0) * Math.hypot(matrix.a, matrix.b);
                    return {margin: (Number(halo.getAttribute('stroke-width')) - shapeStroke) / 2,
                        effect: halo.getAttribute('vector-effect'),
                        shape: [n.getBoundingClientRect().x, n.getBoundingClientRect().y, n.getBoundingClientRect().width, n.getBoundingClientRect().height],
                        outline: [halo.getBoundingClientRect().x, halo.getBoundingClientRect().y, halo.getBoundingClientRect().width, halo.getBoundingClientRect().height]};
                }, {id, zoom});
                assert.equal(outline.effect, 'non-scaling-stroke');
                assert.ok(Math.abs(outline.margin - 3) < .001);
                for (let i = 0; i < 4; i++) assert.ok(Math.abs(outline.shape[i] - outline.outline[i]) < .01);
            }
        }
        await page.locator('#close').click();

        // Exact screen dimensions verify the desktop density/zoom rules, not just a transform change.
        for (const zoom of [.25, 1, 2]) {
            await page.evaluate(z => {scale = z; tx = 0; ty = 0; update();}, zoom);
            const sizes = await page.evaluate(() => {
                const width = selector => document.querySelector(selector).getBoundingClientRect().width;
                return {power: width('[data-id="power0"] > circle:not(.selection-halo)'), marker: width('[data-id="WC"] rect:not(.selection-halo)'),
                    fence: Number(document.querySelector('[data-id="fence"] > polyline:not(.selection-halo)').getAttribute('stroke-width')) * scale};
            });
            const factor = Math.min(1.6, Math.max(1, zoom));
            assert.ok(Math.abs(sizes.power - 48 * factor) < .01, `power size at zoom ${zoom}`);
            assert.ok(Math.abs(sizes.marker - 28 * factor) < .01, `marker size at zoom ${zoom}`);
            assert.ok(sizes.fence >= 3, `readable line at zoom ${zoom}`);
        }
        await page.locator('#fit').click();
        await page.screenshot({path: path.join(folder, 'desktop.png')});
        await page.setViewportSize({width: 390, height: 844});
        const mobileControls = await page.evaluate(() => ({
            objects: $('objects-toggle').getBoundingClientRect(), names: $('names-toggle').getBoundingClientRect(),
            print: $('print').getBoundingClientRect(), fit: $('fit').getBoundingClientRect(), reset: $('reset').getBoundingClientRect(),
            plus: $('plus').getBoundingClientRect(), minus: $('minus').getBoundingClientRect(),
            userSelect: getComputedStyle(viewport).userSelect,
            tapHighlight: getComputedStyle(document.querySelector('.object')).webkitTapHighlightColor
        }));
        assert.ok(Math.abs(mobileControls.objects.y - mobileControls.names.y) < 1);
        assert.ok(Math.abs(mobileControls.fit.y - mobileControls.plus.y) < 1);
        assert.ok(Math.abs(mobileControls.fit.y - mobileControls.reset.y) < 1);
        assert.ok(Math.abs(mobileControls.plus.y - mobileControls.minus.y) < 1);
        assert.equal(mobileControls.userSelect, 'none');
        assert.ok(['rgba(0, 0, 0, 0)', 'transparent'].includes(mobileControls.tapHighlight));
        await page.locator('#objects-toggle').click();
        const mobilePanel = await page.locator('#objects-panel').boundingBox();
        assert.deepEqual(mobilePanel, {x: 0, y: 0, width: 390, height: 844});
        assert.equal(await page.locator('#objects-panel').getAttribute('aria-modal'), 'true');
        await page.locator('#objects-search').fill('Korraldajate');
        await page.locator('[data-entry-id="tent"]').click();
        assert.equal(await page.locator('#objects-panel').isVisible(), false);
        assert.equal(await page.locator('#objectName').textContent(), 'Korraldajate telk');
        await page.locator('#close').click();
        await page.locator('#objects-toggle').click(); await page.locator('#objects-search').fill('Korraldajate'); await page.locator('.object-row').first().click();
        assert.match(await page.locator('#details').textContent(), /Tool × 4/);
        assert.doesNotMatch(await page.locator('#details').textContent(), /Asukoht:|pööre:|\bpx\b/);
        await page.locator('#close').click();  await page.locator('#fit').click();
        const beforePan = await page.locator('#world').getAttribute('transform');
        await page.mouse.move(180, 420); await page.mouse.down(); await page.mouse.move(215, 460); await page.mouse.up();
        assert.notEqual(await page.locator('#world').getAttribute('transform'), beforePan);
        const beforePinch = await page.locator('#world').getAttribute('transform');
        const cdp = await context.newCDPSession(page);
        await cdp.send('Input.dispatchTouchEvent', {type: 'touchStart', touchPoints: [{x: 120, y: 400, id: 1}, {x: 240, y: 400, id: 2}]});
        await cdp.send('Input.dispatchTouchEvent', {type: 'touchMove', touchPoints: [{x: 70, y: 400, id: 1}, {x: 290, y: 400, id: 2}]});
        await cdp.send('Input.dispatchTouchEvent', {type: 'touchEnd', touchPoints: []});
        assert.notEqual(await page.locator('#world').getAttribute('transform'), beforePinch);
        await page.locator('#objects-toggle').click(); await page.locator('#objects-search').fill('WC'); await page.locator('.object-row').first().click();
        await page.locator('#close').click();
        await page.locator('[data-id="WC"] rect:not(.selection-halo)').first().tap();
        assert.equal(await page.locator('#objectName').textContent(), 'WC');
        await page.locator('#layers input[value="Kaablid"]').uncheck();
        assert.equal(await page.locator('[data-id^="cable:"]').first().isVisible(), false);
        await page.locator('#layers input[value="Kaablid"]').check();
        assert.equal(await page.locator('[data-id^="cable:"]').first().isVisible(), true);
        await page.locator('#objects-toggle').click(); await page.locator('#objects-search').fill('juhised'); await page.locator('.object-row').first().click();
        await page.locator('#close').click();
        await page.screenshot({path: path.join(folder, 'mobile-text.png')});
        await page.goto(pathToFileURL(path.join(folder, 'organizer/index.html')).href);
        assert.equal(await page.locator('[data-id^="cable:"]').count(), 0);
        assert.equal(await page.locator('[data-id^="power"]').count(), 0);
        assert.doesNotMatch(await page.locator('#plan-data').textContent(), /Tehniline kaablimärkus/);
        await page.goto(pathToFileURL(path.join(folder, 'permit/index.html')).href);
        assert.equal(await page.locator('#search').count(), 0);
        assert.equal(await page.locator('[data-id="text"]').count(), 0);
        assert.equal(await page.locator('[data-id^="power"]').count(), 0);
        assert.equal(await page.locator('[data-id^="cable:"]').count(), 0);
        await page.locator('#objects-toggle').click();
        await page.locator('#objects-search').fill('Korraldajate');
        await page.locator('.object-row').click();
        assert.match(await page.locator('#details').textContent(), /12 × 8 m/);
        assert.doesNotMatch(await page.locator('#plan-data').textContent(), /inventory|equipment|notes|stoneCount|locked|group|Tool|Tehniline/);
        await page.locator('#close').click();
        await page.evaluate(() => { nodes.get('tent').o.label.visible = false; });
        await page.locator('#names-toggle').click();
        assert.equal(await page.evaluate(() => labels.get('tent').style.display), '');
        await page.locator('#names-toggle').click();
        assert.equal(await page.evaluate(() => labels.get('tent').style.display), 'none');
        await page.evaluate(() => { namesVisible = true; update(); preparePrint(); });
        await page.pdf({path: path.join(folder, 'permit.pdf'), preferCSSPageSize: true, printBackground: true});
        assert.deepEqual(errors, []);
        console.log('PASS: reversible object/group/layer visibility, dependencies, collapsing/scrolling, gentle navigation, logical fence networks, desktop/mobile object panel, adaptive selection outlines, cable privacy, text/icons/colors, zoom, mobile search/tap/pan/pinch');
    } finally { await browser.close(); }
})().catch(error => {console.error(error); process.exitCode = 1;});
