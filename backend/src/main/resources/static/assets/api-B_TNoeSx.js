import{j as s,Y as n,V as t,a1 as c}from"./index-DnYnnViC.js";/**
 * @license lucide-vue-next v0.454.0 - ISC
 *
 * This source code is licensed under the ISC license.
 * See the LICENSE file in the root directory of this source tree.
 */const p=s("BlocksIcon",[["rect",{width:"7",height:"7",x:"14",y:"3",rx:"1",key:"6d4xhi"}],["path",{d:"M10 21V8a1 1 0 0 0-1-1H4a1 1 0 0 0-1 1v12a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-5a1 1 0 0 0-1-1H3",key:"1fpvtg"}]]);/**
 * @license lucide-vue-next v0.454.0 - ISC
 *
 * This source code is licensed under the ISC license.
 * See the LICENSE file in the root directory of this source tree.
 */const o=s("BracesIcon",[["path",{d:"M8 3H7a2 2 0 0 0-2 2v5a2 2 0 0 1-2 2 2 2 0 0 1 2 2v5c0 1.1.9 2 2 2h1",key:"ezmyqa"}],["path",{d:"M16 21h1a2 2 0 0 0 2-2v-5c0-1.1.9-2 2-2a2 2 0 0 1-2-2V5a2 2 0 0 0-2-2h-1",key:"e1hn23"}]]);function i(a){return{id:String(a.id),type:a.type,name:a.name,summary:a.summary??"",description:a.description??"",sourceUrl:a.sourceUrl??"",installCommand:a.installCommand??"",content:a.content??"",meta:a.meta??{},tags:a.tags??[],status:a.status,favorite:a.favorite??!1,sourcePath:a.sourcePath,lastInstallTarget:a.lastInstallTarget,lastInstalledAt:a.lastInstalledAt,createdAt:a.createdAt,updatedAt:a.updatedAt}}async function r(){return(await n("/api/capabilities")??[]).map(i)}async function u(a){return i(await t("/api/capabilities",a))}async function d(a,e){return i(await c(`/api/capabilities/${a}`,e))}async function m(a){await t(`/api/capabilities/${a}/delete`)}async function y(a){return t("/api/capabilities/batch-delete",{ids:a.map(Number)})}async function b(a){return i(await t(`/api/capabilities/${a}/favorite`))}async function f(a,e){return i(await t(`/api/capabilities/${a}/installed`,{target:e}))}async function h(a){return t("/api/capabilities/import",{items:a})}export{p as B,o as a,y as b,u as c,m as d,h as i,r as l,f as m,b as t,d as u};
