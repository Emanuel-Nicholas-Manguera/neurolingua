"""Run with the Neurolingua training modules on PYTHONPATH and the run folder as argv[1]."""
import hashlib
import math
import sys
from pathlib import Path

import torch
from torch import nn
from torch.nn import functional as F
from neurolingua_joint_conformer import JointConformer
from neurolingua_training_data import mel_filters, WINDOW, HOP

run = Path(sys.argv[1])
sys.path.insert(0, str(run / "deps"))
import sentencepiece as spm

out = Path(__file__).resolve().parents[1] / "app/src/main/assets/ebranchformer"
out.mkdir(parents=True, exist_ok=True)
checkpoint = run / "best.pt"
assert hashlib.sha256(checkpoint.read_bytes()).hexdigest() == "bd960c6e8837bf6b5df4b2bcd40d8205cb641bfc96d3cc54722ca2f3746e6fa4"
saved = torch.load(checkpoint, weights_only=True, map_location="cpu")
assert saved["epoch"] == 100
sp = spm.SentencePieceProcessor(model_file=str(run / "tokenizer.model"))
model = JointConformer(sp.vocab_size(), width=160, ebranchformer=True).eval()
model.load_state_dict(saved["model"])
(out / "pieces.txt").write_text("\n".join(sp.id_to_piece(i) for i in range(sp.vocab_size()))+"\n",encoding="utf-8")

# Dynamic sequence lengths for self- and cross-attention in ONNX.
def attention(layer, query, key, value, key_padding_mask=None, need_weights=False, attn_mask=None, **kwargs):
    heads = layer.num_heads
    dim = layer.head_dim
    weights = layer.in_proj_weight.chunk(3)
    biases = layer.in_proj_bias.chunk(3)
    def project(x, i):
        return F.linear(x, weights[i], biases[i]).reshape(x.size(0), -1, heads, dim).transpose(1, 2)
    scores = project(query, 0) @ project(key, 1).transpose(-1, -2) / math.sqrt(dim)
    if key_padding_mask is not None:
        scores = scores + torch.zeros_like(key_padding_mask, dtype=scores.dtype).masked_fill(key_padding_mask.bool(), float("-inf"))[:, None, None, :]
    if attn_mask is not None:
        scores = scores.masked_fill(attn_mask.bool(), float("-inf"))
    ctx = scores.softmax(-1) @ project(value, 2)
    return layer.out_proj(ctx.transpose(1, 2).reshape(query.size(0), -1, heads*dim)), None

class Encoder(nn.Module):
    def __init__(self):
        super().__init__()
        self.model = model
        filters, window = mel_filters()
        phase = 2 * math.pi * torch.arange(WINDOW//2+1)[:,None].double() * torch.arange(WINDOW) / WINDOW
        self.register_buffer("basis", (torch.cat([phase.cos(),phase.sin()]).float()*window).unsqueeze(1))
        self.register_buffer("filters",filters)
    def forward(self, wave):
        real, imag = F.conv1d(wave.reshape(1,1,-1),self.basis,stride=HOP).chunk(2,dim=1)
        mel = (self.filters @ (real.square()+imag.square())).clamp_min(1e-8).log()
        centered = mel - mel.mean(-1,keepdim=True)
        features = (centered / centered.square().mean(-1,keepdim=True).sqrt().clamp_min(1e-4)).transpose(1,2)
        lengths = torch._shape_as_tensor(features)[1:2]
        memory,_ = self.model.encode(features,lengths)
        return memory,self.model.emissions(memory)

class Decoder(nn.Module):
    def __init__(self):
        super().__init__()
        self.model=model
    def forward(self,memory,ids):
        y=self.model.position(self.model.embedding(ids)*math.sqrt(self.model.width))
        mask=torch.ones((ids.size(1),ids.size(1)),dtype=torch.bool).triu(1)
        for layer in self.model.decoder.layers:
            y=layer(y,memory,tgt_mask=mask)
        return self.model.attention_head(self.model.decoder.norm(y)).log_softmax(-1)

torch.set_num_threads(2)
nn.MultiheadAttention.forward = attention
for name,module,args,inputs,outputs,axes in [
    ("encoder",Encoder(),(torch.randn(16000),),["wave"],["memory","ctc"],{"wave":{0:"samples"},"memory":{1:"frames"},"ctc":{1:"frames"}}),
    ("attention",Decoder(),(torch.randn(1,24,160),torch.ones(1,5,dtype=torch.long)),["memory","ids"],["logp"],{"memory":{1:"frames"},"ids":{1:"tokens"},"logp":{1:"tokens"}})]:
    torch.onnx.export(module.eval(),args,out/(name+".onnx"),input_names=inputs,output_names=outputs,dynamic_axes=axes,opset_version=17,dynamo=False)
