// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

import { createHash } from 'node:crypto';
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { pathToFileURL } from 'node:url';
import { gunzipSync, gzipSync } from 'node:zlib';
import { reviewedEdition } from './reviewed_workbench_editions.mjs';

const designs = [
    'steam-hub-array-new', 'water-hub-array-new', 'singularity-drilling-hub-new-r2',
    'steam-fluid-drill-dev', 'crust-steam-borer-new', 'crust-matter-aggregator-dev',
    'vein-steam-pyrolyzer-dev10', 'large-steam-furnace-new', 'air-compressor-new',
    'atmospheric-centrifuge-dev', 'large-geothermal-steam-boiler-new', 'large-solar-overpressure-array-dev',
    'thermo-chemical-dense-steam-generator-dev', 'mega-steam-turbine-array-new-r2',
    'kinetic-processing-array-dev', 'large-coke-oven-new', 'siemens-martin-furnace-dev',
    'ammonia-plant-new', 'gear-steam-compressor-new', 'heavy-steam-turbine-new-r2',
    'critical-singularity-compressor-new', 'dense-state-manipulator-dev',
    'steam-singularity-entangler-dev', 'spacetime-calibration-dev11',
];
const acceptedWithAltar = '40bdfc3e9b57d9006044bbcbf8b35a4a6af7763dd5adf46f923ac436434c9975';
const output = new URL('../src/main/resources/assets/gtsr/structures/reviewed/', import.meta.url);
const digest = data => createHash('sha256').update(data).digest('hex');
const runKey = coord => coord.join(',');
const glassTiers = { HV: 3, EV: 4, IV: 5 };
const facings = {
    south: ([x, y, z]) => [x, -y, -z],
    west: ([x, y, z]) => [z, -y, x],
    north: ([x, y, z]) => [-x, -y, z],
    east: ([x, y, z]) => [-z, -y, -x],
};
const faceVectors = {
    east: [1, 0, 0], west: [-1, 0, 0], up: [0, 1, 0], down: [0, -1, 0],
    south: [0, 0, 1], north: [0, 0, -1],
    px: [1, 0, 0], nx: [-1, 0, 0], py: [0, 1, 0], ny: [0, -1, 0], pz: [0, 0, 1], nz: [0, 0, -1],
};
const approachPolicies = {
    'gtsr/steam-hub-array-new': { examplesOnly: true, portCount: 2, controller: true },
    'gtsr/water-hub-array-new': { examplesOnly: true, portCount: 4 },
    'gtsr/vein-steam-pyrolyzer-new': { portCount: 8, controller: true },
};

function assert(condition, message) {
    if (!condition) throw new Error(message);
}

const [materialPath, ...flags] = process.argv.slice(2);
if (!materialPath || flags.some(flag => flag !== '--check')) {
    throw new Error('Usage: node tools/export_reviewed_structures.mjs <building workspace materials directory> [--check]');
}
const check = flags.includes('--check');
const materialDir = resolve(materialPath);
const workbench = dirname(dirname(dirname(materialDir)));
const { reviewMaterialContext } = await import(pathToFileURL(resolve(workbench, 'native-review.mjs')).href);
const catalog = new Map(JSON.parse(readFileSync(resolve(materialDir, 'materials.json'))).map(entry => [entry.id, entry.native]));
const sources = new Map();
for (const name of [...designs, 'spacetime-altar-dev2']) {
    const edition = reviewedEdition(name);
    const bytes = gunzipSync(readFileSync(resolve(materialDir, 'review', `${edition}.json.gz`)));
    const doc = JSON.parse(bytes);
    assert(doc.id === `gtsr/${edition}`, `Unexpected review source ${doc.id} for ${name}`);
    sources.set(name, { doc, digest: digest(bytes) });
}
const approved = [...sources.values()].sort((a, b) => a.doc.id < b.doc.id ? -1 : 1)
    .map(source => `${source.doc.id}\t${source.digest}\n`).join('');
assert(digest(approved) === acceptedWithAltar, 'The 25 frozen review sources differ from the approved digest');

function physical(id) {
    const material = catalog.get(id);
    assert(material?.registry && Number.isSafeInteger(material.meta) && material.meta >= 0,
        `Missing native registry or metadata for ${id}`);
    return { registry: material.registry, meta: material.meta, extended: Boolean(material.extendedMetaBits) || material.meta > 15 };
}

function assertHatchApproaches(doc, variant, grid, facing, toAbc) {
    const policy = approachPolicies[doc.id];
    if (!policy) return;
    function assertClear(origin, front, label) {
        assert(faceVectors[front], `${doc.id}: ${facing} has no direction for ${label}`);
        const vector = facings[facing](faceVectors[front]);
        for (let step = 1; step <= 2; step++) {
            const key = runKey(origin.map((coordinate, axis) => coordinate + step * vector[axis]));
            const cell = grid.get(key);
            assert(!cell || cell.role === 'air', `${doc.id}: ${facing} ${label} approach obstructed at ${key}`);
        }
    }
    if (policy.controller) assertClear([0, 0, 0], facing, 'controller');
    let count = 0;
    for (const slot of variant.slots) {
        if (slot.group === 'storage') continue;
        const selected = doc.defaults.hatches?.[slot.id];
        const hasExample = selected && selected !== 'casing';
        if (policy.examplesOnly && !hasExample) continue;
        const options = (slot.options ?? variant.slotOptions[slot.optionSet])
            .filter(option => hasExample ? option.value === selected : option.value !== 'casing');
        const fronts = new Set(options.map(option => catalog.get(option.materialId)?.facing).filter(Boolean));
        assert(fronts.size === 1, `${doc.id}: ${facing} ${slot.id} must declare one outward face`);
        assertClear(toAbc(slot.coord), fronts.values().next().value, slot.id);
        count++;
    }
    assert(count === policy.portCount, `${doc.id}: ${facing} expected ${policy.portCount} hatch approaches, got ${count}`);
}

function convert(source, channels, facing) {
    const { doc } = source;
    const context = reviewMaterialContext(source, { ...doc.defaults, channels, facing });
    const { variant } = context;
    const toAbc = coord => facings[facing](coord.slice(0, 3).map((value, axis) => value - variant.anchor[axis]));
    const slots = new Map();
    const grid = new Map();
    for (const slot of variant.slots ?? []) {
        const key = runKey(toAbc(slot.coord));
        const options = slot.options ?? variant.slotOptions?.[slot.optionSet];
        assert(options?.length > 1 && !slots.has(key), `${doc.id}: invalid hatch options at ${key}`);
        const menu = options.map(option => option.value).sort();
        const casing = options.find(option => option.value === 'casing');
        assert(casing?.materialId, `${doc.id}: hatch slot without fallback casing at ${key}`);
        const selected = doc.defaults.hatches?.[slot.id];
        assert(selected == null || menu.includes(selected), `${doc.id}: unknown default hatch selection at ${key}`);
        const example = selected && selected !== 'casing' ? physical(options.find(option => option.value === selected).materialId) : null;
        assert(example === null || example.registry === 'gregtech:gt.blockmachines',
            `${doc.id}: default hatch example is not a GT machine at ${key}`);
        slots.set(key, { group: slot.group, menu, casing: physical(casing.materialId), example: example?.meta ?? 0 });
    }
    const ports = new Map();
    const rows = [];
    for (const row of variant.cells) {
        const abc = toAbc(row);
        const key = runKey(abc);
        const slot = slots.get(key);
        const mark = row[4];
        const block = physical(row[3]);
        let role;
        if (mark === '~' || mark === 'controller') {
            assert(key === '0,0,0' && !slot, `${doc.id}: unexpected controller position ${key}`);
            role = 'controller';
        } else if (slot && mark !== 'decoration') {
            const letter = /^[A-Z]$/.test(slot.group) ? slot.group : mark;
            assert(/^[A-Z]$/.test(letter), `${doc.id}: hatch role missing at ${key}`);
            const definition = { menu: slot.menu, casing: slot.casing };
            assert(!ports.has(letter) || JSON.stringify(ports.get(letter)) === JSON.stringify(definition),
                `${doc.id}: inconsistent casing or hatch choices for ${letter}`);
            ports.set(letter, definition);
            role = `port:${letter}`;
            slots.delete(key);
        } else if (row[5] === 'review-glass') {
            role = 'glass';
        } else if (/^[A-Z]$/.test(mark)) {
            role = `native:${mark}`;
        } else {
            if (slot) slots.delete(key);
            role = mark === 'decoration' ? 'decoration' : 'material';
        }
        rows.push({ abc, role, block, slot: role.startsWith('port:') ? slot : null, decorated: false });
    }
    assert(!slots.size, `${doc.id}: hatch slot outside occupied blocks`);
    for (const row of rows) {
        // A shared letter is a hatch position only when the physical block matches that port's casing.
        const letter = row.role.at(-1);
        const port = row.role.startsWith('native:') && ports.get(letter);
        if (port) {
            if (row.block.registry === port.casing.registry && row.block.meta === port.casing.meta) {
                row.role = `port:${letter}`;
                row.slot = port;
            } else row.role = 'decoration';
        }
        const key = runKey(row.abc);
        assert(!grid.has(key), `${doc.id}: repeated block ${key}`);
        grid.set(key, row);
    }
    for (const xyz of variant.explicitAir) {
        const abc = toAbc(xyz);
        const key = runKey(abc);
        assert(!grid.has(key), `${doc.id}: unexpected solid in explicit air ${key}`);
        grid.set(key, { abc, role: 'air' });
    }
    for (const protectedCell of context.protectedCells) {
        const abc = toAbc(protectedCell.coord);
        const key = runKey(abc);
        const before = grid.get(key);
        const registry = protectedCell.registry === 'minecraft:air' && doc.id === 'gtsr/crust-matter-aggregator-new-r2'
            ? 'gtsr:RunawaySingularity' : protectedCell.registry;
        assert(registry === 'gtsr:RunawaySingularity' || registry === 'gtsr:SpacetimeSingularity',
            `${doc.id}: unknown protected cell ${key}, ${registry}`);
        assert(!before || before.role === 'air', `${doc.id}: runtime node overlaps ${before?.role} at ${key}`);
        grid.set(key, { abc, role: 'singularity', block: { registry, meta: 0, extended: false } });
    }
    assert(grid.get('0,0,0')?.role === 'controller', `${doc.id}: missing controller`);
    // Validate the authored approach without adding air requirements where players can attach pipes.
    assertHatchApproaches(doc, variant, grid, facing, toAbc);
    return grid;
}

function compare(reference, candidate, context, variedChannel) {
    const sameMaterials = !variedChannel;
    assert(reference.size === candidate.size, `${context}: differing occupied cells`);
    for (const [key, a] of reference) {
        const b = candidate.get(key);
        assert(b && a.role === b.role && a.decorated === b.decorated && String(a.slot?.menu) === String(b.slot?.menu),
            `${context}: different position or native role at ${key}`);
        const blockKey = block => block && `${block.registry}@${block.meta}`;
        if (sameMaterials || a.role === 'singularity') {
            assert(blockKey(a.block) === blockKey(b.block) && (!sameMaterials || blockKey(a.slot?.casing) === blockKey(b.slot?.casing)),
                `${context}: different native block at ${key}`);
        } else if (a.decorated || a.role === 'decoration' || a.role === 'material') {
            const [channel, value] = variedChannel;
            a.variants ??= new Map();
            if (!a.variants.has(channel)) a.variants.set(channel, new Map());
            a.variants.get(channel).set(value, b.block);
        }
    }
}

function preferredBlocks(row, channels, defaults) {
    const key = block => `${block.registry}@${block.meta}`;
    const changed = [...(row.variants ?? [])].filter(([, states]) =>
        [...states.values()].some(state => key(state) !== key(row.block)));
    assert(changed.length <= 1, `Several channels affect decorative cell ${row.abc}`);
    if (!changed.length) return null;
    const [id, states] = changed[0];
    return {
        channel: id,
        choices: channels.find(channel => channel.id === id).options.map(({ value }) => {
            if (value === defaults[id]) return row.block;
            assert(states.has(value), `Unresolved ${id} value ${value} at ${row.abc}`);
            return states.get(value);
        }),
    };
}

function defaultGlass(doc) {
    const spec = doc.reviewGlass;
    if (!spec) return null;
    const tiers = spec.byChannel ? doc.channels.find(channel => channel.id === spec.byChannel).options
        .map(option => spec.byValue[option.value]) : [spec.tier];
    return {
        channel: spec.byChannel,
        grades: tiers.map(tier => {
            assert(glassTiers[tier] && spec.choices[tier]?.length, `${doc.id}: missing review glass ${tier}`);
            return { tier: glassTiers[tier], block: physical(spec.choices[tier][0].value) };
        }),
    };
}

function witnesses(part, others) {
    if (!others.length) return [];
    const remaining = new Set(others.keys());
    const exact = row => !row?.selection && (row?.role === 'decoration' || row?.role === 'material');
    const rows = [...part.grid].filter(([, row]) => exact(row));
    const same = (a, b) => a?.registry === b?.registry && a?.meta === b?.meta;
    const separation = (row, other) => !other || other.role === 'air' || exact(other) && !same(other.block, row.block);
    const selected = [];
    while (remaining.size) {
        let winner;
        let distinguishes = [];
        for (const [key, row] of rows) {
            const coverage = [...remaining].filter(i => separation(row, others[i].grid.get(key)));
            if (coverage.length > distinguishes.length) {
                winner = row;
                distinguishes = coverage;
            }
            if (coverage.length === remaining.size) break;
        }
        assert(winner, `${part.name}: no fixed geometry distinguishes lengths from ${[...remaining].map(i => others[i].name)}`);
        for (const i of distinguishes) remaining.delete(i);
        selected.push({ abc: winner.abc, block: winner.block });
    }
    return selected;
}

function encode(part, rules, indices) {
    const rows = [...part.grid.values()];
    const min = [0, 0, 0];
    const max = [0, 0, 0];
    for (const row of rows) for (let axis = 0; axis < min.length; axis++) {
        min[axis] = Math.min(min[axis], row.abc[axis]);
        max[axis] = Math.max(max[axis], row.abc[axis]);
    }
    const size = max.map((v, i) => v - min[i] + 1);
    const offset = min.map(n => -n);
    const index = ([a, b, c]) => ((c + offset[2]) * size[1] + b + offset[1]) * size[0] + a + offset[0];
    const runs = [];
    const expected = new Map();
    const examples = [];
    for (const row of rows.sort((a, b) => index(a.abc) - index(b.abc))) {
        const rule = {
            role: row.role, block: row.block, decorated: row.decorated || undefined, menu: row.slot?.menu,
            selection: row.selection ?? undefined,
        };
        const key = JSON.stringify(rule);
        if (!indices.has(key)) {
            indices.set(key, rules.length);
            rules.push(rule);
        }
        const id = indices.get(key);
        const at = index(row.abc);
        const last = runs.at(-1);
        if (last && last[0] + last[1] === at && last[2] === id) last[1]++;
        else runs.push([at, 1, id]);
        if (row.slot?.example) examples.push([at, row.slot.example]);
        expected.set(at, id);
    }
    for (const [start, count, rule] of runs) for (let i = start; i < start + count; i++) {
        assert(expected.get(i) === rule, `${part.name}: geometry round trip differs at linear position ${i}`);
        expected.delete(i);
    }
    assert(!expected.size, `${part.name}: geometry round trip dropped ${expected.size} cells`);
    return { name: part.name, size, offset, runs, examples, witnesses: part.witnesses };
}

// These parts have dedicated controller elements even when the editor labels them as decoration.
function bindComponents({ id, rules }) {
    if (id === 'large-geothermal-steam-boiler-new') {
        for (const rule of rules) {
            if (rule.block?.registry === 'minecraft:water') rule.role = 'native:F';
        }
        return;
    }
    const symbols = id === 'steam-singularity-entangler-dev'
        ? { 'gregtech:gt.blockframes:305': 'C', 'gregtech:gt.blockcasings2:13': 'B' }
        : id === 'kinetic-processing-array-dev'
            ? { 'gregtech:gt.blockframes:305': 'E', 'gregtech:gt.blockcasings2:13': 'C',
                'gregtech:gt.blockcasings2:3': 'D', 'gregtech:gt.blockcasings:1': 'U' }
            : null;
    if (!symbols) return;
    const missing = new Set(Object.keys(symbols));
    for (const rule of rules) {
        if (!rule.block || !['decoration', 'material'].includes(rule.role)) continue;
        const key = rule.block.registry + ':' + rule.block.meta;
        if (!symbols[key]) continue;
        rule.role = 'native:' + symbols[key];
        delete rule.selection;
        missing.delete(key);
    }
    if (missing.size) throw new Error(id + ': missing native materials ' + [...missing]);
}

// Three collector metals share two shell grades. Every replaceable casing stays on the native A hatch chain.
function bindSolarArray({ rules, glass }) {
    assert(rules.some(rule => rule.role === 'port:A' && rule.menu?.includes('casing')), 'Missing solar hatch slots');
    const roles = new Map([
        ['gregtech:gt.blockcasings2:2', 'native:B'],
        ['gregtech:gt.blockcasings2:12', 'native:C'],
        ['gregtech:gt.blockframes:300', 'native:D'],
        ['minecraft:water:0', 'native:E'],
        ['minecraft:gold_block:0', 'native:H'],
    ]);
    for (const rule of rules) {
        if (rule.role !== 'material') continue;
        const key = `${rule.block.registry}:${rule.block.meta}`;
        assert(roles.has(key), `Unknown solar material ${key}`);
        rule.role = roles.get(key);
        delete rule.selection;
        roles.delete(key);
    }
    assert(!roles.size, 'Missing solar materials');
    assert(glass.grades.length === 3 && JSON.stringify(glass.grades[1]) === JSON.stringify(glass.grades[2]),
        'The two steel solar arrays must share a glass grade');
    glass.grades.pop();
}

if (!check) mkdirSync(output, { recursive: true });
for (const name of designs) {
    const source = sources.get(name);
    const { doc } = source;
    const dynamic = doc.channels.find(channel => channel.id === 'height' || channel.id === 'lenght');
    const rules = [];
    const indices = new Map();
    const parts = [];
    let sampled = 0;
    for (const option of dynamic?.options ?? [{ value: 1 }]) {
        const channels = { ...doc.defaults.channels };
        if (dynamic) channels[dynamic.id] = option.value;
        const grid = convert(source, channels, 'south');
        for (const facing of ['north', 'east', 'west']) {
            compare(grid, convert(source, channels, facing), `${name} ${facing} ${JSON.stringify(channels)}`, null);
            sampled++;
        }
        for (const channel of doc.channels) {
            if (channel === dynamic) continue;
            for (const { value } of channel.options) {
                if (value === channels[channel.id]) continue;
                const varied = { ...channels, [channel.id]: value };
                compare(grid, convert(source, varied, 'south'), `${name} ${JSON.stringify(varied)}`, [channel.id, value]);
                sampled++;
            }
        }
        for (const row of grid.values()) row.selection = preferredBlocks(row, doc.channels, channels);
        parts.push({ name: dynamic ? `main-${option.value}` : 'main', grid });
        sampled++;
    }
    for (const part of parts) part.witnesses = witnesses(part, parts.filter(other => part !== other));
    const geometry = parts.map(part => encode(part, rules, indices));
    const metadata = {
        format: 1, id: name, sourceSha256: source.digest,
        dynamicChannel: dynamic?.id === 'lenght' ? 'length' : (dynamic?.id ?? ''),
        minLength: dynamic?.options.at(0).value ?? 1,
        maxLength: dynamic?.options.at(-1).value ?? 1, glass: defaultGlass(doc), rules, pieces: geometry,
    };
    if (name === 'large-solar-overpressure-array-dev') bindSolarArray(metadata);
    bindComponents(metadata);
    const bytes = gzipSync(JSON.stringify(metadata), { level: 9 });
    const file = new URL(`${name}.json.gz`, output);
    if (check) assert(readFileSync(file).equals(bytes), `${name}: frozen resource differs from reproduced geometry`);
    else writeFileSync(file, bytes);
    const binding = [...new Set(rules.map(rule => rule.selection?.channel).filter(Boolean))];
    console.log(`${name}: ${sampled} review configurations, ${geometry.map(piece => piece.size.join('×')).at(0)} to ${geometry.at(-1).size.join('×')}, ${bytes.length} bytes${binding.length ? ` (variant decoration: ${binding.join(', ')})` : ''}`);
}
