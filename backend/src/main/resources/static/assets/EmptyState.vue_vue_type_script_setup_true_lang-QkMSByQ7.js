import{j as r,d as x,c as n,a as c,G as h,J as u,u as s,I as v,t as o,g as i,aa as f,o as a}from"./index-QBdeK8aX.js";/**
 * @license lucide-vue-next v0.454.0 - ISC
 *
 * This source code is licensed under the ISC license.
 * See the LICENSE file in the root directory of this source tree.
 */const k=r("CheckCheckIcon",[["path",{d:"M18 6 7 17l-5-5",key:"116fxf"}],["path",{d:"m22 10-7.5 7.5L13 16",key:"ke71qq"}]]);/**
 * @license lucide-vue-next v0.454.0 - ISC
 *
 * This source code is licensed under the ISC license.
 * See the LICENSE file in the root directory of this source tree.
 */const y=r("SearchXIcon",[["path",{d:"m13.5 8.5-5 5",key:"1cs55j"}],["path",{d:"m8.5 8.5 5 5",key:"a8mexj"}],["circle",{cx:"11",cy:"11",r:"8",key:"4ej97u"}],["path",{d:"m21 21-4.3-4.3",key:"1qie3q"}]]),p={class:"panel flex w-full flex-col items-center text-center"},b={class:"mt-5 mb-4 grid size-12 place-items-center rounded-2xl bg-accent-soft text-accent"},g={class:"text-[14px] font-semibold text-[var(--text-strong)]"},C={key:0,class:"mt-1 mb-3 max-w-[32em] text-[13px] leading-relaxed text-[var(--text-muted)]"},j=x({__name:"EmptyState",props:{title:{},hint:{},cta:{},variant:{default:"empty"}},emits:["action"],setup(e,{emit:l}){const m=l;return(d,t)=>(a(),n("div",p,[c("div",b,[(a(),h(u(e.variant==="filter"?s(y):e.variant==="done"?s(k):s(v)),{size:23}))]),c("h3",g,o(e.title),1),e.hint?(a(),n("p",C,o(e.hint),1)):i("",!0),e.cta?(a(),n("button",{key:1,class:"mt-3 inline-flex h-8 items-center rounded-[8px] bg-[var(--accent)] px-3.5 text-[13px] font-semibold text-[var(--accent-contrast)] transition-transform duration-[var(--dur-micro)] ease-[var(--ease-micro)] hover:bg-[var(--accent-hover)] active:scale-[0.98]",onClick:t[0]||(t[0]=I=>m("action"))},o(e.cta),1)):i("",!0),f(d.$slots,"default"),t[1]||(t[1]=c("div",{class:"h-4"},null,-1))]))}});export{j as _};
