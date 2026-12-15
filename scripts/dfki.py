"""Convert Piper tr_TR-dfki-medium for sherpa-onnx. Run with onnx and piper-tts installed."""
import json, pathlib, shutil, sys, onnx, importlib.util
import hashlib, urllib.request
root = pathlib.Path(__file__).resolve().parents[1]
def fetch(url, path, sha):
    path.parent.mkdir(parents=True, exist_ok=True)
    if not path.exists():
        urllib.request.urlretrieve(url, path)
    if hashlib.sha256(path.read_bytes()).hexdigest() != sha:
        raise ValueError(f"Beklenmeyen dosya: {path}")
    return path
aar="sherpa-onnx-static-link-onnxruntime-1.13.8.aar"
fetch("https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.13.8/"+aar, root/'app/libs'/aar, "b22c3fc1b6a45666d28892bb2f7694beeb77a8362d7ebd77c1a5431ec9435471")
base="https://huggingface.co/rhasspy/piper-voices/resolve/main/tr/tr_TR/dfki/medium/"
source=pathlib.Path(sys.argv[1]) if len(sys.argv)>1 else root/"build/dfki/tr_TR-dfki-medium.onnx"
fetch(base+source.name,source,"2a1eeca0c95bbd0b941544c78f2e70403c12498f6f19a6b61c3f95aa2fed8e25")
fetch(base+source.name+".json",source.with_suffix(".onnx.json"),"78a1d043af1f005527a76cccdde27bd628264db66069f179631288cfc7c92094")
dest=pathlib.Path(__file__).resolve().parents[1]/'app/src/main/assets/dfki'
dest.mkdir(parents=True,exist_ok=True)
cfg=json.loads(source.with_suffix('.onnx.json').read_text())
assert cfg['dataset']=='dfki' and cfg['espeak']['voice']=='tr'
model=onnx.load(source)
onnx.helper.set_model_props(model,dict(model_type='vits',comment='piper',language='Turkish',voice='tr',has_espeak='1',n_speakers='1',sample_rate='22050',add_blank='1'))
onnx.save(model,dest/'model.onnx')
with (dest/'tokens.txt').open('w') as out:
 for token,ids in cfg['phoneme_id_map'].items():
  if len(token)==1: print(token,ids[0],file=out)
data=pathlib.Path(importlib.util.find_spec('piper_tts').origin).parent/'espeak-ng-data'
shutil.copytree(data,dest/'espeak-ng-data',dirs_exist_ok=True)
