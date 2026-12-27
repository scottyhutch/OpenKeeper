"""Writes the win rate page from results.json. Usage: page.py <output folder>"""
import json, re, sys
from datetime import datetime
from pathlib import Path
import stats

HTML = r'''<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Playtest win rate</title>
<meta name="claude:search" content="Dashboard with the win rate of the OpenKeeper playtests. Every run is one box in the row of its level: won, lost or no result. Also the rate per model, filters and quick filters by result, model, level, mode, start, help, check and period, cost per win, and a table of all runs with ticks, game time, agent runtime, approximate cost, tool calls, commit and the reason when not won.">
<style>
:root{color-scheme:light dark;--bg:light-dark(#e7e4df,#171513);--panel:light-dark(#fff,#24211e);--ink:light-dark(#12100e,#f3efe8);--soft:light-dark(#5c564f,#b3aba1);--line:light-dark(#cfcac2,#3d3833);--won:light-dark(#1b7a3d,#2a8f4d);--lost:light-dark(#c8371e,#d4482f)}
:root[data-theme=light]{color-scheme:light}:root[data-theme=dark]{color-scheme:dark}
*{box-sizing:border-box;min-width:0}
body{margin:0;background:var(--bg);color:var(--ink);font:16px/1.5 "Schibsted Grotesk",system-ui,sans-serif;overflow-x:clip}
main{max-width:1100px;margin:auto;padding:clamp(24px,4vw,52px) 16px}
h1{font-size:clamp(32px,5vw,48px);line-height:1.05;margin:0 0 10px;max-width:20ch;text-wrap:balance}
h2{font-size:24px;line-height:1.15;margin:44px 0 12px}p{max-width:68ch;margin:0 0 14px}.soft{color:var(--soft)}
.panel{background:var(--panel);padding:clamp(14px,2.5vw,26px)}
.bar{display:flex;flex-wrap:wrap;gap:10px 22px;align-items:center;margin-bottom:12px}
button.chip,summary{font:16px/1.2 "Schibsted Grotesk",system-ui,sans-serif;color:var(--ink);cursor:pointer}
button.chip{min-height:40px;padding:6px 12px;background:var(--panel);border:1px solid var(--ink);border-radius:0;max-width:100%}
button.chip[aria-pressed=true]{background:var(--ink);color:var(--panel);font-weight:700}
button.chip[aria-pressed=true]::before{content:"✓ "}
button.chip.zero[aria-pressed=false]{border-style:dashed;color:var(--soft)}
button:focus-visible,summary:focus-visible{outline:3px solid var(--ink);outline-offset:2px}
.chips{display:flex;flex-wrap:wrap;gap:8px}
summary{display:flex;align-items:center;gap:8px;min-height:44px;margin-top:6px;font-weight:700}summary::before{content:"▸"}details[open] summary::before{content:"▾"}
fieldset{border:0;border-top:1px solid var(--line);margin:0;padding:8px 0 12px}legend{float:left;width:100%;padding:0 0 6px;font-size:14px;color:var(--soft)}legend+.chips{clear:both}
.state{display:flex;flex-wrap:wrap;gap:8px 16px;align-items:center;min-height:40px;margin:8px 0}.state p{margin:0;font-weight:700}
section[aria-label=Filters]{margin-bottom:12px}
#why{margin:0 0 10px;font-size:15px}[hidden]{display:none!important}
.legend{display:flex;flex-wrap:wrap;gap:6px 18px;margin:8px 0 10px}
.key{display:flex;gap:8px;align-items:center;font-size:14px}.key .c{width:24px;height:24px;font-size:13px}
.row{display:grid;grid-template-columns:78px minmax(0,1fr) 92px;gap:12px;align-items:center;padding:9px 0;border-top:1px solid var(--line)}
.row b{font-size:17px}.row span{text-align:right;font-variant-numeric:tabular-nums;font-size:15px}
.cells{display:flex;flex-wrap:wrap;gap:4px}
.c{width:40px;height:40px;display:grid;place-items:center;font:700 17px/1 system-ui,sans-serif;border:0;padding:0;color:#fff}
.won{background:var(--won)}.lost{background:var(--lost)}.none{background:transparent;color:var(--soft);box-shadow:inset 0 0 0 1.5px var(--soft)}
#tip{min-height:3em;margin:14px 0 0;font-size:15px}
.scroll{overflow-x:auto}table{border-collapse:collapse;width:100%;font-variant-numeric:tabular-nums}
th,td{padding:9px 14px 9px 0;text-align:left;border-top:1px solid var(--line);white-space:nowrap}th{border:0;font-size:14px;color:var(--soft);font-weight:400}
.n{text-align:right}td.why{white-space:normal;min-width:22ch;max-width:36ch;font-size:14px}.diff{color:var(--lost);font-weight:700}
@media(max-width:600px){table{font-size:14px}.row{grid-template-columns:68px minmax(0,1fr) 60px;gap:8px}.row b{font-size:16px;white-space:nowrap}}
</style></head><body><main>
<h1 id="head"></h1>
<p id="sub"></p>
<section class="panel" aria-label="Filters">
<div class="chips" id="quick" role="group" aria-label="Quick filters"></div>
<details><summary id="more">All filters</summary><div id="facets"></div></details>
<div class="state"><p id="count" role="status"></p><button type="button" class="chip" id="reset" hidden>Reset filters</button></div>
</section>
<p id="empty" class="panel" hidden>No run matches these filters. Deselect a filter or reset all.</p>
<div id="result">
<p id="why" hidden>No rate: the result filter hides wins or losses, so only counts are shown here.</p>
<section class="panel">
<div class="legend"><span class="key"><i class="c won">✓</i>won</span><span class="key"><i class="c lost">✕</i>lost</span><span class="key"><i class="c none">–</i>no result</span></div>
<div id="levels"></div>
<p id="tip" class="soft" aria-live="polite">One box is one run, the oldest on the left. Tap or hover to see details.</p>
</section>
<h2 id="mh">Rate per model</h2>
<div class="panel scroll"><table><thead><tr><th>Model<th class="n" id="qh">Rate<th class="n">Won<th class="n">Lost<th class="n">No result<th class="n">Cost per win<th class="n">Tool calls per win</thead><tbody id="models"></tbody></table></div>
<h2>All runs</h2>
<div class="panel scroll"><table><thead><tr><th>Date<th>Level<th>Model<th>Result<th class="n">Ticks<th class="n">Game time<th class="n">Agent ran<th class="n">Approx. cost<th class="n">Tool calls<th>Commit<th>Run<th>Reason</thead><tbody id="runs"></tbody></table></div>
</div>
<h2>How to read the numbers</h2>
<p>The rate counts only decided runs. “No result” means the run was broken off; the game has no draw. A run can start from a snapshot. Costs are list prices (as of __PRICED__) applied to the tokens of the agent, so they are an estimate. “Cost per win” divides the cost of all runs of a model by its wins, “Tool calls per win” is the median of the won runs.</p>
<p>With few runs, and models playing levels of different difficulty, the comparison shows a direction, not a proof.</p>
<p id="note"></p>
<p class="soft">As of: __STAMP__</p>
</main><script>{
const D=__DATA__,TODAY='__TODAY__',$=i=>document.getElementById(i);
const el=(tag,text,cls)=>{const e=document.createElement(tag);if(text!=null)e.textContent=text;if(cls)e.className=cls;return e};
const K={won:['won','✓','won'],lost:['lost','✕','lost']},k=r=>K[r.o]||['none','–',r.o==='open'?'running or broken off':'no result'];
const usd=v=>v==null?'–':'$'+v.toLocaleString('en-US',{minimumFractionDigits:2,maximumFractionDigits:2}),
med=a=>{if(!a.length)return null;const s=[...a].sort((x,y)=>x-y),h=s.length>>1;return s.length%2?s[h]:(s[h-1]+s[h])/2};
const differ=r=>r.x?'Report and game disagree: the report says “'+((K[r.x]||[0,0,'no result'])[2])+'”, the game counts':'';
const min=s=>s==null?'–':Math.round(s/60)+' min',num=n=>n==null?'–':n.toLocaleString('en-US'),day=d=>+d.slice(8,10)+' '+'Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec'.split(' ')[d.slice(5,7)-1]+', '+d.slice(11);
const cnt=(a,o)=>a.filter(r=>r.o===o).length,uniq=a=>[...new Set(a)],runs=n=>n+(n===1?' run':' runs');
const rate=a=>{const w=cnt(a,'won'),d=w+cnt(a,'lost');return d?w+' of '+d:'–'},pc=a=>{const w=cnt(a,'won'),d=w+cnt(a,'lost');return d?Math.round(100*w/d)+'%':'–'};
const name=v=>v==='?'?'Unknown':v,level=l=>l==='?'?'Level unknown':'Level '+l;
const since=n=>{const d=new Date(TODAY+'T12:00:00Z');d.setUTCDate(d.getUTCDate()-n+1);return d.toISOString().slice(0,10)};
const text=r=>level(r.l)+', '+day(r.t)+', '+name(r.m)+': '+k(r)[2]+(r.k!=null?' after '+num(r.k)+' ticks ('+min(r.k/4)+' game time)':'')+(r.v==='visible'?', visible':r.v==='headless'?', headless':'')+(r.s?', from a snapshot':'')+(r.h==='yes'?', with help':'')+(r.$!=null?', about '+usd(r.$):'')+(r.n!=null?', '+num(r.n)+' tool calls':'')+'.'+(r.g?' Reason: '+r.g+'.':'')+(r.x?' '+differ(r)+'.':'');

// One entry per filter: key in the URL, title, value of a run, names, fixed order
const present=(get,order)=>order.filter(v=>D.some(r=>get(r)===v));
const by=(key,title,get,names,values)=>({key,title,values:values||present(get,Object.keys(names)),label:v=>names[v],has:(r,v)=>get(r)===v});
const most=f=>uniq(D.map(f)).sort((a,b)=>D.filter(r=>f(r)===b).length-D.filter(r=>f(r)===a).length);
const ms=most(r=>r.m),lv=uniq(D.map(r=>r.l)).sort((a,b)=>a.localeCompare(b,'en',{numeric:true}));
const F=[
by('e','Result',r=>r.o==='won'||r.o==='lost'?r.o:'none',{won:'Won',lost:'Lost',none:'No result'},['won','lost','none']),
{key:'m',title:'Model and effort',values:ms,label:name,has:(r,v)=>r.m===v},
{key:'l',title:'Level',values:lv,label:level,has:(r,v)=>r.l===v},
by('v','Mode',r=>r.v||'?',{visible:'Visible',headless:'Headless','?':'Unknown'}),
by('s','Start',r=>r.s==null?'?':r.s?'snapshot':'fresh',{fresh:'Fresh start',snapshot:'From snapshot','?':'Unknown'}),
by('h','Help from the user',r=>r.h||'?',{yes:'With help',no:'Without help','?':'Not noted'}),
by('q','Check',r=>r.q?'yes':'no',{yes:'Checked',no:'Unchecked'}),
{key:'p',title:'Period up to the date below',single:true,values:['1','7','30'],label:v=>v==='1'?'Last day':'Last '+v+' days',has:(r,v)=>r.t.slice(0,10)>=since(+v)}];
const sel=Object.fromEntries(F.map(f=>[f.key,new Set()]));
const passes=(r,f)=>!sel[f.key].size||[...sel[f.key]].some(v=>f.has(r,v));
const pick=skip=>D.filter(r=>F.every(f=>f===skip||passes(r,f)));

const chips=[];
const chip=(box,f,v,label,counted)=>{const b=el('button',null,'chip');b.type='button';box.append(b);chips.push({b,f,v,label,counted});
b.addEventListener('click',()=>{const s=sel[f.key];if(s.has(v))s.delete(v);else{if(f.single)s.clear();s.add(v)}draw();save()})};
for(const[key,v,label]of[['e','won','Won'],['e','lost','Lost'],['e','none','No result'],['q','yes','Checked only'],['p','7','Last 7 days'],['v','headless','Headless']]){
const f=F.find(f=>f.key===key);if(f.values.includes(v))chip($('quick'),f,v,label)}
for(const f of F){if(f.values.length<2)continue;const s=el('fieldset'),c=el('div',null,'chips');s.append(el('legend',f.title),c);$('facets').append(s);
for(const v of f.values)chip(c,f,v,f.label(v),true)}

const row=(body,cells)=>{const tr=el('tr');for(const[v,cls]of cells){const td=el('td',null,cls);td.append(v);tr.append(td)}body.append(tr)};
const hint=$('tip').textContent;
function draw(){
const A=pick(),W=cnt(A,'won'),L=cnt(A,'lost'),X=W+L,e=sel.e;
// a result filter that hides wins or losses would force the quote to 100 % or 0 %
const fair=!e.size||(e.has('won')&&e.has('lost'));
const on=F.reduce((n,f)=>n+sel[f.key].size,0);
for(const c of chips){const pressed=sel[c.f.key].has(c.v);c.b.setAttribute('aria-pressed',pressed);
if(c.counted){const n=pick(c.f).filter(r=>c.f.has(r,c.v)).length;c.b.textContent=c.label+' ('+n+')';c.b.classList.toggle('zero',!n)}else c.b.textContent=c.label}
$('more').textContent='All filters'+(on?' ('+on+' selected)':'');
$('count').textContent=on?A.length+' of '+runs(D.length)+' selected':'All '+runs(D.length);
$('reset').hidden=!on;$('empty').hidden=A.length>0;$('result').hidden=!A.length;$('why').hidden=fair;
const chosen=[['won','won',W],['lost','lost',L],['none','no result',A.length-X]].filter(x=>e.has(x[0]));
if(!A.length){$('head').textContent='No run selected';$('sub').textContent=''}
else if(!fair){$('head').textContent=runs(A.length)+' '+chosen.map(x=>x[1]).join(' or ');$('sub').textContent=chosen.length>1?chosen.map(x=>x[2]+' '+x[1]).join(', ')+'.':'No rate, because the runs are filtered by result.'}
else{$('head').textContent=X?W+' of '+X+(X===1?' decided run':' decided runs')+' won':'No decided run yet';
$('sub').textContent=(X?'That is '+pc(A)+'. ':'')+(A.length-X)+' of '+A.length+' playtests ended without a result.'}
$('tip').textContent=hint;
$('levels').replaceChildren(...lv.map(l=>{const a=A.filter(r=>r.l===l);if(!a.length)return '';
const d=el('div',null,'row'),c=el('div',null,'cells');
for(const r of a){const b=el('button',k(r)[1],'c '+k(r)[0]);b.type='button';b.dataset.i=D.indexOf(r);b.setAttribute('aria-label',text(r));c.append(b)}
d.append(el('b',level(l)),c,el('span',fair?rate(a):runs(a.length)));return d}));
$('qh').hidden=!fair;$('mh').textContent=fair?'Rate per model':'Runs per model';$('models').replaceChildren();
for(const m of ms){const a=A.filter(r=>r.m===m);if(!a.length)continue;const w=cnt(a,'won'),l=cnt(a,'lost');const paid=a.filter(r=>r.$!=null),won=paid.filter(r=>r.o==='won'),n=med(won.filter(r=>r.n!=null).map(r=>r.n));
row($('models'),[[name(m)],...(fair?[[el('b',pc(a)),'n']]:[]),[w,'n'],[l,'n'],[a.length-w-l,'n'],[fair&&won.length?usd(paid.reduce((t,r)=>t+r.$,0)/won.length):'–','n'],[num(n==null?null:Math.round(n)),'n']])}
$('runs').replaceChildren();
for(const r of A.slice().reverse()){const out=el('span',k(r)[1]+' '+k(r)[2]);if(r.x){const s=el('span',' ⚠ report differs','diff');s.title=differ(r);out.append(s)}
row($('runs'),[[day(r.t)],[name(r.l)],[name(r.m)],[out],[num(r.k),'n'],[r.k==null?'–':min(r.k/4),'n'],[min(r.a),'n'],[usd(r.$),'n'],[num(r.n),'n'],[r.c||'–'],[r.d],[r.g||'–','why']])}
const q=A.filter(r=>r.q).length,x=A.filter(r=>r.x).length;
$('note').textContent=!A.length?'':q+' of '+A.length+(on?' selected':'')+' runs are checked: confirmed by the game itself or by hand. The others come from reports.'+(x?' In '+runs(x)+' report and game disagree; the game counts.':'');
}
// the choice lives in the URL hash where the page allows it
function save(){try{const p=new URLSearchParams();for(const f of F)for(const v of sel[f.key])p.append(f.key,v);const h=p.toString();history.replaceState(null,'',h?'#'+h:location.pathname+location.search)}catch(e){}}
function load(){try{const p=new URLSearchParams(location.hash.slice(1));for(const f of F){const a=p.getAll(f.key).filter(v=>f.values.includes(v));sel[f.key]=new Set(f.single?a.slice(0,1):a)}}catch(e){}}
$('reset').addEventListener('click',()=>{for(const f of F)sel[f.key].clear();draw();save();$('quick').querySelector('button').focus()});
for(const e of['pointerover','focusin','click'])$('levels').addEventListener(e,x=>{const b=x.target.closest('.c');if(b)$('tip').textContent=text(D[b.dataset.i])});
addEventListener('hashchange',()=>{load();draw()});
load();draw();
}</script></body></html>'''


def reason(r):
    """Why a run was not won, with the code word capitalized."""
    text = stats.why(r)
    codes = {"user": "User", "limit": "Limit", "error": "Error", "stuck": "Stuck"}
    if text and ":" in text and text.split(":")[0] in codes:
        code, rest = text.split(":", 1)
        return f"{codes[code]}: {rest.strip()}"
    return text


def build():
    rows = []
    for key, r in sorted(stats.load().items(), key=lambda x: x[1].get("date", "")):
        if "level" not in r and r.get("outcome") == "open" and not stats.why(r):
            continue  # still running: nothing to show yet
        rows.append({"d": r.get("d", key[:8]), "t": r.get("date", ""), "l": r.get("level", "?"),
                     "m": f"{r.get('model', '?')} {r.get('effort', '')}".strip().capitalize(), "o": stats.outcome(r),
                     "k": stats.ticks(r), "a": r.get("runtime"), "c": r.get("commit"),
                     "v": r.get("mode"), "h": r.get("help"),
                     "s": r["start"] == "snapshot" if "start" in r else None, "q": stats.verified(r), "$": r.get("cost"),
                     "n": r.get("tool_calls"), "g": reason(r),
                     "x": r.get("outcome", "open") if stats.differs(r) else None})
    data = json.dumps(rows, ensure_ascii=False, separators=(",", ":")).replace("<", "\\u003c")
    priced = datetime.strptime(stats.PRICED, "%Y-%m-%d").strftime("%d %b %Y")
    return HTML.replace("__PRICED__", priced).replace("__DATA__", data).replace("__TODAY__", datetime.now().strftime("%Y-%m-%d")).replace("__STAMP__", datetime.now().strftime("%d %b %Y, %H:%M"))


if __name__ == "__main__":
    out = Path(sys.argv[1]) / "index.html"
    out.write_text(build(), encoding="utf-8")
    print(out)
