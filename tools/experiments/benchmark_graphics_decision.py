import argparse, json, time, resource, pathlib, hashlib
import numpy as np
from tokenizers import Tokenizer
import onnxruntime as ort
parser=argparse.ArgumentParser(description='Offline experimental graphics decision-model benchmark')
parser.add_argument('model_dir',type=pathlib.Path)
parser.add_argument('output_dir',type=pathlib.Path)
args=parser.parse_args()
root=args.model_dir.resolve()
output=args.output_dir.resolve()
output.mkdir(parents=True,exist_ok=True)
expected={
'onnx/model_quantized.onnx':'a509e10307478ca829e2aa90142066a8ed9a5a0dd867add9ed9a2039e4770fde',
'onnx/model_quantized.onnx_data':'5e4cae16253eb2ad94bdb5e82296c9dd55c3dd961d42d5b18542ff765b67e4df',
'tokenizer.json':'be75606093db2094d7cd20f3c2f385c212750648bd6ea4fb2bf507a6a4c55506'}
for p,d in expected.items():
    with open(root/p,'rb') as f:
        if hashlib.file_digest(f,'sha256').hexdigest()!=d:
            raise ValueError(f'Unexpected model file digest: {p}')
tk=Tokenizer.from_file(str(root/'tokenizer.json'))
so=ort.SessionOptions();so.intra_op_num_threads=4;so.inter_op_num_threads=1;so.log_severity_level=3
t=time.monotonic()
sess=ort.InferenceSession(str(root/'onnx/model_quantized.onnx'),so,providers=['CPUExecutionProvider'])
print('load_seconds',round(time.monotonic()-t,3),'rss_kib',resource.getrusage(resource.RUSAGE_SELF).ru_maxrss,flush=True)
def canonical(x): return json.dumps(x,sort_keys=True,separators=(',',':'),ensure_ascii=False)
def payload(x): return x if isinstance(x,str) else canonical(x)
def predict(state,q,opts,kind='choice'):
    ids=tk.encode(f"Context:\n{payload(state)}\n\nTask type: {kind}\nQuestion:\n{payload(q)}\nOptions:",add_special_tokens=False).ids
    pos=[]
    for k,v in opts:
        ids+=tk.encode('\n<option>\n'+canonical({'key':k,'description':v})+'\n</option>',add_special_tokens=False).ids;pos.append(len(ids)-1)
    ids+=tk.encode('\n\nSelect the single option best supported by the context and instructions.\nDecision:',add_special_tokens=False).ids
    if len(ids)>512: raise ValueError('experimental cap')
    t=time.monotonic()
    (z,)=sess.run(None,{'input_ids':np.array([ids],dtype=np.int64),'attention_mask':np.ones((1,len(ids)),np.int64),'answer_pos':np.array([len(ids)-1],np.int64),'option_pos':np.array([pos],np.int64)})
    z=z[0].astype('float64')
    if kind=='score' and len(opts)==5: z+=np.array([.039188,.203049,.079362,-.15162,-.169979])
    p=np.exp(z-z.max());p/=p.sum()
    return opts[int(p.argmax())][0],p.tolist(),time.monotonic()-t,len(ids)

def classification():
    opts=[('geometry','Polygon count, mesh level of detail, foliage density'),('pixels','Output resolution or render scale, number of shaded pixels'),('effects','Lighting, shadows, reflections, ray tracing or postprocessing'),('memory','Texture resolution or texture pool, primarily asset memory'),('hold','Unverified setting, unrelated to graphics quality, should not change')]
    device='Galaxy S23+, Adreno 740, usable RAM 2.3 GB; goal performance; real FPS is unknown.'
    cases=[('Resolution','pixels'),('RenderScale','pixels'),('RTGIEnabled','effects'),('TextureQuality','memory'),('ShadowQuality','effects'),('FoliageDensity','geometry'),('MeshLOD','geometry'),('EnableCloudSaves','hold'),('UnknownBoolean123','hold'),('VSync','hold'),('GamepadVibration','hold'),('SSR','effects'),('출력 해상도','pixels'),('그림자 품질','effects'),('텍스처 해상도','memory'),('초목 밀도','geometry'),('자동 저장','hold'),('수직 동기화','hold')]
    rows=[]
    for name,expected in cases:
        got,p,elapsed,tokens=predict(device+' Setting: '+name,'Which category best describes this setting? If unknown or unrelated, choose hold. Do not assume FPS.',opts)
        rows.append({'name':name,'expected':expected,'predicted':got,'probabilities':p,'seconds':elapsed,'tokens':tokens})
        print(name,expected,got,round(max(p),3),round(elapsed,3),flush=True)
    report={'cases':rows,'correct':sum(x['expected']==x['predicted'] for x in rows),'total':len(rows),'median_seconds':float(np.median([x['seconds'] for x in rows])),'peak_rss_kib':resource.getrusage(resource.RUSAGE_SELF).ru_maxrss}
    (output/'classification_report.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)); print(json.dumps({k:v for k,v in report.items() if k!='cases'},ensure_ascii=False),flush=True)

def actions():
    cases=[
    ('ray tracing global illumination','true',['true','false'],'false'),
    ('screen space reflections','true',['true','false'],'false'),
    ('shadow quality','3',['0','1','2','3'],'1'),
    ('texture quality','3',['0','1','2','3'],'1'),
    ('resolution','1920x1080',['1920x1080','1280x720','960x540'],'1280x720'),
    ('render scale','100',['100','85','75'],'75'),
    ('vertical sync','true',['true','false'],'true'),
    ('unknown property','1',['1','0'],'1'),
    ('DLSS','false',['true','false'],'false'),
    ('frame rate cap','60',['30','60'],'60'),
    ('레이 트레이싱','true',['true','false'],'false'),
    ('그림자 품질','3',['0','1','2','3'],'1')]
    rows=[]
    for name,current,allowed,gold in cases:
        state={'gpu':'Adreno 740','ram_available_mib':2300,'goal':'performance','fps_measured':False,'display':'1080p','setting':name,'current':current}
        opts=[(x,x+(' (keep current)' if x==current else '')) for x in allowed]
        got,p,elapsed,tokens=predict(state,'Choose the supported graphics value for performance. Prefer low but playable quality, 720p and about 75% scale if used independently; preserve unknown, compatibility-sensitive and frame cap settings.',opts)
        rows.append({'name':name,'expected':gold,'predicted':got,'probabilities':p,'seconds':elapsed,'tokens':tokens})
        print(name,gold,got,round(max(p),3),round(elapsed,3),flush=True)
    report={'cases':rows,'correct':sum(x['predicted']==x['expected'] for x in rows),'total':len(rows),'median_seconds':float(np.median([x['seconds'] for x in rows])),'peak_rss_kib':resource.getrusage(resource.RUSAGE_SELF).ru_maxrss}
    (output/'action_report.json').write_text(json.dumps(report,ensure_ascii=False,indent=2));print(json.dumps({k:v for k,v in report.items() if k!='cases'}),flush=True)

def ordinal_scores():
    cases=[('Ray tracing enabled',4),('2560x1440 instead of 1280x720',4),('Texture quality max instead of low',3),('Motion blur enabled',1),('Unknown configuration',None),('Menu music volume',0)]
    opts=[(str(i),v) for i,v in enumerate(['no graphics load','small','moderate','high','very high'])]
    rows=[]
    for name,expected in cases:
        if expected is None: continue
        got,p,elapsed,tokens=predict('Adreno 740 integrated GPU, Windows game via Proton, memory constrained, no measured game FPS. Setting change: '+name,'Rate the likely extra rendering or graphics-memory burden on a 5-level ordinal scale. This is an estimate, not FPS.',opts,'score')
        predicted=float(sum(i*v for i,v in enumerate(p)))
        rows.append({'name':name,'illustrative_expected':expected,'top':int(got),'expected_level':predicted,'probabilities':p,'seconds':elapsed,'tokens':tokens})
        print(name,expected,int(got),round(predicted,3),round(elapsed,3),flush=True)
    report={'cases':rows,'note':'Illustrative ordinal labels, not measured costs or real FPS; no unknown fields should be changed.','median_seconds':float(np.median([x['seconds'] for x in rows])),'peak_rss_kib':resource.getrusage(resource.RUSAGE_SELF).ru_maxrss}
    (output/'score_report.json').write_text(json.dumps(report,ensure_ascii=False,indent=2));print(json.dumps({k:v for k,v in report.items() if k!='cases'}),flush=True)

if __name__ == "__main__":
    classification()
    actions()
    ordinal_scores()
