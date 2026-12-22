# Converts realesr-general-x4v3.pth (Real-ESRGAN, BSD-3) to ncnn .param/.bin without torch.
import pickle, zipfile, struct, sys, numpy as np, collections

class Stub:
    def __init__(self, *a): self.a = a
def rebuild(storage, offset, size, stride, *rest):
    n = int(np.prod(size)) if len(size) else 1
    return storage[offset:offset + n].reshape(size)
class U(pickle.Unpickler):
    def __init__(self, f, z, prefix): super().__init__(f); self.z, self.p = z, prefix
    def find_class(self, mod, name):
        if name == "_rebuild_tensor_v2": return rebuild
        if name == "OrderedDict": return collections.OrderedDict
        if mod == "torch" and name.endswith("Storage"): return name
        return Stub
    def persistent_load(self, pid):
        _, st, key, loc, n = pid
        dt = {"FloatStorage": np.float32}[st if isinstance(st, str) else st.a[0]] if True else None
        return np.frombuffer(self.z.read(f"{self.p}/data/{key}"), dtype=dt)

def load(path):
    z = zipfile.ZipFile(path)
    pkl = [n for n in z.namelist() if n.endswith("data.pkl")][0]
    prefix = pkl.rsplit("/", 1)[0]
    return U(z.open(pkl), z, prefix).load()

sd = load(sys.argv[1])
sd = sd.get("params", sd)
convs = sorted({int(k.split(".")[1]) for k in sd if k.startswith("body.") and k.endswith("weight") and sd[k].ndim == 4})
prelus = sorted({int(k.split(".")[1]) for k in sd if k.startswith("body.") and sd[k].ndim == 1 and k.endswith("weight")})
n_conv = len(convs)
layers, blobs, binf = [], 0, open(sys.argv[3], "wb")
def blob(): 
    global blobs; blobs += 1; return f"b{blobs}"
lines = []
cur = "data"
lines.append(("Input", "input", [], [cur], ""))
a, b = "data_a", "data_b"
lines.append(("Split", "split0", [cur], [a, b], ""))
x = a
for i in convs:
    w, bias = sd[f"body.{i}.weight"], sd[f"body.{i}.bias"]
    o, ci, kh, kw = w.shape
    y = f"c{i}"
    lines.append(("Convolution", f"conv{i}", [x], [y], f"0={o} 1={kh} 4={kh//2} 5=1 6={w.size}"))
    binf.write(struct.pack("<I", 0)); binf.write(w.astype("<f4").tobytes()); binf.write(bias.astype("<f4").tobytes())
    x = y
    if i + 1 in prelus:
        s = sd[f"body.{i+1}.weight"]
        y = f"p{i+1}"
        lines.append(("PReLU", f"prelu{i+1}", [x], [y], f"0={s.size}"))
        binf.write(s.astype("<f4").tobytes())
        x = y
scale = int(round((sd[f"body.{convs[-1]}.weight"].shape[0] / 3) ** 0.5))
lines.append(("PixelShuffle", "shuffle", [x], ["ps"], f"0={scale}"))
lines.append(("Interp", "nearest", [b], ["up"], f"0=1 1={float(scale)} 2={float(scale)}"))
lines.append(("BinaryOp", "add", ["ps", "up"], ["output"], "0=0"))
binf.close()
names = {n for l in lines for n in l[2] + l[3]}
with open(sys.argv[2], "w") as f:
    f.write(f"7767517\n{len(lines)} {len(names)}\n")
    for t, n, i, o, p in lines:
        f.write(f"{t:<24}{n:<24}{len(i)} {len(o)} {' '.join(i)} {' '.join(o)} {p}\n")
print("convs", n_conv, "prelus", len(prelus), "scale", scale, "layers", len(lines))
