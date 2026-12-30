// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

import { readFileSync, writeFileSync, mkdirSync } from 'node:fs';
import { resolve, dirname } from 'node:path';
import { pathToFileURL } from 'node:url';
import { gunzipSync, gzipSync } from 'node:zlib';
import { createHash } from 'node:crypto';
import { reviewedEdition } from './reviewed_workbench_editions.mjs';

const directory = resolve(process.argv[2]);
const check = process.argv.includes('--check');
const bench = dirname(dirname(dirname(directory)));
const fromBench = name => import(pathToFileURL(resolve(bench, name)).href);
const { reviewMaterialContext, evaluateNativeReview } = await fromBench('native-review.mjs');
const { prepareStructureMotion } = await fromBench('public/structure-motion.mjs');
const { Grid } = await fromBench('public/grid.mjs');
const materials = JSON.parse(readFileSync(resolve(directory, 'materials.json')));
const registry = new Map(materials.map(row => [row.id, row.native]));
const assets = new URL('../src/main/resources/assets/gtsr/machinevisual/reviewed/', import.meta.url);
const pairs = new URL('../src/main/java/com/miaokatze/gtsr/common/api/enums/ControllerRevision.java', import.meta.url);
const designs = [...readFileSync(pairs, 'utf8').matchAll(/"([a-z0-9-]+)"\)/g)].map(match => match[1]);
if (designs.length !== 24) throw Error('Expected 24 current controllers');

const out = (name, bytes) => {
    const path = new URL(name, assets);
    if (check) {
        if (!Buffer.from(bytes).equals(readFileSync(path))) throw Error('Different resource ' + name);
    } else {
        mkdirSync(assets, { recursive: true });
        writeFileSync(path, bytes);
    }
};
const fmt = v => Buffer.from(JSON.stringify(v) + '\n');
const hash = b => createHash('sha256').update(b).digest('hex');
const reflect = ([x,y,z]) => [x,y,-z];
const local = (v,anchor,shift=0) => reflect(v.slice(0,3).map((n,k) => n-anchor[k]-shift));
const key = c => c.slice(0,3).join(',');
const motionIds = [];
const clouds = {};
const uniqueMeshes = new Set();

for (const id of designs) {
    const edition = reviewedEdition(id);
    const bytes = gunzipSync(readFileSync(resolve(directory, 'review', edition + '.json.gz')));
    const doc = JSON.parse(bytes);
    if (doc.id !== 'gtsr/' + edition) throw Error('Unexpected motion source ' + doc.id + ' for ' + id);
    const source = { doc, digest: hash(bytes) };
    const defaults = doc.defaults.channels;
    const config = channels => ({ ...doc.defaults, channels, facing:'south' });
    const variant = channels => reviewMaterialContext(source, config(channels)).variant;
    const base = variant(defaults);
    if (doc.workEffects?.cloud) clouds[id] = doc.workEffects.cloud;
    if (!base.motionGroups?.length) continue;
    const lengths = doc.channels.find(c => c.id === 'lenght')?.options.map(o => o.value) ?? [null];
    for (const length of lengths) {
        const channels = length ? { ...defaults, lenght:length } : defaults;
        const v = length ? variant(channels) : base;
        const anchor = v.anchor;
        const cells = new Map(v.cells.map(c => [key(c),c]));
        const accepts = new Map();
        function registerMaterials(other) {
            for (const c of other.cells) {
                const k = key(c);
                if (!accepts.has(k)) accepts.set(k,new Set());
                const m = registry.get(c[3]);
                if (!m?.registry || !Number.isInteger(m.meta)) throw Error('Missing registry for ' + c[3]);
                accepts.get(k).add(m.registry+'@'+m.meta);
            }
        }
        registerMaterials(v);
        for (const ch of doc.channels.filter(c => c.id !== 'lenght'))
            for (const o of ch.options.filter(o => o.value !== channels[ch.id]))
                registerMaterials(variant({...channels,[ch.id]:o.value}));
        const materialsByKey = new Map();
        const materialOptions = [];
        const member = c => {
            const [x,y,z] = local(c,anchor);
            const mat = accepts.get(key(c));
            if (!mat?.size) throw Error('Missing motion member ' + id + ' ' + c);
            const options = [...mat].sort(), tag = options.join(',');
            if (!materialsByKey.has(tag)) {materialsByKey.set(tag,materialOptions.length);materialOptions.push(options);}
            return {x,y,z,material:'reviewed',accepted:materialsByKey.get(tag)};
        };
        const saveMesh = (poses, native) => {
            const records = [];
            const palette = [];
            for (const pose of poses) for (const [part, vertices] of pose.meshes) {
                const blockId = materials[part[6]].id;
                let sample = native.find(c => cells.get(key(c))?.[3] === blockId);
                if (!sample) throw Error('Rotor material missing from source ' + id + ' ' + blockId);
                const ordinal = native.findIndex(c => key(c) === key(sample));
                const slot = palette.length; palette.push(ordinal);
                for (let j=0;j<vertices.length;j+=6) {
                    records.push(slot,...local(vertices.slice(j,j+3),anchor,.5),...reflect(vertices.slice(j+3,j+6)));
                }
            }
            const data = Buffer.alloc(records.length*4);
            records.forEach((value,i) => data.writeFloatBE(value,i*4));
            const name = 'rotor-'+hash(data).slice(0,16)+'.bin.gz';
            if (!uniqueMeshes.has(name)) { out(name,gzipSync(data)); uniqueMeshes.add(name); }
            return {mesh:name,palette};
        };
        const geometry = doc.rotorSwitch ? evaluateNativeReview(source, config(channels),materials,1,{previewOnly:true}) : null;
        const rotors = geometry ? prepareStructureMotion(geometry,new Grid(geometry.parts)) : [];
        const groups=[];
        for (const [i,g] of v.motionGroups.entries()) {
            const axis = reflect(g.axis), a = axis.findIndex(n => n!==0);
            const sign = g.kind==='translate' ? axis[a] : -axis[a];
            const item={ id:g.id,kind:g.kind,axis:'xyz'[a],pivot:local(g.pivot,anchor,.5),
                travel:g.kind==='translate'?sign*g.travel:0,periodMs:g.periodMs,members:g.members.map(member) };
            if (g.keyframes) item.keyframes=g.keyframes.map(([time,value])=>[time,sign*value]);
            if (g.kind!=='translate') item.rotationSign=sign;
            const rotor=rotors[i];
            if (rotor) {
                if (!rotor.replacement) throw Error('Missing rotor geometry for '+id);
                Object.assign(item,saveMesh(rotor.poses,g.members));
            }
            groups.push(item);
            if (rotor?.fixedShaft?.poses.length) {
                const positions=new Map();
                for (const boxes of rotor.fixedShaft.cuts.values()) for (const box of boxes)
                    for(let x=box[0];x<box[3];x++)for(let y=box[1];y<box[4];y++)for(let z=box[2];z<box[5];z++)
                        positions.set(key([x,y,z]),[x,y,z]);
                const native=[...positions.values()];
                groups.push({id:g.id+'_journals',kind:'translate',axis:'z',travel:0,periodMs:g.periodMs,
                    pivot:item.pivot,members:native.map(member),...saveMesh(rotor.fixedShaft.poses,native)});
            }
        }
        const visual = (length ? 'mega_steam_turbine_'+(length-1) : id.split(/-(?:new|dev)/)[0].replaceAll('-','_'));
        const [sx,sy,sz]=v.size, [ax,ay,az]=anchor;
        out(visual+'.json',fmt({schema:1,id:'reviewed_'+visual,bounds:[-ax,-ay,az-sz+1,sx-ax,sy-ay,az+1],materials:materialOptions,groups}));
        motionIds.push(visual);
    }
}
out('index.json',fmt(motionIds));
out('exhaust.json',fmt(clouds));
console.log(motionIds.length+' motion variants, '+uniqueMeshes.size+' rotor meshes, '+Object.keys(clouds).length+' exhaust programs');
