import{c as u,d as b,R as y,X as x,D as f,h as p,T as g,x as k,V as w,j as a,a as d,b as r,y as $,Y as i,g as h,C as v,n as C,w as B,_ as z,B as D,A as I}from"./index-6bvosO1M.js";/**
 * @license lucide-vue-next v0.454.0 - ISC
 *
 * This source code is licensed under the ISC license.
 * See the LICENSE file in the root directory of this source tree.
 */const X=u("ChevronDownIcon",[["path",{d:"m6 9 6 6 6-6",key:"qrunsl"}]]);/**
 * @license lucide-vue-next v0.454.0 - ISC
 *
 * This source code is licensed under the ISC license.
 * See the LICENSE file in the root directory of this source tree.
 */const L=u("LoaderCircleIcon",[["path",{d:"M21 12a9 9 0 1 1-6.219-8.56",key:"13zald"}]]);/**
 * @license lucide-vue-next v0.454.0 - ISC
 *
 * This source code is licensed under the ISC license.
 * See the LICENSE file in the root directory of this source tree.
 */const q=u("PlusIcon",[["path",{d:"M5 12h14",key:"1ays0h"}],["path",{d:"M12 5v14",key:"s699le"}]]);/**
 * @license lucide-vue-next v0.454.0 - ISC
 *
 * This source code is licensed under the ISC license.
 * See the LICENSE file in the root directory of this source tree.
 */const j=u("XIcon",[["path",{d:"M18 6 6 18",key:"1bl5f8"}],["path",{d:"m6 6 12 12",key:"d8bk6v"}]]),E={key:0,class:"flex items-center justify-between px-5 pt-4 pb-2"},M={class:"text-[16px]"},P={class:"px-5 py-3"},V={key:1,class:"flex justify-end gap-2 px-5 pb-4 pt-1"},_=b({__name:"Dialog",props:{open:{type:Boolean},title:{},width:{default:440}},emits:["close"],setup(e,{emit:l}){const c=e,s=l;function o(t){t.key==="Escape"&&c.open&&s("close")}return y(()=>c.open,t=>{t?document.addEventListener("keydown",o):document.removeEventListener("keydown",o)}),x(()=>document.removeEventListener("keydown",o)),(t,n)=>(a(),f(w,{to:"body"},[p(g,{name:"fade"},{default:k(()=>[e.open?(a(),d("div",{key:0,class:"fixed inset-0 z-[150] flex items-center justify-center p-4",onPointerdown:n[1]||(n[1]=B(m=>s("close"),["self"]))},[n[2]||(n[2]=r("div",{class:"absolute inset-0 bg-black/30 backdrop-blur-[2px]"},null,-1)),r("div",{class:"relative w-full rounded-[20px] border border-[var(--border)] bg-[var(--bg-surface)] shadow-[var(--shadow-pop)] anim-pop",style:C({maxWidth:`${e.width}px`})},[e.title||t.$slots.header?(a(),d("div",E,[r("h3",M,$(e.title),1),i(t.$slots,"header",{},void 0,!0),r("button",{class:"text-[var(--text-muted)] hover:text-[var(--text)] p-1 rounded-[8px] hover:bg-[var(--bg-hover)]",onClick:n[0]||(n[0]=m=>s("close"))},[p(h(j),{size:17})])])):v("",!0),r("div",P,[i(t.$slots,"default",{},void 0,!0)]),t.$slots.footer?(a(),d("div",V,[i(t.$slots,"footer",{},void 0,!0)])):v("",!0)],4)],32)):v("",!0)]),_:3})]))}}),A=z(_,[["__scopeId","data-v-a3f2e2f4"]]),N=["type","disabled"],S={key:2},K=b({__name:"Button",props:{variant:{default:"secondary"},size:{default:"md"},loading:{type:Boolean,default:!1},disabled:{type:Boolean,default:!1},type:{default:"button"}},setup(e){const l=e,c=I(()=>{const s="inline-flex items-center justify-center gap-1.5 font-medium select-none rounded-[10px] transition-all duration-[var(--dur-micro)] ease-[var(--ease-micro)] active:scale-[0.97] disabled:opacity-50 disabled:pointer-events-none whitespace-nowrap",o={sm:"h-7 px-2.5 text-[13px]",md:"h-9 px-3.5 text-[13.5px]",icon:"h-8 w-8"},t={primary:"bg-[var(--accent)] text-[var(--accent-contrast)] hover:bg-[var(--accent-hover)] shadow-[0_1px_2px_rgba(0,0,0,0.08)]",secondary:"bg-[var(--bg-surface)] border border-[var(--border)] text-[var(--text)] hover:bg-[var(--bg-subtle)]",subtle:"bg-[var(--bg-subtle)] text-[var(--text)] hover:bg-[var(--bg-hover)]",ghost:"text-[var(--text)] hover:bg-[var(--bg-hover)]",danger:"bg-[var(--danger)] text-white hover:opacity-90"};return`${s} ${o[l.size]} ${t[l.variant]}`});return(s,o)=>(a(),d("button",{type:e.type,class:D(c.value),disabled:e.disabled||e.loading},[e.loading?(a(),f(h(L),{key:0,size:15,class:"animate-spin"})):i(s.$slots,"icon",{},void 0,void 0,1),s.$slots.default?(a(),d("span",S,[i(s.$slots,"default")])):v("",!0)],10,N))}});export{X as C,A as D,q as P,j as X,K as _};
